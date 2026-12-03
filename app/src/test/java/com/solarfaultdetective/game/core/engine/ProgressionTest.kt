package com.solarfaultdetective.game.core.engine

import com.solarfaultdetective.game.core.data.SavedProgress
import com.solarfaultdetective.game.core.data.ScenarioLoader
import com.solarfaultdetective.game.core.data.SnapshotCodec
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ProgressionTest {
    private val cases = ScenarioLoader.FILES.map { loadCase(it.removePrefix("content/")) }
    private val c06 = cases.first { it.id == "C06" }
    private val c03 = cases.first { it.id == "C03" }
    private fun run(c: CaseDef, s: MissionState, vararg i: Intent) = i.fold(s) { st, intent -> Engine.reduce(c, st, intent).state }
    private fun facts(c: CaseDef): Array<Intent> {
        var s = run(c, MissionState(), Intent.Start); val out = mutableListOf<Intent>()
        while (true) { val step = Guide.next(c, s) ?: break; val i = guideIntents(c, step); out += i; s = run(c, s, *i.toTypedArray()) }
        return out.toTypedArray()
    }
    private fun req(c: CaseDef) = c.checks.filter { it.role == CheckRole.REQUIRED }.map { Intent.ToggleCheck(it.id) }.toTypedArray()
    private fun correct(c: CaseDef) = Intent.SubmitHypothesis(c.hypotheses.first { it.correct }.id)

    @Test fun cleanRunEarnsEveryBadgeThatApplies() {
        val done = run(c06, MissionState(), Intent.Start, *facts(c06), correct(c06), Intent.ConfirmResolution, *req(c06), Intent.RunVerification)
        assertEquals(Phase.DEBRIEF, done.phase)
        // C06 has no repair, so Right Fix does not apply.
        assertEquals(RunBadge.entries - RunBadge.RIGHT_FIX, Progression.runBadges(c06, done))
        assertEquals(done.badges.toSet(), (RunBadge.entries - RunBadge.RIGHT_FIX).map { it.name }.toSet())
    }

    @Test fun slipsWithholdTheMatchingBadgesAndBadgesSurviveReplay() {
        val wrong = Intent.SubmitHypothesis(c03.hypotheses.first { !it.correct }.id)
        val wrongFix = Intent.Repair(c03.repairs.first { it.fixes != c03.sim.fault }.id)
        val rightFix = Intent.Repair(c03.repairs.first { it.fixes == c03.sim.fault }.id)
        val done = run(c03, MissionState(), Intent.Start, Intent.RequestHint, *facts(c03), wrong, correct(c03),
            Intent.EnterSafeState, wrongFix, rightFix, *req(c03), Intent.RunVerification)
        val got = Progression.runBadges(c03, done)
        assertFalse(RunBadge.SHARP_EYE in got); assertFalse(RunBadge.DETECTIVE in got); assertFalse(RunBadge.RIGHT_FIX in got)
        assertTrue(RunBadge.BY_THE_BOOK in got)
        val replay = run(c03, done, Intent.Replay)
        assertEquals(done.badges, replay.badges)
        assertEquals(done.badges, run(c03, done, Intent.ReturnHome).badges)
        assertTrue(Progression.runBadges(c03, replay).isEmpty()) // nothing new until this run is verified
    }

    @Test fun xpLevelsRanksAndReputation() {
        assertEquals(0, Progression.xpToReach(1)); assertEquals(100, Progression.xpToReach(2)); assertEquals(240, Progression.xpToReach(3))
        assertEquals(1, Progression.level(99)); assertEquals(2, Progression.level(100)); assertEquals(3, Progression.level(240))
        assertEquals("Trainee", Progression.rankTitle(1)); assertEquals("Lead Diagnostician", Progression.rankTitle(20))
        val s = MissionState(bestScore = 90, badges = listOf("DETECTIVE", "SHARP_EYE", "NOT_A_BADGE"))
        assertEquals(90 + Progression.FIRST_SOLVE_XP + 2 * Progression.BADGE_XP, Progression.caseXp(s))
        assertEquals(0, Progression.caseXp(MissionState()))
        val states = mapOf("C01" to MissionState(bestScore = 100), "C02" to MissionState(bestScore = 81), "C03" to MissionState())
        assertEquals(91, Progression.reputation(cases, states))
        assertNull(Progression.reputation(cases, emptyMap()))
        assertEquals(150 + 131 + 75 + 40, Progression.totalXp(cases, states, completedChapters = 1, drillXp = 40))
    }

    @Test fun badgesPersistInSnapshotsAndOldSavesDecodeWithout() {
        val s = MissionState(bestScore = 95, badges = listOf("DETECTIVE"))
        assertEquals(s, SnapshotCodec.decode(SnapshotCodec.encode(SavedProgress("C01", mapOf("C01" to s))))!!.states["C01"])
        val legacy = """{"version":2,"activeCaseId":"C01","cases":{"C01":{"phase":"BRIEFING","bestScore":80}}}"""
        assertEquals(emptyList<String>(), SnapshotCodec.decode(legacy)!!.states.getValue("C01").badges)
    }

    @Test fun dailyJobIsDeterministicAndEveryRoundHasOneRightAnswer() {
        for (c in cases) assertTrue(c.id, c.proofClue in c.requiredClues)
        assertEquals(Drill.forDay(20_000, cases), Drill.forDay(20_000, cases))
        assertTrue((20_000L..20_030L).map { Drill.forDay(it, cases)!!.caseId }.toSet().size > 3)
        for (day in 20_000L..20_200L) {
            val d = Drill.forDay(day, cases)!!
            for (q in listOf(d.job, d.tool, d.principle)) {
                assertEquals(q.prompt, 1, q.options.count { it.correct })
                assertTrue(q.prompt, q.options.size >= 2)
                assertEquals(q.options.size, q.options.map { it.id }.toSet().size)
                assertEquals(q.options.size, q.options.map { it.label }.toSet().size)
            }
            val c = cases.first { it.id == d.caseId }
            assertEquals(c.hypotheses.first { it.correct }.id, d.job.options.first { it.correct }.id)
            assertEquals(d.clue, d.principle.options.first { it.correct }.id)
            assertTrue(d.principle.options.size == 3)
            assertTrue(d.tool.options.all { it.art != null && it.finding.isNotBlank() && "{" !in it.finding })
            val used = d.tool.options.single { it.correct }
            assertTrue(c.observations.any {
                it.tool == used.id && it.hotspot == d.partId && it.clue != null && (c.id in Drill.BENCH_AFTER_DAILY || it.clue != c.field?.clue)
            })
            assertFalse(d.job.options.any { "{" in it.reason })
        }
    }
    @Test fun drillStreakAndXpCountOncePerDay() {
        val d1 = Drill.complete(DrillRecord(), 100, firstTryCorrect = 4)
        assertEquals(1, d1.streak); assertEquals(Drill.xpFor(4), d1.totalXp)
        assertEquals(45, d1.totalXp)
        assertEquals(d1, Drill.complete(d1, 100, 5)) // same day: no change
        assertEquals(d1, Drill.complete(d1, 99, 3)) // clock rollback cannot re-award
        val d2 = Drill.complete(d1, 102, 5) // one rest day keeps the streak
        assertEquals(2, d2.streak); assertEquals(2, d2.bestStreak)
        val d3 = Drill.complete(d2, 106, 0) // too long a gap
        assertEquals(1, d3.streak); assertEquals(2, d3.bestStreak)
        assertEquals(0, Drill.currentStreak(d2, 110))
        assertEquals(Drill.xpFor(4) + Drill.xpFor(5) + Drill.xpFor(0), d3.totalXp)
        assertTrue(Drill.playedOn(d3, 100) && Drill.playedOn(d3, 102) && !Drill.playedOn(d3, 101))
    }

    @Test fun dailyProgressRestoresTheRoundAndKeepsTheOriginalFirstTryResult() {
        val day = 20_790L
        val job = checkNotNull(Drill.forDay(day, cases))
        val legacy = Json.decodeFromString<DrillRecord>("""{"lastDay":20789,"totalXp":45}""")
        var run = Drill.resume(legacy, day, job)
        run = Drill.answer(run, job, job.job.options.first { !it.correct }.id)
        val saved = Drill.keep(legacy, run)
        val restored = Json.decodeFromString<DrillRecord>(Json.encodeToString(saved))
        assertEquals(run, Drill.resume(restored, day, job))
        run = Drill.answer(run, job, job.job.options.single { it.correct }.id)
        run = Drill.advance(run)
        assertEquals(1, run.round)
        assertEquals(0, run.firstTry)
        run = Drill.answer(run, job, job.tool.options.single { it.correct }.id)
        run = Drill.advance(run)
        run = Drill.answer(run, job, job.principle.options.single { it.correct }.id)
        assertTrue(run.finished)
        val result = Drill.complete(restored, day, run.firstTry)
        assertEquals(80, result.totalXp)
        assertNull(result.progress)
        assertEquals(result, Drill.complete(result, day, 3))
        assertNull(Drill.progressToday(restored, day + 1))
    }
}

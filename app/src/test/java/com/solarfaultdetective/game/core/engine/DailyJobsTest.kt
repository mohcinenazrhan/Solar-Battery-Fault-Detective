package com.solarfaultdetective.game.core.engine

import com.solarfaultdetective.game.core.data.ScenarioLoader
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class DailyJobsTest {
    private val cases = ScenarioLoader.FILES.map { loadCase(it.removePrefix("content/")) }
    private val catalog = Drill.catalog(cases)
    private val n = catalog.size.toLong()

    private fun solve(job: DailyJob, start: DailyProgress, elapsed: Long = 0): DailyProgress {
        var p = start
        for (r in 0 until Drill.ROUNDS) {
            p = Drill.answer(p, job, job.question(r).options.single { it.correct }.id, elapsed)
            if (r < Drill.ROUNDS - 1) p = Drill.advance(p)
        }
        return p
    }

    @Test fun catalogIsLargeDistinctAndCoversEveryEligibleCallout() {
        assertTrue("catalog has ${catalog.size} jobs", catalog.size >= 40)
        assertEquals(catalog.size, catalog.map { it.id }.toSet().size)
        // Every callout with a one-tap target is in, including both independent C03 callouts.
        val dailyCases = Drill.pool(cases)
        val expected = dailyCases.filter { c -> Drill.toolSteps(c).isNotEmpty() }.map { it.id }.toSet()
        assertEquals(expected, catalog.map { it.case.id }.toSet())
        assertTrue("C03" in expected && "C03B" in expected && expected.size == dailyCases.size)
        // Each callout contributes every distinct authored target, and at least two of them.
        for (c in dailyCases) {
            val mine = catalog.filter { it.case.id == c.id }
            assertEquals(c.id, Drill.toolSteps(c).map { it.clue }.toSet(), mine.map { it.step.clue }.toSet())
            assertTrue(c.id, mine.size >= 2)
            // Within a callout, jobs ask different questions about different evidence.
            assertEquals(c.id, mine.size, mine.map { it.step.question }.toSet().size)
            assertEquals(c.id, mine.size, mine.map { it.step.hotspot to it.step.tool }.toSet().size)
            // A field-bench clue is never a one-tap daily target, except on callouts whose bench came after the rotation was
            // fixed (C02): they keep their original one-tap targets so the rotation and saved picks are unchanged.
            if (c.id !in Drill.BENCH_AFTER_DAILY) assertTrue(c.id, mine.none { it.step.clue == c.field?.clue })
        }
    }

    @Test fun everyJobAtEveryTierIsValid() {
        for ((i, e) in catalog.withIndex()) for (tier in 0..3) {
            val job = Drill.build(e, 20_000L + i, cases, tier)
            val c = e.case
            assertEquals(e.id, job.id)
            for (r in 0 until Drill.ROUNDS) {
                val q = job.question(r)
                assertEquals("${e.id} r$r", 1, q.options.count { it.correct })
                assertEquals(q.options.size, q.options.map { it.id }.toSet().size)
                assertEquals(q.options.size, q.options.map { it.label }.toSet().size)
                for (o in q.options) for (t in listOf(q.prompt, o.label, o.reason, o.finding, o.findingTitle))
                    assertFalse("${e.id}: uninterpolated '$t'", "{" in t || "}" in t)
                assertTrue(q.options.all { it.reason.isNotBlank() })
            }
            assertEquals(c.hypotheses.single { it.correct }.id, job.job.options.single { it.correct }.id)
            assertEquals(c.hypotheses.size, job.job.options.size)
            // Tool round: the right tool really shows the target clue on the named part; wrong tools don't.
            assertEquals(DailyChallenge.toolOptions(tier), job.tool.options.size)
            val right = job.tool.options.single { it.correct }
            assertTrue(e.id, c.observations.any { it.hotspot == job.partId && it.tool == right.id && it.clue == e.step.clue })
            for (o in job.tool.options.filter { !it.correct })
                assertFalse(e.id, c.observations.any { it.hotspot == job.partId && it.tool == o.id && it.clue == e.step.clue })
            assertTrue(job.tool.options.all { it.art != null && it.finding.isNotBlank() })
            // Clue round: the answer is the target clue; same-callout decoys are never shown on this part.
            assertEquals(DailyChallenge.clueOptions(tier), job.principle.options.size)
            assertEquals(e.step.clue, job.principle.options.single { it.correct }.id)
            val onPart = c.observations.filter { it.hotspot == job.partId }.mapNotNull { it.clue }.toSet()
            for (o in job.principle.options.filter { !it.correct }) {
                assertFalse(e.id, o.label in c.clues.filter { it.id in onPart }.map { it.label })
                if (!o.id.startsWith("same_")) assertFalse(e.id, o.label in c.clues.map { it.label })
            }
            val decoyFaults = job.principle.options.filter { it.id.startsWith("decoy_") }
                .map { o -> cases.first { oc -> oc.id != c.id && Drill.proofOf(oc).label == o.label }.sim.fault }.filter { it != FaultKind.NONE }
            assertEquals(e.id, decoyFaults.size, decoyFaults.toSet().size)
            val v = DailyVisuals.of(c, job)
            assertEquals(e.id, 1, v.chart.bars.count { it.highlight }.coerceAtMost(1))
            assertTrue(e.id, v.chart.bars.size >= 2 && v.chart.bars.all { it.fraction in 0f..1f && "{" !in it.value })
            assertTrue(e.id, c.hotspots.any { it.id == v.partId })
        }
    }

    @Test fun rotationIsDeterministicRepeatFreeAndInterleaved() {
        // Any window of catalog-length consecutive days, whatever day the player starts, has every job exactly once.
        for (start in listOf(20_000L, 20_017L, 20_045L, 21_000L)) {
            val ids = (start until start + n).map { Drill.entryFor(it, catalog)!!.id }
            assertEquals("window from $start", catalog.map { it.id }.toSet(), ids.toSet())
            // The next day starts the pool again only after it has been exhausted.
            assertEquals(ids.first(), Drill.entryFor(start + n, catalog)!!.id)
        }
        val run = (20_000L until 20_000L + 3 * n).map { Drill.entryFor(it, catalog)!!.case.id }
        assertTrue("no callout on two days running", run.zipWithNext().none { (a, b) -> a == b })
        // Callouts are interleaved: every callout shows up within its first pass of the rotation.
        assertEquals(Drill.pool(cases).size, Drill.rotation(catalog).take(Drill.pool(cases).size).map { it.case.id }.toSet().size)
        assertEquals(Drill.forDay(20_123, cases), Drill.forDay(20_123, cases))
        assertEquals(Drill.rotation(catalog).map { it.id }, Drill.rotation(Drill.catalog(cases)).map { it.id })
        // Negative days (clock far in the past) still resolve.
        assertNotNull(Drill.entryFor(-5, catalog))
    }

    @Test fun tierIsStableForTheDayAndGrowsWithCompletedJobs() {
        assertEquals(0, DailyChallenge.tier(2)); assertEquals(1, DailyChallenge.tier(3))
        assertEquals(2, DailyChallenge.tier(10)); assertEquals(3, DailyChallenge.tier(40))
        val day = 21_000L
        val before = DrillRecord(lastDay = day - 1, daysPlayed = 2, streak = 2)
        val job = checkNotNull(Drill.jobFor(before, day, cases))
        assertEquals(0, job.tier)
        val after = Drill.complete(before, solve(job, Drill.fresh(day, job)))
        assertEquals(3, after.daysPlayed)
        // Finishing today does not change today's job or tier; tomorrow moves up.
        assertEquals(job, Drill.jobFor(after, day, cases))
        assertEquals(1, Drill.jobFor(after, day + 1, cases)!!.tier)
    }

    @Test fun legacyProgressAndRewardForTheSameDayKeepTheOriginalJob() {
        val day = 20_790L
        val legacyJob = checkNotNull(Drill.legacyForDay(day, cases))
        // Progress saved by the earlier build: no jobId, one wrong pick then the right one on round 0.
        val oldJson = """{"lastDay":20789,"streak":4,"totalXp":200,"daysPlayed":5,"progress":{"day":$day,"caseId":"${legacyJob.caseId}","round":1,"tried":[],"solved":false,"last":null,"results":[false]}}"""
        val record = Json { ignoreUnknownKeys = true }.decodeFromString<DrillRecord>(oldJson)
        val job = checkNotNull(Drill.jobFor(record, day, cases))
        assertTrue(job.legacy)
        assertEquals(legacyJob, job)
        val resumed = Drill.resume(record, day, job)
        assertEquals(1, resumed.round); assertEquals(listOf(false), resumed.results)
        var p = Drill.answer(resumed, job, job.tool.options.single { it.correct }.id)
        p = Drill.advance(p)
        p = Drill.answer(p, job, job.principle.options.single { it.correct }.id)
        val done = Drill.complete(record, p)
        assertEquals(200 + Drill.xpFor(2), done.totalXp)
        assertEquals(5, done.streak)
        // A same-day reward from the old build keeps the old job for practice; the next day moves to the rotation.
        assertTrue(Drill.jobFor(done, day, cases)!!.legacy)
        val legacyReward = DrillRecord(lastDay = day, daysPlayed = 1, totalXp = 45)
        assertTrue(Drill.jobFor(legacyReward, day, cases)!!.legacy)
        assertFalse(Drill.jobFor(legacyReward, day + 1, cases)!!.legacy)
        assertFalse(Drill.jobFor(DrillRecord(), day, cases)!!.legacy)
    }

    @Test fun resumeAfterProcessDeathKeepsRoundTriesAndClock() {
        val day = 21_500L
        val r0 = DrillRecord(lastDay = day - 1, daysPlayed = 5, streak = 1)
        val job = checkNotNull(Drill.jobFor(r0, day, cases))
        var p = Drill.setTimed(Drill.resume(r0, day, job), true)
        assertTrue(p.timed)
        p = DailyTimer.tick(p, 4_000)
        p = Drill.answer(p, job, job.job.options.first { !it.correct }.id, elapsedMs = 9_000)
        assertEquals(9_000, p.elapsedMs)
        assertEquals(p, Drill.setTimed(p, false)) // mode is fixed once an answer is in
        val saved = Json.encodeToString(Drill.keep(r0, p))
        val restored = Json.decodeFromString<DrillRecord>(saved)
        assertEquals(job, Drill.jobFor(restored, day, cases))
        assertEquals(p, Drill.resume(restored, day, job))
        // A progress saved for a different job is not applied to today's.
        val other = restored.copy(progress = p.copy(jobId = "C99:NOPE"))
        assertEquals(Drill.fresh(day, job), Drill.resume(other, day, job))
        // Duplicate picks change nothing.
        assertEquals(p, Drill.answer(p, job, p.tried.first(), 50_000))
    }

    @Test fun timedChoiceLocksBeforeFirstAnswerAndSurvivesSave() {
        val day = 21_500L
        val r0 = DrillRecord(lastDay = day - 1, daysPlayed = 5, streak = 1)
        val job = checkNotNull(Drill.jobFor(r0, day, cases))
        val timed = Drill.setTimed(Drill.fresh(day, job), true)
        assertTrue(timed.timed)
        // A running clock is never reset by switching back to Standard.
        val ticking = DailyTimer.tick(timed, 7_000)
        assertEquals(ticking, Drill.setTimed(ticking, false))
        assertTrue(Drill.setTimed(ticking, false).elapsedMs > 0)
        // Standard can still be changed before Timed is chosen.
        assertTrue(Drill.setTimed(Drill.setTimed(Drill.fresh(day, job), false), true).timed)
        // Saved before any answer: resumes timed with the elapsed time.
        val restored = Json.decodeFromString<DrillRecord>(Json.encodeToString(Drill.keep(r0, ticking)))
        assertEquals(ticking, Drill.resume(restored, day, job))
        // An old save without a timed flag stays Standard and can still choose Timed.
        val old = Json.decodeFromString<DailyProgress>("""{"day":$day,"caseId":"${job.caseId}","jobId":"${job.id}"}""")
        assertFalse(old.timed)
        assertTrue(Drill.setTimed(old, true).timed)
    }

    @Test fun practiceRestoreIsGuardedByDayAndJob() {
        val day = 21_500L
        val job = checkNotNull(Drill.jobFor(DrillRecord(), day, cases))
        val p = Drill.answer(Drill.fresh(day, job), job, job.job.options.first { !it.correct }.id, 0)
        assertEquals(p, Drill.restorePractice(p, day, job))
        assertEquals(Drill.fresh(day + 1, job), Drill.restorePractice(p, day + 1, job))
        assertEquals(Drill.fresh(day, job), Drill.restorePractice(p.copy(jobId = "C99:NOPE"), day, job))
        assertEquals(Drill.fresh(day, job), Drill.restorePractice(null, day, job))
    }

    @Test fun timerMathAndRewardRules() {
        assertEquals(0, DailyChallenge.targetSeconds(0)); assertFalse(DailyChallenge.timerUnlocked(0))
        assertEquals(120, DailyChallenge.targetSeconds(1)); assertTrue(DailyChallenge.targetSeconds(3) < DailyChallenge.targetSeconds(2))
        assertEquals(45_000, DailyTimer.remainingMs(75_000, 120)); assertEquals(0, DailyTimer.remainingMs(130_000, 120))
        assertEquals("2:00", DailyTimer.clock(120_000)); assertEquals("0:01", DailyTimer.clock(1)); assertEquals("0:00", DailyTimer.clock(0))
        assertEquals("1 minute 5 seconds", DailyTimer.spoken(65_000)); assertEquals("0 seconds", DailyTimer.spoken(0))
        assertTrue(DailyTimer.onTarget(120_000, 120)); assertFalse(DailyTimer.onTarget(120_001, 120))
        assertEquals(DailyProgress(), DailyTimer.tick(DailyProgress(), 5_000)) // untimed never counts

        val day = 22_000L
        val base = DrillRecord(lastDay = day - 1, daysPlayed = 4, streak = 2, totalXp = 100)
        val job = checkNotNull(Drill.jobFor(base, day, cases))
        // Over the target: still completes with the normal XP and no bonus.
        val slow = solve(job, Drill.setTimed(Drill.fresh(day, job), true), elapsed = 200_000)
        assertTrue(slow.finished); assertEquals(200_000, slow.elapsedMs)
        assertEquals(slow, DailyTimer.tick(slow, 10_000)) // clock stops at the finish
        val slowDone = Drill.complete(base, slow, targetSeconds = 120)
        val plain = Drill.complete(base, solve(job, Drill.fresh(day, job)))
        assertEquals(plain.totalXp, slowDone.totalXp)
        assertEquals(1, slowDone.timedRuns); assertEquals(0, slowDone.timedOnTarget)
        assertEquals(0, plain.timedRuns)
        val fast = Drill.complete(base, solve(job, Drill.setTimed(Drill.fresh(day, job), true), elapsed = 60_000), targetSeconds = 120)
        assertEquals(1, fast.timedOnTarget); assertEquals(60_000, fast.bestTimedMs)
        assertEquals(plain.totalXp + Drill.TIMED_BONUS_XP, fast.totalXp)
        assertEquals(45, Drill.STANDARD_MAX_XP); assertEquals(50, Drill.TIMED_MAX_XP)
        assertEquals(DailyAward(45, 5), Drill.award(3, true, 120_000, 120)) // at the target counts
        assertEquals(DailyAward(45, 0), Drill.award(3, true, 120_001, 120))
        assertEquals(DailyAward(45, 0), Drill.award(3, false, 1_000, 120))
        assertEquals(DailyAward(15, 5), Drill.award(0, true, 1_000, 120))
        assertEquals(base.totalXp + Drill.award(3, true, 60_000, 120).total, fast.totalXp) // stored matches result
        assertEquals(job.id, fast.lastJobId)
        // Awarded at most once: a second finish (timed or not) the same day changes nothing.
        assertEquals(fast, Drill.complete(fast, solve(job, Drill.fresh(day, job))))
        assertEquals(fast, Drill.complete(fast, slow, targetSeconds = 120))
    }
}

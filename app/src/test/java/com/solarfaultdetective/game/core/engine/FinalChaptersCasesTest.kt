package com.solarfaultdetective.game.core.engine

import com.solarfaultdetective.game.core.data.SavedProgress
import com.solarfaultdetective.game.core.data.ScenarioLoader
import com.solarfaultdetective.game.core.data.SnapshotCodec
import com.solarfaultdetective.game.feature.home.playableCases
import com.solarfaultdetective.game.feature.home.roadmap
import com.solarfaultdetective.game.feature.home.totalCases
import org.junit.Assert.*
import org.junit.Test
import androidx.compose.ui.unit.dp
import com.solarfaultdetective.game.feature.mission.shadeSceneDescription
import com.solarfaultdetective.game.feature.mission.shadeQuads
import com.solarfaultdetective.game.feature.mission.inlineLogRefusal
import com.solarfaultdetective.game.feature.mission.shouldAnnounceRefusal
import com.solarfaultdetective.game.feature.mission.LogRefusal
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

/** C16–C18 cases, their three new benches, and the continuity of everything already shipped. */
class FinalChaptersCasesTest {
    private val c16 = loadCase("c16_flat_at_noon.json")
    private val c17 = loadCase("c17_back_online_still_dark.json")
    private val c18 = loadCase("c18_the_reversed_reading.json")
    private val all = listOf(c16, c17, c18)
    private val cases = ScenarioLoader.FILES.map { loadCase(it.removePrefix("content/")) }

    private fun run(c: CaseDef, s: MissionState, vararg i: Intent) = i.fold(s) { st, intent -> Engine.reduce(c, st, intent).state }
    private fun started(c: CaseDef) = run(c, MissionState(), Intent.Start)
    private fun correct(c: CaseDef) = Intent.SubmitHypothesis(c.hypotheses.first { it.correct }.id)
    private fun required(c: CaseDef) = c.checks.filter { it.role == CheckRole.REQUIRED }.map { Intent.ToggleCheck(it.id) }.toTypedArray()
    private fun walk(c: CaseDef, from: MissionState): MissionState {
        var s = from
        while (true) { val g = Guide.next(c, s) ?: break; s = run(c, s, *guideIntents(c, g).toTypedArray()) }
        return s
    }
    /** Diagnosed → resolution step: safe state and the matching repair for service cases, the confirmation otherwise. */
    private fun resolve(c: CaseDef, s: MissionState): MissionState =
        if (c.isService) run(c, s, Intent.EnterSafeState, Intent.Repair(c.repairs.first { it.fixes == c.sim.fault }.id))
        else run(c, s, Intent.ConfirmResolution)

    @Test fun registeredAppendedAndChaptersHoldTheirCases() {
        assertEquals(22, ScenarioLoader.FILES.size)
        assertEquals(listOf("c16_flat_at_noon.json", "c17_back_online_still_dark.json", "c18_the_reversed_reading.json"),
            ScenarioLoader.FILES.dropLast(3).takeLast(3).map { it.substringAfterLast('/') })
        // The original fifteen (plus C03B) keep their positions, so the fresh-install default and every save are untouched.
        assertEquals("content/c01_no_sun_no_solar.json", ScenarioLoader.FILES.first())
        assertEquals(listOf("C03", "C03B"), cases.filter { it.id.startsWith("C03") }.map { it.id })
        assertEquals(cases.size, cases.map { it.id }.toSet().size)
        assertEquals(listOf("C16", "C17", "C18", "C19", "C20", "C21"), cases.takeLast(6).map { it.id })

        val map = roadmap(cases)
        assertEquals(listOf(3, 3, 4, 4, 4, 3), map.map { it.cases.size })
        assertEquals(21, map.totalCases()); assertEquals(21, map.playableCases())
        // Difficulty-ordered route: every chapter's cases, then the crest each chapter shows.
        assertEquals(listOf(listOf(1, 2, 3), listOf(9, 8, 7), listOf(4, 6, 5, 21), listOf(16, 13, 10, 19), listOf(17, 11, 18, 20), listOf(14, 12, 15)),
            map.map { ch -> ch.cases.map { it.number } })
        assertEquals((1..21).toList(), map.flatMap { ch -> ch.cases.map { it.number } }.sorted())
        assertEquals(listOf("home_chapter_01", "home_chapter_03", "home_chapter_02", "home_chapter_04", "home_chapter_05", "home_chapter_06"),
            map.map { it.art })
        assertEquals(listOf("Flat at Noon", "Back Online, Still Dark", "The Reversed Reading"),
            listOf(map[3].cases[0], map[4].cases[0], map[4].cases[2]).map { it.title })
        assertTrue(map.all { ch -> ch.cases.all { it.thumb == "home_case_%02d".format(it.number) } })
    }

    @Test fun authoredToSpec() {
        for (c in all) {
            assertTrue(c.id, c.requiredClues.size >= 3 && c.hypotheses.size >= 4 && c.hypotheses.count { it.correct } == 1)
            assertTrue(c.id, c.checks.any { it.role == CheckRole.WEAK } && c.checks.count { it.role == CheckRole.REQUIRED } >= 2)
            assertTrue(c.id, c.field != null && c.field!!.clue == c.proofClue && c.field!!.clue in c.requiredClues)
            assertTrue(c.id, c.hotspots.all { it.x in 0f..1f && it.y in 0f..1f })
            assertEquals(c.id, c.requiredClues.toSet(), Guide.steps(c).map { it.clue }.toSet())
            // Every required clue other than the bench's has at least one one-tap source.
            for (r in c.requiredClues - c.field!!.clue) assertTrue("${c.id} $r", c.observations.any { it.clue == r })
            val texts = c.observations.map { it.text } + c.hypotheses.map { it.feedback } + c.guide.map { it.meaning } +
                listOf(c.briefing, c.debrief, c.safeStateText) + c.repairs.flatMap { listOf(it.appliedText, it.wrongText) } + listOfNotNull(c.confirm?.resultText)
            for (t in texts) assertFalse("token left in ${c.id}: $t", Engine.render(c, t).contains('{'))
            assertTrue(c.disclaimer.contains("no real electrical"))
        }
        assertEquals(Resolution.EXPECTED, c16.resolution); assertNotNull(c16.confirm); assertTrue(c16.repairs.isEmpty())
        assertEquals(Resolution.CONTEXT, c17.resolution); assertNotNull(c17.confirm); assertTrue(c17.repairs.isEmpty())
        assertTrue(c18.isService); assertNull(c18.confirm); assertTrue(c18.repairs.size >= 3 && c18.safeStateText.isNotBlank())
        assertEquals(listOf("", "scene_utility_bay", "scene_utility_bay"), all.map { it.scene })
    }

    @Test fun everyCaseSolvesEndToEndAt100WithReplay() {
        for (c in all) {
            val s0 = started(c)
            assertTrue(c.id, s0.fieldGated)
            // Evidence gate first.
            assertEquals(Outcome.Rejected(Reject.EVIDENCE_REQUIRED), Engine.reduce(c, s0, correct(c)).outcome)
            val s1 = walk(c, s0)
            assertTrue(c.id, Engine.missingRequired(c, s1).isEmpty())
            assertTrue(c.id, c.field!!.clue in s1.fieldClues)
            val s2 = run(c, s1, correct(c))
            assertEquals(c.id, Phase.DIAGNOSED, s2.phase)
            val s3 = resolve(c, s2)
            assertEquals(c.id, Phase.REPAIRED, s3.phase)
            val done = run(c, s3, *required(c), Intent.RunVerification)
            assertEquals(c.id, Phase.DEBRIEF, done.phase)
            assertTrue(c.id, done.verification!!.passed && done.verification!!.readings.all { it.ok })
            assertEquals(c.id, 100, Engine.score(c, done))
            assertEquals(c.id, 100, done.bestScore)
            assertTrue(c.id, RunBadge.FLAWLESS.name in done.badges)
            // Replay keeps the best score and starts a fresh gated run; return home keeps it too.
            val replay = run(c, done, Intent.Replay)
            assertEquals(Phase.INSPECT, replay.phase); assertEquals(100, replay.bestScore); assertTrue(replay.fieldClues.isEmpty())
            assertEquals(100, run(c, done, Intent.ReturnHome).bestScore)
            // Save/resume mid-case.
            val saved = SnapshotCodec.decode(SnapshotCodec.encode(SavedProgress(c.id, mapOf(c.id to s3))))!!
            assertEquals(s3, saved.states.getValue(c.id))
        }
    }

    @Test fun wrongChoicesGiveFeedbackRecoverAndCost() {
        for (c in all) {
            val ready = walk(c, started(c))
            for (h in c.hypotheses.filter { !it.correct }) {
                val st = Engine.reduce(c, ready, Intent.SubmitHypothesis(h.id))
                assertEquals(Outcome.Accepted, st.outcome)
                assertEquals(Phase.INSPECT, st.state.phase)
                assertTrue("${c.id} ${h.id}", st.state.feedback.startsWith(Engine.render(c, h.feedback).take(20)) && h.id in st.state.wrongGuesses)
                // A repeated wrong guess is not counted twice.
                assertEquals(1, run(c, st.state, Intent.SubmitHypothesis(h.id)).wrongGuesses.size)
            }
            val wrong = c.hypotheses.first { !it.correct }.id
            val recovered = run(c, ready, Intent.SubmitHypothesis(wrong), correct(c))
            assertEquals(Phase.DIAGNOSED, recovered.phase)
            val done = run(c, resolve(c, recovered), *required(c), Intent.RunVerification)
            assertEquals(Phase.DEBRIEF, done.phase)
            assertEquals(c.id, 99, Engine.score(c, done))
            assertFalse(RunBadge.DETECTIVE.name in done.badges)
        }
    }

    @Test fun duplicateObservationsAreDedupedAndScored() {
        for (c in all) {
            val obs = c.observations.first { it.clue != null && it.clue != c.field!!.clue }
            val s = run(c, started(c), Intent.Inspect(obs.hotspot, obs.tool), Intent.Inspect(obs.hotspot, obs.tool))
            assertEquals(1, s.observations.size); assertEquals(1, s.duplicateTaps)
            assertTrue(s.feedback.startsWith("Already in your notebook"))
        }
    }

    @Test fun gatedBenchClueNeedsTheBenchAndRejectsWeakComparisons() {
        for (c in all) {
            val anchor = c.observations.first { it.clue == c.field!!.clue }
            val s = run(c, started(c), Intent.Inspect(anchor.hotspot, anchor.tool))
            assertFalse(c.id, c.field!!.clue in Engine.cluesFound(c, s))
            // An older (ungated) save keeps crediting the one-tap reading.
            assertTrue(c.id, c.field!!.clue in Engine.cluesFound(c, s.copy(fieldGated = false)))
            // A single reading is never conclusive.
            val one = run(c, started(c), Intent.FieldLog)
            assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), Engine.reduce(c, one, Intent.FieldRecord).outcome)
        }
        fun record(c: CaseDef, vararg ids: String): Step {
            val s = ids.fold(started(c)) { st, id -> run(c, st, Intent.FieldAdjust(id), Intent.FieldLog) }
            return Engine.reduce(c, s, Intent.FieldRecord)
        }
        // C16: two at-rating samples with near-identical light can't tell a flat top from steady light; all-capped lacks a tracking sample.
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), record(c16, "t1130", "t0900").outcome)
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), record(c16, "t1130", "t1310").outcome)
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), record(c16, "t0900", "t1510").outcome)
        assertEquals(Outcome.Accepted, record(c16, "t1130", "t1310", "t1510").outcome)
        // C17: only after-restore, or only outage, moments are not enough.
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), record(c17, "m0805", "m0830").outcome)
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), record(c17, "m0612", "m0730").outcome)
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), record(c17, "m0605", "m0612").outcome)
        // One moment after the restore, or none with the inverter running, can't show the stamp is stuck.
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), record(c17, "m0730", "m0805").outcome)
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), record(c17, "m0730", "m0830").outcome)
        assertEquals(Outcome.Accepted, record(c17, "m0730", "m0805", "m0810").outcome)
        assertEquals(Outcome.Accepted, record(c17, "m0612", "m0810", "m0830").outcome)
        // C18: two exporting points can't show a swapped sign.
        val same = record(c18, "light", "oven")
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), same.outcome)
        assertTrue(same.state.feedback.contains("same way"))
        val asked = record(c18, "oven", "heavy")
        assertEquals(Outcome.Accepted, asked.outcome); assertTrue(asked.state.fieldAsk)
        val ok = Engine.reduce(c18, asked.state, Intent.FieldInterpret(Field.answer(c18)!!.id))
        assertEquals(Outcome.Accepted, ok.outcome)
        assertTrue(ok.state.fieldRecord.contains("not a fixed offset"))
        // Bench readings outside inspection are refused.
        assertEquals(Outcome.Rejected(Reject.WRONG_PHASE), Engine.reduce(c18, MissionState(), Intent.FieldLog).outcome)
    }

    @Test fun c16ModelIsClippingNotShadeOrShutdown() {
        val v = Sim.faulted(c16)
        val r = c16.sim.inverterRatingW
        for (slot in c16.field!!.slots) assertEquals(slot.id, minOf((slot.lightWm2 * 4500.0 / 850).roundToInt(), r), slot.pvPowerW)
        assertTrue(v.atRating && v.availablePvW > r && !v.isLow(v.lightWm2, v.pvPowerW))
        assertEquals("NO_ACTIVE_EVENT", v.eventCode); assertEquals("NORMAL", v.inverterStatus)
        assertEquals(r, Engine.telemetry(c16, started(c16)).ratingW)
        val reading = Sim.reading(c16, c16.checks.first { it.id == Sim.CLIP_CEILING })
        assertTrue(reading.before, reading.ok && reading.before.contains("held at rating") && reading.after.contains("follows the light"))
    }

    @Test fun c17SeparatesRestoredPowerFromStaleData() {
        val f = c17.field!!
        // Explicit sequence: the house goes off and comes back, the dashboard never moves past its outage sample.
        assertEquals(listOf(true, false, false, true, true, true), f.moments.map { it.localGrid })
        assertEquals(listOf(true, false, false, false, false, false), f.moments.map { it.feedGrid })
        assertTrue(f.moments.drop(1).all { it.feedTime == "06:12" })
        assertEquals(c17.sim.staleAgeMin, Field.minutes(c17.sim.timeLabel) - Field.minutes("06:12"))
        val live = Engine.telemetry(c17, started(c17))
        assertTrue(live.gridConnected); assertEquals("NORMAL", live.inverterStatus)
        assertTrue(live.feedStatusText.startsWith("Offline")); assertEquals("2 h 18 min", live.feedAgeText)
        val done = run(c17, resolve(c17, run(c17, walk(c17, started(c17)), correct(c17))), *required(c17), Intent.RunVerification)
        val after = Engine.telemetry(c17, done)
        assertTrue(after.feedStatusText.startsWith("Online")); assertEquals("under 1 min", after.feedAgeText)
        // The grid status alone was already fine before the fix: weak, and not "ok".
        assertFalse(Sim.reading(c17, c17.checks.first { it.id == Sim.GRID_STATUS }).ok)
        // C17 is a different story from C04 (no outage, no status), even though both freeze the feed.
        val c04 = loadCase("c04_sensor_gone_silent.json")
        assertNull(c04.sim.staleGridConnected); assertEquals("", Engine.telemetry(c04, started(c04)).feedStatusText)
    }

    @Test fun c18IsASignFlipNotBiasOrStale() {
        val b = Sim.faulted(c18)
        assertEquals(2700, b.netGridW); assertEquals(-2700, b.dashboardGridW)
        val loaded = SimView(c18.sim, faultActive = true, lockout = false, minutes = 0, after = true)
        assertEquals(-1500, loaded.netGridW); assertEquals(1500, loaded.dashboardGridW)
        // The gap is not constant (no fixed bias) and the dashboard moves with the house (not stale).
        assertNotEquals(b.dashboardGridW - b.netGridW, loaded.dashboardGridW - loaded.netGridW)
        assertNotEquals(b.dashboardGridW, loaded.dashboardGridW)
        assertEquals("GW_GRID_DIR_MISMATCH", b.eventCode); assertEquals("NORMAL", b.inverterStatus)
        val t = Engine.telemetry(c18, started(c18))
        assertEquals(2700, t.gridFlowW); assertEquals(-2700, t.dashGridW)
        // Older cases do not expose the new readouts.
        assertNull(Engine.telemetry(cases.first { it.id == "C11" }, MissionState()).gridFlowW)
    }

    @Test fun c18SafetyGateWrongRepairsAndVerificationFailures() {
        val diagnosed = run(c18, walk(c18, started(c18)), correct(c18))
        // No repair before the explicit virtual safe state.
        assertEquals(Outcome.Rejected(Reject.SAFETY_GATE), Engine.reduce(c18, diagnosed, Intent.Repair("SET_DIRECTION")).outcome)
        val safe = run(c18, diagnosed, Intent.EnterSafeState)
        assertEquals(0, Engine.telemetry(c18, safe).exportW)
        for (wrong in listOf("OFFSET_TOKEN", "REFRESH_FEED")) {
            val st = Engine.reduce(c18, safe, Intent.Repair(wrong))
            assertEquals(Outcome.Rejected(Reject.REPAIR_MISMATCH), st.outcome)
            assertEquals(Phase.SAFE, st.state.phase)
            assertFalse(st.state.feedback.contains('{'))
        }
        val repaired = run(c18, safe, Intent.Repair("OFFSET_TOKEN"), Intent.Repair("SET_DIRECTION"))
        assertEquals(Phase.REPAIRED, repaired.phase)
        // Weak checks alone are not proof; the window runs once.
        val weak = Engine.reduce(c18, run(c18, repaired, Intent.ToggleCheck("FEED_AGE")), Intent.RunVerification)
        assertEquals(Outcome.Rejected(Reject.VERIFICATION_INCOMPLETE), weak.outcome)
        assertTrue(weak.state.feedback.contains("fresh before and after"))
        val done = run(c18, weak.state, Intent.ToggleCheck("FEED_AGE"), *required(c18), Intent.RunVerification)
        assertEquals(Phase.DEBRIEF, done.phase)
        assertEquals(c18.sim.sampleMinutes, done.sampleMinutes)
        assertEquals(98, Engine.score(c18, done)) // one wrong repair, one incomplete attempt
        assertEquals(-1500, Engine.telemetry(c18, done).dashGridW)

        // A model whose second operating point never changes direction can't prove the fix: the required check fails.
        val ready18 = run(c18, repaired, *required(c18))
        val broken = c18.copy(sim = c18.sim.copy(afterLoadW = 900))
        val failed = Engine.reduce(broken, ready18, Intent.RunVerification)
        assertEquals(Outcome.Rejected(Reject.VERIFICATION_FAILED), failed.outcome)
        assertTrue(failed.state.feedback.contains("Grid direction at two operating points"))
        // Likewise a C16 whose later sample still sits at the rating does not verify as clipping.
        val ready16 = run(c16, resolve(c16, run(c16, walk(c16, started(c16)), correct(c16))), *required(c16))
        val flat = c16.copy(sim = c16.sim.copy(afterIrradianceWm2 = 980, afterPvPowerW = 4600))
        assertEquals(Outcome.Rejected(Reject.VERIFICATION_FAILED), Engine.reduce(flat, ready16, Intent.RunVerification).outcome)
    }

    @Test fun dailyRotationIgnoresTheNewCases() {
        val old = cases.filter { it.id !in setOf("C16", "C17", "C18", "C19", "C20", "C21") }
        assertEquals(old.map { it.id }, Drill.pool(cases).map { it.id })
        assertEquals(Drill.catalog(old).map { it.id }, Drill.catalog(cases).map { it.id })
        assertTrue(Drill.catalog(cases).none { it.case.id in Drill.NOT_IN_DAILY })
        for (day in 20_000L until 20_060L) {
            assertEquals(Drill.forDay(day, old), Drill.forDay(day, cases))
            assertEquals(Drill.legacyForDay(day, old), Drill.legacyForDay(day, cases))
            for (tier in 0..3) assertEquals(Drill.forDay(day, old, tier)?.id, Drill.forDay(day, cases, tier)?.id)
        }
        // A same-day job saved by this build resumes with the identical id and options.
        val day = 20_321L
        val job = checkNotNull(Drill.jobFor(DrillRecord(), day, old))
        val p = Drill.answer(Drill.fresh(day, job), job, job.job.options.first { !it.correct }.id)
        val record = DrillRecord(progress = p)
        assertEquals(job, Drill.jobFor(record, day, cases))
        assertEquals(p, Drill.resume(record, day, Drill.jobFor(record, day, cases)!!))
    }

    @Test fun oldSavesDecodeWithTheNewCasesStartingFresh() {
        val c03 = cases.first { it.id == "C03" }
        val mid = run(c03, started(c03), Intent.Inspect("pv", "multimeter"))
        val text = SnapshotCodec.encode(SavedProgress("C03", mapOf("C03" to mid, "C03B" to MissionState(bestScore = 90))))
        val back = SnapshotCodec.decode(text)!!
        assertEquals("C03", back.activeCaseId)
        assertEquals(mid, back.states.getValue("C03")); assertEquals(90, back.states.getValue("C03B").bestScore)
        for (c in all) assertNull(back.states[c.id])
    }

    /** Every bench with a reading question (C10, C11 and C18 since the difficulty pass) asks what the comparison shows, and a wrong reading costs a point without recording. */
    @Test fun laterBenchesAskForAnInterpretation() {
        // Every bench that asks a reading question, not just the three added in the difficulty pass.
        val asking = cases.filter { it.field?.interpretations?.isNotEmpty() == true }.map { it.id }
        assertTrue(asking.containsAll(listOf("C10", "C11", "C18")))
        for (id in asking) {
            val c = cases.single { it.id == id }; val f = c.field!!
            assertEquals(id, 1, f.interpretations.count { it.correct }); assertTrue(id, f.interpretations.size >= 4 && f.question.isNotBlank())
            val demo = Field.demo(c)
            val asked = run(c, started(c), *demo.dropLast(1).toTypedArray())
            assertTrue(id, asked.fieldAsk); assertFalse(id, f.clue in Engine.cluesFound(c, asked))
            val wrong = Engine.reduce(c, asked, Intent.FieldInterpret(f.interpretations.first { !it.correct }.id))
            assertEquals(id, Outcome.Rejected(Reject.MISREAD), wrong.outcome); assertEquals(id, 1, wrong.state.fieldWrong.size)
            assertFalse(id, f.clue in Engine.cluesFound(c, wrong.state))
            assertEquals(id, 1, wrong.state.fieldWrong.size - asked.fieldWrong.size) // counted as a slip in Engine.scoreBreakdown efficiency
            // Logging a new reading withdraws the question until the comparison is recorded again.
            assertFalse(id, run(c, asked, Intent.FieldClear).fieldAsk)
            assertTrue(id, f.clue in Engine.cluesFound(c, run(c, wrong.state, demo.last())))
            for (ch in f.interpretations) assertFalse("$id ${ch.id}", Engine.render(c, ch.feedback).contains('{'))
        }
    }

    /** Difficulty pass: early guidance on, and no symptom, guide or log line states the answer before the proof. */
    @Test fun textNoLongerGivesAnswersAway() {
        fun case(id: String) = cases.single { it.id == id }
        assertTrue(case("C02").guidedDefault)
        assertFalse(case("C18").symptom.contains("wrong way")); assertFalse(case("C18").question.contains("wrong way"))
        assertFalse(case("C12").guide.any { "explains" in it.meaning || "does not explain" in it.meaning })
        assertFalse(case("C15").observations.single { it.id == "battery_log" }.text.contains("still applies"))
        assertTrue(case("C15").guide.any { "open path" in it.meaning })
        // Guide meanings and history must not cite an event the battery log no longer shows.
        val c15 = case("C15")
        assertFalse(c15.guide.single { it.tool == "log" && it.hotspot == "battery" }.meaning.contains("{event}"))
        assertFalse(c15.guide.any { "{path}" in it.meaning })
        assertFalse(Json.encodeToString(CaseDef.serializer(), c15).contains("From 07:10 the log shows"))
        // C11 and C18 guide and log lines give readings, not the cause.
        for (id in listOf("C11", "C18")) {
            val c = case(id)
            val texts = c.guide.map { it.meaning } + c.observations.filter { it.hotspot == "gateway" }.map { it.text }
            for (t in texts) assertFalse("$id: $t", t.contains("{scaleX}") || t.contains("the opposite way") || t.contains("reports import while"))
        }
        // C10's question holds whether the normal sample was before or after the dip.
        assertFalse(case("C10").field!!.question.contains("later"))
    }

    /** The C10 timeline's screen-reader summary describes the drawn shadow but never names what casts it. */
    @Test fun c10ShadeDescriptionDoesNotNameTheSource() {
        val c10 = cases.single { it.id == "C10" }; val f = c10.field!!
        val labels = f.stringLabels
        var shaded = 0
        for (slot in f.slots) {
            val d = shadeSceneDescription(Field.sampleAt(c10, slot.id)!!, labels)
            assertFalse(d, d.contains("chimney", ignoreCase = true))
            if (d.contains("A shadow lies across")) shaded++
        }
        assertTrue(shaded > 0)
    }

    /** All screens switch to their large-text layout at the same 1.3x stop as ActionRow. */
    @Test fun largeTextLayoutsShareTheOnePointThreeStop() {
        val root = listOf("src/main/java", "app/src/main/java").map { java.io.File(it) }.first { it.exists() }
        // Every fontScale comparison: the primary stop is `>= 1.3f` / `< 1.3f`; 1.15 and 1.5 are the only secondary stops.
        // `fs` is the usual alias for fontScale. The two `fs >` entries are text-size caps, not layout stops.
        val allowed = setOf(">= 1.3", "< 1.3", "> 1.15", "<= 1.15", ">= 1.5", "< 1.5", "fs > 1.35", "fs > 1.3")
        val cmp = Regex("\\b(fontScale|fs)\\s*(<=|>=|<|>)\\s*([0-9.]+)f|([0-9.]+)f\\s*(<=|>=|<|>)\\s*(fontScale|fs)\\b")
        val offenders = root.walk().filter { f -> f.extension == "kt" }.flatMap { f ->
            cmp.findAll(f.readText()).map { m ->
                val g = m.groupValues
                when { g[1] == "fontScale" -> "${g[2]} ${g[3]}"; g[1] == "fs" -> "fs ${g[2]} ${g[3]}"; else -> "reversed ${m.value}" }
            }
                .filter { it !in allowed }.map { "${f.name}: $it" }
        }.toList()
        assertTrue("Use >= 1.3f in $offenders", offenders.isEmpty())
    }

    /** The Home hero keeps most of its 3:2 frame as scene, with at least the Casebook card's 24dp gap. */
    @Test fun heroCopyGapKeepsTheSceneAndAFloor() {
        assertEquals(24f, com.solarfaultdetective.game.feature.home.heroCopyGap(150.dp).value, 0.01f)
        assertEquals(92f, com.solarfaultdetective.game.feature.home.heroCopyGap(400.dp).value, 0.01f)
        assertEquals(24f, com.solarfaultdetective.game.feature.home.heroCopyGap(211.dp).value, 0.1f)
    }

    /** The label row starts on 0.88 scrim, the ramp above it is short, and the copy top includes the card padding. */
    @Test fun heroFadeIsReadableAtTheCopyTop() {
        val stops = com.solarfaultdetective.game.feature.home.heroFadeStops(300f, 32f, 56f)
        assertEquals(listOf(268f to 0f, 300f to 0.88f, 356f to 0.98f), stops)
        assertEquals(116f, com.solarfaultdetective.game.feature.home.heroCopyTop(100f, 16f), 0.01f)
    }

    /** A label-only DispatchButton (no onClick) belongs inside a clickable card; only CaseArtCard uses one. */
    @Test fun labelOnlyDispatchButtonsSitInClickableCards() {
        val root = listOf("src/main/java", "app/src/main/java").map { java.io.File(it) }.first { it.exists() }
        val src = root.walk().filter { it.extension == "kt" }.associate { it.name to it.readText() }
        val uses = src.flatMap { (n, t) -> Regex("onClick = null\\)").findAll(t).map { n to t.lastIndexOf("internal fun ", it.range.first) } }
        assertTrue(uses.isNotEmpty())
        uses.forEach { (n, at) -> assertTrue("$n: label-only button outside CaseArtCard", src.getValue(n).startsWith("internal fun CaseArtCard(", at)) }
    }

    /** Chips keep an 8dp gap (FlowRow wraps on it) and sit at both ends of the row. */
    @Test fun chipsArrangementKeepsAGapAndBothEnds() {
        val a = com.solarfaultdetective.game.feature.home.ChipsArrangement
        assertEquals(8f, a.spacing.value, 0.01f)
        val out = IntArray(2) { -1 }  // sentinel: arrange must write every position
        with(a) { androidx.compose.ui.unit.Density(1f).arrange(100, intArrayOf(30, 40), androidx.compose.ui.unit.LayoutDirection.Ltr, out) }
        assertArrayEquals(intArrayOf(0, 60), out)
        val d = androidx.compose.ui.unit.Density(1f); val rtl = androidx.compose.ui.unit.LayoutDirection.Rtl
        with(a) { d.arrange(100, intArrayOf(30, 40), rtl, out) }
        assertArrayEquals(intArrayOf(70, 0), out)
        val one = IntArray(1) { -1 }
        with(a) { d.arrange(100, intArrayOf(30), androidx.compose.ui.unit.LayoutDirection.Ltr, one) }
        assertArrayEquals(intArrayOf(0), one)  // a wrapped chip sits at the start
    }

    /** C10 thermal text reports the cool patch, not why it is cool. */
    @Test fun c10ThermalTextGivesReadingsNotCause() {
        for (id in listOf("C10", "C12")) thermalReadingsOnly(cases.single { it.id == id })
    }

    private fun thermalReadingsOnly(c10: CaseDef) {
        val texts = c10.observations.filter { it.tool == "thermal" }.map { it.text } +
            c10.guide.filter { it.tool == "thermal" }.flatMap { listOf(it.question, it.meaning) }
        texts.forEach { assertFalse(it, it.contains("less light", ignoreCase = true)) }
    }

    /**
     * Every shade bench (TIME_SCRUB, TRIAL_BENCH) draws its shadow on the case's afterScene, which must ship, differ from the
     * painted-shadow scene and keep its pixel size so the roof anchors still fit.
     */
    @Test fun shadeBenchesUseShadowFreeArt() {
        val res = listOf("src/main/res/drawable-nodpi", "app/src/main/res/drawable-nodpi").map { java.io.File(it) }.first { it.exists() }
        val benches = cases.filter { it.field?.kind?.name in setOf("TIME_SCRUB", "TRIAL_BENCH") }
        assertTrue(benches.map { it.id }.containsAll(listOf("C10", "C12")))
        for (c in benches) {
            assertTrue(c.id, c.afterScene.isNotBlank() && c.afterScene != c.scene)
            assertEquals(c.id, webpSize(java.io.File(res, "${c.scene}.webp")), webpSize(java.io.File(res, "${c.afterScene}.webp")))
        }
    }

    private fun webpSize(f: java.io.File): Pair<Int, Int> {
        val b = f.readBytes().map { it.toInt() and 0xFF }
        fun le(at: Int, n: Int) = (0 until n).sumOf { b[at + it] shl (8 * it) }
        return when (String(f.readBytes(), 12, 4, Charsets.US_ASCII)) {
            "VP8X" -> (le(24, 3) + 1) to (le(27, 3) + 1)
            "VP8L" -> le(21, 4).let { ((it and 0x3FFF) + 1) to (((it shr 14) and 0x3FFF) + 1) }
            else -> (le(26, 2) and 0x3FFF) to (le(28, 2) and 0x3FFF)
        }
    }

    /** The drawn shadow falls away from the sun, and C12's as-found shade leaves the upper-east quarter in sun. */
    @Test fun shadeGeometryMatchesTheCase() {
        val morning = shadeQuads(0.5f, 0f, split = true).single()
        val afternoon = shadeQuads(0.5f, 1f, split = true).single()
        assertTrue(morning.u0 > afternoon.u0)
        val c12 = cases.single { it.id == "C12" }
        val quads = shadeQuads(Field.current(c12, started(c12))!!.shade, 0.5f, split = false)
        assertTrue(quads.isNotEmpty())
        quads.forEach { q -> assertFalse("$q covers the upper-east quarter", q.u1 > 0.5f && q.v0 < 0.5f) }
    }

    /** The C10 timeline draws the shadow only once the player has found it on the roof; before that, readings only. */
    @Test fun c10TimelineHidesShadowUntilShadeClue() {
        val c10 = cases.single { it.id == "C10" }; val f = c10.field!!
        val fresh = started(c10)
        assertFalse(Engine.shadeRevealed(c10, fresh))
        val dip = f.slots.map { Field.sampleAt(c10, it.id)!! }.first { it.stringW.size == 2 && it.stringW[1] < it.stringW[0] / 2 }
        val hidden = shadeSceneDescription(dip, f.stringLabels, showShadow = false)
        assertFalse(hidden, hidden.contains("shadow", ignoreCase = true))
        assertTrue(hidden, hidden.contains("percent"))
        val obs = c10.observations.first { it.clue == "LOCAL_SHADE" }
        val found = run(c10, fresh, Intent.Inspect(obs.hotspot, obs.tool))
        assertTrue(Engine.shadeRevealed(c10, found))
    }

    /** The C12 trial scene describes the visible shadow, not the share of output it costs, before any trial. */
    @Test fun c12AsFoundDescriptionGivesNoComparison() {
        val c12 = cases.single { it.id == "C12" }
        val asFound = Field.current(c12, started(c12))!!
        val d = shadeSceneDescription(asFound)
        assertFalse(d, d.contains("percent"))
        assertTrue(d, d.contains("shadow"))
    }

    /** Verification shows the shade cases without the painted shadow. */
    @Test fun shadeCasesVerifyOnShadowFreeArt() {
        assertEquals("scene_house_chimney_clear", cases.single { it.id == "C10" }.afterScene)
        assertEquals("scene_house_shade_clear", cases.single { it.id == "C12" }.afterScene)
        assertEquals("scene_house_shade_clear", cases.single { it.id == "C02" }.afterScene)
    }

    /** A bench that draws its own Log control gets no second Log button in the sheet footer, and vice versa. */
    @Test fun eachBenchHasExactlyOneLogButton() {
        val src = listOf("src/main/java", "app/src/main/java").map { java.io.File(it) }.first { it.exists() }
            .resolve("com/solarfaultdetective/game/feature/mission/FieldBench.kt").readText()
        val start = src.indexOf("when (f.kind) {", src.indexOf("SheetTitle(f.title"))
        val dispatch = src.substring(start, src.indexOf("Spacer(Modifier.height(10.dp))", start))
        for (kind in FieldKind.entries) {
            val at = dispatch.indexOf("FieldKind.${kind.name} ->")
            assertTrue("${kind.name} is not dispatched", at >= 0)
            val next = dispatch.indexOf("FieldKind.", at + 1).let { if (it < 0) dispatch.length else it }
            val ownLog = dispatch.substring(at, next).contains("onLog")
            assertEquals(kind.name, ownLog, com.solarfaultdetective.game.feature.mission.benchHasOwnLog(kind))
        }
    }

    /** C03B: logging a request with no log line paired is refused by the engine, not only hidden by the UI. */
    @Test fun requestBenchRefusesAnUnpairedLog() {
        val c = cases.single { it.field?.kind == FieldKind.REQUEST_STEPS }
        val s = started(c)
        val step = Engine.reduce(c, s, Intent.FieldLog)
        assertTrue(step.outcome is Outcome.Rejected)
        assertTrue(step.state.fieldSamples.isEmpty())
        assertEquals(s.fieldSetting, step.state.fieldSetting); assertEquals(s.fieldAsk, step.state.fieldAsk)
        val line = c.field!!.logLines.first().id
        val paired = run(c, s, Intent.FieldAdjust(line), Intent.FieldLog)
        assertEquals(1, paired.fieldSamples.size)
    }

    /** The empty logged-readings hint names a button the bench actually shows. */
    @Test fun emptyLogHintNamesTheVisibleButton() {
        for (kind in FieldKind.entries) {
            val hint = com.solarfaultdetective.game.feature.mission.emptyLogHint(kind)
            when {
                kind == FieldKind.TRIAL_BENCH -> assertTrue(hint.contains("Log this trial"))
                com.solarfaultdetective.game.feature.mission.benchHasOwnLog(kind) -> assertFalse(kind.name, hint.contains("Log reading") || hint.contains("Log this trial"))
                else -> assertTrue(kind.name, hint.contains("Log reading"))
            }
        }
    }

    /** The UI's caution for a refused log uses the same rule as the engine: blocked exactly when the engine refuses. */
    @Test fun logBlockedMatchesTheEngineOnEveryBench() {
        for (c in cases.filter { it.field != null }) {
            val s = started(c)
            val refused = Engine.reduce(c, s, Intent.FieldLog).outcome is Outcome.Rejected
            assertEquals(c.id, refused, Field.logBlocked(c, s) != null)
        }
        val c14 = cases.single { it.field?.kind == FieldKind.CHRONOLOGY }
        assertNotNull(Field.logBlocked(c14, started(c14)))
    }

    /**
     * Log preconditions: the four refusals keep their wording, every log in a correct run is allowed (so partial and
     * complete settings both behave), and un-pairing a C03B line blocks the log again.
     */
    @Test fun logPreconditionsAcrossARun() {
        val messages = mapOf(
            FieldKind.PROFILE_MAT to "Place a card in both slots first.",
            FieldKind.CHARGE_TRACE to "Capture a level in both slot A and slot B first.",
            FieldKind.REQUEST_STEPS to "Pick a log line to pair with the request first.",
            FieldKind.CHRONOLOGY to "Place at least one evidence entry on the board first.",
        )
        for ((kind, start) in messages) {
            val c = cases.first { it.field?.kind == kind }
            val step = Engine.reduce(c, started(c), Intent.FieldLog)
            assertTrue(kind.name, step.outcome is Outcome.Rejected)
            assertTrue(step.state.feedback, step.state.feedback.startsWith(start))
        }
        for (c in cases.filter { it.field?.kind in messages.keys }) {
            var s = started(c)
            for (i in Field.demo(c)) {
                val step = Engine.reduce(c, s, i)
                if (i == Intent.FieldLog) {
                    assertNull("${c.id} demo log blocked", Field.logBlocked(c, s))
                    assertTrue("${c.id} demo log refused", step.outcome !is Outcome.Rejected)
                    assertTrue("${c.id} demo log stored nothing", step.state.fieldSamples.size > s.fieldSamples.size || s.fieldSamples.size == Field.MAX_SAMPLES)
                }
                s = step.state
            }
        }
        val c03b = cases.single { it.field?.kind == FieldKind.REQUEST_STEPS }
        val line = c03b.field!!.logLines.first().id
        val paired = run(c03b, started(c03b), Intent.FieldAdjust(line))
        assertNull(Field.logBlocked(c03b, paired))
        assertNotNull(Field.logBlocked(c03b, run(c03b, paired, Intent.FieldAdjust(line))))
    }

    /** Each bench with its own Log button shows a refused log right under that button (one note per button). */
    @Test fun ownLogBenchesShowRefusalsInline() {
        val dir = listOf("src/main/java", "app/src/main/java").map { java.io.File(it) }.first { it.exists() }
            .resolve("com/solarfaultdetective/game/feature/mission")
        val src = dir.listFiles()!!.filter { it.extension == "kt" }.joinToString("\n") { it.readText() }
        val buttons = LOG_BUTTON.findAll(src).count()
        val notes = Regex("^\\s*LogRefusalNote\\(\\)$", RegexOption.MULTILINE).findAll(src).count()
        assertEquals(FieldKind.entries.count { com.solarfaultdetective.game.feature.mission.benchHasOwnLog(it) }, buttons)
        assertEquals(buttons, notes)
    }

    /** Each own Log button is immediately followed by its refusal note (not just the same count somewhere). */
    @Test fun everyOwnLogButtonIsFollowedByItsNote() {
        val dir = listOf("src/main/java", "app/src/main/java").map { java.io.File(it) }.first { it.exists() }
            .resolve("com/solarfaultdetective/game/feature/mission")
        for (file in dir.listFiles()!!.filter { it.extension == "kt" }) {
            val lines = file.readLines()
            lines.forEachIndexed { i, l ->
                if (LOG_BUTTON.containsMatchIn(l)) {
                    val close = logButtonClose(lines, i) ?: error("${file.name}:${i + 1}: Log button call never closes")
                    val next = lines.drop(close + 1).first { it.isNotBlank() }.trim()
                    assertEquals("${file.name}:${i + 1}", "LogRefusalNote()", next)
                }
            }
        }
    }

    @Test fun logButtonCloseFindsTheButtonsLastLine() {
        assertEquals(0, logButtonClose(listOf("GhostButton(\"Log\", onClick = onLog) // why", ")"), 0))
        assertEquals(2, logButtonClose(listOf("GhostButton(", "    onClick = onLog,", ")"), 0))
        assertEquals(0, logButtonClose(listOf("GhostButton(\"Log\") { onLog() }"), 0))
        assertEquals(2, LOG_BUTTON.findAll("GhostButton(\"Log\", onClick = onLog)\nGhostButton(\"L\") { onLog() }").count())
    }

    @Test fun repeatedRefusalIsAnnouncedOnce() {
        assertFalse(shouldAnnounceRefusal(1, "Pick", LogRefusal("Pick", 1)))   // first show: live region reads it
        assertTrue(shouldAnnounceRefusal(1, "Pick", LogRefusal("Pick", 2)))    // identical repeat: announce
        assertFalse(shouldAnnounceRefusal(1, "Pick", LogRefusal("Other", 2)))  // changed text: live region reads it
    }

    /** The inline note shows only right after a refused log on a bench with its own Log button. */
    @Test fun inlineLogRefusalOnlyForOwnLogRefusals() {
        val f = ::inlineLogRefusal
        val caution = com.solarfaultdetective.game.designsystem.Tone.Caution
        val neutral = com.solarfaultdetective.game.designsystem.Tone.Neutral
        assertNotNull(f(FieldKind.CHRONOLOGY, true, Intent.FieldLog, caution, "Place at least one", 1))
        assertNull(f(FieldKind.LOAD_TOGGLE, true, Intent.FieldLog, caution, "refused", 1))
        assertNull(f(FieldKind.CHRONOLOGY, true, Intent.FieldClear, caution, "x", 1))
        assertNull(f(FieldKind.CHRONOLOGY, true, Intent.FieldLog, neutral, "Logged: board.", 1))
        assertNull(f(FieldKind.CHRONOLOGY, false, Intent.FieldLog, caution, "x", 1))
        assertNull(f(FieldKind.CHRONOLOGY, true, Intent.FieldLog, caution, "  ", 1))
        assertEquals(2, f(FieldKind.REQUEST_STEPS, true, Intent.FieldLog, caution, "Pick", 2)!!.tap)
    }
}

/** An own Log button: `onClick = onLog` or a trailing `{ onLog() }` lambda. */
private val LOG_BUTTON = Regex("onClick\\s*=\\s*onLog\\b|\\{\\s*onLog\\(\\)\\s*\\}")

/** Index of the line that closes the Log button call starting at [i] (line comments ignored), or null. */
private fun logButtonClose(lines: List<String>, i: Int): Int? = (i until lines.size).firstOrNull { j ->
    val code = lines[j].substringBefore("//").trimEnd()
    code.trimStart().startsWith(")") || Regex("\\{\\s*onLog\\(\\)\\s*\\}").containsMatchIn(code) || (j == i && code.endsWith(")"))
}

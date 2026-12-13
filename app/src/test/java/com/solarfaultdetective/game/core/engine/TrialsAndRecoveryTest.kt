package com.solarfaultdetective.game.core.engine

import com.solarfaultdetective.game.core.data.SavedProgress
import com.solarfaultdetective.game.core.data.ScenarioLoader
import com.solarfaultdetective.game.core.data.SnapshotCodec
import org.junit.Assert.*
import org.junit.Test

/** C17 recovery lanes with interpretation, and C12 controlled trials: isolation, interpretation, saves, Daily stability, full flow. */
class TrialsAndRecoveryTest {
    private val c12 = loadCase("c12_the_double_clue.json")
    private val c17 = loadCase("c17_back_online_still_dark.json")
    private val cases = ScenarioLoader.FILES.map { loadCase(it.removePrefix("content/")) }

    private fun run(c: CaseDef, s: MissionState, vararg i: Intent) = i.fold(s) { st, intent -> Engine.reduce(c, st, intent).state }
    private fun started(c: CaseDef) = run(c, MissionState(), Intent.Start)
    private fun logs(c: CaseDef, s: MissionState, vararg ids: String) = run(c, s, *ids.flatMap { listOf(Intent.FieldAdjust(it), Intent.FieldLog) }.toTypedArray())
    private fun toggles(c: CaseDef, s: MissionState, vararg ids: String) = run(c, s, *ids.map { Intent.FieldAdjust(it) }.toTypedArray())
    private fun correct(c: CaseDef) = Intent.SubmitHypothesis(c.hypotheses.first { it.correct }.id)
    private fun required(c: CaseDef) = c.checks.filter { it.role == CheckRole.REQUIRED }.map { Intent.ToggleCheck(it.id) }.toTypedArray()
    private val answer12 = Intent.FieldInterpret("SHADE_SOLAR_PATH_BATTERY")
    private val answer17 = Intent.FieldInterpret("OLD_SAMPLE")

    // ---- C17 ----

    @Test fun recoveryComparisonMustBeInterpretedBeforeTheClue() {
        val f = c17.field!!
        assertEquals(FieldKind.RECOVERY_TIMELINE, f.kind)
        assertEquals(1, f.interpretations.count { it.correct }); assertTrue(f.question.isNotBlank())
        for (ch in f.interpretations) assertFalse(Engine.render(c17, ch.feedback).contains('{'))
        val one = logs(c17, started(c17), "m0730")
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), Engine.reduce(c17, one, Intent.FieldRecord).outcome)
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), Engine.reduce(c17, one, answer17).outcome)
        // One moment after the restore can't tell a slow feed from a stuck one.
        assertTrue(Engine.reduce(c17, logs(c17, started(c17), "m0730", "m0830"), Intent.FieldRecord).state.feedback.contains("later moment"))
        // A valid set (outage + two after restore, inverter running) asks first; nothing is recorded yet.
        val asked = Engine.reduce(c17, logs(c17, started(c17), "m0730", "m0805", "m0830"), Intent.FieldRecord)
        assertTrue(asked.state.fieldAsk); assertTrue(asked.state.fieldClues.isEmpty())
        val wrong = Engine.reduce(c17, asked.state, Intent.FieldInterpret("UTILITY_OUT"))
        assertEquals(Outcome.Rejected(Reject.MISREAD), wrong.outcome)
        assertTrue(wrong.state.fieldClues.isEmpty())
        val twice = run(c17, wrong.state, Intent.FieldInterpret("UTILITY_OUT"), Intent.FieldInterpret("WRONG_SENSOR"))
        assertEquals(listOf("UTILITY_OUT", "WRONG_SENSOR"), twice.fieldWrong)
        val right = Engine.reduce(c17, twice, answer17)
        assertEquals(listOf("FEED_FROZEN"), right.state.fieldClues)
        assertTrue(right.state.fieldRecord.contains("06:12"))
        // Changing the logged moments needs a fresh comparison.
        assertFalse(run(c17, asked.state, Intent.FieldAdjust("m0810"), Intent.FieldLog).fieldAsk)
    }

    @Test fun recoveryNeutralSamplesCarryTimestampAndAge() {
        val xs = c17.field!!.moments.map { Field.sampleAt(c17, it.id)!! }
        assertEquals(listOf(0, 0, 78, 113, 118, 138), xs.map { it.feedAgeMin })
        assertEquals(c17.sim.staleAgeMin, xs.last().feedAgeMin)
        assertTrue(xs.all { it.time.isNotBlank() && it.feedTime.isNotBlank() })
    }

    @Test fun c17GatedProgressAndDailyAreUnchanged() {
        // A save from before interpretations: bench still open with logged moments, selected moment kept.
        val json = """{"version":2,"activeCaseId":"C17","cases":{"C17":{"phase":"INSPECT","fieldGated":true,
            "fieldSamples":["m0730","m0805","m0830"],"fieldSetting":["m0805"]}}}"""
        val s = SnapshotCodec.decode(json)!!.states.getValue("C17")
        assertEquals(listOf("m0805"), Field.setting(c17, s)); assertFalse(s.fieldAsk)
        val rec = run(c17, s, Intent.FieldRecord, answer17)
        assertEquals(listOf("FEED_FROZEN"), rec.fieldClues)
        // C17 stays out of the Daily pool.
        assertTrue("C17" in Drill.NOT_IN_DAILY)
        assertTrue(Drill.catalog(cases).none { it.case.id == "C17" })
    }

    // ---- C12 ----

    @Test fun trialModelChangesOneReadingPerChange() {
        val f = c12.field!!
        assertEquals(FieldKind.TRIAL_BENCH, f.kind); assertEquals(c12.proofClue, f.clue)
        assertEquals(1, f.interpretations.count { it.correct })
        for (ch in f.interpretations) assertFalse(Engine.render(c12, ch.feedback).contains('{'))
        fun at(vararg on: String) = Field.sampleAt(c12, "trial:" + on.sorted().joinToString(","))!!
        val base = at(); val shade = at("shade"); val path = at("path"); val both = at("path", "shade")
        // Same light and house load everywhere; the baseline is the HUD's inspected reading.
        assertTrue(listOf(base, shade, path, both).all { it.lightWm2 == 820 && it.houseW == 600 })
        assertEquals(Engine.telemetry(c12, started(c12)).pvPowerW, base.pvW)
        assertEquals(0, base.batteryW)
        // Shade alone: solar up, battery still idle. Path alone: battery charges, solar unchanged.
        assertEquals(c12.sim.afterPvPowerW, shade.pvW); assertEquals(0, shade.batteryW)
        assertEquals(base.pvW, path.pvW); assertTrue(path.batteryW > 0)
        assertTrue(both.pvW == shade.pvW && both.batteryW > path.batteryW)
        assertNull(Field.sampleAt(c12, "trial:nope")); assertNull(Field.sampleAt(c12, "off:"))
    }

    @Test fun changesAreIsolatedOneAtATimeAndDefaultToAsFound() {
        val s0 = started(c12)
        assertTrue(Field.setting(c12, s0).isEmpty())
        val s1 = toggles(c12, s0, "shade")
        assertEquals(listOf("shade"), Field.setting(c12, s1))
        val s2 = toggles(c12, s1, "path", "shade")
        assertEquals(listOf("path"), Field.setting(c12, s2))
        assertEquals(Outcome.Rejected(Reject.UNKNOWN_ID), Engine.reduce(c12, s0, Intent.FieldAdjust("nope")).outcome)
        // Baseline duplicate is deduped.
        val dup = run(c12, s0, Intent.FieldLog, Intent.FieldLog)
        assertEquals(1, dup.fieldSamples.size)
    }

    @Test fun combinedChangesAndMissingTrialsAreInconclusive() {
        fun rec(s: MissionState) = Engine.reduce(c12, s, Intent.FieldRecord)
        // No baseline.
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), rec(logs(c12, started(c12), "shade", "path")).outcome)
        // Baseline then both changes at once: cannot isolate.
        val both = run(c12, started(c12), Intent.FieldLog, Intent.FieldAdjust("shade"), Intent.FieldAdjust("path"), Intent.FieldLog)
        val r = rec(both)
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), r.outcome); assertFalse(r.state.fieldAsk)
        assertTrue(r.state.feedback.contains("one thing at a time"))
        // Only one isolated trial.
        val one = run(c12, started(c12), Intent.FieldLog, Intent.FieldAdjust("shade"), Intent.FieldLog)
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), rec(one).outcome)
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), Engine.reduce(c12, one, answer12).outcome)
        assertTrue(Engine.cluesFound(c12, rec(one).state).none { it == "PATH_OPEN" })
    }

    @Test fun matchingWrongSymptomsGetFeedbackAndOnlyTheRightMatchRecords() {
        val ready = run(c12, started(c12), *Field.demo(c12).dropLast(1).toTypedArray(), Intent.FieldRecord)
        assertTrue(ready.fieldAsk); assertFalse("PATH_OPEN" in Engine.cluesFound(c12, ready))
        for (id in listOf("SHADE_BOTH", "PATH_BOTH", "SWAPPED")) {
            val r = Engine.reduce(c12, ready, Intent.FieldInterpret(id))
            assertEquals(id, Outcome.Rejected(Reject.MISREAD), r.outcome)
            assertTrue(r.state.fieldClues.isEmpty()); assertTrue(r.state.fieldAsk)
        }
        val slipped = run(c12, ready, Intent.FieldInterpret("SWAPPED"), Intent.FieldInterpret("SWAPPED"), Intent.FieldInterpret("PATH_BOTH"))
        assertEquals(listOf("SWAPPED", "PATH_BOTH"), slipped.fieldWrong)
        val done = Engine.reduce(c12, slipped, answer12)
        assertEquals(listOf("PATH_OPEN"), done.state.fieldClues)
        assertTrue(done.state.fieldRecord, done.state.fieldRecord.contains("only the shade cleared") && done.state.fieldRecord.contains("only the battery path restored"))
    }

    @Test fun freshRunNeedsTheTrialsForTheProofClue() {
        val s = run(c12, started(c12), Intent.Inspect("pv", "multimeter"), Intent.Inspect("pv", "thermal"), Intent.Inspect("inverter", "clamp"), Intent.Inspect("battery", "log"), Intent.Inspect("battery", "diagram"))
        assertTrue(s.fieldGated); assertFalse("PATH_OPEN" in Engine.cluesFound(c12, s))
        assertEquals(listOf("PATH_OPEN"), Engine.missingRequired(c12, s))
        assertEquals(Outcome.Rejected(Reject.EVIDENCE_REQUIRED), Engine.reduce(c12, s, correct(c12)).outcome)
        val g = Guide.next(c12, run(c12, started(c12), Intent.Inspect("pv", "multimeter"), Intent.Inspect("pv", "thermal"), Intent.Inspect("inverter", "clamp")))!!
        assertTrue(g.field); assertEquals(c12.field!!.cta, g.cta)
    }

    @Test fun completeCaseFlowScoresConsistently() {
        fun finish(s0: MissionState): MissionState {
            val s = run(c12, s0, Intent.Inspect("pv", "multimeter"), Intent.Inspect("pv", "thermal"), Intent.Inspect("inverter", "clamp"), correct(c12), Intent.EnterSafeState, Intent.Repair("REPLACE_PATH"), *required(c12), Intent.RunVerification)
            return s
        }
        val clean = finish(run(c12, started(c12), *Field.demo(c12).toTypedArray()))
        assertEquals(Phase.DEBRIEF, clean.phase); assertEquals(100, Engine.score(c12, clean))
        val ready = run(c12, started(c12), *Field.demo(c12).dropLast(1).toTypedArray(), Intent.FieldRecord)
        val slip = finish(run(c12, ready, Intent.FieldInterpret("SWAPPED"), answer12))
        assertEquals(Phase.DEBRIEF, slip.phase); assertEquals(99, Engine.score(c12, slip))
        val replay = run(c12, slip, Intent.Replay)
        assertTrue(replay.fieldGated && replay.fieldWrong.isEmpty() && !replay.fieldAsk && replay.fieldSetting.isEmpty() && replay.fieldSamples.isEmpty())
    }

    @Test fun trialSettingAndReadingsSurviveRelaunchAndOldSavesKeepEvidence() {
        val mid = run(c12, started(c12), Intent.FieldLog, Intent.FieldAdjust("shade"), Intent.FieldLog, Intent.FieldAdjust("path"))
        val back = SnapshotCodec.decode(SnapshotCodec.encode(SavedProgress("C12", mapOf("C12" to mid))))!!.states.getValue("C12")
        assertEquals(mid, back)
        assertEquals(listOf("path", "shade"), Field.setting(c12, back))
        assertEquals(listOf("trial:", "trial:shade"), back.fieldSamples)
        // An older C12 save (no gating flag) with the log clue noted keeps its evidence and finishes.
        val json = """{"version":2,"activeCaseId":"C12","cases":{"C12":{"phase":"INSPECT","observations":
            ["pv_multimeter","pv_thermal","inverter_clamp","battery_log"],"bestScore":0}}}"""
        val old = SnapshotCodec.decode(json)!!.states.getValue("C12")
        assertFalse(old.fieldGated); assertTrue(Engine.missingRequired(c12, old).isEmpty())
        val done = run(c12, old, correct(c12), Intent.EnterSafeState, Intent.Repair("REPLACE_PATH"), *required(c12), Intent.RunVerification)
        assertEquals(Phase.DEBRIEF, done.phase); assertEquals(100, done.bestScore)
        // Old save, not gated: the battery-log observation still counts as a one-tap reading.
        assertTrue(Engine.bmsRevealed(c12, old))
    }

    @Test fun dailyCatalogRotationAndOptionsAreUnchangedIncludingC12() {
        val before = cases.map { if (it.id == "C12") it.copy(field = null) else it }
        assertTrue("C12" in Drill.BENCH_AFTER_DAILY)
        assertEquals(Drill.toolSteps(before.first { it.id == "C12" }), Drill.toolSteps(c12))
        assertEquals(Guide.steps(c12).map { it.clue }, Drill.toolSteps(c12).map { it.clue })
        assertEquals(Drill.catalog(before).map { it.id }, Drill.catalog(cases).map { it.id })
        assertEquals(Drill.rotation(Drill.catalog(before)).map { it.id }, Drill.rotation(Drill.catalog(cases)).map { it.id })
        for (day in 19_000L until 19_120L) for (tier in 0..3) {
            assertEquals("day $day tier $tier", Drill.forDay(day, before, tier), Drill.forDay(day, cases, tier))
        }
        for (day in 19_000L until 19_060L) assertEquals("legacy $day", Drill.legacyForDay(day, before), Drill.legacyForDay(day, cases))
    }
}

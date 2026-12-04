package com.solarfaultdetective.game.core.engine

import com.solarfaultdetective.game.core.data.SavedProgress
import com.solarfaultdetective.game.core.data.ScenarioLoader
import com.solarfaultdetective.game.core.data.SnapshotCodec
import org.junit.Assert.*
import org.junit.Test

/** C01 daylight dial, C03A charge-path trace and C03B charge requests: valid/wrong evidence, full flows, old saves, Daily continuity. */
class HandsOnCalloutsTest {
    private val c01 = loadCase("c01_no_sun_no_solar.json")
    private val c03 = loadCase("c03_battery_not_charging.json")
    private val c03b = loadCase("c03b_battery_not_charging.json")
    private val all = listOf(c01, c03, c03b)
    private val cases = ScenarioLoader.FILES.map { loadCase(it.removePrefix("content/")) }

    private fun run(c: CaseDef, s: MissionState, vararg i: Intent) = i.fold(s) { st, intent -> Engine.reduce(c, st, intent).state }
    private fun started(c: CaseDef) = run(c, MissionState(), Intent.Start)
    private fun logs(c: CaseDef, s: MissionState, vararg ids: String) = run(c, s, *ids.flatMap { listOf(Intent.FieldAdjust(it), Intent.FieldLog) }.toTypedArray())
    private fun record(c: CaseDef, s: MissionState) = Engine.reduce(c, s, Intent.FieldRecord)
    private fun pair(c: CaseDef, s: MissionState, req: String, line: String) = run(c, s, Intent.FieldAdjust(req), Intent.FieldAdjust(line), Intent.FieldLog)
    private fun correct(c: CaseDef) = Intent.SubmitHypothesis(c.hypotheses.first { it.correct }.id)
    private fun required(c: CaseDef) = c.checks.filter { it.role == CheckRole.REQUIRED }.map { Intent.ToggleCheck(it.id) }.toTypedArray()
    private val rejected = Outcome.Rejected(Reject.INCONCLUSIVE)

    @Test fun authoredBenchesAreWellFormed() {
        assertEquals(listOf(FieldKind.DAYLIGHT_DIAL, FieldKind.PATH_TRACE, FieldKind.REQUEST_STEPS), all.map { it.field!!.kind })
        assertEquals(listOf("NIGHT_TIME", "VIRTUAL_BATT_PATH_OPEN", "CTRL_HOLD_LOG"), all.map { it.field!!.clue })
        for (c in all) {
            val f = c.field!!
            assertTrue(c.id, f.clue in c.requiredClues)
            assertEquals(c.id, 1, f.interpretations.count { it.correct }); assertTrue(f.question.isNotBlank())
            for (ch in f.interpretations) assertFalse("${c.id} ${ch.id}", Engine.render(c, ch.feedback).contains('{'))
            // Every bench can be completed by its own demo, and the demo needs the interpretation.
            val done = run(c, started(c), *Field.demo(c).toTypedArray())
            assertEquals(c.id, listOf(f.clue), done.fieldClues)
            assertTrue(c.id, done.fieldRecord.isNotBlank() && !done.fieldRecord.contains('{'))
        }
        assertEquals(setOf("C03", "C03B"), setOf(c03.id, c03b.id)); assertNotEquals(c03.sim.fault, c03b.sim.fault)
    }

    // ---- C01 ----

    @Test fun dialNeedsDarkAndDaylightAndMatchesTheHud() {
        val dark = Field.sampleAt(c01, "s0210")!!; val noon = Field.sampleAt(c01, "s1300")!!
        assertEquals(c01.sim.pvPowerW, dark.pvW); assertEquals(c01.sim.loadW, dark.houseW)
        assertEquals(Engine.telemetry(c01, started(c01)).pvPowerW, dark.pvW)
        assertTrue(dark.batteryW < 0 && noon.batteryW > 0)
        assertEquals(c01.sim.afterPvPowerW, Field.sampleAt(c01, "s1030")!!.pvW)
        assertEquals("s0210", Field.setting(c01, started(c01)).single())
        fun rec(vararg ids: String) = record(c01, logs(c01, started(c01), *ids))
        assertEquals(rejected, record(c01, logs(c01, started(c01), "s0210")).outcome)           // one sample
        assertEquals(rejected, rec("s0210", "s2045").outcome)                                   // two dark samples
        assertEquals(rejected, rec("s1030", "s1300").outcome)                                   // two daylight samples
        assertEquals(rejected, rec("s0210", "s0630").outcome)                                   // dawn is neither dark nor daylight
        val ok = rec("s0210", "s1030")
        assertTrue(ok.state.fieldAsk); assertTrue(ok.state.fieldClues.isEmpty())
        assertEquals(Outcome.Rejected(Reject.UNKNOWN_ID), Engine.reduce(c01, started(c01), Intent.FieldAdjust("nope")).outcome)
    }

    @Test fun dialWrongReadingsRecoverAndTheRightOneRecords() {
        val ready = record(c01, logs(c01, started(c01), "s0210", "s1300")).state
        for (id in listOf("INVERTER_RECOVERED", "BATTERY_BROKEN", "PANELS_DISCONNECTED")) {
            val r = Engine.reduce(c01, ready, Intent.FieldInterpret(id))
            assertEquals(id, Outcome.Rejected(Reject.MISREAD), r.outcome); assertTrue(r.state.fieldClues.isEmpty()); assertTrue(r.state.fieldAsk)
        }
        // Interpreting before a valid comparison is refused.
        assertEquals(rejected, Engine.reduce(c01, started(c01), Intent.FieldInterpret("SUN_ONLY")).outcome)
        val done = run(c01, ready, Intent.FieldInterpret("BATTERY_BROKEN"), Intent.FieldInterpret("SUN_ONLY"))
        assertEquals(listOf("NIGHT_TIME"), done.fieldClues); assertEquals(listOf("BATTERY_BROKEN"), done.fieldWrong)
        assertTrue(done.fieldRecord.contains("02:10") && done.fieldRecord.contains("13:00"))
    }

    @Test fun c01FreshRunCannotShortcutTheDialAndGuideOpensIt() {
        val s = run(c01, started(c01), Intent.Inspect("weather", "multimeter"), Intent.Inspect("weather", "log"), Intent.Inspect("inverter", "log"))
        assertTrue(s.fieldGated); assertEquals(listOf("NIGHT_TIME"), Engine.missingRequired(c01, s))
        assertEquals(Outcome.Rejected(Reject.EVIDENCE_REQUIRED), Engine.reduce(c01, s, correct(c01)).outcome)
        val g = Guide.next(c01, started(c01))!!
        assertTrue(g.field); assertEquals("Open daylight dial", g.cta); assertEquals(c01.field!!.instruction, Guide.instruction(c01, g))
    }

    // ---- C03A ----

    @Test fun traceBranchesReadFromTheModel() {
        fun at(id: String) = Field.sampleAt(c03, id)!!
        assertTrue(at("permit").linkOk); assertEquals("Charge granted", at("permit").linkState)
        assertFalse(at("battery").linkOk); assertEquals(0, at("battery").linkW); assertTrue(at("battery").houseW > 0)
        assertEquals(c03.sim.pvPowerW, at("pv").linkW)
        // The same bench definition over the hold case would read the permission as withheld and the path as closed.
        val held = c03b.copy(field = c03.field)
        assertFalse(Field.sampleAt(held, "permit")!!.linkOk); assertTrue(Field.sampleAt(held, "battery")!!.linkOk)
    }

    @Test fun traceNeedsPermissionBatteryBranchAndAWorkingBranch() {
        fun rec(vararg ids: String) = record(c03, logs(c03, started(c03), *ids))
        assertEquals(rejected, rec("pv", "house").outcome)                  // battery branch never traced
        assertEquals(rejected, rec("battery", "pv").outcome)                // no permission signal
        assertEquals(rejected, rec("permit", "battery").outcome)            // nothing working to compare with
        assertEquals(rejected, rec("permit", "pv").outcome)
        assertTrue(rec("permit", "battery").state.feedback.contains("carrying power"))
        val ok = rec("permit", "pv", "battery")
        assertTrue(ok.state.fieldAsk); assertTrue(ok.state.fieldClues.isEmpty())
        val ready = ok.state
        for (id in listOf("CONTROLLER_REFUSING", "NO_SURPLUS", "BATTERY_FULL")) assertEquals(Outcome.Rejected(Reject.MISREAD), Engine.reduce(c03, ready, Intent.FieldInterpret(id)).outcome)
        val done = run(c03, ready, Intent.FieldInterpret("NO_SURPLUS"), Intent.FieldInterpret("BRANCH_OPEN"))
        assertEquals(listOf("VIRTUAL_BATT_PATH_OPEN"), done.fieldClues); assertEquals(listOf("NO_SURPLUS"), done.fieldWrong)
        assertTrue(done.fieldRecord.contains("OPEN") && done.fieldRecord.contains("granted"))
    }

    // ---- C03B ----

    @Test fun requestPairsMustBeSameMomentHoldLinesWithTheClosedPath() {
        fun rec(s: MissionState) = record(c03b, s)
        val base = started(c03b)
        assertEquals(listOf("q1"), Field.setting(c03b, base))
        assertEquals(rejected, rec(run(c03b, base, Intent.FieldLog)).outcome)                              // request without a log line
        assertTrue(rec(run(c03b, base, Intent.FieldLog)).state.feedback.contains("Choose a log line"))
        assertEquals(rejected, rec(pair(c03b, pair(c03b, base, "q1", "l2"), "q2", "l4")).outcome)           // non-hold lines
        assertTrue(rec(pair(c03b, pair(c03b, base, "q1", "l2"), "q2", "l4")).state.feedback.contains("not a hold entry"))
        assertEquals(rejected, rec(pair(c03b, pair(c03b, base, "q1", "l3"), "q2", "l1")).outcome)           // wrong moment
        assertTrue(rec(pair(c03b, pair(c03b, base, "q1", "l3"), "q2", "l1")).state.feedback.contains("same moment"))
        assertEquals(rejected, rec(pair(c03b, base, "q1", "l1")).outcome)                                   // a single pair
        // The same request paired twice is deduplicated and still counts once.
        val twice = run(c03b, pair(c03b, base, "q1", "l1"), Intent.FieldAdjust("q1"), Intent.FieldLog)
        assertEquals(listOf("pair:q1:l1"), twice.fieldSamples)
        assertEquals(rejected, rec(twice).outcome)
        val ok = rec(pair(c03b, pair(c03b, base, "q1", "l1"), "q3", "l5"))
        assertTrue(ok.state.fieldAsk); assertTrue(ok.state.fieldClues.isEmpty())
        // Picking the chosen line again clears it; unknown ids are refused.
        assertNull(Field.setting(c03b, run(c03b, base, Intent.FieldAdjust("l1"), Intent.FieldAdjust("l1"))).getOrNull(1))
        assertEquals(Outcome.Rejected(Reject.UNKNOWN_ID), Engine.reduce(c03b, base, Intent.FieldAdjust("zz")).outcome)
    }

    @Test fun requestReadingsRecoverFromWrongAnswers() {
        val ready = record(c03b, pair(c03b, pair(c03b, started(c03b), "q2", "l3"), "q4", "l6")).state
        for (id in listOf("PATH_OPEN", "NO_SOLAR", "BATTERY_FULL")) assertEquals(Outcome.Rejected(Reject.MISREAD), Engine.reduce(c03b, ready, Intent.FieldInterpret(id)).outcome)
        val done = run(c03b, ready, Intent.FieldInterpret("PATH_OPEN"), Intent.FieldInterpret("HOLD_NOT_PATH"))
        assertEquals(listOf("CTRL_HOLD_LOG"), done.fieldClues); assertEquals(listOf("PATH_OPEN"), done.fieldWrong)
        assertTrue(done.fieldRecord.contains("10:05") && done.fieldRecord.contains("10:15") && done.fieldRecord.contains("CHG_HOLD_ACTIVE"))
        val s = Field.sampleAt(c03b, "pair:q1:l1")!!
        assertTrue(s.pathClosed && s.matched && s.holdLogged && !s.granted)
    }

    // ---- full flows, scoring, replay ----

    @Test fun completeFlowsScoreConsistentlyAndReplayRegates() {
        for (c in listOf(c03, c03b)) {
            val facts = when (c.id) {
                "C03" -> arrayOf(Intent.Inspect("pv", "multimeter"), Intent.Inspect("battery", "multimeter"))
                else -> arrayOf(Intent.Inspect("pv", "multimeter"), Intent.Inspect("battery", "multimeter"))
            }
            val fix = if (c.id == "C03") "REPLACE_PATH" else "CLEAR_HOLD"
            val s = run(c, started(c), *facts, *Field.demo(c).toTypedArray(), correct(c), Intent.EnterSafeState, Intent.Repair(fix), *required(c), Intent.RunVerification)
            assertEquals(c.id, Phase.DEBRIEF, s.phase); assertEquals(c.id, 100, Engine.score(c, s))
            val replay = run(c, s, Intent.Replay)
            assertTrue(replay.fieldGated && replay.fieldClues.isEmpty() && replay.fieldSamples.isEmpty() && replay.fieldRecord.isBlank())
            assertEquals(listOf(c.field!!.clue), Engine.missingRequired(c, run(c, replay, *facts)))
        }
        val d = run(c01, started(c01), Intent.Inspect("inverter", "log"), *Field.demo(c01).toTypedArray(), correct(c01), Intent.ConfirmResolution, *required(c01), Intent.RunVerification)
        assertEquals(Phase.DEBRIEF, d.phase); assertEquals(100, Engine.score(c01, d))
        val slip = run(c01, started(c01), Intent.Inspect("inverter", "log"), *Field.demo(c01).dropLast(1).toTypedArray(), Intent.FieldRecord, Intent.FieldInterpret("PANELS_DISCONNECTED"), Intent.FieldInterpret("SUN_ONLY"))
        val s2 = run(c01, slip, correct(c01), Intent.ConfirmResolution, *required(c01), Intent.RunVerification)
        assertEquals(99, Engine.score(c01, s2))
    }

    @Test fun gatedRunsNeedTheBenchForTheProofClue() {
        for (c in listOf(c03, c03b)) {
            val s = run(c, started(c), Intent.Inspect("pv", "multimeter"), Intent.Inspect("battery", "multimeter"), Intent.Inspect("inverter", "log"), Intent.Inspect("battery", "log"))
            assertTrue(s.fieldGated); assertEquals(listOf(c.field!!.clue), Engine.missingRequired(c, s))
            assertEquals(Outcome.Rejected(Reject.EVIDENCE_REQUIRED), Engine.reduce(c, s, correct(c)).outcome)
            val g = Guide.next(c, run(c, started(c), Intent.Inspect("pv", "multimeter"), Intent.Inspect("battery", "multimeter")))!!
            assertTrue(g.field); assertEquals(c.field!!.cta, g.cta)
        }
    }

    // ---- saves ----

    @Test fun settingAndReadingsSurviveRelaunch() {
        val mid = run(c03b, started(c03b), Intent.FieldAdjust("q2"), Intent.FieldAdjust("l3"), Intent.FieldLog, Intent.FieldAdjust("q3"))
        val back = SnapshotCodec.decode(SnapshotCodec.encode(SavedProgress("C03B", mapOf("C03B" to mid))))!!.states.getValue("C03B")
        assertEquals(mid, back); assertEquals(listOf("q3", "l3"), Field.setting(c03b, back)); assertEquals(listOf("pair:q2:l3"), back.fieldSamples)
        val t = run(c03, started(c03), Intent.FieldAdjust("permit"), Intent.FieldLog, Intent.FieldAdjust("battery"))
        val tb = SnapshotCodec.decode(SnapshotCodec.encode(SavedProgress("C03", mapOf("C03" to t))))!!.states.getValue("C03")
        assertEquals(t, tb); assertEquals(listOf("battery"), Field.setting(c03, tb))
        // A stale key from changed content is dropped rather than crashing.
        assertTrue(Field.samples(c03b, mid.copy(fieldSamples = listOf("pair:q9:l1", "junk", "pair:q1:l1"))).size == 1)
    }

    @Test fun oldSavesKeepEvidenceAndModes() {
        fun load(id: String, body: String) = SnapshotCodec.decode("""{"version":2,"activeCaseId":"$id","cases":{"$id":$body}}""")!!.states.getValue(id)
        val o1 = load("C01", """{"phase":"INSPECT","observations":["weather_multimeter","inverter_log"]}""")
        assertFalse(o1.fieldGated); assertTrue(Engine.missingRequired(c01, o1).isEmpty())
        assertEquals(Phase.DIAGNOSED, run(c01, o1, correct(c01)).phase)
        val o3 = load("C03", """{"phase":"INSPECT","observations":["pv_multimeter","battery_multimeter","inverter_log"]}""")
        assertFalse(o3.fieldGated); assertTrue(Engine.missingRequired(c03, o3).isEmpty())
        val fin = run(c03, o3, correct(c03), Intent.EnterSafeState, Intent.Repair("REPLACE_PATH"), *required(c03), Intent.RunVerification)
        assertEquals(Phase.DEBRIEF, fin.phase); assertEquals(100, fin.bestScore)
        val o3b = load("C03B", """{"phase":"INSPECT","observations":["pv_multimeter","battery_multimeter","battery_log"],"bestScore":0}""")
        assertFalse(o3b.fieldGated); assertTrue(Engine.missingRequired(c03b, o3b).isEmpty()); assertTrue(Engine.bmsRevealed(c03b, o3b))
        // Mid-bench state saved with the new fields but before the comparison: carries on.
        val mid = load("C03B", """{"phase":"INSPECT","fieldGated":true,"fieldSamples":["pair:q1:l1","pair:q2:l3"],"fieldSetting":["q2"]}""")
        assertEquals(listOf("CTRL_HOLD_LOG"), run(c03b, mid, Intent.FieldRecord, Intent.FieldInterpret("HOLD_NOT_PATH")).fieldClues)
        // Solved progress is untouched: best scores and the other case stay as saved.
        val saved = SnapshotCodec.decode("""{"version":2,"activeCaseId":"C03","cases":{"C03":{"phase":"DEBRIEF","bestScore":100},"C03B":{"phase":"INSPECT"}}}""")!!
        assertEquals(100, saved.states.getValue("C03").bestScore); assertEquals(Phase.INSPECT, saved.states.getValue("C03B").phase)
    }

    // ---- Daily ----

    @Test fun dailyCatalogRotationAndOptionsAreUnchanged() {
        val before = cases.map { if (it.id in all.map { c -> c.id }) it.copy(field = null) else it }
        assertTrue(Drill.BENCH_AFTER_DAILY.containsAll(setOf("C01", "C03", "C03B")))
        for (c in all) {
            val old = before.first { it.id == c.id }
            assertEquals(c.id, Drill.toolSteps(old), Drill.toolSteps(c))
            assertEquals(c.id, Guide.steps(c).map { it.clue }, Drill.toolSteps(c).map { it.clue })
        }
        assertEquals(Drill.catalog(before).map { it.id }, Drill.catalog(cases).map { it.id })
        assertEquals(Drill.rotation(Drill.catalog(before)).map { it.id }, Drill.rotation(Drill.catalog(cases)).map { it.id })
        for (day in 19_000L until 19_120L) for (tier in 0..3) assertEquals("day $day tier $tier", Drill.forDay(day, before, tier), Drill.forDay(day, cases, tier))
        for (day in 19_000L until 19_060L) assertEquals("legacy $day", Drill.legacyForDay(day, before), Drill.legacyForDay(day, cases))
        // The old guide readings Daily consumes are byte-identical to what the cases authored before the benches.
        for (c in all) for (st in Guide.steps(c)) assertTrue(c.observations.any { it.hotspot == st.hotspot && it.tool == st.tool && it.clue == st.clue })
    }
}

package com.solarfaultdetective.game.core.engine

import com.solarfaultdetective.game.app.Cue
import com.solarfaultdetective.game.app.cueForTransition
import com.solarfaultdetective.game.core.data.SavedProgress
import com.solarfaultdetective.game.core.data.SnapshotCodec
import org.junit.Assert.*
import org.junit.Test

/** What a player following [step] does: a one-tap reading, or (for a bench clue on a gated run) the bench comparison. */
internal fun guideIntents(c: CaseDef, step: GuideStep): List<Intent> =
    if (step.field) Field.demo(c) else listOf(Intent.Inspect(step.hotspot, step.tool))

/** C09–C11 learn-by-doing benches: playing produces the evidence, legacy one-tap paths no longer bypass it on fresh runs. */
class FieldBenchTest {
    private val c09 = loadCase("c09_unexpected_house_load.json")
    private val c10 = loadCase("c10_the_hidden_shade.json")
    private val c11 = loadCase("c11_conflicting_readings.json")
    private val c03 = loadLegacyCase("c03_battery_not_charging.json")
    private val all = listOf(c09, c10, c11)

    private fun run(c: CaseDef, s: MissionState, vararg i: Intent) = i.fold(s) { st, intent -> Engine.reduce(c, st, intent).state }
    private fun started(c: CaseDef) = run(c, MissionState(), Intent.Start)
    private fun step(c: CaseDef, s: MissionState, i: Intent) = Engine.reduce(c, s, i)
    private fun clue(c: CaseDef) = c.field!!.clue
    private fun walk(c: CaseDef, from: MissionState): MissionState {
        var s = from
        while (true) { val g = Guide.next(c, s) ?: break; s = run(c, s, *guideIntents(c, g).toTypedArray()) }
        return s
    }
    private fun correct(c: CaseDef) = Intent.SubmitHypothesis(c.hypotheses.first { it.correct }.id)
    private fun required(c: CaseDef) = c.checks.filter { it.role == CheckRole.REQUIRED }.map { Intent.ToggleCheck(it.id) }.toTypedArray()

    @Test fun everyBenchIsAuthoredForARequiredProofClue() {
        for (c in all) {
            val f = c.field!!
            assertTrue(c.id, f.clue in c.requiredClues && f.clue == c.proofClue)
            assertTrue(c.id, Guide.steps(c).any { it.clue == f.clue })
            assertTrue(c.id, f.title.isNotBlank() && f.intro.isNotBlank() && f.cta.isNotBlank() && f.instruction.isNotBlank())
            // The canonical sequence completes from a fresh run.
            assertTrue(c.id, clue(c) in run(c, started(c), *Field.demo(c).toTypedArray()).fieldClues)
        }
        assertNull(c03.field); assertFalse(started(c03).fieldGated)
    }

    @Test fun freshRunsCannotEarnTheBenchClueWithOneTapReadings() {
        for (c in all) {
            val s = started(c)
            assertTrue(s.fieldGated)
            // Every observation that used to carry the bench clue, on every tool.
            val legacy = c.observations.filter { it.clue == clue(c) }
            assertTrue(c.id, legacy.isNotEmpty())
            val tapped = run(c, s, *legacy.map { Intent.Inspect(it.hotspot, it.tool) }.toTypedArray())
            assertEquals(legacy.size, tapped.observations.size) // still noted in the notebook
            assertFalse(c.id, clue(c) in Engine.cluesFound(c, tapped))
            // With every other required clue too, diagnosis stays locked until the bench comparison is recorded.
            val others = c.requiredClues.filter { it != clue(c) }.map { r -> c.observations.first { it.clue == r } }
            val rest = run(c, tapped, *others.map { Intent.Inspect(it.hotspot, it.tool) }.toTypedArray())
            assertEquals(listOf(clue(c)), Engine.missingRequired(c, rest))
            assertEquals(Outcome.Rejected(Reject.EVIDENCE_REQUIRED), step(c, rest, correct(c)).outcome)
            val proved = run(c, rest, *Field.demo(c).toTypedArray())
            assertTrue(Engine.missingRequired(c, proved).isEmpty())
            assertEquals(Phase.DIAGNOSED, run(c, proved, correct(c)).phase)
        }
    }

    @Test fun olderSavesKeepTheEvidenceTheyAlreadyEarned() {
        // A v2 save written before the benches: no fieldGated flag, the one-tap clue already in the notebook.
        val json = """{"version":2,"activeCaseId":"C09","cases":{
            "C09":{"phase":"INSPECT","observations":["dryer_clamp","pv_multimeter","battery_clamp"]},
            "C10":{"phase":"INSPECT","observations":["inverter_log"]},
            "C11":{"phase":"DIAGNOSED","observations":["gateway_multimeter","gateway_log","meter_clamp"]}}}"""
        val back = SnapshotCodec.decode(json)!!
        val s09 = back.states.getValue("C09")
        assertFalse(s09.fieldGated)
        assertTrue(Engine.missingRequired(c09, s09).isEmpty())
        assertEquals(Phase.DEBRIEF, run(c09, s09, correct(c09), Intent.ConfirmResolution, *required(c09), Intent.RunVerification).phase)
        assertTrue("DIP_RECURS" in Engine.cluesFound(c10, back.states.getValue("C10")))
        assertEquals(7, Sim.traceRows(c10, back.states.getValue("C10")).size)
        val s11 = back.states.getValue("C11")
        assertEquals(25, Engine.scoreBreakdown(c11, s11).evidence)
        assertEquals(Phase.SAFE, run(c11, s11, Intent.EnterSafeState).phase)
        // Replaying an older save starts a fresh, gated run.
        val done = run(c09, s09, correct(c09), Intent.ConfirmResolution, *required(c09), Intent.RunVerification)
        assertTrue(run(c09, done, Intent.Replay).fieldGated)
    }

    @Test fun loadBenchRecordsOnlyAOneChangeComparisonThatFlipsTheBattery() {
        val s0 = started(c09)
        val all = Field.current(c09, s0)!!
        assertEquals(3200, all.houseW); assertEquals(2400, all.pvW); assertEquals(-800, all.batteryW)
        // One reading has nothing to compare with.
        val one = step(c09, run(c09, s0, Intent.FieldLog), Intent.FieldRecord)
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), one.outcome); assertTrue(one.state.feedback.contains("One reading"))
        // Two changes at once cannot say which one mattered.
        val two = run(c09, s0, Intent.FieldLog, Intent.FieldAdjust("dryer"), Intent.FieldAdjust("lights"), Intent.FieldLog)
        assertTrue(step(c09, two, Intent.FieldRecord).state.feedback.contains("Change one at a time"))
        // A small load changes the house a little but the battery keeps supplying.
        val small = run(c09, s0, Intent.FieldLog, Intent.FieldAdjust("dishwasher"), Intent.FieldLog)
        val smallStep = step(c09, small, Intent.FieldRecord)
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), smallStep.outcome)
        assertTrue(smallStep.state.feedback, smallStep.state.feedback.contains("250 W") && smallStep.state.feedback.contains("still supplies 550 W"))
        assertTrue(Engine.cluesFound(c09, smallStep.state).isEmpty())
        // Pausing only the dryer flips the battery from supplying to charging.
        val dryer = run(c09, small, Intent.FieldAdjust("dishwasher"), Intent.FieldAdjust("dryer"))
        val paused = Field.current(c09, dryer)!!
        assertEquals(700, paused.houseW); assertEquals(1700, paused.batteryW)
        val rec = step(c09, run(c09, dryer, Intent.FieldLog), Intent.FieldRecord)
        assertEquals(Outcome.Accepted, rec.outcome)
        assertTrue(rec.state.feedback, rec.state.feedback.contains("3200 W") && rec.state.feedback.contains("800 W") && rec.state.feedback.contains("1700 W"))
        assertEquals(rec.state.feedback, rec.state.fieldRecord)
        assertEquals(setOf("BRANCH_HIGH"), Engine.cluesFound(c09, rec.state))
        assertEquals(Cue.Evidence, cueForTransition(dryer, rec.state))
        // Recording again changes nothing; the bench never touches the HUD sample.
        val again = run(c09, rec.state, Intent.FieldRecord)
        assertEquals(listOf("BRANCH_HIGH"), again.fieldClues)
        assertEquals(3200, Engine.telemetry(c09, again).loadW)
    }

    @Test fun benchLogsAreDedupedCappedAndCostNothing() {
        val s = run(c09, started(c09), Intent.FieldLog, Intent.FieldLog, Intent.FieldLog)
        assertEquals(listOf("off:"), s.fieldSamples); assertEquals(0, s.duplicateTaps)
        assertTrue(s.feedback.startsWith("Already logged"))
        var t = started(c10)
        for (slot in c10.field!!.slots.take(8)) t = run(c10, t, Intent.FieldAdjust(slot.id), Intent.FieldLog)
        assertEquals(Field.MAX_SAMPLES, t.fieldSamples.size)
        assertEquals(c10.field!!.slots.take(8).takeLast(Field.MAX_SAMPLES).map { it.id }, t.fieldSamples)
        val cleared = run(c10, t, Intent.FieldClear)
        assertTrue(cleared.fieldSamples.isEmpty())
        // A full bench run still scores 100.
        for (c in all) {
            val done = walk(c, started(c)).let { w ->
                val d = run(c, w, correct(c))
                val r = if (c.isService) run(c, d, Intent.EnterSafeState, Intent.Repair(c.repairs.first { it.fixes == c.sim.fault }.id)) else run(c, d, Intent.ConfirmResolution)
                run(c, r, *required(c), Intent.RunVerification)
            }
            assertEquals(c.id, Phase.DEBRIEF, done.phase); assertEquals(c.id, 100, done.bestScore)
        }
    }

    @Test fun timelineNeedsTheSameDipOnTwoDaysAndANormalTimeAtMatchingLight() {
        val s0 = started(c10)
        assertEquals("today-1215", Field.setting(c10, s0).single())
        val now = Field.current(c10, s0)!!
        assertTrue(now.low); assertEquals(1700, now.pvW); assertEquals(3000, now.expectedPvW)
        val shades = c10.field!!.slots.filter { it.day == "Mon" }.map { Field.sampleAt(c10, it.id)!!.shade }
        assertTrue("shadow grows into 12:15 and leaves by 13:40: $shades", shades[2] > 0.35f && shades[1] < 0.15f && shades[4] < 0.05f && shades[3] in 0.1f..0.2f)
        fun record(vararg ids: String) = step(c10, run(c10, s0, *ids.flatMap { listOf(Intent.FieldAdjust(it), Intent.FieldLog) }.toTypedArray()), Intent.FieldRecord)
        assertTrue(record("mon-1030", "mon-1340").state.feedback.contains("None of your samples dips"))
        assertTrue(record("mon-1215", "tue-1215").state.feedback.contains("Every sample you logged dips"))
        assertTrue(record("mon-1215", "mon-1340").state.feedback.contains("one day so far"))
        val asked = record("mon-1215", "tue-1215", "mon-1340")
        assertEquals(Outcome.Accepted, asked.outcome); assertTrue(asked.state.fieldAsk)
        val ok = step(c10, asked.state, Intent.FieldInterpret(Field.answer(c10)!!.id))
        assertEquals(Outcome.Accepted, ok.outcome)
        assertTrue(ok.state.feedback, ok.state.feedback.contains("12:15 dip repeats on Mon and Tue") && ok.state.feedback.contains("2900 W at 13:40"))
        assertEquals(setOf("DIP_RECURS"), Engine.cluesFound(c10, ok.state))
        assertEquals(7, Sim.traceRows(c10, ok.state).size) // the trace opens with the recorded clue
        // A normal sample at clearly different light is not a fair comparison.
        val dim = c10.copy(field = c10.field!!.copy(slots = c10.field!!.slots.map { if (it.id == "mon-1340") it.copy(lightWm2 = 500, pvPowerW = 1850) else it }))
        val dimStep = Engine.reduce(dim, run(dim, started(dim), *listOf("mon-1215", "tue-1215", "mon-1340").flatMap { listOf(Intent.FieldAdjust(it), Intent.FieldLog) }.toTypedArray()), Intent.FieldRecord)
        assertTrue(dimStep.state.feedback.contains("too different"))
    }

    @Test fun meterCompareRecordsAConsistentOffsetAtTwoLoads() {
        val s0 = started(c11)
        val q = Field.current(c11, s0)!!
        assertEquals(1500, q.houseW); assertEquals(3000, q.dashboardW); assertEquals(1500, q.offsetW); assertEquals(200, q.ratioPercent)
        // Matches the HUD telemetry for the same load.
        assertEquals(Engine.telemetry(c11, s0).gatewayLoadW, q.dashboardW)
        val one = step(c11, run(c11, s0, Intent.FieldLog), Intent.FieldRecord)
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), one.outcome); assertTrue(one.state.feedback.contains("second pair"))
        val ok = step(c11, run(c11, s0, Intent.FieldLog, Intent.FieldAdjust("kettle"), Intent.FieldLog, Intent.FieldRecord), Intent.FieldInterpret(Field.answer(c11)!!.id))
        assertEquals(Outcome.Accepted, ok.outcome)
        assertTrue(ok.state.feedback, ok.state.feedback.contains("×2 the meter") && ok.state.feedback.contains("1500 W") && ok.state.feedback.contains("4800 W for 2400 W"))
        // A fixed offset is still recognised as its own signature.
        val offset = c11.copy(sim = c11.sim.copy(sensorScalePercent = 0, sensorBiasW = 1100))
        val os = step(offset, run(offset, started(offset), Intent.FieldLog, Intent.FieldAdjust("kettle"), Intent.FieldLog, Intent.FieldRecord), Intent.FieldInterpret(Field.answer(c11)!!.id))
        assertEquals(Outcome.Accepted, os.outcome); assertTrue(os.state.feedback.contains("+1100 W") && os.state.feedback.contains("fixed offset"))
        // A gap that grows with load would not be a fixed offset; nor would no gap at all.
        val clean = c11.copy(sim = c11.sim.copy(sensorScalePercent = 0))
        val cs = run(clean, started(clean), Intent.FieldLog, Intent.FieldAdjust("oven"), Intent.FieldLog)
        assertTrue(Engine.reduce(clean, cs, Intent.FieldRecord).state.feedback.contains("agree"))
        // Loads too close together cannot separate offset from scaling.
        val close = c11.copy(field = c11.field!!.copy(levels = c11.field!!.levels.map { if (it.id == "kettle") it.copy(loadW = 1700) else it }))
        val cl = run(close, started(close), Intent.FieldLog, Intent.FieldAdjust("kettle"), Intent.FieldLog)
        assertTrue(Engine.reduce(close, cl, Intent.FieldRecord).state.feedback.contains("too close"))
        // Safety gate and repair order are unchanged after a bench-proved diagnosis.
        val d = run(c11, walk(c11, s0), correct(c11))
        assertEquals(Outcome.Rejected(Reject.SAFETY_GATE), step(c11, d, Intent.Repair("RECALIBRATE_SOURCE")).outcome)
    }

    @Test fun benchActionsAreInspectionOnlyAndValidated() {
        for (c in all) {
            assertEquals(Outcome.Rejected(Reject.WRONG_PHASE), step(c, MissionState(), Intent.FieldLog).outcome)
            val d = run(c, walk(c, started(c)), correct(c))
            for (i in listOf(Intent.FieldLog, Intent.FieldRecord, Intent.FieldClear, Intent.FieldAdjust("x")))
                assertEquals(Outcome.Rejected(Reject.WRONG_PHASE), step(c, d, i).outcome)
            assertEquals(Outcome.Rejected(Reject.UNKNOWN_ID), step(c, started(c), Intent.FieldAdjust("nope")).outcome)
        }
        assertEquals(Outcome.Rejected(Reject.NOT_APPLICABLE), step(c03, started(c03), Intent.FieldLog).outcome)
    }

    @Test fun guideAndHintsPointAtTheBenchAndClearWhenItIsRecorded() {
        for (c in all) {
            var s = started(c)
            // Walk to the bench step.
            while (true) { val g = Guide.next(c, s)!!; if (g.field) break; s = run(c, s, Intent.Inspect(g.hotspot, g.tool)) }
            val g = Guide.next(c, s)!!
            assertEquals(clue(c), g.clue); assertEquals(c.field!!.cta, g.cta)
            assertEquals(c.field!!.instruction, Guide.instruction(c, g))
            val hinted = run(c, s, Intent.RequestHint, Intent.RequestHint)
            assertEquals(clue(c), hinted.hintTarget); assertEquals(c.field!!.instruction, hinted.hintText)
            val recorded = run(c, hinted, *Field.demo(c).toTypedArray())
            assertEquals("", recorded.hintText)
            assertNotEquals(clue(c), Guide.next(c, recorded)?.clue)
            // Older saves are not gated: the same step stays a one-tap reading.
            assertFalse(Guide.next(c, s.copy(fieldGated = false))!!.field)
        }
    }

    @Test fun benchStateSurvivesProcessDeathAndReplayResetsIt() {
        val mid09 = run(c09, started(c09), Intent.FieldLog, Intent.FieldAdjust("dryer"))
        val mid10 = run(c10, started(c10), Intent.FieldAdjust("mon-1215"), Intent.FieldLog)
        val mid11 = run(c11, started(c11), Intent.FieldAdjust("oven"))
        val back = SnapshotCodec.decode(SnapshotCodec.encode(SavedProgress("C10", mapOf("C09" to mid09, "C10" to mid10, "C11" to mid11))))!!
        assertEquals(mid09, back.states["C09"]); assertEquals(mid10, back.states["C10"]); assertEquals(mid11, back.states["C11"])
        assertEquals(listOf("dryer"), Field.setting(c09, back.states.getValue("C09")))
        val resumed = run(c09, back.states.getValue("C09"), Intent.FieldLog, Intent.FieldRecord)
        assertTrue("BRANCH_HIGH" in resumed.fieldClues)
        assertEquals(3200, Field.current(c11, back.states.getValue("C11"))!!.houseW)
        // Replay starts a clean, gated bench and keeps best score and badges.
        val done = walk(c09, started(c09)).let { run(c09, it, correct(c09), Intent.ConfirmResolution, *required(c09), Intent.RunVerification) }
        val replay = run(c09, done, Intent.Replay)
        assertTrue(replay.fieldGated); assertTrue(replay.fieldSamples.isEmpty() && replay.fieldClues.isEmpty() && replay.fieldSetting.isEmpty() && replay.fieldRecord.isEmpty())
        assertEquals(done.bestScore, replay.bestScore)
    }
}

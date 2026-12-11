package com.solarfaultdetective.game.core.engine

import com.solarfaultdetective.game.core.data.SavedProgress
import com.solarfaultdetective.game.core.data.ScenarioLoader
import com.solarfaultdetective.game.core.data.SnapshotCodec
import org.junit.Assert.*
import org.junit.Test

/** C02 inspection frame and the interpretation step on C02 and C16, plus continuity of saves and the Daily rotation. */
class ShadeFrameTest {
    private val c02 = loadCase("c02_the_shaded_roof.json")
    private val c16 = loadCase("c16_flat_at_noon.json")
    private val cases = ScenarioLoader.FILES.map { loadCase(it.removePrefix("content/")) }

    private fun run(c: CaseDef, s: MissionState, vararg i: Intent) = i.fold(s) { st, intent -> Engine.reduce(c, st, intent).state }
    private fun started(c: CaseDef) = run(c, MissionState(), Intent.Start)
    private fun log(c: CaseDef, s: MissionState, vararg ids: String) = run(c, s, *ids.flatMap { listOf(Intent.FieldAdjust(it), Intent.FieldLog) }.toTypedArray())
    private fun correct(c: CaseDef) = Intent.SubmitHypothesis(c.hypotheses.first { it.correct }.id)
    private fun required(c: CaseDef) = c.checks.filter { it.role == CheckRole.REQUIRED }.map { Intent.ToggleCheck(it.id) }.toTypedArray()
    private val answer02 = Intent.FieldInterpret("PART_LESS_LIGHT")

    @Test fun frameModelIsConsistentWithTheInspectedSample() {
        val f = c02.field!!
        assertEquals(FieldKind.SHADE_FRAME, f.kind)
        assertEquals("LOCAL_SHADE", f.clue); assertTrue(f.clue in c02.requiredClues)
        assertEquals(12, f.zones.sumOf { it.panels })
        val shaded = listOf("upper_west", "lower_west", "lower_east").map { Field.sampleAt(c02, it)!! }
        val clear = Field.sampleAt(c02, "upper_east")!!
        assertTrue(shaded.all { it.pvW == 100 && it.panels == 9 && it.perPanelW == 11 && it.label.startsWith("Input 1 · seen at ") })
        assertEquals(800, clear.pvW)
        assertEquals(3, clear.panels)
        assertEquals(267, clear.perPanelW)
        assertEquals("Input 2 · seen at upper row, east", clear.label)
        assertTrue((shaded + clear).all { it.lightWm2 == 820 })
        assertEquals(Engine.telemetry(c02, started(c02)).pvPowerW, shaded.first().pvW + clear.pvW)
        // Every option a player can pick is authored and exactly one is right.
        assertEquals(1, f.interpretations.count { it.correct })
        assertTrue(f.question.isNotBlank())
        for (ch in f.interpretations) assertFalse(Engine.render(c02, ch.feedback).contains('{'))
    }

    @Test fun unnamedZonesStillReportTheirOwnPanelGroup() {
        val field = c02.field!!
        val legacy = c02.copy(field = field.copy(zones = field.zones.map { it.copy(input = "") }))
        val west = Field.sampleAt(legacy, "upper_west")!!
        assertEquals("Upper row, west", west.label)
        assertEquals(3, west.panels)
        assertEquals(33, west.pvW)
        assertTrue(Field.verdict(legacy, log(legacy, started(legacy), "upper_west", "upper_east")).ok)
    }

    @Test fun freshRunNeedsTheFrameForTheShadeClue() {
        val s = run(c02, started(c02), Intent.Inspect("pv", "thermal"), Intent.Inspect("pv", "diagram"))
        assertTrue(s.fieldGated)
        assertFalse("LOCAL_SHADE" in Engine.cluesFound(c02, s))
        val ready = run(c02, s, Intent.Inspect("weather", "multimeter"), Intent.Inspect("pv", "multimeter"))
        assertEquals(listOf("LOCAL_SHADE"), Engine.missingRequired(c02, ready))
        assertEquals(Outcome.Rejected(Reject.EVIDENCE_REQUIRED), Engine.reduce(c02, ready, correct(c02)).outcome)
        // The guide points at the frame for this clue.
        val g = Guide.next(c02, run(c02, started(c02), Intent.Inspect("weather", "multimeter"), Intent.Inspect("pv", "multimeter")))!!
        assertTrue(g.field); assertEquals(c02.field!!.cta, g.cta)
    }

    @Test fun wrongComparisonIsInconclusiveAndAwardsNothing() {
        val one = log(c02, started(c02), "upper_west")
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), Engine.reduce(c02, one, Intent.FieldRecord).outcome)
        // Two logged zones on Input 1 still represent one inverter reading.
        val alike = log(c02, started(c02), "upper_west", "lower_east")
        val st = Engine.reduce(c02, alike, Intent.FieldRecord)
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), st.outcome)
        assertFalse(st.state.fieldAsk)
        assertTrue(st.state.feedback.contains("other inverter input"))
        assertFalse(st.state.feedback.lowercase().contains("shade"))
        // Interpreting without a valid comparison is refused.
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), Engine.reduce(c02, alike, answer02).outcome)
        assertTrue(Engine.cluesFound(c02, st.state).isEmpty())
    }

    @Test fun validComparisonAsksForAReadingBeforeTheClue() {
        val pair = log(c02, started(c02), "lower_west", "upper_east")
        val asked = Engine.reduce(c02, pair, Intent.FieldRecord)
        assertEquals(Outcome.Accepted, asked.outcome)
        assertTrue(asked.state.fieldAsk)
        assertEquals(c02.field!!.question, asked.state.feedback)
        assertFalse("LOCAL_SHADE" in Engine.cluesFound(c02, asked.state))
        // A wrong reading gets feedback, is remembered once, and the player can recover.
        val wrong = Engine.reduce(c02, asked.state, Intent.FieldInterpret("SKY_DIM"))
        assertEquals(Outcome.Rejected(Reject.MISREAD), wrong.outcome)
        assertTrue(wrong.state.feedback.contains("820 W/m²"))
        val twice = run(c02, wrong.state, Intent.FieldInterpret("SKY_DIM"))
        assertEquals(listOf("SKY_DIM"), twice.fieldWrong)
        assertTrue(twice.fieldAsk)
        val right = Engine.reduce(c02, twice, answer02)
        assertEquals(Outcome.Accepted, right.outcome)
        assertEquals(listOf("LOCAL_SHADE"), right.state.fieldClues)
        assertFalse(right.state.fieldAsk)
        assertTrue(right.state.fieldRecord, right.state.fieldRecord.contains("Input 2 gave 267 W per panel") &&
            right.state.fieldRecord.contains("Input 1 gave only 11 W per panel"))
        // Changing the readings needs a fresh comparison check.
        assertFalse(run(c02, asked.state, Intent.FieldAdjust("upper_west"), Intent.FieldLog).fieldAsk)
        assertFalse(run(c02, asked.state, Intent.FieldClear).fieldAsk)
        assertEquals(Outcome.Rejected(Reject.UNKNOWN_ID), Engine.reduce(c02, asked.state, Intent.FieldInterpret("nope")).outcome)
    }

    @Test fun scoringIsConsistentWithAWrongReading() {
        fun finish(s: MissionState) = run(c02, s, Intent.Inspect("weather", "multimeter"), Intent.Inspect("pv", "multimeter"), correct(c02), Intent.ConfirmResolution, *required(c02), Intent.RunVerification)
        val clean = finish(run(c02, started(c02), *Field.demo(c02).toTypedArray()))
        assertEquals(Phase.DEBRIEF, clean.phase); assertEquals(100, Engine.score(c02, clean))
        val compared = run(c02, log(c02, started(c02), "upper_east", "lower_west"), Intent.FieldRecord)
        val slip = finish(run(c02, compared, Intent.FieldInterpret("NO_DIFFERENCE"), Intent.FieldInterpret("NO_DIFFERENCE"), answer02))
        assertEquals(Phase.DEBRIEF, slip.phase); assertEquals(99, Engine.score(c02, slip))
        // Replay clears the bench, including the interpretation state.
        val replay = run(c02, slip, Intent.Replay)
        assertTrue(replay.fieldGated && replay.fieldWrong.isEmpty() && !replay.fieldAsk && replay.fieldSetting.isEmpty())
    }

    @Test fun selectedGroupReadingsAndPendingQuestionSurviveRelaunch() {
        val mid = run(c02, log(c02, started(c02), "upper_east", "lower_east"), Intent.FieldRecord, Intent.FieldInterpret("INVERTER_CAP"), Intent.FieldAdjust("lower_west"))
        val mid16 = run(c16, log(c16, started(c16), "t1130", "t1310"), Intent.FieldAdjust("t1510"))
        val back = SnapshotCodec.decode(SnapshotCodec.encode(SavedProgress("C02", mapOf("C02" to mid, "C16" to mid16))))!!
        val s = back.states.getValue("C02")
        assertEquals(mid, s)
        assertEquals(listOf("lower_west"), Field.setting(c02, s))
        assertEquals(listOf("upper_east", "lower_east"), s.fieldSamples)
        assertTrue(s.fieldAsk); assertEquals(listOf("INVERTER_CAP"), s.fieldWrong)
        assertTrue("LOCAL_SHADE" in run(c02, s, answer02).fieldClues)
        assertEquals(listOf("t1510"), Field.setting(c16, back.states.getValue("C16")))
        assertEquals(listOf("t1130", "t1310"), back.states.getValue("C16").fieldSamples)
    }

    @Test fun legacySavesKeepTheirEvidence() {
        // Written before the frame existed: no fieldGated flag, the thermal shade clue already noted, plus a finished run.
        val json = """{"version":2,"activeCaseId":"C02","cases":{
            "C02":{"phase":"INSPECT","observations":["weather_multimeter","pv_multimeter","pv_thermal"],"bestScore":88},
            "C16":{"phase":"INSPECT","fieldGated":true,"fieldClues":["CEILING_FLAT"],"fieldRecord":"Recorded earlier.","observations":["inverter_multimeter","inverter_thermal"]}}}"""
        val back = SnapshotCodec.decode(json)!!
        val s02 = back.states.getValue("C02")
        assertFalse(s02.fieldGated); assertFalse(s02.fieldAsk); assertTrue(s02.fieldWrong.isEmpty())
        assertTrue(Engine.missingRequired(c02, s02).isEmpty())
        assertEquals(25, Engine.scoreBreakdown(c02, s02).evidence)
        // On an ungated save the shade step stays a one-tap reading.
        val early = Guide.next(c02, s02.copy(observations = listOf("weather_multimeter", "pv_multimeter")))!!
        assertEquals("LOCAL_SHADE", early.clue); assertFalse(early.field)
        val done = run(c02, s02, correct(c02), Intent.ConfirmResolution, *required(c02), Intent.RunVerification)
        assertEquals(Phase.DEBRIEF, done.phase); assertEquals(100, done.bestScore)
        // A C16 clue recorded before interpretations existed stays recorded.
        val s16 = back.states.getValue("C16")
        assertTrue(Engine.missingRequired(c16, s16).isEmpty())
        assertEquals(Phase.DIAGNOSED, run(c16, s16, correct(c16)).phase)
    }

    @Test fun c16NeedsAValidatedInterpretation() {
        val f = c16.field!!
        assertEquals(1, f.interpretations.count { it.correct })
        // Readings that cannot show a ceiling are not interpretable.
        val weak = log(c16, started(c16), "t0900", "t1510")
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), Engine.reduce(c16, weak, Intent.FieldRecord).outcome)
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), Engine.reduce(c16, weak, Intent.FieldInterpret("FIXED_CEILING")).outcome)
        val ok = run(c16, log(c16, started(c16), "t1130", "t1310", "t1510"), Intent.FieldRecord)
        assertTrue(ok.fieldAsk); assertTrue(ok.fieldClues.isEmpty())
        val miss = Engine.reduce(c16, ok, Intent.FieldInterpret("FOLLOWS_LIGHT"))
        assertEquals(Outcome.Rejected(Reject.MISREAD), miss.outcome); assertTrue(miss.state.fieldClues.isEmpty())
        val rec = run(c16, miss.state, Intent.FieldInterpret("FIXED_CEILING"))
        assertEquals(listOf("CEILING_FLAT"), rec.fieldClues)
        // Bench failure feedback before recording no longer names the cause.
        val capped = Engine.reduce(c16, log(c16, started(c16), "t1130", "t1310"), Intent.FieldRecord).state.feedback
        val none = Engine.reduce(c16, log(c16, started(c16), "t0900", "t1030"), Intent.FieldRecord).state.feedback
        for (t in listOf(capped, none)) assertFalse(t, t.contains("limit") || t.contains("clipping") || t.contains("follows the light"))
    }

    @Test fun dailyRotationAndQuestionsAreUnchangedByTheFrame() {
        // The same content without the C02 bench is what the Daily rotation was fixed against.
        val before = cases.map { if (it.id == "C02") it.copy(field = null) else it }
        assertEquals(Drill.toolSteps(before.first { it.id == "C02" }), Drill.toolSteps(c02))
        assertEquals(Drill.catalog(before).map { it.id }, Drill.catalog(cases).map { it.id })
        assertEquals(Drill.rotation(Drill.catalog(before)).map { it.id }, Drill.rotation(Drill.catalog(cases)).map { it.id })
        for (day in 19_000L until 19_120L) for (tier in 0..3) {
            assertEquals("day $day tier $tier", Drill.forDay(day, before, tier), Drill.forDay(day, cases, tier))
        }
        for (day in 19_000L until 19_060L) assertEquals("legacy $day", Drill.legacyForDay(day, before), Drill.legacyForDay(day, cases))
        // C02's targets keep their one-tap tool rounds in the Daily job.
        assertEquals(Guide.steps(c02).map { it.clue }, Drill.toolSteps(c02).map { it.clue })
    }
}

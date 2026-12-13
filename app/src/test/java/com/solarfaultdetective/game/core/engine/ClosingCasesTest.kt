package com.solarfaultdetective.game.core.engine

import com.solarfaultdetective.game.core.data.SavedProgress
import com.solarfaultdetective.game.core.data.ScenarioLoader
import com.solarfaultdetective.game.core.data.SnapshotCodec
import com.solarfaultdetective.game.feature.mission.readoutItems
import org.junit.Assert.*
import org.junit.Test

/** C10 The Hidden Shade, C11 Conflicting Readings and C12 The Double Clue through the real bundled JSON. */
class ClosingCasesTest {
    private val c10 = loadCase("c10_the_hidden_shade.json")
    private val c11 = loadCase("c11_conflicting_readings.json")
    private val c12 = loadCase("c12_the_double_clue.json")
    private val c02 = loadCase("c02_the_shaded_roof.json")
    private val c03 = loadLegacyCase("c03_battery_not_charging.json")
    private val c04 = loadCase("c04_sensor_gone_silent.json")
    private val all = listOf(c10, c11, c12)

    private fun run(c: CaseDef, s: MissionState, vararg i: Intent) = i.fold(s) { st, intent -> Engine.reduce(c, st, intent).state }
    private fun started(c: CaseDef) = run(c, MissionState(), Intent.Start)

    private val facts = mapOf(
        // C10's recurring dip and C11's source offset are earned on their benches on fresh runs.
        "C10" to arrayOf(Intent.Inspect("weather", "multimeter"), Intent.Inspect("pv", "thermal"), *Field.demo(c10).toTypedArray()),
        "C11" to arrayOf(Intent.Inspect("gateway", "multimeter"), Intent.Inspect("meter", "clamp"), *Field.demo(c11).toTypedArray()),
        "C12" to arrayOf(Intent.Inspect("pv", "multimeter"), Intent.Inspect("pv", "thermal"), Intent.Inspect("inverter", "clamp"), *Field.demo(c12).toTypedArray()),
    )
    private fun withFacts(c: CaseDef) = run(c, started(c), *facts.getValue(c.id))
    private fun correct(c: CaseDef) = c.hypotheses.first { it.correct }.id
    private fun diagnosed(c: CaseDef) = run(c, withFacts(c), Intent.SubmitHypothesis(correct(c)))
    private fun safe(c: CaseDef) = run(c, diagnosed(c), Intent.EnterSafeState)
    private val repairId = mapOf("C11" to "RECALIBRATE_SOURCE", "C12" to "REPLACE_PATH")
    private fun repaired(c: CaseDef) = if (c.isService) run(c, safe(c), Intent.Repair(repairId.getValue(c.id))) else run(c, diagnosed(c), Intent.ConfirmResolution)
    private fun required(c: CaseDef) = c.checks.filter { it.role == CheckRole.REQUIRED }.map { Intent.ToggleCheck(it.id) }.toTypedArray()
    private fun solved(c: CaseDef) = run(c, repaired(c), *required(c), Intent.RunVerification)
    private fun reading(s: MissionState, label: String) = s.verification!!.readings.first { it.label == label }
    private fun toRepaired(c: CaseDef) = run(c, repaired(c), *required(c))

    @Test fun contentIsCompleteTokenFreeAndAnchored() {
        for (c in all) {
            assertEquals(1, c.hypotheses.count { it.correct }); assertTrue(c.hypotheses.count { !it.correct } >= 3)
            assertEquals(c.requiredClues.toSet(), c.requiredClues.filter { r -> c.observations.any { it.clue == r } }.toSet())
            assertEquals(c.requiredClues.toSet(), Guide.steps(c).map { it.clue }.toSet())
            assertTrue(c.checks.count { it.role == CheckRole.REQUIRED } >= 2)
            assertTrue(c.checks.first { it.role == CheckRole.WEAK }.why.isNotBlank())
            assertTrue(c.readout.isNotEmpty())
            assertTrue(c.hotspots.all { h -> c.tools.all { t -> c.observations.any { it.hotspot == h.id && it.tool == t.id } } })
            val texts = c.observations.map { it.text } + c.hypotheses.map { it.feedback } + c.briefing + c.debrief + c.guide.map { it.meaning } +
                c.repairs.flatMap { listOf(it.appliedText, it.wrongText) } + c.safeStateText + listOfNotNull(c.confirm?.resultText)
            for (t in texts) assertFalse("token left in ${c.id}: $t", Engine.render(c, t).contains('{'))
        }
        assertTrue(c10.resolution == Resolution.CONTEXT && c10.repairs.isEmpty() && c10.confirm != null)
        for (c in listOf(c11, c12)) { assertTrue(c.isService); assertTrue(c.repairs.size >= 2); assertTrue(c.safeStateText.isNotBlank()); assertNull(c.confirm) }
        assertEquals("scene_house_chimney_shade", c10.scene); assertEquals("scene_utility_bay", c11.scene); assertEquals("scene_house_partial_shade", c12.scene)
        assertEquals(listOf("c10_the_hidden_shade.json", "c11_conflicting_readings.json", "c12_the_double_clue.json"),
            ScenarioLoader.FILES.dropLast(6).takeLast(3).map { it.substringAfterLast('/') })
    }

    @Test fun evidenceGateDuplicatesAndEquivalentTools() {
        for (c in all) {
            assertEquals(Outcome.Rejected(Reject.EVIDENCE_REQUIRED), Engine.reduce(c, started(c), Intent.SubmitHypothesis(correct(c))).outcome)
            val partial = run(c, started(c), *facts.getValue(c.id).take(c.requiredClues.size - 1).toTypedArray())
            assertEquals(Outcome.Rejected(Reject.EVIDENCE_REQUIRED), Engine.reduce(c, partial, Intent.SubmitHypothesis(correct(c))).outcome)
            val one = facts.getValue(c.id).take(1).toTypedArray()
            val dup = run(c, started(c), *one, *one)
            assertEquals(1, dup.observations.size); assertEquals(1, dup.duplicateTaps)
            assertEquals(Outcome.Rejected(Reject.UNKNOWN_ID), Engine.reduce(c, started(c), Intent.Inspect("nowhere", "log")).outcome)
        }
        assertEquals(setOf("LIGHT_STEADY"), Engine.cluesFound(c10, run(c10, started(c10), Intent.Inspect("weather", "multimeter"), Intent.Inspect("weather", "log"))))
        assertEquals(setOf("LOCAL_CORROBORATED"), Engine.cluesFound(c11, run(c11, started(c11), Intent.Inspect("meter", "clamp"), Intent.Inspect("inverter", "clamp"))))
        assertEquals(setOf("LOCAL_SHADE"), Engine.cluesFound(c12, run(c12, started(c12), Intent.Inspect("pv", "thermal"), Intent.Inspect("pv", "diagram"))))
    }

    @Test fun wrongSingleCauseGuessesGetLogicalFeedbackAndRecover() {
        for (c in all) {
            var s = withFacts(c)
            for (h in c.hypotheses.filter { !it.correct }) {
                val step = Engine.reduce(c, s, Intent.SubmitHypothesis(h.id))
                assertEquals(Outcome.Accepted, step.outcome); assertEquals(Phase.INSPECT, step.state.phase)
                assertTrue(step.state.feedback.isNotBlank() && !step.state.feedback.contains('{'))
                s = step.state
            }
            assertEquals(Phase.DIAGNOSED, run(c, s, Intent.SubmitHypothesis(correct(c))).phase)
        }
        val shadeOnly = Engine.reduce(c12, withFacts(c12), Intent.SubmitHypothesis("SHADE_ONLY")).state.feedback
        assertTrue(shadeOnly.contains("300 W is spare") && shadeOnly.contains("not why the battery"))
        val pathOnly = Engine.reduce(c12, withFacts(c12), Intent.SubmitHypothesis("PATH_ONLY")).state.feedback
        assertTrue(pathOnly.contains("0.9 kW") && pathOnly.contains("3.2 kW"))
        assertTrue(Engine.reduce(c11, withFacts(c11), Intent.SubmitHypothesis("STALE_FEED")).state.feedback.contains("under 1 min"))
    }

    // ---- C10 ------------------------------------------------------------------------------------

    @Test fun hiddenShadeTraceOpensWithTheHistoryClueAndFlagsTheRecurringDip() {
        assertTrue(Sim.traceRows(c10, started(c10)).isEmpty())
        assertTrue(Sim.traceRows(c10, run(c10, started(c10), Intent.Inspect("weather", "multimeter"))).isEmpty())
        // On a fresh run the one-tap history reading no longer opens it; the recorded timeline comparison does.
        assertTrue(Sim.traceRows(c10, run(c10, started(c10), Intent.Inspect("inverter", "log"))).isEmpty())
        val s = run(c10, started(c10), *Field.demo(c10).toTypedArray())
        val rows = Sim.traceRows(c10, s)
        assertEquals(7, rows.size)
        assertEquals(listOf("Mon 12:15", "Tue 12:15", "Now · 12:15"), rows.filter { it.low }.map { it.label })
        assertTrue(rows.last().current && rows.dropLast(1).none { it.current })
        assertEquals(Dip("12:15", 3, 760, 815), Sim.faulted(c10).recurringDip())
        // Light stays within a narrow band while output swings: the shadow is local, not weather.
        assertTrue(rows.maxOf { it.lightWm2 } - rows.minOf { it.lightWm2 } <= 60)
        val t = Engine.telemetry(c10, s)
        assertEquals(810, t.lightWm2); assertEquals(1700, t.pvPowerW); assertEquals(1100, t.batteryChargeW)
    }

    @Test fun hiddenShadeVerificationMeasuresPatternAndMatchedLightReference() {
        val d = diagnosed(c10)
        assertEquals(Outcome.Rejected(Reject.NOT_APPLICABLE), Engine.reduce(c10, d, Intent.EnterSafeState).outcome)
        assertEquals(Outcome.Rejected(Reject.NOT_APPLICABLE), Engine.reduce(c10, d, Intent.Repair("REPLACE_PATH")).outcome)
        val s = solved(c10)
        assertEquals(Phase.DEBRIEF, s.phase); assertTrue(s.verification!!.passed); assertEquals(100, s.bestScore)
        assertEquals("Low at 12:15 on 3 days · light 760–815 W/m²", reading(s, "Output pattern over time").before)
        assertEquals("13:40: 3000 W at 810 W/m² (normal for the light)", reading(s, "Output pattern over time").after)
        assertEquals("1700 W at 810 W/m² · 12:15", reading(s, "Solar output").before)
        assertEquals("3000 W at 810 W/m² · 13:40", reading(s, "Solar output").after)
        assertEquals("810 W/m²", reading(s, "Light reference").before)
        assertTrue(reading(s, "Light reference").after.contains("same reference"))
        val t = Engine.telemetry(c10, s)
        assertEquals(3000, t.pvPowerW); assertEquals(2400, t.batteryChargeW); assertEquals(810, t.lightWm2)
        assertFalse(Sim.traceRows(c10, s).last().low)
        assertEquals("scene_house_chimney_clear", c10.afterScene)
    }

    @Test fun hiddenShadeProofFailsWithoutTheDipTheClearWindowOrTheMatchedLight() {
        // Each variant changes only the model; the run reaches verification the normal way (bench evidence on the real case).
        fun fails(c: CaseDef) = Engine.reduce(c, toRepaired(c10), Intent.RunVerification).outcome == Outcome.Rejected(Reject.VERIFICATION_FAILED)
        val oneOff = c10.copy(sim = c10.sim.copy(trace = c10.sim.trace.filterNot { it.label.endsWith("12:15") }))
        assertTrue(fails(oneOff)) // a single low sample is C02's point-in-time shade, not a recurring pattern
        assertTrue(fails(c10.copy(sim = c10.sim.copy(afterPvPowerW = 1400))))
        assertTrue(fails(c10.copy(sim = c10.sim.copy(afterIrradianceWm2 = 400))))
        val weather = c10.copy(sim = c10.sim.copy(trace = c10.sim.trace.map { if (it.label == "Tue 10:30") it.copy(lightWm2 = 300) else it }))
        assertNull(Sim.faulted(weather).recurringDip()) // light that swings is not a steady reference
        assertEquals(Phase.REPAIRED, run(oneOff, toRepaired(c10), Intent.RunVerification).phase)
    }

    // ---- C11 ------------------------------------------------------------------------------------

    @Test fun conflictingReadingsShowAFreshFeedThatDisagreesWithACorroboratedLocalValue() {
        val t = Engine.telemetry(c11, started(c11))
        assertEquals("under 1 min", t.feedAgeText); assertEquals(3000, t.gatewayLoadW); assertEquals(1500, t.loadW)
        assertEquals("NORMAL", t.inverterStatus); assertEquals("GW_SOURCE_SCALE", Sim.faulted(c11).eventCode)
        // The local value is the one the rest of the house backs up: solar - battery charge = load.
        assertEquals(t.pvPowerW - t.batteryChargeW, t.loadW)
        assertEquals(mapOf("Dashboard feed" to "3.0 kW", "Local meter" to "1.5 kW", "Feed age" to "under 1 min"),
            readoutItems(c11.readout, t).associate { it.label to it.value })
    }

    @Test fun conflictingReadingsRequireSafeStateAndTheMatchingSymbolicToken() {
        assertEquals(Outcome.Rejected(Reject.WRONG_PHASE), Engine.reduce(c11, withFacts(c11), Intent.EnterSafeState).outcome)
        assertEquals(Outcome.Rejected(Reject.SAFETY_GATE), Engine.reduce(c11, diagnosed(c11), Intent.Repair("RECALIBRATE_SOURCE")).outcome)
        assertEquals(Outcome.Rejected(Reject.NOT_APPLICABLE), Engine.reduce(c11, diagnosed(c11), Intent.ConfirmResolution).outcome)
        val s = safe(c11)
        assertEquals("LOCKOUT", Engine.telemetry(c11, s).inverterStatus)
        assertEquals(Outcome.Rejected(Reject.UNKNOWN_ID), Engine.reduce(c11, s, Intent.Repair("NOPE")).outcome)
        for (wrong in listOf("REFRESH_FEED", "RESET_LOCAL_METER")) {
            val step = Engine.reduce(c11, s, Intent.Repair(wrong))
            assertEquals(Outcome.Rejected(Reject.REPAIR_MISMATCH), step.outcome); assertEquals(Phase.SAFE, step.state.phase)
            assertTrue(step.state.feedback.isNotBlank() && !step.state.feedback.contains('{'))
        }
        assertEquals(Engine.telemetry(c11, s).gatewayLoadW, 3000) // nothing changed
        val twice = run(c11, s, Intent.Repair("REFRESH_FEED"), Intent.Repair("REFRESH_FEED"))
        assertEquals(1, twice.wrongRepairs.size)
        assertEquals(Phase.REPAIRED, Engine.reduce(c11, s, Intent.Repair("RECALIBRATE_SOURCE")).state.phase)
        assertEquals(Outcome.Rejected(Reject.WRONG_PHASE), Engine.reduce(c11, repaired(c11), Intent.EnterSafeState).outcome)
    }

    @Test fun conflictingReadingsVerifyAgreementAtTwoLoadsNotOneMatch() {
        assertEquals(Outcome.Rejected(Reject.VERIFICATION_INCOMPLETE), Engine.reduce(c11, run(c11, repaired(c11), Intent.ToggleCheck("FEED_AGE")), Intent.RunVerification).outcome)
        val s = solved(c11)
        assertEquals(Phase.DEBRIEF, s.phase); assertTrue(s.verification!!.passed); assertEquals(100, s.bestScore)
        val levels = reading(s, "Dashboard vs local at two loads")
        assertEquals("1500 W local → 3000 W dashboard · 3200 W local → 6400 W dashboard", levels.before)
        assertEquals("1500 W local → 1500 W dashboard · 3200 W local → 3200 W dashboard", levels.after)
        assertEquals("×2 the local meter", reading(s, "Feed scale").before); assertEquals("×1 the local meter", reading(s, "Feed scale").after)
        val t = Engine.telemetry(c11, s)
        assertEquals(1500, t.gatewayLoadW); assertEquals(1500, t.loadW); assertEquals("under 1 min", t.feedAgeText)
        // A single lucky match (both samples at the same load) is not accepted.
        val oneLevel = c11.copy(sim = c11.sim.copy(afterLoadW = -1))
        assertFalse(Sim.reading(oneLevel, oneLevel.checks.first { it.id == Sim.LEVELS_AGREE }).ok)
        assertEquals(Outcome.Rejected(Reject.VERIFICATION_FAILED), Engine.reduce(oneLevel, toRepaired(oneLevel), Intent.RunVerification).outcome)
        // No source offset, nothing to prove.
        val clean = c11.copy(sim = c11.sim.copy(sensorScalePercent = 0))
        assertFalse(Sim.reading(clean, clean.checks.first { it.id == Sim.SOURCE_OFFSET }).ok)
        // The fresh-feed age check is weak: it reads fresh before and after.
        assertEquals("under 1 min", Sim.reading(c11, c11.checks.first { it.id == Sim.FEED_AGE }).before)
    }

    // ---- C12 ------------------------------------------------------------------------------------

    @Test fun doubleClueExposesIndependentEffects() {
        val t0 = Engine.telemetry(c12, started(c12))
        assertEquals(900, t0.pvPowerW); assertEquals(0, t0.batteryChargeW)
        val pathOnly = SimView(c12.sim, faultActive = false, lockout = false, minutes = 0)
        val clearOnly = SimView(c12.sim, faultActive = true, lockout = false, minutes = 0, after = true)
        val both = Sim.afterWindow(c12)
        assertEquals(900, pathOnly.pvPowerW); assertEquals(300, pathOnly.chargeW) // some charge returns while shade persists
        assertEquals(3200, clearOnly.pvPowerW); assertEquals(0, clearOnly.chargeW) // more sun alone does not fix the path
        assertEquals(3200, both.pvPowerW); assertEquals(2600, both.chargeW)
        assertEquals(setOf("VIRTUAL_BATT_PATH_OPEN"), setOf(Sim.faulted(c12).eventCode))
    }

    @Test fun doubleClueNeedsTheSafeGateAndTheRightRepairThenVerifiesBothRecoveries() {
        assertEquals(Outcome.Rejected(Reject.SAFETY_GATE), Engine.reduce(c12, diagnosed(c12), Intent.Repair("REPLACE_PATH")).outcome)
        val s0 = safe(c12)
        val wrong = Engine.reduce(c12, s0, Intent.Repair("CLEAR_HOLD"))
        assertEquals(Outcome.Rejected(Reject.REPAIR_MISMATCH), wrong.outcome); assertEquals(Phase.SAFE, wrong.state.phase)
        val fixed = run(c12, s0, Intent.Repair("REPLACE_PATH"))
        assertTrue(fixed.feedback.contains("300 W"))
        // Before the window runs the model stays locked out; verification is still required.
        assertEquals(Phase.REPAIRED, fixed.phase); assertEquals(0, Engine.telemetry(c12, fixed).batteryChargeW)
        val partial = run(c12, fixed, Intent.ToggleCheck(Sim.CHARGE_POWER), Intent.ToggleCheck(Sim.PV_COMPARE))
        assertEquals(Outcome.Rejected(Reject.VERIFICATION_INCOMPLETE), Engine.reduce(c12, partial, Intent.RunVerification).outcome)
        val s = solved(c12)
        assertEquals(Phase.DEBRIEF, s.phase); assertTrue(s.verification!!.passed); assertEquals(100, s.bestScore)
        assertEquals("0 W", reading(s, "Charge power").before); assertEquals("2600 W", reading(s, "Charge power").after)
        assertEquals("900 W at 820 W/m² · 12:15", reading(s, "Solar output").before)
        assertEquals("3200 W at 820 W/m² · 12:35", reading(s, "Solar output").after)
        val iso = reading(s, "Each change on its own")
        assertEquals("Path fix only: 900 W solar, 300 W charge · Clear window only: 3200 W solar, 0 W charge", iso.before)
        assertEquals("Both: 3200 W solar, 2600 W charge", iso.after); assertTrue(iso.ok)
        val t = Engine.telemetry(c12, s)
        assertEquals(3200, t.pvPowerW); assertEquals(2600, t.batteryChargeW); assertEquals("NORMAL", t.inverterStatus)
        assertEquals(53.23, t.socPercent, 0.05)
    }

    @Test fun doubleClueProofFailsWhenAnImprovementAloneAccountsForBothSymptoms() {
        fun fails(c: CaseDef) = Engine.reduce(c, toRepaired(c), Intent.RunVerification).outcome == Outcome.Rejected(Reject.VERIFICATION_FAILED)
        // The shade never lifts: only the path improved.
        val shaded = c12.copy(sim = c12.sim.copy(afterPvPowerW = 900))
        assertFalse(Sim.reading(shaded, shaded.checks.first { it.id == Sim.ISOLATED_EFFECTS }).ok)
        assertTrue(fails(shaded))
        // A case with no path fault: the clear window alone would do everything, so the isolated check cannot pass.
        val noPath = c12.copy(sim = c12.sim.copy(fault = FaultKind.NONE))
        assertFalse(Sim.reading(noPath, noPath.checks.first { it.id == Sim.ISOLATED_EFFECTS }).ok)
    }

    // ---- shared behaviour -------------------------------------------------------------------------

    @Test fun idempotencyReplayAndBestScore() {
        for (c in all) {
            val done = solved(c)
            for (i in listOf(Intent.RunVerification, Intent.ConfirmResolution, Intent.EnterSafeState, Intent.Start))
                assertEquals(Outcome.Rejected(if (i == Intent.EnterSafeState && !c.isService) Reject.NOT_APPLICABLE else if (i == Intent.ConfirmResolution && c.isService) Reject.NOT_APPLICABLE else Reject.WRONG_PHASE),
                    Engine.reduce(c, done, i).outcome)
            assertEquals(done.bestScore, Engine.reduce(c, done, Intent.RunVerification).state.bestScore)
            val replay = run(c, done, Intent.Replay)
            assertEquals(Phase.INSPECT, replay.phase); assertEquals(100, replay.bestScore); assertTrue(replay.observations.isEmpty())
            assertEquals(c.sim.pvPowerW, Engine.telemetry(c, replay).pvPowerW); assertTrue(Sim.traceRows(c, replay).isEmpty())
            assertEquals(Phase.BRIEFING, run(c, done, Intent.ReturnHome).phase)
        }
    }

    @Test fun wrongGuessesAndWrongRepairsCostEfficiencyConsistently() {
        for (c in all) {
            val wrong = c.hypotheses.first { !it.correct }.id
            val base = run(c, withFacts(c), Intent.SubmitHypothesis(wrong), Intent.SubmitHypothesis(wrong), Intent.SubmitHypothesis(correct(c)))
            val s = if (c.isService) run(c, base, Intent.EnterSafeState, Intent.Repair(c.repairs.first { it.id != repairId[c.id] }.id), Intent.Repair(repairId.getValue(c.id)), *required(c), Intent.RunVerification)
            else run(c, base, Intent.ConfirmResolution, *required(c), Intent.RunVerification)
            assertEquals(Phase.DEBRIEF, s.phase); assertEquals(1, s.wrongGuesses.size)
            assertTrue(Engine.score(c, s) in 90..99)
        }
    }

    @Test fun snapshotsResumeEveryPhaseAndKeepEarlierCases() {
        val progress = SavedProgress("C12", mapOf(
            "C02" to started(c02), "C03" to started(c03), "C04" to started(c04),
            "C10" to run(c10, diagnosed(c10), Intent.ConfirmResolution, Intent.ToggleCheck(Sim.TRACE_PATTERN)),
            "C11" to safe(c11), "C12" to run(c12, repaired(c12), Intent.ToggleCheck(Sim.ISOLATED_EFFECTS)),
        ))
        val back = SnapshotCodec.decode(SnapshotCodec.encode(progress))!!
        assertEquals(progress, back)
        assertEquals(Phase.SAFE, back.states.getValue("C11").phase)
        val c12State = back.states.getValue("C12")
        assertEquals(listOf(Sim.ISOLATED_EFFECTS), c12State.selectedChecks)
        assertEquals(Phase.DEBRIEF, run(c12, c12State, Intent.ToggleCheck(Sim.CHARGE_POWER), Intent.ToggleCheck(Sim.PV_COMPARE), Intent.RunVerification).phase)
        assertEquals(Phase.DEBRIEF, run(c11, run(c11, back.states.getValue("C11"), Intent.Repair("RECALIBRATE_SOURCE")), *required(c11), Intent.RunVerification).phase)
        // The trace stays gated on evidence after resume.
        assertEquals(7, Sim.traceRows(c10, run(c10, back.states.getValue("C10"))).size)
        val done = SavedProgress("C11", mapOf("C11" to solved(c11), "C12" to solved(c12), "C10" to solved(c10)))
        assertEquals(done, SnapshotCodec.decode(SnapshotCodec.encode(done)))
    }

    @Test fun legacyCasesAreUnchangedByTheNewModel() {
        val evidence = arrayOf(Intent.Inspect("pv", "multimeter"), Intent.Inspect("battery", "multimeter"), Intent.Inspect("inverter", "log"))
        val s = run(c03, started(c03), *evidence, Intent.SubmitHypothesis("BATT_PATH_INTERRUPTED"), Intent.EnterSafeState, Intent.Repair("REPLACE_PATH"),
            Intent.ToggleCheck(Sim.CHARGE_POWER), Intent.ToggleCheck(Sim.SOC_TREND), Intent.RunVerification)
        assertEquals(100, s.bestScore); assertEquals(1700, Engine.telemetry(c03, s).batteryChargeW)
        assertEquals(-1, Engine.telemetry(c03, started(c03)).gatewayLoadW)
        assertFalse(Sim.sampleShown(c03, s)) // a repair case without the clear flag keeps its own scene and sample
        // C04's stale feed still reads old, not biased.
        val t = Engine.telemetry(c04, started(c04))
        assertEquals("3 h 15 min", t.feedAgeText); assertEquals(450, t.gatewayLoadW); assertEquals("GW_SAMPLE_STALE", Sim.faulted(c04).eventCode)
        // C02's point-in-time shade has no trace and no recurring dip.
        assertTrue(Sim.traceRows(c02, started(c02)).isEmpty()); assertNull(Sim.faulted(c02).recurringDip())
        // Old saves without any of the new fields still decode.
        val legacy = """{"version":2,"activeCaseId":"C03","cases":{"C03":{"phase":"INSPECT","observations":["pv_multimeter"]}}}"""
        assertEquals(Phase.INSPECT, SnapshotCodec.decode(legacy)!!.states.getValue("C03").phase)
    }

    @Test fun readoutFollowsTheSharedSimulation() {
        fun items(c: CaseDef, s: MissionState) = readoutItems(c.readout, Engine.telemetry(c, s)).associate { it.label to it.value }
        assertEquals(mapOf("Light" to "810 W/m²", "Solar" to "1.7 kW", "Battery charging" to "1100 W"), items(c10, started(c10)))
        assertEquals("3.0 kW", items(c10, solved(c10))["Solar"])
        assertEquals(mapOf("Solar" to "0.9 kW", "Spare solar" to "0.3 kW", "Battery flow" to "0 W"), items(c12, started(c12)))
        assertEquals("2600 W", items(c12, solved(c12))["Battery charging"])
    }
}

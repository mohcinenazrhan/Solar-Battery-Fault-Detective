package com.solarfaultdetective.game.core.engine

import com.solarfaultdetective.game.core.data.ScenarioLoader
import org.junit.Assert.*
import org.junit.Test

/** C01 / C02 (observation outcomes, no repair) against the real bundled JSON, plus the C03 regression. */
class ObservationCasesTest {
    private val c01 = loadLegacyCase("c01_no_sun_no_solar.json")
    private val c02 = loadCase("c02_the_shaded_roof.json")
    private val c03 = loadLegacyCase("c03_battery_not_charging.json")

    private fun run(c: CaseDef, s: MissionState, vararg i: Intent) = i.fold(s) { st, intent -> Engine.reduce(c, st, intent).state }
    private fun started(c: CaseDef) = run(c, MissionState(), Intent.Start)

    private val facts = mapOf(
        "C01" to arrayOf(Intent.Inspect("weather", "multimeter"), Intent.Inspect("inverter", "log")),
        // C02's shade clue comes from the inspection frame on fresh runs (see ShadeFrameTest).
        "C02" to arrayOf(Intent.Inspect("weather", "multimeter"), Intent.Inspect("pv", "multimeter"), *Field.demo(c02).toTypedArray()),
    )
    private fun withFacts(c: CaseDef) = run(c, started(c), *facts.getValue(c.id))
    private fun correct(c: CaseDef) = c.hypotheses.first { it.correct }.id
    private fun diagnosed(c: CaseDef) = run(c, withFacts(c), Intent.SubmitHypothesis(correct(c)))
    private fun confirmed(c: CaseDef) = run(c, diagnosed(c), Intent.ConfirmResolution)
    private fun solved(c: CaseDef): MissionState {
        val ids = c.checks.filter { it.role == CheckRole.REQUIRED }.map { Intent.ToggleCheck(it.id) }
        return run(c, confirmed(c), *ids.toTypedArray(), Intent.RunVerification)
    }
    private val both = listOf(c01, c02)

    // ---- bundled content ----------------------------------------------------------------------

    @Test fun bundledFilesLoadInOrderWithC01FirstAndUniqueIds() {
        val cases = ScenarioLoader.FILES.map { loadCase(it.removePrefix("content/")) }
        assertEquals(listOf("C01", "C02", "C03", "C03B", "C04", "C05", "C06", "C07", "C08", "C09", "C10", "C11", "C12", "C13", "C14", "C15", "C16", "C17", "C18", "C19", "C20", "C21"), cases.map { it.id })
        assertEquals(cases.size, cases.map { it.id }.toSet().size) // existing saved ids unchanged
    }

    @Test fun authoredContentIsComplete() {
        for (c in both) {
            assertEquals(1, c.hypotheses.count { it.correct })
            assertTrue(c.hypotheses.size >= 4)
            assertTrue(c.repairs.isEmpty())
            assertNotNull(c.confirm)
            assertNotEquals(Resolution.SAFE_SERVICE, c.resolution)
            assertEquals(c.requiredClues.toSet(), c.requiredClues.filter { r -> c.observations.any { it.clue == r } }.toSet())
            // Distinct required, supporting and weak checks, with a reason for the weak one.
            assertTrue(c.checks.any { it.role == CheckRole.REQUIRED }); assertTrue(c.checks.any { it.role == CheckRole.SUPPORTING })
            assertTrue(c.checks.first { it.role == CheckRole.WEAK }.why.isNotBlank())
            for (o in c.observations) assertFalse("token left in ${o.id}", Engine.render(c, o.text).let { '{' in it })
            for (h in c.hypotheses) assertFalse(Engine.render(c, h.feedback).contains('{'))
            assertFalse(Engine.render(c, c.debrief).contains('{')); assertFalse(Engine.render(c, c.briefing).contains('{'))
            assertFalse(Engine.render(c, c.confirm!!.resultText).contains('{'))
            assertEquals(Guide.steps(c).size, c.guide.size)
            assertEquals(c.requiredClues.toSet(), Guide.steps(c).map { it.clue }.toSet().intersect(c.requiredClues.toSet()))
            val pos = c.hotspots.associate { it.id to (it.x to it.y) }
            assertEquals(0.71f to 0.18f, pos["weather"]); assertEquals(0.30f to 0.22f, pos["pv"])
            assertEquals(0.72f to 0.63f, pos["inverter"]); assertEquals(0.94f to 0.22f, pos["grid"])
            assertEquals(0.72f to 0.76f, pos["battery"])
        }
        assertEquals(2, c01.requiredClues.size); assertEquals(3, c02.requiredClues.size)
        assertEquals("scene_house_blue_hour", c01.scene); assertEquals("scene_house_partial_shade", c02.scene)
        assertEquals(SimCondition.NIGHT, c01.sim.condition); assertEquals(SimCondition.SHADE, c02.sim.condition)
        assertEquals(Resolution.EXPECTED, c01.resolution); assertEquals(Resolution.CONTEXT, c02.resolution)
    }

    // ---- accepted / rejected order ------------------------------------------------------------

    @Test fun factsAreRequiredBeforeDiagnosisAndDuplicateFactsDoNotCount() {
        for (c in both) {
            val none = Engine.reduce(c, started(c), Intent.SubmitHypothesis(correct(c)))
            assertEquals(Outcome.Rejected(Reject.EVIDENCE_REQUIRED), none.outcome)
        }
        // Two observations of the same fact (clock via multimeter, daylight log) are still one fact.
        val dup = run(c01, started(c01), Intent.Inspect("weather", "multimeter"), Intent.Inspect("weather", "log"))
        assertEquals(setOf("NIGHT_TIME"), Engine.cluesFound(c01, dup))
        assertEquals(Outcome.Rejected(Reject.EVIDENCE_REQUIRED), Engine.reduce(c01, dup, Intent.SubmitHypothesis("EXPECTED_NIGHT")).outcome)
        val again = run(c01, dup, Intent.Inspect("weather", "log"))
        assertEquals(1, again.duplicateTaps)
    }

    @Test fun wrongChoicesGetFeedbackAndRecover() {
        for (c in both) {
            var s = withFacts(c)
            for (h in c.hypotheses.filter { !it.correct }) {
                val step = Engine.reduce(c, s, Intent.SubmitHypothesis(h.id))
                assertEquals(Outcome.Accepted, step.outcome)
                assertEquals(Phase.INSPECT, step.state.phase)
                assertTrue(step.state.feedback.isNotBlank() && !step.state.feedback.contains('{'))
                s = step.state
            }
            assertEquals(c.hypotheses.count { !it.correct }, s.wrongGuesses.size)
            assertEquals(Phase.DIAGNOSED, run(c, s, Intent.SubmitHypothesis(correct(c))).phase)
        }
    }

    @Test fun confirmOnlyAfterCorrectDiagnosisThenVerificationOpens() {
        for (c in both) {
            for (early in listOf(started(c), withFacts(c), run(c, withFacts(c), Intent.SubmitHypothesis(c.hypotheses.first { !it.correct }.id)))) {
                val step = Engine.reduce(c, early, Intent.ConfirmResolution)
                assertEquals(Outcome.Rejected(Reject.WRONG_PHASE), step.outcome)
                assertEquals(early.phase, step.state.phase)
            }
            val s = confirmed(c)
            assertEquals(Phase.REPAIRED, s.phase) // existing verification phase; safe state and repair skipped
            assertEquals(0, s.sampleMinutes); assertNull(s.verification)
            assertEquals(Outcome.Rejected(Reject.WRONG_PHASE), Engine.reduce(c, s, Intent.ConfirmResolution).outcome)
            // Verification can start straight away.
            assertEquals(Outcome.Accepted, Engine.reduce(c, s, Intent.ToggleCheck(c.checks.first().id)).outcome)
        }
    }

    @Test fun safeStateAndRepairAreRejectedInEveryPhaseForObservationCases() {
        for (c in both) {
            val states = listOf(MissionState(), started(c), withFacts(c), diagnosed(c), confirmed(c), solved(c))
            for (s in states) {
                for (intent in listOf(Intent.EnterSafeState, Intent.Repair("REPLACE_PATH"), Intent.Repair("anything"))) {
                    val step = Engine.reduce(c, s, intent)
                    assertEquals(Outcome.Rejected(Reject.NOT_APPLICABLE), step.outcome)
                    assertEquals(s.phase, step.state.phase)
                    assertEquals(s.wrongRepairs, step.state.wrongRepairs)
                }
            }
        }
    }

    // ---- verification, before / after ---------------------------------------------------------

    @Test fun c01VerificationReadsRealNightVersusDaySample() {
        val s = solved(c01)
        assertEquals(Phase.DEBRIEF, s.phase)
        val v = s.verification!!
        assertTrue(v.passed)
        val pv = v.readings.first { it.label == "Solar output" }
        assertEquals("0 W at 0 W/m² · 02:10", pv.before); assertEquals("3100 W at 640 W/m² · 10:30", pv.after); assertTrue(pv.ok)
        val ev = v.readings.first { it.label == "Event status" }
        assertEquals("NO_ACTIVE_EVENT", ev.before); assertEquals("NO_ACTIVE_EVENT", ev.after)
        // Charge balance comes from the sample: the battery supplies the house at night, charges in daylight.
        val bal = Sim.reading(c01, c01.checks.first { it.id == Sim.CHARGE_BALANCE })
        assertEquals("-350 W (supplying house)", bal.before); assertTrue(bal.after.startsWith("+2750 W")); assertTrue(bal.ok)
        val t = Engine.telemetry(c01, s)
        assertEquals(3100, t.pvPowerW); assertEquals(2750, t.batteryChargeW); assertEquals("NORMAL", t.inverterStatus)
        assertEquals(64.0 + 2750 * 0.95 * 0.5 / 10000 * 100, t.socPercent, 1e-9)
        // Before the sample the HUD still shows the night.
        val night = Engine.telemetry(c01, confirmed(c01))
        assertEquals(0, night.pvPowerW); assertEquals("BATTERY MODE", night.inverterStatus); assertEquals(64.0, night.socPercent, 0.0)
    }

    @Test fun c02VerificationKeepsTheSameLightReference() {
        val s = solved(c02)
        val v = s.verification!!
        val light = v.readings.first { it.label == "Light reference" }
        assertEquals("820 W/m²", light.before); assertEquals("820 W/m² (same reference)", light.after); assertTrue(light.ok)
        val pv = v.readings.first { it.label == "Solar output" }
        assertEquals("900 W at 820 W/m² · 12:15", pv.before); assertEquals("3200 W at 820 W/m² · 12:35", pv.after)
        assertEquals(55.0 + 2600 * 0.95 * (20 / 60.0) / 10000 * 100, Engine.telemetry(c02, s).socPercent, 1e-9)
        assertTrue(Sim.sampleShown(c02, s)); assertFalse(Sim.sampleShown(c02, confirmed(c02)))
        // A changed reference would fail the check honestly.
        val moved = c02.copy(sim = c02.sim.copy(afterIrradianceWm2 = 400))
        assertFalse(Sim.reading(moved, moved.checks.first { it.id == Sim.LIGHT_REF }).ok)
    }

    @Test fun requiredChecksAreNeededAndWeakCheckDoesNotProve() {
        for (c in both) {
            val weak = c.checks.first { it.role == CheckRole.WEAK }
            val onlyWeak = run(c, confirmed(c), Intent.ToggleCheck(weak.id))
            val step = Engine.reduce(c, onlyWeak, Intent.RunVerification)
            assertEquals(Outcome.Rejected(Reject.VERIFICATION_INCOMPLETE), step.outcome)
            assertTrue(step.state.feedback.contains(weak.why))
            assertEquals(Phase.REPAIRED, step.state.phase)
            assertEquals(c.sim.sampleMinutes, step.state.sampleMinutes)
            // One required check alone is also insufficient.
            val one = c.checks.first { it.role == CheckRole.REQUIRED }
            val partial = run(c, confirmed(c), Intent.ToggleCheck(one.id))
            assertEquals(Outcome.Rejected(Reject.VERIFICATION_INCOMPLETE), Engine.reduce(c, partial, Intent.RunVerification).outcome)
            // Nothing selected runs nothing.
            val none = Engine.reduce(c, confirmed(c), Intent.RunVerification)
            assertEquals(Outcome.Rejected(Reject.VERIFICATION_INCOMPLETE), none.outcome); assertEquals(0, none.state.sampleMinutes)
        }
    }

    @Test fun observationScoreIsConsistentAndBestScoreKeptOnReplay() {
        for (c in both) {
            val s = solved(c)
            val sc = Engine.scoreBreakdown(c, s)
            assertEquals(35, sc.diagnosis); assertEquals(25, sc.evidence); assertEquals(20, sc.safety)
            assertEquals(15, sc.verification); assertEquals(5, sc.efficiency)
            assertEquals(100, s.bestScore)
            // Skipping the confirmation action is impossible, so the 20 points are only earned by it.
            assertEquals(0, Engine.scoreBreakdown(c, diagnosed(c)).safety)
            assertEquals(20, Engine.scoreBreakdown(c, confirmed(c)).safety)
            val replay = run(c, s, Intent.Replay)
            assertEquals(Phase.INSPECT, replay.phase); assertEquals(100, replay.bestScore)
            assertFalse(Sim.sampleShown(c, replay))
        }
    }

    @Test fun stateOfChargeIsBounded() {
        val full = c01.copy(sim = c01.sim.copy(socPercent = 99.0))
        assertEquals(100.0, Engine.telemetry(full, solved(full)).socPercent, 0.0)
        val flat = c01.copy(sim = c01.sim.copy(socPercent = 0.5, afterPvPowerW = -1, batteryCapacityWh = 100))
        assertTrue(Sim.at(flat, started(flat)).socPercent >= 0.0)
        assertTrue(Sim.afterWindow(flat).socPercent >= 0.0)
    }

    @Test fun neutralStateAndStatesStaySeparatePerCase() {
        // Each case keeps its own MissionState; progress in one never touches another.
        val a = solved(c01)
        val b = started(c02)
        assertEquals(Phase.DEBRIEF, a.phase); assertEquals(Phase.INSPECT, b.phase)
        assertTrue(b.observations.isEmpty() && b.bestScore == 0)
    }

    // ---- C03 regression -----------------------------------------------------------------------

    @Test fun c03KeepsServiceFlowDefaultsAndRejectsConfirm() {
        assertEquals(Resolution.SAFE_SERVICE, c03.resolution); assertTrue(c03.isService)
        assertNull(c03.confirm); assertEquals("", c03.scene); assertEquals(SimCondition.DAY, c03.sim.condition)
        assertEquals("C03 · Callout A", c03.label)
        val evidence = arrayOf(Intent.Inspect("pv", "multimeter"), Intent.Inspect("battery", "multimeter"), Intent.Inspect("inverter", "log"))
        val d = run(c03, started(c03), *evidence, Intent.SubmitHypothesis("BATT_PATH_INTERRUPTED"))
        assertEquals(Outcome.Rejected(Reject.NOT_APPLICABLE), Engine.reduce(c03, d, Intent.ConfirmResolution).outcome)
        assertEquals(Outcome.Rejected(Reject.SAFETY_GATE), Engine.reduce(c03, d, Intent.Repair("REPLACE_PATH")).outcome)
        val s = run(c03, d, Intent.EnterSafeState, Intent.Repair("REPLACE_PATH"), Intent.ToggleCheck(Sim.CHARGE_POWER), Intent.ToggleCheck(Sim.SOC_TREND), Intent.RunVerification)
        assertEquals(Phase.DEBRIEF, s.phase); assertEquals(100, s.bestScore)
        assertEquals(20, Engine.scoreBreakdown(c03, run(c03, d, Intent.EnterSafeState)).safety)
        val t = Engine.telemetry(c03, s)
        assertEquals(1700, t.batteryChargeW); assertEquals(12.0 + 1700 * 0.95 * 0.25 / 10000 * 100, t.socPercent, 1e-9)
        assertEquals("WARNING", Engine.telemetry(c03, started(c03)).inverterStatus)
    }
}

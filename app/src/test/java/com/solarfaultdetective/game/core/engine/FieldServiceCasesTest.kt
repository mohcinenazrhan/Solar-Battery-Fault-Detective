package com.solarfaultdetective.game.core.engine

import com.solarfaultdetective.game.core.data.ScenarioLoader
import org.junit.Assert.*
import org.junit.Test

/** Chapter 6 (C13-C15) golden sequences: wrong guess, evidence gate, safety gate, wrong repair, verification, misleading clues. */
class FieldServiceCasesTest {
    private val c13 = loadCase("c13_the_evening_drain.json")
    private val c14 = loadCase("c14_after_the_service_visit.json")
    private val c15 = loadCase("c15_the_hold_that_stayed.json")
    private val all = listOf(c13, c14, c15)

    private fun run(c: CaseDef, s: MissionState, vararg i: Intent) = i.fold(s) { st, intent -> Engine.reduce(c, st, intent).state }
    private fun started(c: CaseDef) = run(c, MissionState(), Intent.Start)
    private fun withFacts(c: CaseDef): MissionState {
        var s = started(c)
        while (true) { val step = Guide.next(c, s) ?: break; s = run(c, s, *guideIntents(c, step).toTypedArray()) }
        return s
    }
    private fun correct(c: CaseDef) = c.hypotheses.first { it.correct }.id
    private fun required(c: CaseDef) = c.checks.filter { it.role == CheckRole.REQUIRED }.map { Intent.ToggleCheck(it.id) }.toTypedArray()
    private val fix = mapOf("C14" to "RESTORE_LINK", "C15" to "CLEAR_HOLD")

    @Test fun bundledLastAndAuthoredToSpec() {
        assertEquals(listOf("c13_the_evening_drain.json", "c14_after_the_service_visit.json", "c15_the_hold_that_stayed.json"),
            ScenarioLoader.FILES.dropLast(3).takeLast(3).map { it.substringAfterLast('/') })
        for (c in all) {
            assertTrue(c.id, c.hypotheses.size >= 4 && c.hypotheses.count { it.correct } == 1)
            assertTrue(c.id, c.requiredClues.size >= 2 && c.checks.any { it.role == CheckRole.WEAK })
            // Each required clue is reachable from at least one observation, and every observation hotspot/tool exists.
            for (clue in c.requiredClues) assertTrue("${c.id} $clue", c.observations.any { it.clue == clue })
            for (o in c.observations) assertTrue("${c.id} ${o.id}", c.hotspots.any { it.id == o.hotspot } && c.tools.any { it.id == o.tool })
            // No unresolved simulation tokens anywhere the player reads.
            val texts = c.observations.map { it.text } + c.hypotheses.map { it.feedback } + c.debrief + c.briefing
            for (t in texts) assertFalse("${c.id}: $t", Engine.render(c, t).contains('{'))
        }
    }

    @Test fun diagnosisIsEvidenceGatedAndWrongGuessesRecover() {
        for (c in all) {
            val early = Engine.reduce(c, started(c), Intent.SubmitHypothesis(correct(c)))
            assertEquals(Outcome.Rejected(Reject.EVIDENCE_REQUIRED), early.outcome)
            val wrong = c.hypotheses.first { !it.correct }.id
            val s = run(c, withFacts(c), Intent.SubmitHypothesis(wrong))
            assertEquals(Phase.INSPECT, s.phase); assertEquals(listOf(wrong), s.wrongGuesses)
            assertEquals(Phase.DIAGNOSED, run(c, s, Intent.SubmitHypothesis(correct(c))).phase)
        }
    }

    @Test fun eveningDrainIsExpectedAndVerifiesAgainstMorning() {
        val d = run(c13, withFacts(c13), Intent.SubmitHypothesis(correct(c13)))
        assertEquals(Outcome.Rejected(Reject.NOT_APPLICABLE), Engine.reduce(c13, d, Intent.EnterSafeState).outcome)
        val t = Engine.telemetry(c13, d)
        assertEquals(t.loadW, t.dischargeW) // the battery output is exactly the house load
        val done = run(c13, d, Intent.ConfirmResolution, *required(c13), Intent.RunVerification)
        assertEquals(Phase.DEBRIEF, done.phase)
        assertTrue(done.verification!!.readings.all { it.ok })
    }

    @Test fun serviceCasesKeepTheSafetyGateRejectWrongRepairsAndVerify() {
        for (c in listOf(c14, c15)) {
            val d = run(c, withFacts(c), Intent.SubmitHypothesis(correct(c)))
            assertEquals(Outcome.Rejected(Reject.SAFETY_GATE), Engine.reduce(c, d, Intent.Repair(fix.getValue(c.id))).outcome)
            val safe = run(c, d, Intent.EnterSafeState)
            for (r in c.repairs.filter { it.id != fix.getValue(c.id) }) {
                assertEquals(c.id + r.id, Outcome.Rejected(Reject.REPAIR_MISMATCH), Engine.reduce(c, safe, Intent.Repair(r.id)).outcome)
            }
            val weakOnly = run(c, safe, Intent.Repair(fix.getValue(c.id)), Intent.ToggleCheck("PV_OUTPUT"), Intent.RunVerification)
            assertEquals(Phase.REPAIRED, weakOnly.phase)
            val done = run(c, weakOnly, Intent.ToggleCheck("PV_OUTPUT"), *required(c), Intent.RunVerification)
            assertEquals(Phase.DEBRIEF, done.phase)
            val charge = done.verification!!.readings.first { it.label == "Charge power" }
            assertEquals("0 W", charge.before); assertNotEquals("0 W", charge.after)
        }
    }

    @Test fun misleadingCluesAreExplainedNotRequired() {
        // C14's service record and C15's warm battery are optional context, never gate the diagnosis.
        assertNull(c14.observations.first { it.id == "gateway_log" }.clue)
        assertFalse("BATTERY_WARM" in c15.requiredClues)
        assertEquals("CHG_HOLD_ACTIVE", Sim.faulted(c15).eventCode)
        assertEquals("VIRTUAL_BATT_PATH_OPEN", Sim.faulted(c14).eventCode)
    }
}

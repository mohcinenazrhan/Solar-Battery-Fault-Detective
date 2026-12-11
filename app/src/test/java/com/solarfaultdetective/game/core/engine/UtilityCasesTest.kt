package com.solarfaultdetective.game.core.engine

import com.solarfaultdetective.game.core.data.SavedProgress
import com.solarfaultdetective.game.core.data.SnapshotCodec
import org.junit.Assert.*
import org.junit.Test

/** C04 / C05 / C06 driven through the real bundled JSON: inspection, wrong choices, gates, verification, snapshots. */
class UtilityCasesTest {
    // The original one-tap evidence paths: C04, C05 and C06 gained benches later (see HandsOnMissionsTest and GridAndLedgerBenchesTest for the gated paths).
    private val c04 = loadLegacyCase("c04_sensor_gone_silent.json")
    private val c05 = loadLegacyCase("c05_the_inverter_warning.json")
    private val c06 = loadLegacyCase("c06_grid_not_available.json")
    private val c03 = loadLegacyCase("c03_battery_not_charging.json")

    private fun run(c: CaseDef, s: MissionState, vararg i: Intent) = i.fold(s) { st, intent -> Engine.reduce(c, st, intent).state }
    private fun started(c: CaseDef) = run(c, MissionState(), Intent.Start)

    private val facts = mapOf(
        "C04" to arrayOf(Intent.Inspect("gateway", "multimeter"), Intent.Inspect("gateway", "log"), Intent.Inspect("meter", "multimeter")),
        "C05" to arrayOf(Intent.Inspect("inverter", "log"), Intent.Inspect("gateway", "log"), Intent.Inspect("meter", "clamp")),
        "C06" to arrayOf(Intent.Inspect("pv", "multimeter"), Intent.Inspect("grid", "multimeter"), Intent.Inspect("inverter", "log")),
    )
    private fun withFacts(c: CaseDef) = run(c, started(c), *facts.getValue(c.id))
    private fun correct(c: CaseDef) = c.hypotheses.first { it.correct }.id
    private fun diagnosed(c: CaseDef) = run(c, withFacts(c), Intent.SubmitHypothesis(correct(c)))
    private fun required(c: CaseDef) = c.checks.filter { it.role == CheckRole.REQUIRED }.map { Intent.ToggleCheck(it.id) }.toTypedArray()
    private fun solvedContext(c: CaseDef) = run(c, diagnosed(c), Intent.ConfirmResolution, *required(c), Intent.RunVerification)
    private val solvedC05 get() = run(
        c05, diagnosed(c05), Intent.EnterSafeState, Intent.Repair("RESTORE_PROFILE"), *required(c05), Intent.RunVerification,
    )
    private val context = listOf(c04, c06)

    @Test fun contentIsCompleteAndTokenFree() {
        for (c in listOf(c04, c05, c06)) {
            assertEquals(1, c.hypotheses.count { it.correct }); assertTrue(c.hypotheses.count { !it.correct } >= 2)
            assertEquals(c.requiredClues.toSet(), c.requiredClues.filter { r -> c.observations.any { it.clue == r } }.toSet())
            assertEquals(c.requiredClues.toSet(), Guide.steps(c).map { it.clue }.toSet())
            assertTrue(c.checks.first { it.role == CheckRole.WEAK }.why.isNotBlank())
            assertTrue(c.checks.count { it.role == CheckRole.REQUIRED } == 2)
            val texts = c.observations.map { it.text } + c.hypotheses.map { it.feedback } + c.briefing + c.debrief + c.guide.map { it.meaning } +
                c.repairs.map { it.wrongText } + (c.confirm?.resultText ?: "")
            for (t in texts) assertFalse("token left: $t", Engine.render(c, t).contains('{'))
        }
        assertEquals("scene_utility_bay", c04.scene); assertEquals("scene_utility_bay", c05.scene); assertEquals("scene_grid_outlook", c06.scene)
        assertEquals(0.645f to 0.48f, c04.hotspots.first { it.id == "gateway" }.let { it.x to it.y })
        assertEquals(0.875f to 0.25f, c06.hotspots.first { it.id == "grid" }.let { it.x to it.y })
        assertEquals(0.47f to 0.64f, c06.hotspots.first { it.id == "inverter" }.let { it.x to it.y })
        assertTrue(c05.isService); assertTrue(!c04.isService && !c06.isService)
    }

    @Test fun evidenceGateAndDuplicateClues() {
        for (c in listOf(c04, c05, c06)) {
            assertEquals(Outcome.Rejected(Reject.EVIDENCE_REQUIRED), Engine.reduce(c, started(c), Intent.SubmitHypothesis(correct(c))).outcome)
            val dup = run(c, started(c), *facts.getValue(c.id).take(1).toTypedArray(), *facts.getValue(c.id).take(1).toTypedArray())
            assertEquals(1, dup.observations.size); assertEquals(1, dup.duplicateTaps)
        }
        // Two observations of the same fact are still one clue.
        val same = run(c04, started(c04), Intent.Inspect("meter", "multimeter"), Intent.Inspect("meter", "clamp"))
        assertEquals(setOf("LOCAL_STEADY"), Engine.cluesFound(c04, same))
    }

    @Test fun wrongHypothesesGetFeedbackAndRecover() {
        for (c in listOf(c04, c05, c06)) {
            var s = withFacts(c)
            for (h in c.hypotheses.filter { !it.correct }) {
                val step = Engine.reduce(c, s, Intent.SubmitHypothesis(h.id))
                assertEquals(Outcome.Accepted, step.outcome); assertEquals(Phase.INSPECT, step.state.phase)
                s = step.state
            }
            assertEquals(Phase.DIAGNOSED, run(c, s, Intent.SubmitHypothesis(correct(c))).phase)
        }
    }

    @Test fun staleFeedDisagreesWithLocalMeterUntilRefreshed() {
        val before = Engine.telemetry(c04, diagnosed(c04))
        assertEquals("3 h 15 min", before.feedAgeText); assertEquals(450, before.gatewayLoadW); assertEquals(1800, before.loadW)
        assertEquals("NORMAL", before.inverterStatus)
        val refreshed = run(c04, diagnosed(c04), Intent.ConfirmResolution)
        assertEquals(Phase.REPAIRED, refreshed.phase)
        val fresh = Engine.telemetry(c04, refreshed)
        assertEquals("under 1 min", fresh.feedAgeText); assertEquals(1800, fresh.gatewayLoadW)
        val s = solvedContext(c04)
        assertEquals(Phase.DEBRIEF, s.phase); assertTrue(s.verification!!.passed)
        val match = s.verification!!.readings.first { it.label == "Gateway vs local load" }
        assertEquals("gateway 450 W · local 1800 W", match.before); assertEquals("gateway 1650 W · local 1650 W", match.after)
        val age = s.verification!!.readings.first { it.label == "Gateway sample age" }
        assertEquals("3 h 15 min", age.before); assertEquals("under 1 min", age.after)
        assertEquals(100, s.bestScore)
        // A feed that was never stale cannot prove a refresh.
        val bad = c04.copy(sim = c04.sim.copy(staleAgeMin = 0))
        assertFalse(Sim.reading(bad, bad.checks.first { it.id == Sim.FEED_AGE }).ok)
    }

    @Test fun contextCasesRejectRepairAndLockGate() {
        for (c in context) {
            for (s in listOf(started(c), diagnosed(c), run(c, diagnosed(c), Intent.ConfirmResolution))) {
                assertEquals(Outcome.Rejected(Reject.NOT_APPLICABLE), Engine.reduce(c, s, Intent.EnterSafeState).outcome)
                assertEquals(Outcome.Rejected(Reject.NOT_APPLICABLE), Engine.reduce(c, s, Intent.Repair("RESTORE_PROFILE")).outcome)
            }
            assertEquals(Outcome.Rejected(Reject.WRONG_PHASE), Engine.reduce(c, withFacts(c), Intent.ConfirmResolution).outcome)
            val weak = c.checks.first { it.role == CheckRole.WEAK }
            val only = run(c, run(c, diagnosed(c), Intent.ConfirmResolution), Intent.ToggleCheck(weak.id))
            assertEquals(Outcome.Rejected(Reject.VERIFICATION_INCOMPLETE), Engine.reduce(c, only, Intent.RunVerification).outcome)
        }
    }

    @Test fun profileWarningNeedsSafeStateAndTheMatchingRepair() {
        val d = diagnosed(c05)
        assertEquals(Outcome.Rejected(Reject.SAFETY_GATE), Engine.reduce(c05, d, Intent.Repair("RESTORE_PROFILE")).outcome)
        assertEquals(Outcome.Rejected(Reject.NOT_APPLICABLE), Engine.reduce(c05, d, Intent.ConfirmResolution).outcome)
        val safe = run(c05, d, Intent.EnterSafeState)
        assertEquals("LOCKOUT", Engine.telemetry(c05, safe).inverterStatus)
        for (wrong in listOf("SWAP_INVERTER", "CLEAR_HOLD")) {
            val step = Engine.reduce(c05, safe, Intent.Repair(wrong))
            assertEquals(Outcome.Rejected(Reject.REPAIR_MISMATCH), step.outcome)
            assertEquals(Phase.SAFE, step.state.phase) // the fault is left in place
            assertTrue(step.state.feedback.isNotBlank() && !step.state.feedback.contains('{'))
        }
        val before = Engine.telemetry(c05, d)
        assertEquals("WARNING", before.inverterStatus); assertEquals(0, before.exportW); assertEquals("Profile A · export limit 0 W", before.profileText)
        val done = solvedC05
        assertEquals(Phase.DEBRIEF, done.phase); assertTrue(done.wrongRepairs.isEmpty())
        val v = done.verification!!
        val exp = v.readings.first { it.label == "Grid export" }
        assertEquals("0 W", exp.before); assertEquals("2500 W", exp.after)
        val st = v.readings.first { it.label == "Inverter status" }
        assertEquals("WARNING", st.before); assertEquals("NORMAL", st.after)
        val t = Engine.telemetry(c05, done)
        assertEquals(2500, t.exportW); assertEquals("Profile B · approved export limit", t.profileText); assertEquals(900, t.loadW)
    }

    @Test fun profileScoreDropsForWrongRepairs() {
        val safe = run(c05, diagnosed(c05), Intent.EnterSafeState, Intent.Repair("SWAP_INVERTER"), Intent.Repair("SWAP_INVERTER"))
        assertEquals(1, safe.wrongRepairs.size) // repeated wrong repair is deduplicated
        val s = run(c05, safe, Intent.Repair("RESTORE_PROFILE"), *required(c05), Intent.RunVerification)
        assertEquals(99, Engine.score(c05, s)) // one distinct wrong repair costs one efficiency point
    }

    @Test fun gridInterruptionRestoresInTheVirtualSample() {
        val d = diagnosed(c06)
        val t0 = Engine.telemetry(c06, d)
        assertFalse(t0.gridConnected); assertEquals("GRID WAIT", t0.inverterStatus); assertEquals(0, t0.exportW)
        assertTrue(t0.pvVoltageV > 300)
        assertEquals("GRID WAIT", Engine.telemetry(c06, run(c06, d, Intent.ConfirmResolution)).inverterStatus) // restoration is observed in the window
        val s = solvedContext(c06)
        assertEquals(Phase.DEBRIEF, s.phase); assertTrue(s.verification!!.passed)
        val r = s.verification!!.readings
        assertEquals("Not available", r.first { it.label == "Grid supply" }.before); assertEquals("Connected", r.first { it.label == "Grid supply" }.after)
        assertEquals("GRID WAIT", r.first { it.label == "Inverter status" }.before); assertEquals("NORMAL", r.first { it.label == "Inverter status" }.after)
        val t = Engine.telemetry(c06, s)
        assertTrue(t.gridConnected); assertEquals(2200, t.exportW); assertEquals("NORMAL", t.inverterStatus)
        // A battery already at 100% accepts no charge, so the surplus goes to the grid.
        assertEquals(0, t.batteryChargeW)
    }

    @Test fun snapshotsKeepEveryCaseAndC03CalloutIndependent() {
        val progress = SavedProgress("C05", mapOf("C03" to started(c03), "C04" to diagnosed(c04), "C05" to run(c05, diagnosed(c05), Intent.EnterSafeState), "C06" to solvedContext(c06)))
        val back = SnapshotCodec.decode(SnapshotCodec.encode(progress))!!
        assertEquals(progress, back)
        assertEquals(Phase.SAFE, back.states.getValue("C05").phase)
        assertEquals(Phase.INSPECT, back.states.getValue("C03").phase)
        assertEquals(Phase.DIAGNOSED, back.states.getValue("C04").phase)
    }

    @Test fun existingCasesKeepTheirBehaviour() {
        val evidence = arrayOf(Intent.Inspect("pv", "multimeter"), Intent.Inspect("battery", "multimeter"), Intent.Inspect("inverter", "log"))
        val s = run(c03, started(c03), *evidence, Intent.SubmitHypothesis("BATT_PATH_INTERRUPTED"), Intent.EnterSafeState, Intent.Repair("REPLACE_PATH"),
            Intent.ToggleCheck(Sim.CHARGE_POWER), Intent.ToggleCheck(Sim.SOC_TREND), Intent.RunVerification)
        assertEquals(100, s.bestScore); assertEquals(1700, Engine.telemetry(c03, s).batteryChargeW)
        assertEquals("", Engine.telemetry(c03, s).feedAgeText); assertEquals("", Engine.telemetry(c03, s).profileText)
    }
}

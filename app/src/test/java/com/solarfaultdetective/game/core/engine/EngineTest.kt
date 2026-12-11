package com.solarfaultdetective.game.core.engine

import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.io.File

internal fun loadCase(name: String): CaseDef = Json { ignoreUnknownKeys = true }.decodeFromString(
    CaseDef.serializer(),
    listOf("src/main/assets/content/$name", "app/src/main/assets/content/$name").map(::File).first { it.exists() }.readText(),
)

/**
 * A callout as an older save plays it: without the hands-on bench, so one-tap readings credit the clue (fieldGated is false for
 * runs saved before the benches). Tests of the observation-level rules use it; the benches have their own tests.
 */
internal fun loadLegacyCase(name: String): CaseDef = loadCase(name).copy(field = null)

class EngineTest {
    private val a = loadLegacyCase("c03_battery_not_charging.json")
    private val b = loadLegacyCase("c03b_battery_not_charging.json")

    private fun run(c: CaseDef, s: MissionState, vararg i: Intent) = i.fold(s) { st, intent -> Engine.reduce(c, st, intent).state }
    private fun started(c: CaseDef) = run(c, MissionState(), Intent.Start)

    /** PV surplus + battery permission + cause log: three independent clues in both callouts. */
    private val evidence = arrayOf(
        Intent.Inspect("pv", "multimeter"), Intent.Inspect("battery", "multimeter"), Intent.Inspect("inverter", "log"),
    )
    private fun withClues(c: CaseDef) = run(c, started(c), *evidence)
    private fun correctId(c: CaseDef) = c.hypotheses.first { it.correct }.id
    private fun repairId(c: CaseDef) = c.repairs.first { it.fixes == c.sim.fault }.id
    private fun wrongRepairId(c: CaseDef) = c.repairs.first { it.fixes != c.sim.fault }.id
    private fun diagnosed(c: CaseDef) = run(c, withClues(c), Intent.SubmitHypothesis(correctId(c)))
    private fun safe(c: CaseDef) = run(c, diagnosed(c), Intent.EnterSafeState)
    private fun repaired(c: CaseDef) = run(c, safe(c), Intent.Repair(repairId(c)))
    private val required = arrayOf(Intent.ToggleCheck(Sim.CHARGE_POWER), Intent.ToggleCheck(Sim.SOC_TREND))
    private fun solved(c: CaseDef) = run(c, repaired(c), *required, Intent.RunVerification)

    // ---- divergent callouts -------------------------------------------------------------------

    @Test fun calloutsShareSymptomButDifferInCauseAndAnswer() {
        for (c in listOf(a, b)) {
            val t = Engine.telemetry(c, started(c))
            assertEquals(12.0, t.socPercent, 0.0); assertEquals(0, t.batteryChargeW)
            assertTrue(t.pvPowerW > t.loadW); assertEquals("WARNING", t.inverterStatus)
        }
        assertEquals(FaultKind.PATH_OPEN, a.sim.fault); assertEquals(FaultKind.CONTROLLER_HOLD, b.sim.fault)
        assertEquals("BATT_PATH_INTERRUPTED", correctId(a)); assertEquals("CONTROLLER_INHIBIT", correctId(b))
        assertEquals(a.hypotheses.map { it.id }.toSet(), b.hypotheses.map { it.id }.toSet())
        assertNotEquals(a.id, b.id); assertEquals("C03", a.id)
        // Distinct permission and log evidence.
        val sa = withClues(a); val sb = withClues(b)
        assertTrue(Engine.render(a, a.observations.first { it.id == "battery_multimeter" }.text).contains("permits"))
        assertTrue(Engine.render(b, b.observations.first { it.id == "battery_multimeter" }.text).contains("permitted up to 40 A"))
        assertEquals(setOf("PV_AVAILABLE", "BATT_OK_TO_CHARGE", "VIRTUAL_BATT_PATH_OPEN"), Engine.cluesFound(a, sa))
        assertEquals(setOf("PV_AVAILABLE", "BATT_CHARGE_HELD", "CTRL_HOLD_LOG"), Engine.cluesFound(b, sb))
    }

    @Test fun neutralLabelsDoNotLeakCause() {
        val banned = listOf("path", "controller", "hold", "bms", "interrupt", "inhibit", "log")
        for (c in listOf(a, b)) for (text in listOf(c.callout, c.title, c.shortTitle, Engine.render(c, c.briefing))) {
            val low = text.lowercase()
            assertTrue("'$text' leaks", banned.none { it in low })
        }
        assertEquals(Engine.render(a, a.briefing), Engine.render(b, b.briefing))
        assertEquals("Callout A", a.callout); assertEquals("Callout B", b.callout)
    }

    @Test fun hudDoesNotLeakPermissionUntilRead() {
        for (c in listOf(a, b)) {
            val s = started(c)
            assertFalse(Engine.bmsRevealed(c, s))
            assertEquals("WARNING", Engine.telemetry(c, s).inverterStatus)
            assertTrue(Engine.bmsRevealed(c, run(c, s, Intent.Inspect("battery", "multimeter"))))
            // Reading a different clue does not reveal it.
            assertFalse(Engine.bmsRevealed(c, run(c, s, Intent.Inspect("pv", "multimeter"), Intent.Inspect("inverter", "log"))))
        }
    }

    @Test fun wrongCauseGetsEvidenceBackedFeedbackAndRecovers() {
        val sb = run(b, withClues(b), Intent.SubmitHypothesis("BATT_PATH_INTERRUPTED"))
        assertEquals(Phase.INSPECT, sb.phase); assertEquals(listOf("BATT_PATH_INTERRUPTED"), sb.wrongGuesses)
        assertTrue(sb.feedback.contains("CLOSED") && sb.feedback.contains("withholds"))
        assertEquals(Phase.DIAGNOSED, run(b, sb, Intent.SubmitHypothesis("CONTROLLER_INHIBIT")).phase)

        val sa = run(a, withClues(a), Intent.SubmitHypothesis("CONTROLLER_INHIBIT"))
        assertEquals(listOf("CONTROLLER_INHIBIT"), sa.wrongGuesses)
        assertTrue(sa.feedback.contains("permits") && sa.feedback.contains("open path"))
        val low = run(a, withClues(a), Intent.SubmitHypothesis("LOW_SUN"))
        assertTrue(low.feedback.contains("2.5 kW") && low.feedback.contains("800 W"))
        assertTrue(run(b, withClues(b), Intent.SubmitHypothesis("LOW_SUN")).feedback.contains("2.6 kW"))
    }

    // ---- evidence ----------------------------------------------------------------------------

    @Test fun diagnosisNeedsThreeIndependentClues() {
        val s = run(a, started(a), Intent.Inspect("pv", "multimeter"), Intent.Inspect("pv", "clamp"), Intent.Inspect("inverter", "clamp"))
        // Three PV-surplus observations from equivalent tools are still one clue.
        assertEquals(setOf("PV_AVAILABLE"), Engine.cluesFound(a, s))
        assertEquals(listOf("BATT_OK_TO_CHARGE", "VIRTUAL_BATT_PATH_OPEN"), Engine.missingRequired(a, s))
        val step = Engine.reduce(a, s, Intent.SubmitHypothesis("BATT_PATH_INTERRUPTED"))
        assertEquals(Outcome.Rejected(Reject.EVIDENCE_REQUIRED), step.outcome)
        assertEquals(Phase.INSPECT, step.state.phase)
        val two = run(a, s, Intent.Inspect("battery", "multimeter"))
        assertEquals(Outcome.Rejected(Reject.EVIDENCE_REQUIRED), Engine.reduce(a, two, Intent.SubmitHypothesis("BATT_PATH_INTERRUPTED")).outcome)
        assertEquals(Outcome.Accepted, Engine.reduce(a, run(a, two, Intent.Inspect("battery", "log")), Intent.SubmitHypothesis("BATT_PATH_INTERRUPTED")).outcome)
    }

    @Test fun duplicateCluesDeduped() {
        val s = run(a, started(a), Intent.Inspect("inverter", "log"), Intent.Inspect("inverter", "log"), Intent.Inspect("battery", "log"))
        assertEquals(2, s.observations.size)
        assertEquals(1, s.duplicateTaps)
        assertEquals(setOf("VIRTUAL_BATT_PATH_OPEN"), Engine.cluesFound(a, s))
        assertEquals(listOf("PV_AVAILABLE", "BATT_OK_TO_CHARGE"), Engine.missingRequired(a, s))
    }

    // ---- model / tool coherence --------------------------------------------------------------

    @Test fun toolReadingsAreDerivedFromSimulationState() {
        for (c in listOf(a, b)) {
            val sim = Sim.faulted(c)
            for (o in c.observations) {
                val text = Engine.render(c, o.text)
                assertFalse("unresolved token in ${o.id}", '{' in text || '}' in text)
            }
            fun text(id: String) = Engine.render(c, c.observations.first { it.id == id }.text)
            val p = c.sim
            assertTrue(text("pv_multimeter").contains("${p.pvVoltageV} V") && text("pv_multimeter").contains(SimView.kw(p.pvPowerW) + " kW"))
            assertTrue(text("inverter_clamp").contains("${p.loadW} W") && text("inverter_clamp").contains(SimView.kw(sim.surplusW) + " kW"))
            assertTrue(text("battery_clamp").contains("${sim.chargeW} W") && text("battery_clamp").contains("${sim.surplusW} W"))
            assertTrue(text("grid_clamp").contains("${sim.exportW} W"))
            assertTrue(text("inverter_multimeter").contains(sim.inverterStatus))
            assertEquals(sim.telemetry(), Engine.telemetry(c, started(c)))
            assertEquals(0, sim.chargeW); assertEquals(sim.surplusW, sim.exportW)
        }
    }

    @Test fun telemetryFollowsSafeStateRepairAndSampleWindow() {
        for (c in listOf(a, b)) {
            val surplus = c.sim.pvPowerW - c.sim.loadW
            val inspect = Engine.telemetry(c, withClues(c))
            val safeT = Engine.telemetry(c, safe(c))
            assertEquals("LOCKOUT", safeT.inverterStatus); assertEquals(0, safeT.batteryChargeW)
            val rep = repaired(c)
            // Fault cleared, but energy stays inhibited until verification returns to virtual operation.
            assertEquals("LOCKOUT", Engine.telemetry(c, rep).inverterStatus)
            assertEquals(0, Engine.telemetry(c, rep).batteryChargeW)
            assertEquals(inspect.socPercent, Engine.telemetry(c, rep).socPercent, 0.0)
            val after = Engine.telemetry(c, solved(c))
            assertEquals("NORMAL", after.inverterStatus); assertEquals(surplus, after.batteryChargeW)
            assertEquals(12.0 + surplus * SimView.CHARGE_EFF * (c.sim.sampleMinutes / 60.0) / c.sim.batteryCapacityWh * 100, after.socPercent, 1e-9)
            assertTrue(after.bmsAllowsCharging)
            // The debrief readings equal the final HUD.
            val v = solved(c).verification!!
            assertEquals("$surplus W", v.readings.first { it.label == "Charge power" }.after)
            assertEquals(SimView.pct(after.socPercent) + " after ${c.sim.sampleMinutes} virtual min", v.readings.first { it.label == "State of charge" }.after)
        }
    }

    // ---- safe state and repair gates ---------------------------------------------------------

    @Test fun repairBypassBlocked() {
        for (c in listOf(a, b)) for (s in listOf(withClues(c), diagnosed(c))) {
            val step = Engine.reduce(c, s, Intent.Repair(repairId(c)))
            assertEquals(Outcome.Rejected(Reject.SAFETY_GATE), step.outcome)
            assertEquals(s.phase, step.state.phase)
        }
        assertEquals(Outcome.Rejected(Reject.WRONG_PHASE), Engine.reduce(a, withClues(a), Intent.EnterSafeState).outcome)
        assertTrue(Engine.reduce(a, withClues(a), Intent.RunVerification).outcome is Outcome.Rejected)
        assertTrue(Engine.reduce(a, diagnosed(a), Intent.ToggleCheck(Sim.CHARGE_POWER)).outcome is Outcome.Rejected)
    }

    @Test fun otherCalloutsRepairFailsAndDoesNotAdvance() {
        for (c in listOf(a, b)) {
            var s = safe(c)
            repeat(2) {
                val step = Engine.reduce(c, s, Intent.Repair(wrongRepairId(c)))
                assertEquals(Outcome.Rejected(Reject.REPAIR_MISMATCH), step.outcome)
                s = step.state
                assertEquals(Phase.SAFE, s.phase)
                assertEquals("LOCKOUT", Engine.telemetry(c, s).inverterStatus)
            }
            assertEquals(listOf(wrongRepairId(c)), s.wrongRepairs) // counted once
            assertTrue(s.feedback.contains("did not clear"))
            assertEquals(Phase.REPAIRED, run(c, s, Intent.Repair(repairId(c))).phase)
        }
        assertEquals(Outcome.Rejected(Reject.UNKNOWN_ID), Engine.reduce(a, safe(a), Intent.Repair("NOPE")).outcome)
    }

    // ---- staged verification -----------------------------------------------------------------

    @Test fun repairDoesNotAutoSolve() {
        for (c in listOf(a, b)) {
            val s = repaired(c)
            assertEquals(Phase.REPAIRED, s.phase); assertNull(s.verification); assertEquals(0, s.sampleMinutes)
            assertTrue(s.selectedChecks.isEmpty())
            val none = Engine.reduce(c, s, Intent.RunVerification)
            assertEquals(Outcome.Rejected(Reject.VERIFICATION_INCOMPLETE), none.outcome)
            assertEquals(0, none.state.sampleMinutes) // nothing ran, no time advanced
        }
    }

    @Test fun insufficientChecksRunWindowOnceThenCompleteWithoutAdvancingTime() {
        val c = a
        val weak = run(c, repaired(c), Intent.ToggleCheck(Sim.CHARGE_POWER), Intent.ToggleCheck(Sim.PV_OUTPUT))
        val first = Engine.reduce(c, weak, Intent.RunVerification)
        assertEquals(Outcome.Rejected(Reject.VERIFICATION_INCOMPLETE), first.outcome)
        val s1 = first.state
        assertEquals(Phase.REPAIRED, s1.phase)
        // Actual readings for exactly the two checks run are kept, unpassed.
        val partial = s1.verification!!
        assertFalse(partial.passed)
        assertEquals(listOf(Sim.CHARGE_POWER, Sim.PV_OUTPUT), partial.checks)
        assertEquals(listOf("Charge power", "PV output"), partial.readings.map { it.label })
        assertEquals("0 W", partial.readings[0].before); assertEquals("1700 W", partial.readings[0].after)
        assertEquals(c.sim.sampleMinutes, s1.sampleMinutes)
        assertTrue(s1.feedback.contains("State-of-charge trend") && s1.feedback.contains("PV output was the same"))
        assertEquals(1, s1.incompleteAttempts.size)
        // Window has run: the HUD shows live operation but the case is not solved or scored.
        assertEquals("NORMAL", Engine.telemetry(c, s1).inverterStatus)
        assertEquals(100 - 15 - 5, Engine.score(c, s1))

        // Repeating the same insufficient run changes neither time nor penalties.
        val again = Engine.reduce(c, s1, Intent.RunVerification).state
        assertEquals(s1, again)

        // Ticking a new check does not manufacture its reading until it is run; time stays put.
        val ticked = run(c, s1, Intent.ToggleCheck(Sim.SOC_TREND))
        assertEquals(s1.verification, ticked.verification)
        assertEquals(s1.sampleMinutes, ticked.sampleMinutes)
        // A different insufficient run re-reads the same window and reports only the checks it ran.
        val other = Engine.reduce(c, run(c, s1, Intent.ToggleCheck(Sim.PV_OUTPUT), Intent.ToggleCheck(Sim.CONTROLLER_STATUS)), Intent.RunVerification).state
        assertEquals(s1.sampleMinutes, other.sampleMinutes)
        assertEquals(listOf(Sim.CHARGE_POWER, Sim.CONTROLLER_STATUS), other.verification!!.checks)
        assertEquals(c.sim.sampleMinutes, other.verification!!.minutes)

        // Adding the missing proof finishes using the same window.
        val s2 = run(c, s1, Intent.ToggleCheck(Sim.SOC_TREND), Intent.RunVerification)
        assertEquals(Phase.DEBRIEF, s2.phase)
        assertEquals(c.sim.sampleMinutes, s2.sampleMinutes)
        val v = s2.verification!!
        assertTrue(v.passed)
        assertEquals(listOf(Sim.CHARGE_POWER, Sim.SOC_TREND, Sim.PV_OUTPUT), v.checks)
        assertEquals(listOf("Charge power", "State of charge", "PV output"), v.readings.map { it.label })
        val pv = v.readings.last()
        assertEquals(pv.before, pv.after); assertEquals("WEAK", pv.role)
        assertEquals(99, Engine.score(c, s2)) // one distinct insufficient attempt costs one efficiency point
        assertEquals(99, s2.bestScore)
    }

    @Test fun requiredChecksAreIndependentAndSupportingIsOptional() {
        val c = b
        for (only in listOf(Sim.CHARGE_POWER, Sim.SOC_TREND, Sim.CONTROLLER_STATUS)) {
            val s = run(c, repaired(c), Intent.ToggleCheck(only))
            assertEquals(Outcome.Rejected(Reject.VERIFICATION_INCOMPLETE), Engine.reduce(c, s, Intent.RunVerification).outcome)
        }
        // Toggling off removes a check.
        val s = run(c, repaired(c), Intent.ToggleCheck(Sim.SOC_TREND), Intent.ToggleCheck(Sim.SOC_TREND))
        assertTrue(s.selectedChecks.isEmpty())
        val full = run(c, repaired(c), *required, Intent.ToggleCheck(Sim.CONTROLLER_STATUS), Intent.RunVerification)
        assertEquals(Phase.DEBRIEF, full.phase)
        val ctl = full.verification!!.readings.last()
        assertEquals("path closed · Pack permits · site charge limit 0 A", ctl.before); assertEquals("path closed · BMS permits", ctl.after)
        assertEquals(100, Engine.score(c, full))
    }

    @Test fun verificationStillFailsIfSimulationDoesNotCharge() {
        // No PV surplus: the repair cannot produce charging, so required readings fail honestly.
        val noSurplus = a.copy(sim = a.sim.copy(pvPowerW = 700))
        val step = Engine.reduce(noSurplus, run(noSurplus, repaired(noSurplus), *required), Intent.RunVerification)
        assertEquals(Outcome.Rejected(Reject.VERIFICATION_FAILED), step.outcome)
        assertEquals(Phase.REPAIRED, step.state.phase)
        assertFalse(step.state.verification!!.passed)
        assertEquals(0, step.state.verification!!.readings.first { it.label == "Charge power" }.after.removeSuffix(" W").toInt())
    }

    @Test fun eventCodeAndGridExportFollowSimulationState() {
        assertEquals("VIRTUAL_BATT_PATH_OPEN", Sim.faulted(a).eventCode)
        assertEquals("CHG_HOLD_ACTIVE", Sim.faulted(b).eventCode)
        for (c in listOf(a, b)) {
            assertEquals("NO_ACTIVE_EVENT", Sim.afterWindow(c).eventCode)
            val log = Engine.render(c, c.observations.first { it.id == "inverter_log" }.text)
            assertTrue(log.contains(Sim.faulted(c).eventCode))
            // Disconnected grid: zero export and no false export text.
            val off = c.copy(sim = c.sim.copy(gridConnected = false))
            assertEquals(0, Sim.faulted(off).exportW)
            val text = Engine.render(off, off.observations.first { it.id == "grid_clamp" }.text)
            assertTrue(text.contains("0 W") && !text.contains("leaving the house"))
            assertTrue(Engine.render(c, c.observations.first { it.id == "grid_clamp" }.text).contains("leaving the house"))
        }
    }

    // ---- score, repeats, replay --------------------------------------------------------------

    @Test fun successfulVerificationScoresAndFinishesBothCallouts() {
        for (c in listOf(a, b)) {
            val s = solved(c)
            assertEquals(Phase.DEBRIEF, s.phase)
            assertTrue(s.verification!!.passed)
            assertEquals(100, Engine.score(c, s)); assertEquals(100, s.bestScore)
            assertEquals(Phase.BRIEFING, run(c, s, Intent.ReturnHome).phase)
            assertEquals(100, run(c, s, Intent.ReturnHome).bestScore)
        }
    }

    @Test fun finishedCaseCannotBeVerifiedOrScoredAgain() {
        val s = solved(a)
        for (i in listOf(Intent.RunVerification, Intent.ToggleCheck(Sim.PV_OUTPUT), Intent.Repair(repairId(a)), Intent.EnterSafeState)) {
            val step = Engine.reduce(a, s, i)
            assertTrue(step.outcome is Outcome.Rejected)
            assertEquals(s.sampleMinutes, step.state.sampleMinutes)
            assertEquals(s.bestScore, step.state.bestScore)
            assertEquals(s.verification, step.state.verification)
        }
        val replay = run(a, s, Intent.Replay)
        assertEquals(Phase.INSPECT, replay.phase); assertEquals(100, replay.bestScore); assertEquals(0, replay.sampleMinutes)
        assertTrue(replay.selectedChecks.isEmpty())
    }

    @Test fun wrongRunScoresOnlyEfficiencyDown() {
        val s = run(
            a, withClues(a), Intent.Inspect("pv", "multimeter"), Intent.SubmitHypothesis("LOW_SUN"), Intent.SubmitHypothesis("LOW_SUN"),
            Intent.SubmitHypothesis("BATT_PATH_INTERRUPTED"), Intent.EnterSafeState, Intent.Repair(repairId(a)), *required, Intent.RunVerification,
        )
        val sc = Engine.scoreBreakdown(a, s)
        assertEquals(35, sc.diagnosis); assertEquals(25, sc.evidence); assertEquals(20, sc.safety); assertEquals(15, sc.verification)
        assertEquals(3, sc.efficiency) // 1 distinct wrong guess + 1 duplicate
        assertEquals(98, sc.total)
        assertEquals(25, Engine.score(a, run(a, withClues(a), Intent.SubmitHypothesis("FULL_BATTERY"))))
        // A wrong repair also costs efficiency.
        val r = run(b, safe(b), Intent.Repair(wrongRepairId(b)), Intent.Repair(repairId(b)), *required, Intent.RunVerification)
        assertEquals(99, Engine.score(b, r))
    }
}

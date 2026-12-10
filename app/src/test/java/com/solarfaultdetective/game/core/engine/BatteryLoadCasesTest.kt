package com.solarfaultdetective.game.core.engine

import com.solarfaultdetective.game.core.data.SavedProgress
import com.solarfaultdetective.game.core.data.ScenarioLoader
import com.solarfaultdetective.game.core.data.SnapshotCodec
import com.solarfaultdetective.game.feature.mission.isWideScene
import com.solarfaultdetective.game.feature.mission.readoutItems
import org.junit.Assert.*
import org.junit.Test

/** C07 Cold Battery Morning, C08 Battery Nearly Full and C09 Unexpected House Load through the real bundled JSON. */
class BatteryLoadCasesTest {
    private val c07 = loadCase("c07_cold_battery_morning.json")
    private val c08 = loadCase("c08_battery_nearly_full.json")
    private val c09 = loadCase("c09_unexpected_house_load.json")
    private val c03 = loadLegacyCase("c03_battery_not_charging.json")
    private val c06 = loadCase("c06_grid_not_available.json")
    private val all = listOf(c07, c08, c09)

    private fun run(c: CaseDef, s: MissionState, vararg i: Intent) = i.fold(s) { st, intent -> Engine.reduce(c, st, intent).state }
    private fun started(c: CaseDef) = run(c, MissionState(), Intent.Start)

    private val facts = mapOf(
        // C07's permission clue and C08's level clue are earned on the morning log and the charge recorder on fresh runs; the other facts are one-tap readings.
        "C07" to arrayOf(Intent.Inspect("battery", "thermal"), Intent.Inspect("gateway", "log"), Intent.Inspect("inverter", "clamp"), *Field.demo(c07).toTypedArray()),
        "C08" to arrayOf(Intent.Inspect("battery", "log"), Intent.Inspect("inverter", "clamp"), *Field.demo(c08).toTypedArray()),
        // C09's load clue is earned on the load bench on fresh runs.
        "C09" to arrayOf(Intent.Inspect("pv", "multimeter"), Intent.Inspect("battery", "clamp"), *Field.demo(c09).toTypedArray()),
    )
    private fun withFacts(c: CaseDef) = run(c, started(c), *facts.getValue(c.id))
    private fun correct(c: CaseDef) = c.hypotheses.first { it.correct }.id
    private fun diagnosed(c: CaseDef) = run(c, withFacts(c), Intent.SubmitHypothesis(correct(c)))
    private fun confirmed(c: CaseDef) = run(c, diagnosed(c), Intent.ConfirmResolution)
    private fun required(c: CaseDef) = c.checks.filter { it.role == CheckRole.REQUIRED }.map { Intent.ToggleCheck(it.id) }.toTypedArray()
    private fun solved(c: CaseDef) = run(c, confirmed(c), *required(c), Intent.RunVerification)
    private fun reading(s: MissionState, label: String) = s.verification!!.readings.first { it.label == label }

    @Test fun contentIsCompleteTokenFreeAndAnchored() {
        for (c in all) {
            assertEquals(1, c.hypotheses.count { it.correct }); assertTrue(c.hypotheses.count { !it.correct } >= 3)
            assertEquals(c.requiredClues.toSet(), c.requiredClues.filter { r -> c.observations.any { it.clue == r } }.toSet())
            assertEquals(c.requiredClues.toSet(), Guide.steps(c).map { it.clue }.toSet())
            assertEquals(2, c.checks.count { it.role == CheckRole.REQUIRED })
            assertTrue(c.checks.first { it.role == CheckRole.WEAK }.why.isNotBlank())
            assertTrue(!c.isService && c.repairs.isEmpty() && c.confirm != null)
            assertTrue(c.readout.isNotEmpty())
            assertTrue(c.hotspots.all { h -> c.tools.all { t -> c.observations.any { it.hotspot == h.id && it.tool == t.id } } })
            val texts = c.observations.map { it.text } + c.hypotheses.map { it.feedback } + c.briefing + c.debrief + c.guide.map { it.meaning } + c.confirm!!.resultText
            for (t in texts) assertFalse("token left in ${c.id}: $t", Engine.render(c, t).contains('{'))
        }
        assertEquals("scene_utility_bay", c07.scene); assertEquals("scene_utility_bay", c08.scene); assertEquals("scene_house_load", c09.scene)
        assertEquals(Resolution.CONTEXT, c07.resolution); assertEquals(Resolution.EXPECTED, c08.resolution); assertEquals(Resolution.CONTEXT, c09.resolution)
        val pos = c09.hotspots.associate { it.id to (it.x to it.y) }
        assertEquals(0.23f to 0.59f, pos["dryer"]); assertEquals(0.54f to 0.40f, pos["monitor"])
        assertEquals(0.80f to 0.56f, pos["battery"]); assertEquals(0.73f to 0.145f, pos["pv"])
        assertTrue(isWideScene(1774f / 887f)); assertFalse(isWideScene(1536f / 1024f)); assertFalse(isWideScene(1448f / 970f))
    }

    @Test fun bundledListLoadsEveryCaseInOrder() {
        assertTrue(ScenarioLoader.FILES.subList(7, 10).map { it.substringAfterLast('/') } ==
            listOf("c07_cold_battery_morning.json", "c08_battery_nearly_full.json", "c09_unexpected_house_load.json"))
    }

    @Test fun evidenceGateAndDuplicateClues() {
        for (c in all) {
            assertEquals(Outcome.Rejected(Reject.EVIDENCE_REQUIRED), Engine.reduce(c, started(c), Intent.SubmitHypothesis(correct(c))).outcome)
            // Two of the independent facts are still not enough.
            val partial = run(c, started(c), *facts.getValue(c.id).take(c.requiredClues.size - 1).toTypedArray())
            assertEquals(Outcome.Rejected(Reject.EVIDENCE_REQUIRED), Engine.reduce(c, partial, Intent.SubmitHypothesis(correct(c))).outcome)
            val dup = run(c, started(c), *facts.getValue(c.id).take(1).toTypedArray(), *facts.getValue(c.id).take(1).toTypedArray())
            assertEquals(1, dup.observations.size); assertEquals(1, dup.duplicateTaps)
        }
        // Equivalent tools give one clue, not two.
        val same = run(c08, started(c08), Intent.Inspect("inverter", "clamp"), Intent.Inspect("inverter", "log"))
        assertEquals(setOf("SURPLUS_NO_WARNING"), Engine.cluesFound(c08, same))
        val pv = run(c09, started(c09), Intent.Inspect("pv", "multimeter"), Intent.Inspect("pv", "log"))
        assertEquals(setOf("PV_HEALTHY"), Engine.cluesFound(c09, pv))
    }

    @Test fun wrongHypothesesGetFeedbackAndRecover() {
        for (c in all) {
            var s = withFacts(c)
            for (h in c.hypotheses.filter { !it.correct }) {
                val step = Engine.reduce(c, s, Intent.SubmitHypothesis(h.id))
                assertEquals(Outcome.Accepted, step.outcome); assertEquals(Phase.INSPECT, step.state.phase)
                assertTrue(step.state.feedback.isNotBlank() && !step.state.feedback.contains('{'))
                s = step.state
            }
            assertEquals(c.hypotheses.count { !it.correct }, s.wrongGuesses.size)
            assertEquals(Phase.DIAGNOSED, run(c, s, Intent.SubmitHypothesis(correct(c))).phase)
        }
    }

    @Test fun noFaultCasesRejectSafeStateRepairAndOutOfOrderSteps() {
        for (c in all) {
            for (s in listOf(started(c), diagnosed(c), confirmed(c))) {
                assertEquals(Outcome.Rejected(Reject.NOT_APPLICABLE), Engine.reduce(c, s, Intent.EnterSafeState).outcome)
                assertEquals(Outcome.Rejected(Reject.NOT_APPLICABLE), Engine.reduce(c, s, Intent.Repair("REPLACE_PATH")).outcome)
            }
            assertEquals(Outcome.Rejected(Reject.WRONG_PHASE), Engine.reduce(c, withFacts(c), Intent.ConfirmResolution).outcome)
            assertEquals(Outcome.Rejected(Reject.WRONG_PHASE), Engine.reduce(c, diagnosed(c), Intent.RunVerification).outcome)
            assertEquals(Outcome.Rejected(Reject.WRONG_PHASE), Engine.reduce(c, diagnosed(c), Intent.ToggleCheck(c.checks.first().id)).outcome)
            assertEquals(Outcome.Rejected(Reject.UNKNOWN_ID), Engine.reduce(c, started(c), Intent.Inspect("nowhere", "log")).outcome)
        }
    }

    @Test fun incompleteVerificationIsRejectedWithoutAdvancingScore() {
        for (c in all) {
            val weak = c.checks.first { it.role == CheckRole.WEAK }
            val none = Engine.reduce(c, confirmed(c), Intent.RunVerification)
            assertEquals(Outcome.Rejected(Reject.VERIFICATION_INCOMPLETE), none.outcome)
            assertEquals(0, none.state.sampleMinutes) // nothing chosen, nothing run
            val onlyWeak = run(c, confirmed(c), Intent.ToggleCheck(weak.id))
            val step = Engine.reduce(c, onlyWeak, Intent.RunVerification)
            assertEquals(Outcome.Rejected(Reject.VERIFICATION_INCOMPLETE), step.outcome)
            assertEquals(Phase.REPAIRED, step.state.phase); assertEquals(c.sim.sampleMinutes, step.state.sampleMinutes)
            assertTrue(step.state.feedback.contains(weak.why))
            val oneRequired = run(c, confirmed(c), Intent.ToggleCheck(required(c).first().let { (it as Intent.ToggleCheck).checkId }))
            assertEquals(Outcome.Rejected(Reject.VERIFICATION_INCOMPLETE), Engine.reduce(c, oneRequired, Intent.RunVerification).outcome)
            // Repeating the identical insufficient attempt costs nothing extra.
            val again = run(c, step.state, Intent.RunVerification)
            assertEquals(1, again.incompleteAttempts.size)
        }
    }

    @Test fun coldBatteryWarmsIntoRangeAndResumesCharge() {
        val d = diagnosed(c07)
        val t0 = Engine.telemetry(c07, d)
        assertEquals(2, t0.batteryTempC); assertEquals(0, t0.batteryChargeW); assertFalse(t0.bmsAllowsCharging)
        assertEquals("Held · cold", t0.chargeStage); assertEquals("NORMAL", t0.inverterStatus)
        assertEquals("CHG_INHIBIT_COLD", Sim.faulted(c07).eventCode)
        // Confirming only records the finding; the warm period is the verification window.
        assertEquals(2, Engine.telemetry(c07, run(c07, d, Intent.ConfirmResolution)).batteryTempC)
        val s = solved(c07)
        assertEquals(Phase.DEBRIEF, s.phase); assertTrue(s.verification!!.passed); assertEquals(100, s.bestScore)
        assertEquals("Withheld (battery below allowed range)", reading(s, "Charge permission").before)
        assertEquals("Active", reading(s, "Charge permission").after)
        assertEquals("0 W", reading(s, "Charge power").before); assertEquals("1200 W", reading(s, "Charge power").after)
        val t = Engine.telemetry(c07, s)
        assertEquals(11, t.batteryTempC); assertEquals(1200, t.batteryChargeW); assertTrue(t.bmsAllowsCharging)
        assertEquals(1800, t.pvPowerW); assertEquals(600, t.loadW) // same light and load in both samples
        assertEquals(54.0 + 1200 * 0.95 * 0.75 / 10000 * 100, t.socPercent, 0.001) // charging only from 08:25, when the battery reached its minimum
        assertEquals("Bulk", t.chargeStage)
        // Supporting temperature check measures the range.
        val temp = Sim.reading(c07, c07.checks.first { it.id == Sim.TEMP_RANGE })
        assertEquals("2 °C (below range)", temp.before); assertEquals("11 °C (in range)", temp.after); assertTrue(temp.ok)
    }

    @Test fun coldVerificationFailsWhenTheBatteryNeverWarms() {
        val stuck = c07.copy(sim = c07.sim.copy(afterBatteryTempC = 2))
        val s = run(stuck, confirmed(stuck), *required(stuck), Intent.RunVerification)
        assertEquals(Phase.REPAIRED, s.phase); assertFalse(s.verification!!.passed)
        assertEquals(Outcome.Rejected(Reject.VERIFICATION_FAILED), Engine.reduce(stuck, run(stuck, confirmed(stuck), *required(stuck)), Intent.RunVerification).outcome)
        // A battery that was never cold cannot prove a warm-up.
        val warm = c07.copy(sim = c07.sim.copy(batteryTempC = 12))
        assertFalse(Sim.reading(warm, warm.checks.first { it.id == Sim.PERMISSION_STATE }).ok)
        assertFalse(Sim.reading(warm, warm.checks.first { it.id == Sim.TEMP_RANGE }).ok)
    }

    @Test fun nearlyFullBatteryTapersThenAcceptsFullSurplusAtLowerCharge() {
        val t0 = Engine.telemetry(c08, diagnosed(c08))
        assertEquals(450, t0.batteryChargeW); assertEquals(1850, t0.exportW); assertEquals("Taper", t0.chargeStage)
        assertEquals("NORMAL", t0.inverterStatus); assertTrue(t0.bmsAllowsCharging)
        assertEquals("CHG_TAPER_ACTIVE", Sim.faulted(c08).eventCode)
        val s = solved(c08)
        assertEquals(Phase.DEBRIEF, s.phase); assertTrue(s.verification!!.passed); assertEquals(100, s.bestScore)
        val cmp = reading(s, "Charge vs available surplus")
        assertEquals("450 W of 2300 W at 97%", cmp.before); assertEquals("2300 W of 2300 W at 62%", cmp.after)
        assertTrue(reading(s, "Energy balance").ok)
        val t = Engine.telemetry(c08, s)
        assertEquals(2300, t.batteryChargeW); assertEquals(0, t.exportW); assertEquals("Bulk", t.chargeStage); assertEquals(62.0 + 2300 * 0.95 * (20 / 60.0) / 10000 * 100, t.socPercent, 0.05)
        // Supporting check: the top climbs slower than the lower reference and never passes 100%.
        val cap = Sim.reading(c08, c08.checks.first { it.id == Sim.SOC_CAP })
        assertEquals("97% → 98% in 20 virtual min (average 309 W as the limit falls)", cap.before); assertTrue(cap.ok)
    }

    @Test fun socIsCappedAtFullAndAFullBatteryTakesNothing() {
        val nearly = c08.copy(sim = c08.sim.copy(socPercent = 99.9, sampleMinutes = 120))
        val v = SimView(nearly.sim, faultActive = true, lockout = false, minutes = 120)
        assertEquals(100.0, v.socPercent, 0.0)
        val full = c08.copy(sim = c08.sim.copy(socPercent = 100.0))
        val f = Sim.faulted(full)
        assertEquals(0, f.chargeW); assertEquals(100.0, f.socPercent, 0.0)
        assertFalse(f.taperActive)
    }

    @Test fun taperProofFailsWithoutAContrastingLowerReference() {
        val flat = c08.copy(sim = c08.sim.copy(afterSocPercent = -1.0))
        assertFalse(Sim.reading(flat, flat.checks.first { it.id == Sim.TAPER_COMPARE }).ok)
        // A battery with no taper at all (always full surplus) is not a taper either.
        val none = c08.copy(sim = c08.sim.copy(taperStartPercent = -1.0))
        assertFalse(Sim.reading(none, none.checks.first { it.id == Sim.TAPER_COMPARE }).ok)
        assertEquals(Outcome.Rejected(Reject.VERIFICATION_FAILED),
            Engine.reduce(flat, run(flat, confirmed(flat), *required(flat)), Intent.RunVerification).outcome)
    }

    @Test fun houseLoadDrainsBatteryUntilTheScheduledLoadEnds() {
        val d = diagnosed(c09)
        val t0 = Engine.telemetry(c09, d)
        assertEquals(3200, t0.loadW); assertEquals(2400, t0.pvPowerW); assertEquals(800, t0.dischargeW)
        assertEquals(0, t0.batteryChargeW); assertEquals(0, t0.exportW); assertTrue(t0.bmsAllowsCharging); assertEquals("NORMAL", t0.inverterStatus)
        val s = solved(c09)
        assertEquals(Phase.DEBRIEF, s.phase); assertTrue(s.verification!!.passed); assertEquals(100, s.bestScore)
        assertEquals("3200 W", reading(s, "House load").before); assertEquals("700 W", reading(s, "House load").after)
        val bal = reading(s, "Energy balance")
        assertEquals("solar 2400 W + battery 800 W = house 3200 W + charge 0 W + export 0 W", bal.before)
        assertEquals("solar 2400 W + battery 0 W = house 700 W + charge 1700 W + export 0 W", bal.after)
        val t = Engine.telemetry(c09, s)
        assertEquals(700, t.loadW); assertEquals(1700, t.batteryChargeW); assertEquals(0, t.dischargeW); assertEquals(2400, t.pvPowerW)
        // 14:10 → 15:05 the battery gave 800 W (about 842 W from the cells), so the 15:05 sample starts near 62.3%.
        assertEquals(62.3 + 1700 * 0.95 * (20 / 60.0) / 10000 * 100, t.socPercent, 0.05)
        // Household load stays separate from battery and export.
        assertEquals(t.pvPowerW, t.loadW + t.batteryChargeW + t.exportW)
        val net = Sim.reading(c09, c09.checks.first { it.id == Sim.CHARGE_BALANCE })
        assertEquals("-800 W (supplying house)", net.before); assertTrue(net.ok)
    }

    @Test fun loadProofFailsIfTheLoadNeverReturnsToOrdinaryDemand() {
        val steady = c09.copy(sim = c09.sim.copy(afterLoadW = -1))
        assertFalse(Sim.reading(steady, steady.checks.first { it.id == Sim.LOAD_DROP }).ok)
        assertFalse(Sim.reading(steady, steady.checks.first { it.id == Sim.ENERGY_BALANCE }).ok) // nothing changed to prove
        assertEquals(Outcome.Rejected(Reject.VERIFICATION_FAILED),
            Engine.reduce(steady, run(steady, confirmed(steady), *required(steady)), Intent.RunVerification).outcome)
    }

    @Test fun idempotencyReplayAndBestScore() {
        for (c in all) {
            val done = solved(c)
            assertEquals(Outcome.Rejected(Reject.WRONG_PHASE), Engine.reduce(c, done, Intent.RunVerification).outcome)
            assertEquals(Outcome.Rejected(Reject.WRONG_PHASE), Engine.reduce(c, done, Intent.ConfirmResolution).outcome)
            assertEquals(Outcome.Rejected(Reject.WRONG_PHASE), Engine.reduce(c, confirmed(c), Intent.ConfirmResolution).outcome)
            assertEquals(Outcome.Rejected(Reject.WRONG_PHASE), Engine.reduce(c, done, Intent.Inspect(c.hotspots.first().id, c.tools.first().id)).outcome)
            val replay = run(c, done, Intent.Replay)
            assertEquals(Phase.INSPECT, replay.phase); assertEquals(100, replay.bestScore); assertTrue(replay.observations.isEmpty())
            assertEquals(Phase.BRIEFING, run(c, done, Intent.ReturnHome).phase)
            assertEquals(c.sim.socPercent, Engine.telemetry(c, replay).socPercent, 0.001) // replay returns to the inspected sample
        }
    }

    @Test fun wrongGuessesAndDuplicatesCostEfficiencyConsistently() {
        for (c in all) {
            val wrong = c.hypotheses.first { !it.correct }.id
            val s = run(c, withFacts(c), Intent.SubmitHypothesis(wrong), Intent.SubmitHypothesis(wrong), Intent.Inspect(c.hotspots.first().id, c.tools.first().id),
                Intent.SubmitHypothesis(correct(c)), Intent.ConfirmResolution, *required(c), Intent.RunVerification)
            assertEquals(1, s.wrongGuesses.size) // repeated wrong guess is deduplicated
            assertEquals(Phase.DEBRIEF, s.phase)
            assertTrue(Engine.score(c, s) in 90..99)
        }
    }

    @Test fun snapshotsResumeEveryPhaseAndKeepEarlierCases() {
        val progress = SavedProgress("C09", mapOf(
            "C03" to started(c03), "C06" to started(c06),
            "C07" to diagnosed(c07), "C08" to confirmed(c08), "C09" to run(c09, confirmed(c09), Intent.ToggleCheck(Sim.LOAD_DROP)),
        ))
        val back = SnapshotCodec.decode(SnapshotCodec.encode(progress))!!
        assertEquals(progress, back)
        assertEquals(Phase.DIAGNOSED, back.states.getValue("C07").phase)
        assertEquals(Phase.REPAIRED, back.states.getValue("C08").phase)
        assertEquals(listOf(Sim.LOAD_DROP), back.states.getValue("C09").selectedChecks)
        // A resumed save keeps playing from where it was.
        val resumed = run(c09, back.states.getValue("C09"), Intent.ToggleCheck(Sim.ENERGY_BALANCE), Intent.RunVerification)
        assertEquals(Phase.DEBRIEF, resumed.phase)
        // Completed case round-trips with its measured readings.
        val done = SavedProgress("C07", mapOf("C07" to solved(c07)))
        assertEquals(done, SnapshotCodec.decode(SnapshotCodec.encode(done)))
    }

    @Test fun legacyCasesAreUnchangedByTheNewModel() {
        val evidence = arrayOf(Intent.Inspect("pv", "multimeter"), Intent.Inspect("battery", "multimeter"), Intent.Inspect("inverter", "log"))
        val s = run(c03, started(c03), *evidence, Intent.SubmitHypothesis("BATT_PATH_INTERRUPTED"), Intent.EnterSafeState, Intent.Repair("REPLACE_PATH"),
            Intent.ToggleCheck(Sim.CHARGE_POWER), Intent.ToggleCheck(Sim.SOC_TREND), Intent.RunVerification)
        assertEquals(100, s.bestScore); assertEquals(1700, Engine.telemetry(c03, s).batteryChargeW)
        val t = Engine.telemetry(c03, started(c03))
        assertNull(t.batteryTempC); assertEquals("", t.chargeStage); assertEquals(0, t.dischargeW)
        // C06's battery at 100% still accepts nothing and the grid restoration still exports.
        assertEquals(0, Engine.telemetry(c06, started(c06)).batteryChargeW)
        // An old save without any of the new fields still decodes.
        val legacy = """{"version":2,"activeCaseId":"C03","cases":{"C03":{"phase":"INSPECT","observations":["pv_multimeter"]}}}"""
        assertEquals(Phase.INSPECT, SnapshotCodec.decode(legacy)!!.states.getValue("C03").phase)
    }

    @Test fun contextReadoutFollowsTheSharedSimulation() {
        fun items(c: CaseDef, s: MissionState) = readoutItems(c.readout, Engine.telemetry(c, s)).associate { it.label to it.value }
        assertEquals(mapOf("Battery temp" to "2 °C", "House load" to "0.6 kW"), items(c07, started(c07)))
        assertEquals("11 °C", items(c07, solved(c07))["Battery temp"])
        assertEquals(mapOf("House load" to "0.7 kW", "Spare solar" to "2.3 kW"), items(c08, started(c08)))
        assertEquals(mapOf("House load" to "3.2 kW", "Battery supplying" to "800 W"), items(c09, started(c09)))
        assertEquals(mapOf("House load" to "0.7 kW", "Battery charging" to "1700 W"), items(c09, solved(c09)))
        assertTrue(readoutItems(emptyList(), Engine.telemetry(c03, started(c03))).isEmpty())
    }
}

package com.solarfaultdetective.game.core.data

import com.solarfaultdetective.game.core.engine.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class SnapshotCodecTest {
    private val a = load("c03_battery_not_charging.json")
    private val b = load("c03b_battery_not_charging.json")

    // Callouts as older saves play them (no hands-on bench), so one-tap readings still credit the clue.
    private fun load(name: String): CaseDef = com.solarfaultdetective.game.core.engine.loadLegacyCase(name)

    private fun v1(state: String, best: Int = 0) =
        """{"version":1,"caseId":"C03","state":{"phase":"$state","observations":["pv_multimeter","inverter_log"],"duplicateTaps":0,"wrongGuesses":[],"feedback":"x","bestScore":$best}}"""

    @Test fun v1InspectSaveResumesAndNeedsTheNewPermissionClue() {
        val p = SnapshotCodec.decode(v1("INSPECT"))!!
        assertEquals("C03", p.activeCaseId)
        val s = p.states.getValue("C03")
        assertEquals(Phase.INSPECT, s.phase)
        assertEquals(listOf("pv_multimeter", "inverter_log"), s.observations) // nothing lost
        assertFalse(s.evidenceCredit)
        assertEquals(listOf("BATT_OK_TO_CHARGE"), Engine.missingRequired(a, s))
        assertEquals(Outcome.Rejected(Reject.EVIDENCE_REQUIRED), Engine.reduce(a, s, Intent.SubmitHypothesis("BATT_PATH_INTERRUPTED")).outcome)
        // Progress carries on after reading the battery.
        val s2 = Engine.reduce(a, s, Intent.Inspect("battery", "multimeter")).state
        assertEquals(Outcome.Accepted, Engine.reduce(a, s2, Intent.SubmitHypothesis("BATT_PATH_INTERRUPTED")).outcome)
    }

    @Test fun v1MidPhaseSavesNeverAuthorizeARepairAndKeepEvidenceScore() {
        for (phase in listOf("DIAGNOSED", "SAFE")) {
            val s = SnapshotCodec.decode(v1(phase))!!.states.getValue("C03")
            assertEquals(Phase.valueOf(phase), s.phase)
            assertTrue(s.evidenceCredit)
            assertEquals(35 + 25 + (if (phase == "SAFE") 20 else 0), Engine.score(a, s))
        }
        val diagnosed = SnapshotCodec.decode(v1("DIAGNOSED"))!!.states.getValue("C03")
        assertEquals(Outcome.Rejected(Reject.SAFETY_GATE), Engine.reduce(a, diagnosed, Intent.Repair("REPLACE_PATH")).outcome)
        val safe = SnapshotCodec.decode(v1("SAFE"))!!.states.getValue("C03")
        assertEquals(Phase.SAFE, Engine.reduce(a, safe, Intent.RunVerification).state.phase) // still needs the repair
        assertEquals("LOCKOUT", Engine.telemetry(a, safe).inverterStatus)
    }

    @Test fun v1RepairedSaveStillRequiresPlayerChosenVerification() {
        val s = SnapshotCodec.decode(v1("REPAIRED", best = 0))!!.states.getValue("C03")
        assertEquals(Phase.REPAIRED, s.phase)
        val step = Engine.reduce(a, s, Intent.RunVerification)
        assertEquals(Outcome.Rejected(Reject.VERIFICATION_INCOMPLETE), step.outcome)
        assertNull(step.state.verification)
        val done = listOf(Sim.CHARGE_POWER, Sim.SOC_TREND).fold(s) { st, id -> Engine.reduce(a, st, Intent.ToggleCheck(id)).state }
        val fin = Engine.reduce(a, done, Intent.RunVerification).state
        assertEquals(Phase.DEBRIEF, fin.phase)
        assertEquals(100, Engine.score(a, fin)) // evidence credit carried over from the old gate
    }

    @Test fun v1CompletedSaveKeepsReadingsBestScoreAndTelemetry() {
        val text = """{"version":1,"caseId":"C03","state":{"phase":"DEBRIEF","observations":["pv_multimeter","inverter_log"],
            "duplicateTaps":0,"wrongGuesses":[],"feedback":"Verification complete.","bestScore":100,
            "verification":{"readings":[{"label":"Inverter","before":"WARNING","after":"NORMAL","ok":true},
            {"label":"Virtual charge","before":"0 W","after":"1700 W","ok":true}],"passed":true}}}"""
        val s = SnapshotCodec.decode(text)!!.states.getValue("C03")
        assertEquals(Phase.DEBRIEF, s.phase); assertEquals(100, s.bestScore)
        assertEquals(2, s.verification!!.readings.size); assertEquals("", s.verification!!.readings[0].role)
        assertEquals(100, Engine.score(a, s)) // not reduced by the new third clue
        val t = Engine.telemetry(a, s)
        assertEquals("NORMAL", t.inverterStatus); assertEquals(1700, t.batteryChargeW); assertEquals(12.0 + 1700 * 0.95 * 0.25 / 10000 * 100, t.socPercent, 1e-9) // 5% charge loss
        // Replay keeps best score and starts clean.
        val r = Engine.reduce(a, s, Intent.Replay).state
        assertEquals(Phase.INSPECT, r.phase); assertEquals(100, r.bestScore)
    }

    @Test fun v2RoundTripKeepsBothCalloutsIndependent() {
        val sa = Engine.reduce(a, Engine.reduce(a, MissionState(), Intent.Start).state, Intent.Inspect("pv", "multimeter")).state
        val sb = listOf(Intent.Start, Intent.Inspect("battery", "multimeter"), Intent.Inspect("pv", "clamp"), Intent.Inspect("inverter", "log"),
            Intent.SubmitHypothesis("CONTROLLER_INHIBIT"), Intent.EnterSafeState, Intent.Repair("CLEAR_HOLD"),
            Intent.ToggleCheck(Sim.PV_OUTPUT), Intent.RunVerification).fold(MissionState(bestScore = 90)) { st, i -> Engine.reduce(b, st, i).state }
        assertEquals(Phase.REPAIRED, sb.phase)
        val text = SnapshotCodec.encode(SavedProgress("C03B", mapOf("C03" to sa, "C03B" to sb)))
        val back = SnapshotCodec.decode(text)!!
        assertEquals("C03B", back.activeCaseId)
        assertEquals(sa, back.states["C03"]); assertEquals(sb, back.states["C03B"])
        // Exact resume: ticked checks and the already-run window survive.
        assertEquals(listOf(Sim.PV_OUTPUT), back.states.getValue("C03B").selectedChecks)
        assertEquals(15, back.states.getValue("C03B").sampleMinutes)
        assertEquals(90, back.states.getValue("C03B").bestScore)
        assertEquals(Phase.INSPECT, back.states.getValue("C03").phase)
    }

    @Test fun corruptOrUnknownVersionIsIgnored() {
        assertNull(SnapshotCodec.decode("not json"))
        assertNull(SnapshotCodec.decode("""{"version":99,"activeCaseId":"C03","cases":{}}"""))
        assertNull(SnapshotCodec.decode("""{"caseId":"C03"}"""))
        assertNull(SnapshotCodec.decode(""))
    }

    @Test fun preV3SavesHaveTheirMeasurementsRefreshedToTheCurrentModel() {
        val c08 = loadCase("c08_battery_nearly_full.json")
        fun run(s: MissionState, vararg i: Intent) = i.fold(s) { st, intent -> Engine.reduce(c08, st, intent).state }
        val solved = run(
            MissionState(), Intent.Start, Intent.Inspect("battery", "log"), Intent.Inspect("inverter", "clamp"), *Field.demo(c08).toTypedArray(),
            Intent.SubmitHypothesis(c08.hypotheses.first { it.correct }.id), Intent.ConfirmResolution,
            *c08.checks.filter { it.role == CheckRole.REQUIRED }.map { Intent.ToggleCheck(it.id) }.toTypedArray(), Intent.RunVerification,
        )
        assertEquals(Phase.DEBRIEF, solved.phase)
        // What the old model saved: a fixed 400 W taper, in the debrief and the recorder's note.
        val v = solved.verification!!
        val old = solved.copy(
            verification = v.copy(readings = v.readings.map { it.copy(before = it.before.replace("450 W", "400 W")) }),
            fieldRecord = solved.fieldRecord.replace("450 W", "400 W"), bestScore = 97,
        )
        assertTrue(old.verification!!.readings.any { "400 W" in it.before }); assertTrue("400 W" in old.fieldRecord)
        val v2 = SnapshotCodec.encode(SavedProgress("C08", mapOf("C08" to old))).replace("\"version\":5", "\"version\":2")
        val back = SnapshotCodec.decode(v2, listOf(c08))!!.states.getValue("C08")
        assertEquals(solved.verification!!.readings, back.verification!!.readings)
        assertEquals(solved.fieldRecord, back.fieldRecord)
        // Only measurements change: phase, choices and best score are the player's.
        assertEquals(Phase.DEBRIEF, back.phase); assertEquals(97, back.bestScore); assertEquals(old.selectedChecks, back.selectedChecks)
        // A v3 save predates the clamp-rating and resized-inverter models, so it is re-read too.
        val v3old = SnapshotCodec.encode(SavedProgress("C08", mapOf("C08" to old))).replace("\"version\":5", "\"version\":3")
        assertEquals(solved.fieldRecord, SnapshotCodec.decode(v3old, listOf(c08))!!.states.getValue("C08").fieldRecord)
        // A v4 save predates per-input C02 readings, per-string C10 readings and the site / stale limit wording.
        val v4old = SnapshotCodec.encode(SavedProgress("C08", mapOf("C08" to old))).replace("\"version\":5", "\"version\":4")
        assertEquals(solved.fieldRecord, SnapshotCodec.decode(v4old, listOf(c08))!!.states.getValue("C08").fieldRecord)
        // A current save is trusted as written.
        val v3 = SnapshotCodec.encode(SavedProgress("C08", mapOf("C08" to old)))
        assertEquals(old, SnapshotCodec.decode(v3, listOf(c08))!!.states.getValue("C08"))
    }
}

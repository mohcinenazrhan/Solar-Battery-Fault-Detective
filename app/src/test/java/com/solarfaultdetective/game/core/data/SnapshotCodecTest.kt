package com.solarfaultdetective.game.core.data

import com.solarfaultdetective.game.core.engine.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class SnapshotCodecTest {
    private val a = load("c03_battery_not_charging.json")
    private val b = load("c03b_battery_not_charging.json")

    private fun load(name: String): CaseDef = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString(
        CaseDef.serializer(),
        listOf("src/main/assets/content/$name", "app/src/main/assets/content/$name").map(::File).first { it.exists() }.readText(),
    )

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
        assertEquals("NORMAL", t.inverterStatus); assertEquals(1700, t.batteryChargeW); assertEquals(16.25, t.socPercent, 1e-9)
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
}

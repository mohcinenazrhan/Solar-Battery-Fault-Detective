package com.solarfaultdetective.game.core.engine

import com.solarfaultdetective.game.core.data.ScenarioLoader
import org.junit.Assert.*
import org.junit.Test

/** C19 (open input), C20 (AC cable voltage rise) and C21 (damp start-up insulation check): model, benches and end-to-end play. */
class InputVoltageStartCasesTest {
    private val c19 = loadCase("c19_one_input_dead.json")
    private val c20 = loadCase("c20_noon_dropouts.json")
    private val c21 = loadCase("c21_damp_mornings.json")
    private val all = listOf(c19, c20, c21)

    private fun run(c: CaseDef, s: MissionState, vararg i: Intent) = i.fold(s) { st, intent -> Engine.reduce(c, st, intent).state }
    private fun started(c: CaseDef) = run(c, MissionState(), Intent.Start)
    private fun correct(c: CaseDef) = Intent.SubmitHypothesis(c.hypotheses.first { it.correct }.id)
    private fun required(c: CaseDef) = c.checks.filter { it.role == CheckRole.REQUIRED }.map { Intent.ToggleCheck(it.id) }.toTypedArray()
    private fun walk(c: CaseDef, from: MissionState): MissionState {
        var s = from
        while (true) { val g = Guide.next(c, s) ?: break; s = run(c, s, *guideIntents(c, g).toTypedArray()) }
        return s
    }
    private fun fix(c: CaseDef) = c.repairs.first { it.fixes == c.sim.fault }.id
    private fun repaired(c: CaseDef) = run(c, walk(c, started(c)), correct(c), Intent.EnterSafeState, Intent.Repair(fix(c)))

    /** Logs [ids] on the bench and records; true when the bench accepted the comparison and asks its reading question. */
    private fun records(c: CaseDef, vararg ids: String): Boolean {
        val logged = ids.fold(started(c)) { s, id -> run(c, s, Intent.FieldAdjust(id), Intent.FieldLog) }
        return Engine.reduce(c, logged, Intent.FieldRecord).state.fieldAsk
    }
    private fun pairs(c: CaseDef) = c.field!!.slots.flatMap { a -> c.field!!.slots.filter { it.id > a.id }.map { a to it } }

    @Test fun registeredOutsideTheDailyAndPlacedInTheCasebook() {
        val ids = ScenarioLoader.FILES.takeLast(3).map { loadCase(it.removePrefix("content/")).id }
        assertEquals(listOf("C19", "C20", "C21"), ids)
        assertTrue(Drill.NOT_IN_DAILY.containsAll(ids))
        assertEquals(listOf(FieldKind.INPUT_COMPARE, FieldKind.VOLTAGE_TRACE, FieldKind.START_LOG), all.map { it.field!!.kind })
        assertEquals(listOf(FaultKind.INPUT_OPEN, FaultKind.VOLTAGE_RISE, FaultKind.INSULATION_LOW), all.map { it.sim.fault })
    }

    @Test fun modelGivesEachFaultItsInstrumentSignature() {
        // C19: Input 2 gives nothing, Input 1 its share; no warning is raised; the repair restores both.
        val b19 = Sim.faulted(c19); val a19 = Sim.afterWindow(c19)
        assertEquals(0, b19.input2W); assertEquals(1800, b19.input1W); assertEquals(1800, b19.pvPowerW)
        assertEquals("NORMAL", b19.inverterStatus); assertEquals("NO_ACTIVE_EVENT", b19.eventCode)
        assertTrue(a19.input1W > 0 && a19.input2W > 0); assertEquals(3600, a19.pvPowerW)
        assertEquals(b19.availablePvW, a19.pvPowerW)
        // C20: the meter is below the limit; the cable's rise takes the terminals to it, and the inverter stops.
        val b20 = Sim.faulted(c20); val a20 = Sim.afterWindow(c20)
        assertTrue(c20.sim.gridVoltageV < c20.sim.tripVoltageV)
        assertEquals(254, b20.terminalV); assertTrue(b20.voltageTripped); assertEquals(0, b20.pvPowerW)
        assertEquals("GRID FAULT", b20.inverterStatus); assertEquals("AC_VOLTAGE_TRIP", b20.eventCode)
        assertEquals(250, a20.terminalV); assertFalse(a20.voltageTripped); assertEquals(4800, a20.pvPowerW)
        assertEquals(1, c20.sim.fixedRiseV) // the debrief says the rise fell to "about 1 V"
        // C21: daylight, but the start check reads below its limit until the repair.
        val b21 = Sim.faulted(c21); val a21 = Sim.afterWindow(c21)
        assertTrue(b21.isoBlocked); assertEquals(0, b21.pvPowerW); assertEquals("WAITING", b21.inverterStatus)
        assertEquals("START_CHECK_FAIL", b21.eventCode); assertTrue(b21.lightWm2 >= Field.START_WM2)
        assertFalse(a21.isoBlocked); assertEquals(1900, a21.pvPowerW); assertEquals("NORMAL", a21.inverterStatus)
    }

    @Test fun benchSlotsAgreeWithTheModel() {
        // C19: every logged time has Input 2 at 0 W, Input 1 at the case's share of the light, and the total equal to Input 1.
        for (s in c19.field!!.slots) {
            assertEquals(s.id, 0, s.stringW[1]); assertEquals(s.id, s.pvPowerW, s.stringW[0])
            assertEquals(s.id, Sim.faulted(c19).expectedPvW(s.lightWm2) / 2.0, s.stringW[0].toDouble(), 10.0)
        }
        // C20: dropouts are exactly the slots at or above the trip limit; the log names 11:20, 12:40 and 13:10.
        for (s in c20.field!!.slots) assertEquals(s.id, s.inverterV >= c20.sim.tripVoltageV, s.pvPowerW == 0)
        assertEquals(listOf("11:20", "12:40", "13:10"), c20.field!!.slots.filter { it.pvPowerW == 0 }.map { it.time })
        assertTrue(c20.field!!.slots.any { it.time == c20.sim.timeLabel && it.pvPowerW == 0 && it.lightWm2 == c20.sim.irradianceWm2 })
        // C21: the inverter runs exactly when the reading is above the limit; the inspected moment is a blocked slot.
        for (s in c21.field!!.slots) assertEquals(s.id, s.isoKohm >= c21.sim.isoLimitKohm, s.pvPowerW > 0)
        assertTrue(c21.field!!.slots.any { it.time == c21.sim.timeLabel && it.pvPowerW == 0 && it.lightWm2 == c21.sim.irradianceWm2 && it.isoKohm == c21.sim.isoKohm })
        // The history logs quote the bench's own numbers.
        fun log(c: CaseDef) = c.observations.single { it.id == "pv_log" }.text
        val s19 = c19.field!!.slots
        assertTrue(log(c19).contains("from ${s19.minOf { it.stringW[0] }} W in weak light to ${s19.maxOf { it.stringW[0] }} W"))
        val s20 = c20.field!!.slots
        val drops = s20.filter { it.pvPowerW == 0 }
        assertTrue(log(c20).contains("at ${drops.minOf { it.inverterV }} to ${drops.maxOf { it.inverterV }} V"))
        assertTrue(s20.filter { it.time in setOf("11:30", "13:30") }.all { it.pvPowerW > 0 && it.inverterV == 252 } && log(c20).contains("ran at 252 V"))
        val s21 = c21.field!!.slots
        assertEquals(listOf(1600, 1700), listOf("tue-0830", "thu-0830").map { id -> s21.single { it.id == id }.isoKohm })
        assertTrue(log(c21).contains("1600 and 1700 kΩ"))
    }

    @Test fun benchesRefuseComparisonsThatProveNothing() {
        assertFalse(records(c19, "mon-1300")) // one reading
        assertFalse(records(c19, "mon-1300", "tue-1200")) // light too close
        assertTrue(records(c19, "mon-0830", "mon-1300"))
        assertFalse(records(c20, "t1240", "t1310")) // two dropouts
        assertFalse(records(c20, "t0830", "t1330")) // two running times
        assertFalse(records(c20, "t1240", "t1000")) // light does not match
        assertTrue(records(c20, "t1240", "t1330"))
        assertFalse(records(c21, "mon-0730", "tue-0830")) // waiting before the start light does not count
        assertFalse(records(c21, "wed-0815", "wed-1100")) // light does not match
        assertTrue(records(c21, "mon-0830", "tue-0830"))
    }

    /** Every pair the bench accepts makes every wrong reading answer false, as its feedback says. */
    @Test fun wrongReadingAnswersAreFalseAtEveryAcceptedPair() {
        fun slot(c: CaseDef, id: String) = c.field!!.slots.single { it.id == id }
        val p19 = pairs(c19).filter { (a, b) -> records(c19, a.id, b.id) }
        assertTrue(p19.isNotEmpty())
        for ((a, b) in p19) {
            val (lo, hi) = listOf(a, b).sortedBy { it.lightWm2 }
            assertTrue(a.stringW[1] == 0 && b.stringW[1] == 0 && lo.stringW[0] in 1 until hi.stringW[0])
        }
        val p20 = pairs(c20).filter { (a, b) -> records(c20, a.id, b.id) }
        assertTrue(p20.isNotEmpty())
        for ((a, b) in p20) {
            val (d, r) = if (a.pvPowerW == 0) a to b else b to a
            assertTrue("${d.id} ${r.id}", r.pvPowerW > 0 && d.inverterV > r.inverterV && d.inverterV >= c20.sim.tripVoltageV && r.inverterV < c20.sim.tripVoltageV)
            assertTrue(kotlin.math.abs(d.lightWm2 - r.lightWm2) <= maxOf(d.lightWm2, r.lightWm2) / 10)
        }
        val p21 = pairs(c21).filter { (a, b) -> records(c21, a.id, b.id) }
        assertTrue(p21.isNotEmpty())
        fun minutes(t: String) = t.substringBefore(':').toInt() * 60 + t.substringAfter(':').toInt()
        for ((a, b) in p21) {
            val (w, r) = if (a.pvPowerW == 0) a to b else b to a
            assertTrue(w.isoKohm < c21.sim.isoLimitKohm && r.isoKohm >= c21.sim.isoLimitKohm)
            assertTrue(kotlin.math.abs(w.lightWm2 - r.lightWm2) <= maxOf(w.lightWm2, r.lightWm2) / 10)
            assertTrue("same time of morning on different days", w.day != r.day && kotlin.math.abs(minutes(w.time) - minutes(r.time)) <= 30)
        }
        assertEquals(setOf("mon-0830"), p21.map { (a, b) -> if (a.pvPowerW == 0) a.id else b.id }.toSet())
        assertNotNull(slot(c21, "tue-0830"))
    }

    @Test fun eachCaseSolvesEndToEndAndRecoversFromWrongChoices() {
        for (c in all) {
            val s0 = started(c)
            assertEquals(c.id, Outcome.Rejected(Reject.EVIDENCE_REQUIRED), Engine.reduce(c, s0, correct(c)).outcome)
            val ready = walk(c, s0)
            assertTrue(c.id, Engine.missingRequired(c, ready).isEmpty() && c.field!!.clue in ready.fieldClues)
            for (h in c.hypotheses.filter { !it.correct }) {
                val st = Engine.reduce(c, ready, Intent.SubmitHypothesis(h.id)).state
                assertEquals("${c.id} ${h.id}", Phase.INSPECT, st.phase)
            }
            // Wrong virtual repairs don't clear the fault; the right one does, and verification passes at 100.
            val safe = run(c, ready, correct(c), Intent.EnterSafeState)
            for (r in c.repairs.filter { it.fixes != c.sim.fault }) {
                val out = Engine.reduce(c, safe, Intent.Repair(r.id))
                assertNotEquals("${c.id} ${r.id}", Phase.REPAIRED, out.state.phase)
                assertFalse(Engine.render(c, r.wrongText).contains('{'))
            }
            val done = run(c, repaired(c), *required(c), Intent.RunVerification)
            assertEquals(c.id, Phase.DEBRIEF, done.phase)
            assertTrue(c.id, done.verification!!.readings.all { it.ok })
            assertEquals(c.id, 100, Engine.score(c, done))
            val texts = listOf(c.briefing, c.debrief, c.verifyHint) + c.observations.map { it.text } + c.hypotheses.map { it.feedback } +
                c.guide.map { it.meaning } + c.repairs.map { it.appliedText }
            for (t in texts) assertFalse("${c.id}: $t", Engine.render(c, t).contains('{'))
        }
    }

    @Test fun repairedSystemFailsTheKeyCheckIfTheFaultStays() {
        // Verification uses the model: with the fault still active after the window, the required check fails.
        for (c in all) {
            val ready = run(c, repaired(c), *required(c))
            val stuck = c.copy(sim = c.sim.copy(fixedRiseV = c.sim.cableRiseV, fixedIsoKohm = c.sim.isoKohm, openInputPercent = c.sim.openInputPercent))
            if (c.id == "C19") continue // C19's after-window always has both inputs; its check compares the inputs directly.
            assertEquals(c.id, Outcome.Rejected(Reject.VERIFICATION_FAILED), Engine.reduce(stuck, ready, Intent.RunVerification).outcome)
        }
    }
}

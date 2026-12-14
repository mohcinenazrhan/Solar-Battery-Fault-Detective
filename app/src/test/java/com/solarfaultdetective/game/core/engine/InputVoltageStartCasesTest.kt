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
        assertEquals(253, b20.terminalV); assertTrue(b20.voltageTripped); assertEquals(0, b20.pvPowerW)
        assertEquals("GRID FAULT", b20.inverterStatus); assertEquals("GRID_DISCONNECT", b20.eventCode)
        assertEquals(250, a20.terminalV); assertFalse(a20.voltageTripped); assertEquals(4800, a20.pvPowerW)
        assertEquals(2, c20.sim.fixedRiseV) // the debrief says the rise fell to "about 2 V"
        assertTrue(Engine.render(c20, c20.debrief).contains("about 2 V"))
        // C21: daylight, but the start check reads below its limit until the repair.
        val b21 = Sim.faulted(c21); val a21 = Sim.afterWindow(c21)
        assertTrue(b21.isoBlocked); assertEquals(0, b21.pvPowerW); assertEquals("WAITING", b21.inverterStatus)
        assertEquals("START_ABORTED", b21.eventCode); assertTrue(b21.lightWm2 >= Field.START_WM2)
        assertFalse(a21.isoBlocked); assertEquals(1900, a21.pvPowerW); assertEquals("NORMAL", a21.inverterStatus)
    }

    @Test fun benchSlotsAgreeWithTheModel() {
        // C19: every logged time has Input 2 at 0 W, Input 1 at the case's share of the light, and the total equal to Input 1.
        for (s in c19.field!!.slots) {
            assertEquals(s.id, 0, s.stringW[1]); assertEquals(s.id, s.pvPowerW, s.stringW[0])
            assertEquals(s.id, Sim.faulted(c19).expectedPvW(s.lightWm2) / 2.0, s.stringW[0].toDouble(), 10.0)
        }
        // C20: dropouts are exactly the slots at or above the trip limit, with the meter below it; running slots follow
        // meter + cable rise scaled by output, and dropouts carry the full-output rise; the log names 11:20, 12:40 and 13:10.
        for (s in c20.field!!.slots) {
            assertEquals(s.id, s.inverterV >= c20.sim.tripVoltageV, s.pvPowerW == 0)
            assertTrue(s.id, s.meterV < c20.sim.tripVoltageV)
            val out = if (s.pvPowerW == 0) s.preTripW else s.pvPowerW
            if (s.pvPowerW == 0) assertTrue(s.id, s.preTripW > 0 && !Sim.faulted(c20).isLow(s.lightWm2, s.preTripW))
            val rise = Math.round(c20.sim.cableRiseV * out / c20.sim.pvPowerW.toDouble()).toInt()
            assertEquals(s.id, s.meterV + rise, s.inverterV)
            if (s.pvPowerW > 0) assertFalse(s.id, Sim.faulted(c20).isLow(s.lightWm2, s.pvPowerW))
        }
        assertTrue(c20.field!!.slots.filter { it.pvPowerW == 0 }.all { it.meterV == c20.sim.gridVoltageV })
        assertEquals(listOf("11:20", "12:40", "13:10"), c20.field!!.slots.filter { it.pvPowerW == 0 }.map { it.time })
        assertTrue(c20.field!!.slots.any { it.time == c20.sim.timeLabel && it.pvPowerW == 0 && it.lightWm2 == c20.sim.irradianceWm2 })
        // C21: the inverter runs exactly when the reading is above the limit; the inspected moment is a blocked slot.
        for (s in c21.field!!.slots) assertEquals(s.id, s.isoKohm >= c21.sim.isoLimitKohm, s.pvPowerW > 0)
        assertTrue(c21.field!!.slots.any { it.time == c21.sim.timeLabel && it.pvPowerW == 0 && it.lightWm2 == c21.sim.irradianceWm2 && it.isoKohm == c21.sim.isoKohm })
        // The history logs quote the bench's own numbers.
        fun log(c: CaseDef) = c.observations.single { it.id == "pv_log" }.text
        val s19 = c19.field!!.slots
        assertTrue(log(c19).contains("Input 1 ${s19.minOf { it.stringW[0] }} W") && log(c19).contains("Input 1 ${s19.maxOf { it.stringW[0] }} W"))
        for (t in listOf(log(c19), c19.guide.last().meaning)) assertFalse(t, t.contains("followed the light") || t.contains("rose and fell") || t.contains("every light"))
        val s20 = c20.field!!.slots
        val drops = s20.filter { it.pvPowerW == 0 }
        assertTrue(drops.all { it.meterV == 248 && it.inverterV == 253 } && log(c20).contains("the meter read 248 V and the inverter 253 V"))
        assertTrue(log(c20).contains("at ${drops.minOf { it.preTripW }} to ${drops.maxOf { it.preTripW }} W"))
        assertTrue("running slots carry no pre-stop output", s20.filter { it.pvPowerW > 0 }.all { it.preTripW == 0 })
        val early = s20.single { it.time == "08:30" }
        assertTrue(log(c20).contains("At 08:30, at ${early.pvPowerW} W, the meter read ${early.meterV} V and the inverter ${early.inverterV} V"))
        assertTrue(c20.guide.any { it.meaning.contains("before each dropout, near full output, the meter read 248 V and the inverter 253 V") })
        val s21 = c21.field!!.slots
        assertEquals(listOf(1600, 1700), listOf("tue-0830", "thu-0830").map { id -> s21.single { it.id == id }.isoKohm })
        assertTrue(log(c21).contains("1600 and 1700 kΩ"))
    }

    @Test fun startLogDoesNotFlagWaitingBeforeStartLight() {
        val dawn = Field.sampleAt(c21, "mon-0730")!!
        assertTrue(dawn.lightWm2 < Field.START_WM2 && dawn.pvW == 0 && !dawn.low && dawn.belowStart)
        assertEquals("no start check before the start light", 0, dawn.isoKohm)
        assertFalse(Field.sampleAt(c21, "mon-0830")!!.belowStart)
        assertTrue(Field.sampleAt(c21, "mon-0830")!!.low)
    }

    @Test fun inputVerdictQuotesEveryLoggedReading() {
        val logged = listOf("mon-0830", "mon-1000", "mon-1300").fold(started(c19)) { s, id -> run(c19, s, Intent.FieldAdjust(id), Intent.FieldLog) }
        val asked = Engine.reduce(c19, logged, Intent.FieldRecord).state
        val text = Engine.reduce(c19, asked, Intent.FieldInterpret(Field.answer(c19)!!.id)).state.feedback
        assertTrue(text, text.contains("0 W at every reading you logged") && !text.contains("at both") && !text.contains("at any light."))
    }

    @Test fun c20ToldToCompareLowerOutputNotMatchingLight() {
        for (t in listOf(c20.briefing, c20.field!!.instruction)) assertFalse(t, t.contains("same light") || t.contains("matching light"))
        assertTrue(c20.field!!.instruction.contains("lower output"))
        // The briefing stays neutral: it names no mechanism before any clue.
        for (w in listOf("voltage", "output", "cable")) assertFalse(w, c20.briefing.substringAfter("Inspect").contains(w))
    }

    /** Synthetic slots: rules the bundled data happens to satisfy must still be enforced. */
    @Test fun verdictRulesHoldBeyondTheBundledSlots() {
        fun withSlots(c: CaseDef, f: (FieldSlot) -> FieldSlot) = c.copy(field = c.field!!.copy(slots = c.field!!.slots.map(f)))
        // C21: a running reading brighter than the waiting one (within the match tolerance) is refused.
        val bright = withSlots(c21) { if (it.id == "tue-0830") it.copy(lightWm2 = 395) else it }
        assertFalse(records(bright, "mon-0830", "tue-0830"))
        // C20: a gap only 1 V smaller is refused; 2 V smaller is accepted.
        val close = withSlots(c20) { if (it.id == "t0830") it.copy(meterV = 245, inverterV = 249) else it }
        assertFalse(records(close, "t1240", "t0830"))
        val enough = withSlots(c20) { if (it.id == "t0830") it.copy(meterV = 246, inverterV = 249) else it }
        assertTrue(records(enough, "t1240", "t0830"))
        // C20: a dropout whose meter is itself at the limit, or with no meter reading, proves nothing about the cable.
        assertFalse(records(withSlots(c20) { if (it.id == "t1240") it.copy(meterV = 253, inverterV = 258) else it }, "t1240", "t0830"))
        assertFalse(records(withSlots(c20) { if (it.id == "t1240") it.copy(meterV = 0) else it }, "t1240", "t0830"))
        // C20: a running reading at no lower output than before the stop is refused.
        assertFalse(records(withSlots(c20) { if (it.id == "t0830") it.copy(pvPowerW = 4800) else it }, "t1240", "t0830"))
        // C20: with two dropouts logged, the order doesn't matter; a running reading with missing voltages proves nothing.
        val lowDrop = withSlots(c20) { if (it.id == "t1120") it.copy(preTripW = 3000) else it }
        assertTrue(records(lowDrop, "t1120", "t1240", "t1000"))
        assertTrue(records(lowDrop, "t1240", "t1120", "t1000"))
        assertFalse(records(withSlots(c20) { if (it.id == "t0830") it.copy(meterV = 0, inverterV = 0) else it }, "t1240", "t0830"))
        assertFalse(records(withSlots(c20) { if (it.id == "t1240") it.copy(preTripW = 0) else it }, "t1240", "t0830"))
        // C21: the first light-matched pair failing the insulation test does not hide a later pair that passes.
        val wet = withSlots(c21) { if (it.id == "tue-0830") it.copy(isoKohm = 80) else it }
        assertTrue(records(wet, "mon-0830", "tue-0830", "thu-0830"))
        // An authored timeline without slots fails loudly at its default, not with an index error deep in the UI.
        val empty = c21.copy(field = c21.field!!.copy(slots = emptyList()))
        assertEquals("C21: a timeline bench needs slots", assertThrows(IllegalArgumentException::class.java) { Field.validate(empty) }.message)
        for (c in ScenarioLoader.FILES.map { loadCase(it.removePrefix("content/")) }) Field.validate(c)
    }

    @Test fun reviewRoundFourRules() {
        fun withSlots(c: CaseDef, f: (FieldSlot) -> FieldSlot) = c.copy(field = c.field!!.copy(slots = c.field!!.slots.map(f)))
        // C21: a daylight wait with no recorded start check proves nothing, and such content is rejected at load.
        val missing = withSlots(c21) { if (it.id == "mon-0830") it.copy(isoKohm = 0) else it }
        assertFalse(records(missing, "mon-0830", "tue-0830"))
        assertThrows(IllegalArgumentException::class.java) { Field.validate(missing) }
        // C20: a running reading with the meter at the limit, or the inverter below the meter, is refused.
        assertFalse(records(withSlots(c20) { if (it.id == "t0830") it.copy(meterV = 253, inverterV = 248) else it }, "t1240", "t0830"))
        assertFalse(records(withSlots(c20) { if (it.id == "t0830") it.copy(meterV = 247, inverterV = 246) else it }, "t1240", "t0830"))
        // A trace with no provable pair is rejected at load.
        assertThrows(IllegalArgumentException::class.java) { Field.validate(withSlots(c20) { it.copy(preTripW = 0) }) }
        // The loader's parse path validates: a C21 file whose waiting slots no running slot can match is rejected.
        val dir = listOf("src/main/assets", "app/src/main/assets").map { java.io.File(it) }.first { it.exists() }
        val text = dir.resolve("content/c21_damp_mornings.json").readText()
        ScenarioLoader.parse(text)
        val noPair = text.replace("\"lightWm2\": 380, \"pvPowerW\": 0", "\"lightWm2\": 250, \"pvPowerW\": 0")
            .replace("\"lightWm2\": 375, \"pvPowerW\": 0", "\"lightWm2\": 250, \"pvPowerW\": 0")
        assertNotEquals(text, noPair)
        assertThrows(IllegalArgumentException::class.java) { ScenarioLoader.parse(noPair) }
        // C21 load rules: output below the start light, and a missing weather note, are rejected.
        fun rejects(c: CaseDef, msg: String) = assertTrue(msg, assertThrows(IllegalArgumentException::class.java) { Field.validate(c) }.message!!.contains(msg))
        rejects(withSlots(c21) { if (it.id == "mon-0730") it.copy(pvPowerW = 50) else it }, "below the start light")
        rejects(withSlots(c21) { if (it.id == "mon-0730") it.copy(isoKohm = 120) else it }, "below the start light")
        rejects(withSlots(c21) { if (it.id == "tue-0830") it.copy(weather = "") else it }, "shows the weather")
        // Swapped weather would make the DRY_WAITS distractor true for an accepted pair.
        rejects(withSlots(c21) { when (it.id) { "mon-0830" -> it.copy(weather = "Dry"); "tue-0830" -> it.copy(weather = "Heavy dew"); else -> it } }, "wait damp and run dry")
        // C20 per-slot rules hold even when another pair still proves the comparison.
        rejects(withSlots(c20) { if (it.id == "t1530") it.copy(meterV = 0) else it }, "meter and inverter voltages")
        rejects(withSlots(c20) { if (it.id == "t1120") it.copy(preTripW = 0) else it }, "pre-stop output")
        // The production load path validates: a broken C21 asset fails it with the rule's message.
        val assets = listOf("src/main/assets", "app/src/main/assets").map { java.io.File(it) }.first { it.exists() }
        assertEquals(22, ScenarioLoader.loadWith { assets.resolve(it).readText() }.size)
        val bad = assertThrows(IllegalArgumentException::class.java) {
            ScenarioLoader.loadWith { p -> assets.resolve(p).readText().let { if ("c21" in p) it.replace("\"isoKohm\": 1600", "\"isoKohm\": 80") else it } }
        }
        assertTrue(bad.message, bad.message!!.contains("at or above the limit"))
        // Each half of the weather rule, and each C20 running-time rule, on its own.
        rejects(withSlots(c21) { if (it.id == "tue-0830") it.copy(weather = "Heavy dew") else it }, "wait damp and run dry")
        rejects(withSlots(c21) { if (it.id == "mon-0830") it.copy(weather = "Clear") else it }, "wait damp and run dry")
        rejects(withSlots(c21) { if (it.id == "thu-1200") it.copy(isoKohm = 80) else it }, "at or above the limit")
        rejects(withSlots(c20) { if (it.id == "t1530") it.copy(inverterV = 245) else it }, "meter and inverter voltages")
        rejects(withSlots(c20) { if (it.id == "t1530") it.copy(preTripW = 3000) else it }, "no pre-stop output")
        rejects(withSlots(c20) { if (it.id == "t1530") it.copy(meterV = 249, inverterV = 253) else it }, "below the limit")
        // The voltage trace has no dark times: a 0 W time there is a daylight stop.
        rejects(c20.copy(field = c20.field!!.copy(slots = listOf(FieldSlot("t0600", "Sat", "06:00", 50, 0, meterV = 245, inverterV = 245)) + c20.field!!.slots)), "daylight stop")
        // Each direction of the C21 daylight rule, and each C20 dropout rule, on its own; the stop window; C19's dead input.
        rejects(withSlots(c21) { if (it.id == "wed-0815") it.copy(isoKohm = 500) else it }, "at or above the limit")
        rejects(withSlots(c20) { if (it.id == "t1120") it.copy(inverterV = 252) else it }, "inverter at the limit")
        rejects(withSlots(c20) { if (it.id == "t1120") it.copy(meterV = 253, inverterV = 258) else it }, "inverter at the limit")
        rejects(withSlots(c20) { if (it.id == "t1140") it.copy(time = "11:25") else it }, "overlaps the 11:20 stop")
        rejects(withSlots(c19) { if (it.id == "mon-0830") it.copy(stringW = listOf(0, 560)) else it }, "same input is dead")
        // C19 timelines that can't be played: one reading per time, no dead input, both dead, a dark working input, no rise in light.
        rejects(withSlots(c19) { it.copy(stringW = listOf(0)) }, "reads both inputs")
        rejects(withSlots(c19) { if (it.id == "mon-0830") it.copy(stringW = listOf(560, 20)) else it }, "same input is dead")
        rejects(withSlots(c19) { it.copy(stringW = listOf(0, 0)) }, "same input is dead")
        rejects(withSlots(c19) { if (it.id == "tue-1630") it.copy(stringW = listOf(0, 0), pvPowerW = 0) else it }, "working input gives power")
        rejects(withSlots(c19) { if (it.id == "mon-1300") it else it.copy(stringW = listOf(500, 0), pvPowerW = 500) }, "more power at every brighter time")
        rejects(withSlots(c19) { if (it.id == "mon-1000") it.copy(pvPowerW = 1000) else it }, "sum of its inputs")
        rejects(c19.copy(field = c19.field!!.copy(stringLabels = listOf("Input 1"))), "names both inputs")
        // A middle reading that falls with more light is refused, even with the dimmest and brightest in order.
        val dip = withSlots(c19) { if (it.id == "mon-1000") it.copy(stringW = listOf(100, 0), pvPowerW = 100) else it }
        val dipLog = listOf("mon-0830", "mon-1000", "mon-1300").fold(started(dip)) { st, id -> run(dip, st, Intent.FieldAdjust(id), Intent.FieldLog) }
        assertFalse(Field.verdict(dip, dipLog).text, Field.verdict(dip, dipLog).ok)
        assertTrue(Field.verdict(dip, dipLog).text.contains("brighter time"))
        rejects(dip, "more power at every brighter time")
        rejects(c19.copy(field = c19.field!!.copy(stringLabels = emptyList())), "names both inputs")
        rejects(c19.copy(field = c19.field!!.copy(stringLabels = listOf("Input 1", " "))), "names both inputs")
        rejects(withSlots(c19) { it.copy(stringW = it.stringW.reversed()) }, "simulator's open Input 2")
        // Equal-light readings: validate refuses them (below), but the verdict must still not depend on logging order.
        val tie = withSlots(c19) { when (it.id) { "mon-1000" -> it.copy(stringW = listOf(500, 0), pvPowerW = 500); "tue-0900" -> it.copy(lightWm2 = 520, stringW = listOf(1000, 0), pvPowerW = 1000); else -> it } }
        for (order in listOf(listOf("mon-0830", "mon-1000", "tue-0900", "mon-1300"), listOf("mon-0830", "tue-0900", "mon-1000", "mon-1300"))) {
            val st = order.fold(started(tie)) { st, id -> run(tie, st, Intent.FieldAdjust(id), Intent.FieldLog) }
            assertFalse(order.toString(), Field.verdict(tie, st).ok)
        }
        rejects(tie, "its own light level")
        // The verify hint is shown with its numbers filled in.
        for (c in ScenarioLoader.FILES.map { loadCase(it.removePrefix("content/")) }) assertFalse(c.id, Engine.verifyHint(c).contains('{') || Engine.verifyHint(c).contains('}'))
        rejects(c19.copy(field = c19.field!!.copy(stringLabels = listOf("Input 2", "Input 1"))), "Input 1 and Input 2")
        rejects(withSlots(c19) { if (it.id == "tue-0900") it.copy(lightWm2 = 520, stringW = listOf(1170, 0), pvPowerW = 1170) else it }, "its own light level")
        rejects(c20.copy(sim = c20.sim.copy(afterTimeLabel = "13:20")), "verify time must clear")
        rejects(withSlots(c19) { if (it.id == "tue-1630") it.copy(id = "mon-0830") else it }, "its own id")
        rejects(withSlots(c19) { if (it.id == "tue-1630") it.copy(id = " ") else it }, "its own id")
        rejects(withSlots(c19) { if (it.id == "tue-1630") it.copy(day = "Tue", time = "09:00") else it }, "its own day and time")
        rejects(withSlots(c19) { if (it.id == "mon-1000") it.copy(time = "07:00") else it }, "time order")
        rejects(withSlots(c19) { if (it.id == "mon-1000") it.copy(time = "10h") else it }, "must be HH:MM")
        rejects(c20.copy(sim = c20.sim.copy(afterTimeLabel = "1:25 pm")), "must be HH:MM")
        rejects(c20.copy(sim = c20.sim.copy(afterTimeLabel = "13:75")), "must be HH:MM")
        rejects(c20.copy(sim = c20.sim.copy(afterIrradianceWm2 = 600, afterPvPowerW = 3180)), "same light")
        rejects(c20.copy(field = c20.field!!.copy(slots = (c20.field!!.slots + FieldSlot("t1235", "Sat", "12:35", 299, 0, preTripW = 1580, meterV = 248, inverterV = 253)).sortedBy { it.time })), "daylight dropout")
        rejects(withSlots(c19) { it.copy(stringW = it.stringW.reversed()) }.let { it.copy(sim = it.sim.copy(openInputPercent = 0)) }, "open Input 2")
        rejects(c19.copy(sim = c19.sim.copy(openInputPercent = 100)), "open Input 2")
        rejects(c19.copy(sim = c19.sim.copy(openInputPercent = 0)), "open Input 2")
        rejects(c19.copy(sim = c19.sim.copy(openInputPercent = 25)), "matches the logged reading")
        rejects(c20.copy(sim = c20.sim.copy(fixedRiseV = 5)), "below the limit and running")
        rejects(c20.copy(sim = c20.sim.copy(cableRiseV = 7)), "sits at the trip limit")
        rejects(c20.copy(sim = c20.sim.copy(cableRiseV = 4)), "sits at the trip limit")
        rejects(c19.copy(sim = c19.sim.copy(fault = FaultKind.NONE)), "matches the logged reading")
        rejects(c19.copy(sim = c19.sim.copy(irradianceWm2 = 810)), "matches the logged reading")
        rejects(c20.copy(field = c20.field!!.copy(interpretations = c20.field!!.interpretations.map { it.copy(correct = false) })), "exactly one correct")
        rejects(c20.copy(field = c20.field!!.copy(interpretations = c20.field!!.interpretations + c20.field!!.interpretations.last())), "exactly one correct")
        rejects(c20.copy(sim = c20.sim.copy(afterGridConnected = false, backupCircuit = true)), "below the limit and running")
        rejects(c20.copy(sim = c20.sim.copy(afterPvPowerW = 400)), "below the limit and running")
        rejects(c19.copy(sim = c19.sim.copy(afterGridConnected = false)), "restores Input 2 and delivered output")
        rejects(c20.copy(sim = c20.sim.copy(gridVoltageV = 249, cableRiseV = 4)), "the sim's grid voltage")
        rejects(c20.copy(field = c20.field!!.copy(interpretations = emptyList())), "needs its answers")
        rejects(c19.copy(sim = c19.sim.copy(gridConnected = false)), "matches the logged reading")
        val ints = c20.field!!.interpretations
        rejects(c20.copy(field = c20.field!!.copy(interpretations = ints.mapIndexed { i, it -> if (i == 1) it.copy(correct = true) else it })), "exactly one correct")
        rejects(c20.copy(field = c20.field!!.copy(interpretations = ints.mapIndexed { i, it -> if (i == 2) it.copy(label = ints[1].label) else it })), "exactly one correct")
        rejects(c20.copy(sim = c20.sim.copy(gridVoltageV = 247, cableRiseV = 6)), "the sim's grid voltage")
        rejects(c20.copy(sim = c20.sim.copy(pvPowerW = 4700)), "inspected stop")
        // C10: two dips at one time, but no normal time matches both lights: refused with its own message.
        val c10b = loadCase("c10_the_hidden_shade.json").let { c -> c.copy(field = c.field!!.copy(slots = c.field!!.slots.map { if (it.id == "tue-1215") it.copy(lightWm2 = 950) else it })) }
        val dips = listOf("mon-1215", "tue-1215", "mon-1030").fold(started(c10b)) { st, id -> run(c10b, st, Intent.FieldAdjust(id), Intent.FieldLog) }
        assertTrue(Field.verdict(c10b, dips).text, Field.verdict(c10b, dips).text.contains("aren't both at light matching a normal time"))
        // Dips that out-produce the "normal" time are not "less output".
        val c10c = loadCase("c10_the_hidden_shade.json").let { c -> c.copy(field = c.field!!.copy(slots = c.field!!.slots.map { if (it.id == "mon-1030") it.copy(pvPowerW = 1600, stringW = listOf(800, 800)) else it })) }
        val st10 = listOf("mon-1215", "tue-1215", "mon-1030").fold(started(c10c)) { st, id -> run(c10c, st, Intent.FieldAdjust(id), Intent.FieldLog) }
        assertFalse(Field.verdict(c10c, st10).ok)
        val c01 = loadCase("c01_no_sun_no_solar.json")
        assertFalse(c01.field!!.interpretations.any { it.feedback.contains("{afterPvKw}") || it.feedback.contains("{afterIrr}") })
        rejects(c01.copy(field = c01.field!!.copy(slots = c01.field!!.slots.filter { it.lightWm2 > 0 })), "no two or three logged times")
        val c16 = loadCase("c16_flat_at_noon.json")
        rejects(c16.copy(field = c16.field!!.copy(slots = c16.field!!.slots.filter { it.id !in setOf("t1240", "t1310", "t1400") })), "no two or three logged times")
        rejects(withSlots(c21) { if (it.id == "tue-0830") it.copy(time = "8:30") else it }, "must be HH:MM")
        assertTrue(c20.observations.single { it.id == "grid_multimeter" }.text.contains("Utility supply at the meter now"))
        // Older timelines: a bench whose slots can't earn the clue is refused (C10 without a second day).
        val c10 = loadCase("c10_the_hidden_shade.json")
        rejects(c10.copy(field = c10.field!!.copy(slots = c10.field!!.slots.filter { it.day == c10.field!!.slots.first().day })), "no two or three logged times")
        rejects(c20.copy(sim = c20.sim.copy(afterTimeLabel = "24:00")), "must be HH:MM")
        rejects(c20.copy(field = c20.field!!.copy(slots = listOf(FieldSlot("t0700", "Sat", "07:00", 200, 0, meterV = 245, inverterV = 245)) + c20.field!!.slots)), "daylight stop")
        // A pre-stop average must clear an earlier stop too: 12:40 then 12:50.
        rejects(withSlots(c20) { if (it.id == "t1310") it.copy(time = "12:50") else it }, "overlaps the 12:40 stop")
        assertTrue(Sim.reading(c20, c20.checks.single { it.id == "TERMINAL_VOLTAGE" }).let { it.before.contains("10-minute average") && it.after.contains("10-minute average") })
        assertTrue(Engine.verifyHint(c20).contains("below the ${c20.sim.tripVoltageV} V limit"))
        // The bench verdict itself (not only validate) needs a dropout exactly at the limit.
        val over = withSlots(c20) { if (it.id == "t1120") it.copy(inverterV = 254) else it }
        assertTrue(records(c20, "t1120", "t0830")); assertFalse(records(over, "t1120", "t0830"))
        // The stop window is the 10-minute average plus the reconnect the log states, and the verify time clears it.
        assertTrue(c20.observations.single { it.id == "inverter_log" }.text.contains("about five minutes later"))
        assertEquals(10 + 5, Field.AVG_CLEAR_MIN)
        fun minutes(t: String) = t.substringBefore(':').toInt() * 60 + t.substringAfter(':').toInt()
        assertTrue(minutes(c20.sim.afterTimeLabel) - minutes(c20.sim.timeLabel) >= Field.AVG_CLEAR_MIN)
        // C20 dropouts sit at the sim's numbers, and its text never puts the inverter over the limit.
        for (s in c20.field!!.slots.filter { it.pvPowerW == 0 }) {
            assertEquals(c20.sim.gridVoltageV, s.meterV); assertEquals(c20.sim.gridVoltageV + c20.sim.cableRiseV, s.inverterV); assertEquals(c20.sim.tripVoltageV, s.inverterV)
        }
        val words = (c20.hypotheses.map { it.feedback } + c20.debrief).joinToString(" ")
        assertFalse(words, words.contains("over it") || words.contains("above"))
        assertEquals("the dead input the text names is Input 2", 1, (0..1).single { i -> c19.field!!.slots.all { it.stringW[i] == 0 } })
        // The stop window's edges: a 10-minute window plus the five-minute reconnect; 14 minutes after a stop overlaps it; 15 after, or before the stop, is clear.
        rejects(withSlots(c20) { if (it.id == "t1140") it.copy(time = "11:34") else it }, "overlaps the 11:20 stop")
        Field.validate(withSlots(c20) { if (it.id == "t1140") it.copy(time = "11:35") else it })
        Field.validate(c20.copy(field = c20.field!!.copy(slots = c20.field!!.slots.map { if (it.id == "t1140") it.copy(time = "11:15") else it }.sortedBy { it.time })))
        // A 10-minute-average trip acts when the average reaches the limit, so a dropout's last average is the limit itself.
        rejects(withSlots(c20) { if (it.id == "t1120") it.copy(inverterV = 254) else it }, "inverter at the limit")
        // The guide quotes the same slots as the log.
        val tue = c19.field!!.slots.filter { it.day == "Tue" }
        for (s in tue.filter { it.time in setOf("16:30", "12:00") }) assertTrue(s.id, c19.guide.last().meaning.contains("${s.time} (${s.lightWm2} W/m²): Input 1 ${s.stringW[0]} W"))
        val e20 = c20.field!!.slots.single { it.time == "08:30" }
        assertTrue(c20.guide.last().meaning.contains("At 08:30, at ${e20.pvPowerW} W, they read ${e20.meterV} V and ${e20.inverterV} V"))
        assertFalse(c19.observations.single { it.id == "inverter_multimeter" }.text.contains("{in1W}"))
        assertFalse(c20.guide.last().meaning.contains("smaller") || c20.observations.single { it.id == "pv_log" }.text.contains("gap"))
        // C21's {isoK} today matches last Monday's logged reading the history quotes.
        assertEquals(c21.sim.isoKohm, c21.field!!.slots.single { it.id == "mon-0830" }.isoKohm)
        // The practice cue asks for the comparison the bench accepts.
        val cue = com.solarfaultdetective.game.feature.home.handsOnCue(FieldKind.VOLTAGE_TRACE)
        assertTrue(cue, cue.contains("lower output") && !cue.contains("matching light"))
        // C21 pair text, and no pair on a refused comparison.
        val wait = listOf("mon-0830", "tue-0830").fold(started(c21)) { s, id -> run(c21, s, Intent.FieldAdjust(id), Intent.FieldLog) }
        assertEquals("Mon 08:30 (waiting) and Tue 08:30 (running)", Field.verdict(c21, wait).pair)
        val one = run(c21, started(c21), Intent.FieldAdjust("mon-0830"), Intent.FieldLog)
        assertEquals("", Field.verdict(c21, one).pair)
        // A start reading exactly at the limit counts as passing, as the hint and check say.
        assertTrue(records(withSlots(c21) { if (it.id == "tue-0830") it.copy(isoKohm = c21.sim.isoLimitKohm) else it }, "mon-0830", "tue-0830"))
        assertFalse(Sim.faulted(c21.copy(sim = c21.sim.copy(isoKohm = c21.sim.isoLimitKohm))).isoBlocked)
        // Verification passes with the repaired reading exactly at the limit.
        val atLimit = c21.copy(sim = c21.sim.copy(fixedIsoKohm = c21.sim.isoLimitKohm))
        val done = run(atLimit, repaired(atLimit), *required(atLimit), Intent.RunVerification)
        assertEquals(Phase.DEBRIEF, done.phase)
        assertTrue(done.verification!!.readings.single { it.label == "Insulation reading" }.ok)
        assertTrue(c21.verifyHint.contains("at or above") && c21.checks.single { it.id == "INSULATION_STATE" }.detail.contains("at or above"))
        // C20: a running reading with no meter value is refused; outage feedback cites no live reading.
        assertFalse(records(withSlots(c20) { if (it.id == "t0830") it.copy(meterV = 0) else it }, "t1240", "t0830"))
        assertFalse(c20.hypotheses.single { it.id == "OUTAGE" }.feedback.contains("right now"))
        assertTrue(c20.field!!.interpretations.filter { !it.correct }.all { it.feedback.startsWith("Check your recorded comparison") })
        // The reading question names the recorded pair when more readings were logged.
        val logged = listOf("t1240", "t1330", "t0830").fold(started(c20)) { s, id -> run(c20, s, Intent.FieldAdjust(id), Intent.FieldLog) }
        assertEquals("Sat 12:40 (just before the stop) and Sat 08:30 (running)", Field.verdict(c20, logged).pair)
        // C19: nothing is exported; the house and battery take all the solar, as the grid clamp says.
        val b19 = Sim.faulted(c19)
        assertEquals(0, b19.exportW); assertEquals(b19.pvPowerW - b19.loadW, b19.chargeW)
        // C20: meter and inverter readings are from the same pre-stop window.
        for (id in listOf("grid_multimeter", "inverter_multimeter"))
            assertTrue(id, c20.observations.single { it.id == id }.text.contains("just before the {time} stop"))
    }

    @Test fun solutionPathRecordsForEachBench() {
        for (c in all) {
            val demo = Field.demo(c)
            val asked = run(c, started(c), *demo.dropLast(1).toTypedArray())
            assertTrue(c.id, asked.fieldAsk)
        }
    }

    @Test fun terminalVoltageWordingFollowsTheTrip() {
        val r = Sim.reading(c20, c20.checks.single { it.id == Sim.TERMINAL_VOLTAGE })
        assertTrue(r.before, r.before.contains("10-minute average just before it stopped"))
        assertTrue(r.after, r.after.contains("10-minute average while exporting"))
        assertTrue(r.before, r.before.contains("output at the stop 0 W"))
        Sim.reading(c20, c20.checks.single { it.id == Sim.CABLE_RISE }).let { assertTrue(it.label.contains("10-minute averages") && it.before.endsWith("just before it stopped") && it.after.endsWith("while exporting")) }
    }

    @Test fun startReadingIsConstantWhileRunningOnADay() {
        for ((day, slots) in c21.field!!.slots.filter { it.pvPowerW > 0 }.groupBy { it.day })
            if (slots.size > 1 && slots.none { it.weather.contains("drying") || it.weather.contains("lifted") }) assertEquals(day, 1, slots.map { it.isoKohm }.toSet().size)
    }

    @Test fun benchesRefuseComparisonsThatProveNothing() {
        assertFalse(records(c19, "mon-1300")) // one reading
        assertFalse(records(c19, "mon-1300", "tue-1200")) // light too close
        assertTrue(records(c19, "mon-0830", "mon-1300"))
        assertFalse(records(c20, "t1240", "t1310")) // two dropouts
        assertFalse(records(c20, "t0830", "t1330")) // two running times
        assertFalse(records(c20, "t1240", "t1330")) // same gap at full output: shows nothing about the cable
        assertTrue(records(c20, "t1240", "t0830"))
        assertFalse(records(c21, "mon-0730", "tue-0830")) // waiting before the start light does not count
        assertFalse(records(c21, "wed-0815", "wed-1100")) // light does not match
        assertFalse(records(c21, "tue-0830", "thu-1200")) // no waiting reading
        assertTrue(records(c21, "mon-0830", "tue-0830"))
        assertTrue(records(c21, "wed-0815", "thu-0830"))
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
            // METER_AT_LIMIT, GAP_FIXED and VOLT_LOW are each false here.
            assertTrue("${d.id} ${r.id}", r.pvPowerW > 0 && d.meterV < c20.sim.tripVoltageV && d.inverterV >= c20.sim.tripVoltageV && d.inverterV > r.inverterV)
            assertTrue("${d.id} ${r.id}", r.pvPowerW < d.preTripW)
            assertTrue("${d.id} ${r.id}", (r.inverterV - r.meterV) <= (d.inverterV - d.meterV) - Field.VOLT_GAP_STEP)
        }
        val p21 = pairs(c21).filter { (a, b) -> records(c21, a.id, b.id) }
        assertTrue(p21.isNotEmpty())
        for ((a, b) in p21) {
            val (w, r) = if (a.pvPowerW == 0) a to b else b to a
            assertTrue(w.isoKohm < c21.sim.isoLimitKohm && r.isoKohm >= c21.sim.isoLimitKohm)
            assertTrue(kotlin.math.abs(w.lightWm2 - r.lightWm2) <= maxOf(w.lightWm2, r.lightWm2) / 10)
            assertTrue("MORE_LIGHT is false: it ran with no more light", r.lightWm2 <= w.lightWm2)
            assertTrue("DRY_WAITS is false: damp when waiting, dry when running", w.weather != "Dry" && r.weather == "Dry")
        }
        assertEquals(setOf("mon-0830", "wed-0815"), p21.map { (a, b) -> if (a.pvPowerW == 0) a.id else b.id }.toSet())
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
            // C19: the before reading must show Input 2 dead; with no open input the inputs check can't pass.
            val stuck = c.copy(sim = c.sim.copy(fixedRiseV = c.sim.cableRiseV, fixedIsoKohm = c.sim.isoKohm, openInputPercent = if (c.id == "C19") 0 else c.sim.openInputPercent))
            assertEquals(c.id, Outcome.Rejected(Reject.VERIFICATION_FAILED), Engine.reduce(stuck, ready, Intent.RunVerification).outcome)
        }
    }
}

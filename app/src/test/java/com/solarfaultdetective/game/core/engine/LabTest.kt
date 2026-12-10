package com.solarfaultdetective.game.core.engine

import org.junit.Assert.*
import org.junit.Test

/** Solar Lab: pure, unscored sandbox over the shared SimView model. */
class LabTest {
    private fun all(): List<LabState> = buildList {
        for (sun in LabSun.entries) for (load in LabLoad.entries) for (grid in listOf(true, false)) for (temp in LabTemp.entries)
            for (soc in listOf(0, 50, 92, 100)) add(Lab.withStartSoc(LabState(sun = sun, load = load, gridOn = grid, temp = temp), soc))
    }

    @Test fun instantaneousEnergyBalancesInEveryCombination() {
        for (s in all()) {
            val r = Lab.read(s)
            assertTrue("$s -> $r", r.balanced)
            assertTrue(r.chargeW >= 0 && r.dischargeW >= 0 && r.importW >= 0 && r.exportW >= 0)
            assertFalse("never charge and discharge at once: $s", r.chargeW > 0 && r.dischargeW > 0)
            assertFalse("never import and export at once: $s", r.importW > 0 && r.exportW > 0)
            assertEquals(r.pvW, r.flows().filter { it.from == LabNode.SOLAR }.sumOf { it.watts })
        }
    }

    @Test fun stepTotalsBalanceAndStayWithinBounds() {
        for (s0 in all()) {
            var s = s0
            repeat(6) { s = Lab.step(s, 60) }
            assertTrue(s.soc in 0.0..100.0)
            val supply = s.solarWh + s.dischargeWh + s.importWh
            val use = s.loadWh + s.chargeWh + s.exportWh
            assertEquals("$s0", supply, use, 1e-6)
            assertEquals(360, s.minutes)
        }
    }

    @Test fun sunsetDischargesTheBatteryNormally() {
        val s = Lab.preset(LabPreset.SUNSET)
        val r = Lab.read(s)
        assertTrue(r.dischargeW > 0)
        assertEquals(0, r.chargeW)
        assertEquals(r.loadW, r.pvW + r.dischargeW)
        val next = Lab.step(s, 60)
        assertTrue(next.soc < s.soc)
        assertEquals(s.soc - r.dischargeW / SimView.DISCHARGE_EFF / 100.0, next.soc, 1e-6) // conversion loss comes out of the battery
        val night = Lab.read(next.copy(sun = LabSun.NIGHT))
        assertEquals("BATTERY MODE", night.inverter) // a hybrid inverter runs the house from the battery at night
        assertEquals(next.load.watts, night.dischargeW)
    }

    @Test fun loadSpikeAboveSolarDrawsOnTheBattery() {
        val s = Lab.preset(LabPreset.LOAD_SPIKE)
        val r = Lab.read(s)
        assertTrue(r.pvW > 0 && r.loadW > r.pvW)
        assertEquals(r.loadW - r.pvW, r.dischargeW)
        assertEquals(0, r.exportW)
        assertTrue(Lab.step(s).soc < s.soc)
    }

    @Test fun nearFullBatteryTapersThenStopsAtFull() {
        val s = Lab.preset(LabPreset.NEAR_FULL)
        val r = Lab.read(s)
        assertEquals("Taper", r.stage)
        assertTrue(r.chargeW > 0 && r.chargeW < r.pvW - r.loadW) // takes only part of the surplus near full
        assertEquals(r.pvW - r.loadW - r.chargeW, r.exportW)
        var t = s
        repeat(30) { t = Lab.step(t, 60) }
        assertEquals(100.0, t.soc, 0.0)
        val full = Lab.read(t)
        assertEquals(0, full.chargeW)
        assertEquals("Full", full.stage)
        assertEquals(full.pvW - full.loadW, full.exportW)
    }

    @Test fun coldBatteryHoldsChargeAndExportsTheSurplus() {
        val s = Lab.preset(LabPreset.COLD_BATTERY)
        val r = Lab.read(s)
        assertFalse(r.chargeAllowed)
        assertEquals(0, r.chargeW)
        assertEquals("CHG_INHIBIT_COLD", r.event)
        assertEquals(r.pvW - r.loadW, r.exportW)
        assertEquals(s.soc, Lab.step(s).soc, 0.0)
        assertTrue(Lab.read(s.copy(temp = LabTemp.MILD)).chargeW > 0)
    }

    @Test fun gridUnavailableWaitsLikeTheGridCase() {
        val s = LabState(sun = LabSun.FULL, gridOn = false)
        val r = Lab.read(s)
        assertEquals("GRID WAIT", r.inverter)
        assertEquals("GRID_UNAVAILABLE", r.event)
        assertTrue(r.pvAvailableW > 0)
        assertEquals(0, r.pvW + r.chargeW + r.dischargeW + r.exportW + r.importW)
        assertEquals(r.loadW, r.unservedW)
        val next = Lab.step(s, 60)
        assertEquals(s.soc, next.soc, 0.0)
        assertEquals(s.load.watts.toDouble(), next.unservedWh, 1e-6)
    }

    @Test fun emptyBatteryHandsTheHouseToTheGrid() {
        val s = Lab.withStartSoc(LabState(sun = LabSun.NIGHT, load = LabLoad.EVENING), 5)
        val r = Lab.read(s)
        assertEquals(r.loadW, r.dischargeW)
        var t = s
        repeat(4) { t = Lab.step(t, 60) }
        assertEquals(0.0, t.soc, 0.0)
        val empty = Lab.read(t)
        assertEquals(0, empty.dischargeW)
        assertEquals(empty.loadW, empty.importW)
        assertEquals("Empty", empty.stage)
        // 500 Wh were in the battery: 475 Wh reached the house after conversion losses; the rest of four hours came from the grid.
        assertEquals(475.0, t.dischargeWh, 1e-6)
        assertEquals(4 * 1400.0 - 475.0, t.importWh, 1e-6)
    }

    @Test fun stepsAccrueAcrossCallsAndConditionChangesCarryCharge() {
        val s = LabState(sun = LabSun.FULL, load = LabLoad.NORMAL)
        val one = Lab.step(Lab.step(s, 30), 30)
        val two = Lab.step(s, 60)
        assertEquals(two.soc, one.soc, 1e-9)
        assertEquals(60, one.minutes)
        assertEquals(30, one.lastStepMinutes)
        val dusk = Lab.step(one.copy(sun = LabSun.NIGHT), 30)
        assertTrue(dusk.soc < one.soc)
        assertEquals(90, dusk.minutes)
    }

    @Test fun resetReturnsToStartAndKeepsConditions() {
        val s = Lab.preset(LabPreset.SUNSET)
        val run = Lab.step(Lab.step(s), 60).copy(gridOn = false)
        val r = Lab.reset(run)
        assertEquals(run.startSoc.toDouble(), r.soc, 0.0)
        assertEquals(0, r.minutes)
        assertEquals(0.0, r.solarWh + r.loadWh + r.chargeWh + r.dischargeWh + r.importWh + r.exportWh + r.unservedWh, 0.0)
        assertTrue(r.lastStepFromSoc < 0)
        assertEquals(run.sun, r.sun); assertEquals(run.load, r.load); assertFalse(r.gridOn); assertEquals(run.stepMinutes, r.stepMinutes)
    }

    @Test fun presetsAreDistinctAndStartFresh() {
        val ps = LabPreset.entries.map { Lab.preset(it) }
        assertEquals(ps.size, ps.toSet().size)
        for (p in ps) { assertEquals(0, p.minutes); assertEquals(p.startSoc.toDouble(), p.soc, 0.0); assertTrue(p.gridOn) }
        assertEquals(60, Lab.preset(LabPreset.SUNSET, stepMinutes = 60).stepMinutes)
    }

    @Test fun startingChargeIsBoundedAndRestartsTheRun() {
        val ran = Lab.step(LabState(), 60)
        assertEquals(100, Lab.withStartSoc(ran, 140).startSoc)
        assertEquals(0, Lab.withStartSoc(ran, -10).startSoc)
        val moved = Lab.withStartSoc(ran, 75)
        assertEquals(75.0, moved.soc, 0.0)
        assertEquals(0, moved.minutes)
    }

    @Test fun stateRoundTripsForSaveableAndBadInputStartsFresh() {
        val s = Lab.step(Lab.preset(LabPreset.COLD_BATTERY), 45)
        assertEquals(s, Lab.decode(Lab.encode(s)))
        assertEquals(LabState(), Lab.decode("not json"))
        assertEquals(LabState(), Lab.decode(null))
    }

    @Test fun usesTheSharedSimulationModel() {
        // Same authored-style inputs through SimView give the same charge and export the lab shows.
        val s = Lab.preset(LabPreset.NEAR_FULL)
        val v = SimView(Lab.params(s), faultActive = false, lockout = false, minutes = 0)
        val r = Lab.read(s)
        assertEquals(v.chargeW, r.chargeW)
        assertEquals(v.exportW, r.exportW)
        assertEquals(v.inverterStatus, r.inverter)
    }
}

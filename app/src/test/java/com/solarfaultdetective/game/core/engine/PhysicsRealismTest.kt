package com.solarfaultdetective.game.core.engine

import org.junit.Assert.*
import org.junit.Test

/** Real-world energy rules the shared model must keep for every bundled case: no power from nowhere, none lost. */
class PhysicsRealismTest {
    private val all = listOf(
        "c01_no_sun_no_solar.json", "c02_the_shaded_roof.json", "c03_battery_not_charging.json", "c03b_battery_not_charging.json",
        "c04_sensor_gone_silent.json", "c05_the_inverter_warning.json", "c06_grid_not_available.json", "c07_cold_battery_morning.json",
        "c08_battery_nearly_full.json", "c09_unexpected_house_load.json", "c10_the_hidden_shade.json", "c11_conflicting_readings.json",
        "c12_the_double_clue.json", "c13_the_evening_drain.json", "c14_after_the_service_visit.json", "c15_the_hold_that_stayed.json",
        "c16_flat_at_noon.json", "c17_back_online_still_dark.json", "c18_the_reversed_reading.json",
    ).map { loadCase(it) }

    private fun balanced(v: SimView) =
        v.pvPowerW + v.dischargeW + v.importW == v.servedLoadW + v.chargeW + v.exportW

    @Test fun everyCaseBalancesInEveryState() {
        for (c in all) {
            val states = listOf(
                Sim.faulted(c), Sim.afterWindow(c),
                SimView(c.sim, faultActive = true, lockout = true, minutes = 0),
                SimView(c.sim, faultActive = false, lockout = true, minutes = 0),
            )
            for (v in states) assertTrue("${c.id} unbalanced: ${v.telemetry()}", balanced(v))
        }
    }

    @Test fun exportLimitCurtailsAtTheArrayInsteadOfHoldingHarvestedPower() {
        val c05 = all.first { it.id == "C05" }
        val v = Sim.faulted(c05)
        assertEquals(v.loadW + v.chargeW, v.pvPowerW) // harvests only what the house and battery take
        assertEquals(0, v.exportW)
        assertEquals(c05.sim.pvPowerW - v.pvPowerW, v.curtailedW)
        assertTrue("string voltage rises off the maximum power point", v.pvVoltageV > c05.sim.pvVoltageV)
        val a = Sim.afterWindow(c05)
        assertEquals(c05.sim.pvPowerW, a.pvPowerW); assertEquals(c05.sim.pvVoltageV, a.pvVoltageV)
    }

    @Test fun outageWithoutBackupLeavesTheHouseDarkAndTheArrayOpenCircuit() {
        val c06 = all.first { it.id == "C06" }
        val v = Sim.faulted(c06)
        assertEquals(0, v.servedLoadW); assertEquals(0, v.telemetry().loadW)
        assertEquals("GRID WAIT", v.inverterStatus)
        assertTrue("idle array sits above its working voltage", v.pvVoltageV > c06.sim.afterPvVoltageV)
        assertEquals(700, Sim.afterWindow(c06).servedLoadW)
    }

    @Test fun safeStateIsolatesTheSystemAndTheGridCarriesTheHouse() {
        val c03 = all.first { it.id == "C03" }
        val v = SimView(c03.sim, faultActive = true, lockout = true, minutes = 0)
        assertEquals(0, v.pvPowerW); assertEquals(0, v.chargeW); assertEquals(0, v.exportW)
        assertEquals(v.loadW, v.importW)
    }

    @Test fun storageLosesAboutFivePercentEachWay() {
        val c13 = all.first { it.id == "C13" }
        val v = SimView(c13.sim, faultActive = false, lockout = false, minutes = 60)
        // 1400 W to the house for an hour takes about 1474 Wh from the cells.
        assertEquals(41.0 - 1400 / 0.95 / 10000 * 100, v.socPercent, 1e-9)
        val c03 = all.first { it.id == "C03" }
        val a = SimView(c03.sim, faultActive = false, lockout = false, minutes = 60)
        assertEquals(12.0 + 1700 * 0.95 / 10000 * 100, a.socPercent, 1e-9)
    }

    @Test fun batteryRatingsCapChargeAndDischargeAndTheGridTakesTheRest() {
        val base = all.first { it.id == "C09" }.sim
        val heavy = SimView(base.copy(loadW = 9000), faultActive = true, lockout = false, minutes = 0)
        assertEquals(5000, heavy.dischargeW)
        assertEquals(9000 - 2400 - 5000, heavy.importW)
        val sunny = SimView(base.copy(pvPowerW = 9000, loadW = 500, batteryCoversLoad = false), faultActive = true, lockout = false, minutes = 0)
        assertEquals(5000, sunny.chargeW); assertEquals(3500, sunny.exportW)
        val empty = SimView(base.copy(socPercent = 0.0), faultActive = true, lockout = false, minutes = 0)
        assertEquals(0, empty.dischargeW); assertEquals(3200 - 2400, empty.importW)
    }

    @Test fun taperFallsGraduallyToATailAndStopsAtFull() {
        val c08 = all.first { it.id == "C08" }
        fun limit(soc: Double) = SimView(c08.sim.copy(socPercent = soc), faultActive = true, lockout = false, minutes = 0).chargeLimitW
        val levels = listOf(90.0, 92.0, 94.0, 96.0, 97.0, 98.0, 99.0, 99.9)
        val limits = levels.map { limit(it) }
        assertEquals(5000, limits.first())
        assertTrue("falls at every step: $limits", limits.zipWithNext().all { (a, b) -> b <= a })
        assertEquals(SimView.TAIL_W, limit(99.9))
        assertEquals(0, SimView(c08.sim.copy(socPercent = 100.0), faultActive = true, lockout = false, minutes = 0).chargeW)
    }

    @Test fun lfpVoltageAndCurrentsArePlausible() {
        val c03 = all.first { it.id == "C03" }
        val v = Sim.afterWindow(c03)
        assertTrue(v.batteryV in 48.0..56.0)
        assertEquals(v.chargeW * 0.95 / v.batteryV, v.batteryA, 1e-9)
    }

    @Test fun noBackupMeansNothingFlowsWithoutTheGridEvenInSun() {
        val c03 = all.first { it.id == "C03" }
        val out = SimView(c03.sim.copy(gridConnected = false, condition = SimCondition.DAY), faultActive = false, lockout = false, minutes = 0)
        assertEquals(0, out.pvPowerW); assertEquals(0, out.chargeW); assertEquals(0, out.dischargeW); assertEquals(0, out.servedLoadW)
        val backup = SimView(c03.sim.copy(gridConnected = false, backupCircuit = true), faultActive = false, lockout = false, minutes = 0)
        assertTrue(backup.pvPowerW > 0); assertEquals(backup.loadW, backup.servedLoadW)
    }

    @Test fun windowStepsTheTaperAsTheLevelRises() {
        val c08 = all.first { it.id == "C08" }
        val v = SimView(c08.sim, faultActive = true, lockout = false, minutes = 20)
        assertTrue(v.windowChargeW < v.chargeW) // the limit keeps falling through the window
        val full = SimView(c08.sim.copy(socPercent = 99.95), faultActive = true, lockout = false, minutes = 120)
        assertEquals(100.0, full.socPercent, 0.0)
    }

    @Test fun nightInverterRunsTheHouseFromTheBattery() {
        for (id in listOf("C01", "C13")) {
            val v = Sim.faulted(all.first { it.id == id })
            assertTrue(v.dischargeW > 0)
            assertEquals("BATTERY MODE", v.inverterStatus)
        }
    }
}

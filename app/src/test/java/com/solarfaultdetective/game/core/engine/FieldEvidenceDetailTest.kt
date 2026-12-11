package com.solarfaultdetective.game.core.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Per-string readings (C10), where a 0 A charge limit comes from (C03B, C15) and the C15 limits on each side of the link. */
class FieldEvidenceDetailTest {
    @Test fun theChimneyShadowTakesOutTheLowerStringOnly() {
        val c10 = loadCase("c10_the_hidden_shade.json")
        val f = c10.field!!
        assertEquals(listOf("Upper string", "Lower string"), f.stringLabels)
        for (slot in f.slots) {
            assertEquals(slot.id, 2, slot.stringW.size)
            assertEquals(slot.id, slot.pvPowerW, slot.stringW.sum())
        }
        // At the dip the lower string falls to diffuse-light output while the upper one keeps following the light.
        val dips = f.slots.filter { it.time == "12:15" }.map { Field.sampleAt(c10, it.id)!! }
        assertEquals(3, dips.size)
        dips.forEach { s -> assertTrue(s.stringW[1] in 100..300); assertTrue(s.stringW[0] > 1400) }
        for (day in listOf("Mon", "Tue")) {
            val dip = f.slots.first { it.day == day && it.time == "12:15" }; val clear = f.slots.first { it.day == day && it.time == "13:40" }
            val perLightDip = dip.stringW[0].toDouble() / dip.lightWm2; val perLightClear = clear.stringW[0].toDouble() / clear.lightWm2
            assertTrue(day, kotlin.math.abs(perLightDip / perLightClear - 1) < 0.05)
        }
        // In full light the two strings match.
        f.slots.filter { it.time == "10:30" || it.time == "13:40" }.forEach { assertEquals(it.id, it.stringW[0], it.stringW[1]) }
    }

    @Test fun aSiteLimitHoldsChargeWhileThePackPermits() {
        val c03b = loadCase("c03b_battery_not_charging.json")
        val v = Sim.faulted(c03b)
        assertTrue(v.packPermits); assertFalse(v.bmsPermits); assertEquals(0, v.chargeW)
        assertEquals("Pack permits · site charge limit 0 A", v.telemetry().holdNote)
        val fixed = SimView(c03b.sim, faultActive = false, lockout = false, minutes = 0)
        assertTrue(fixed.bmsPermits); assertEquals("", fixed.holdNote)
        // The open-path callout and an un-sourced hold keep the old reading: the pack itself decides.
        assertEquals("", Sim.faulted(loadCase("c03_battery_not_charging.json")).holdNote)
    }

    @Test fun aStaleLimitIsShownOnBothSidesOfTheLink() {
        val c15 = loadCase("c15_the_hold_that_stayed.json")
        assertEquals("Pack permits · inverter keeps a stale 0 A limit", Sim.faulted(c15).holdNote)
        val modes = c15.field!!.modes.associateBy { it.id }
        assertEquals(45 to 0, modes.getValue("found").let { it.bmsLimitA to it.invLimitA })
        assertEquals(45 to 45, modes.getValue("reference").let { it.bmsLimitA to it.invLimitA })
        // History positions show no limits: the log stored none.
        assertTrue(modes.values.filter { it.source == Field.MODE_HISTORY }.all { it.bmsLimitA < 0 && it.invLimitA < 0 })
    }

    @Test fun aColdPackStaysHeldWhateverTheHoldSource() {
        val c07 = loadCase("c07_cold_battery_morning.json")
        for (source in listOf("", HOLD_SITE_LIMIT, HOLD_STALE_LIMIT)) {
            val v = Sim.faulted(c07.copy(sim = c07.sim.copy(holdSource = source)))
            assertFalse(source, v.packPermits); assertEquals(source, "", v.holdNote)
        }
    }

    @Test fun aRepairedStaleLimitReadsLikeANormalPack() {
        val c15 = loadCase("c15_the_hold_that_stayed.json")
        val fixed = SimView(c15.sim, faultActive = false, lockout = false, minutes = 0)
        assertEquals("", fixed.holdNote); assertEquals("path closed · BMS permits", fixed.controllerStatus())
        assertEquals("path closed · Pack permits · inverter keeps a stale 0 A limit", Sim.faulted(c15).controllerStatus())
    }

    @Test fun theHudNamesTheHoldOnlyOnceItIsProven() {
        for (name in listOf("c03b_battery_not_charging.json", "c15_the_hold_that_stayed.json")) {
            val c = loadCase(name)
            assertFalse(name, Engine.holdRevealed(c, MissionState(Phase.INSPECT)))
            assertTrue(name, Engine.holdRevealed(c, MissionState(Phase.DIAGNOSED)))
        }
    }

    @Test fun theC02TextMatchesTheModelledInputs() {
        val c02 = loadCase("c02_the_shaded_roof.json")
        val byInput = c02.field!!.zones.groupBy { it.input }.mapValues { (_, z) -> Field.sampleAt(c02, z.first().id)!! }
        assertEquals(100, byInput.getValue("Input 1").pvW); assertEquals(9, byInput.getValue("Input 1").panels)
        assertEquals(800, byInput.getValue("Input 2").pvW); assertEquals(3, byInput.getValue("Input 2").panels)
        val text = c02.observations.joinToString(" ") { Engine.render(c02, it.text) }
        assertTrue("100 W" in text && "800 W" in text && "105 V" in text && "315 V" in text)
    }
}

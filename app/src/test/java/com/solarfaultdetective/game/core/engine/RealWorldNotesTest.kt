package com.solarfaultdetective.game.core.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Every bundled case carries a real-world note for the debrief: plain text, tell-tale signs, an owner and a field photograph. */
class RealWorldNotesTest {
    private val files = listOf("src/main/assets/content", "app/src/main/assets/content").map(::File).first { it.isDirectory }
        .listFiles { f -> f.extension == "json" }!!.sortedBy { it.name }

    @Test fun everyCaseExplainsItsRealWorldPattern() {
        assertEquals(19, files.size)
        for (f in files) {
            val rw = loadCase(f.name).realWorld ?: error("${f.name} has no realWorld note")
            assertTrue(f.name, rw.headline.isNotBlank() && rw.text.length > 120 && rw.handledBy.isNotBlank())
            assertTrue(f.name, rw.signs.size >= 3 && rw.signs.all { it.isNotBlank() })
            assertTrue(f.name, rw.art.startsWith("field_"))
            // Static copy: no simulator tokens, and no instructions for real equipment.
            val all = (listOf(rw.headline, rw.text, rw.handledBy) + rw.signs).joinToString(" ")
            assertFalse(f.name, all.contains('{') || all.contains("virtual", ignoreCase = true))
        }
    }

    @Test fun aClampSetToTheWrongRatingScalesTheFeedWithLoad() {
        val c11 = loadCase("c11_conflicting_readings.json")
        val gaps = c11.field!!.levels.map { Field.sampleAt(c11, it.id)!! }
        assertEquals(listOf(200, 200, 200), gaps.map { it.ratioPercent })
        assertEquals(listOf(1500, 2400, 3200), gaps.map { it.offsetW })
        // A rating set too small under-reads; the repair is still provable.
        val half = c11.copy(sim = c11.sim.copy(sensorScalePercent = 50))
        val r = Sim.reading(half, half.checks.first { it.id == Sim.SOURCE_OFFSET })
        assertEquals("×0.5 the local meter", r.before); assertTrue(r.ok)
    }

    @Test fun anOpenBatteryLinkShowsNoPackVoltageAtTheInverter() {
        val open = loadCase("c03_battery_not_charging.json"); val held = loadCase("c03b_battery_not_charging.json")
        fun text(c: CaseDef) = Engine.render(c, "{invBattV}|{battV}")
        assertTrue(text(open).startsWith("0.0|"))
        assertEquals(text(held).substringBefore('|'), text(held).substringAfter('|'))
    }
}

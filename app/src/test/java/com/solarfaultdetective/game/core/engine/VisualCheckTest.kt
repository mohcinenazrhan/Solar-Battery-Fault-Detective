package com.solarfaultdetective.game.core.engine

import com.solarfaultdetective.game.core.data.ScenarioLoader
import org.junit.Assert.*
import org.junit.Test

/** The sixth tool (spec 9.1 visual_inspection): every case offers it on every component, as context that never gates diagnosis. */
class VisualCheckTest {
    private val cases = ScenarioLoader.FILES.map { loadCase(it.removePrefix("content/")) }

    @Test fun everyCaseHasSixToolsWithVisualLast() {
        for (c in cases) assertEquals(c.id, listOf("multimeter", "thermal", "clamp", "diagram", "log", "visual"), c.tools.map { it.id })
    }

    @Test fun everyComponentHasAnAuthoredVisualReading() {
        for (c in cases) for (h in c.hotspots) {
            val o = c.observations.singleOrNull { it.hotspot == h.id && it.tool == "visual" }
            assertNotNull("${c.id} ${h.id}", o)
            assertNull("${c.id} ${h.id}: visual readings are context, not gating clues", o!!.clue)
            assertFalse(Engine.render(c, o.text).contains('{'))
        }
    }

    @Test fun visualReadingIsRecordedAndDeduplicated() {
        val c = cases.first { it.id == "C03" }
        val s = Engine.reduce(c, MissionState(), Intent.Start).state
        val once = Engine.reduce(c, s, Intent.Inspect("inverter", "visual")).state
        assertEquals(listOf("inverter_visual"), once.observations)
        val twice = Engine.reduce(c, once, Intent.Inspect("inverter", "visual")).state
        assertEquals(1, twice.duplicateTaps)
        assertEquals(once.observations, twice.observations)
    }
}

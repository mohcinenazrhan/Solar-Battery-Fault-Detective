package com.solarfaultdetective.game.feature.mission

import com.solarfaultdetective.game.core.data.ScenarioLoader
import com.solarfaultdetective.game.core.engine.Sim
import com.solarfaultdetective.game.core.engine.loadCase
import com.solarfaultdetective.game.designsystem.Palette
import org.junit.Assert.assertEquals
import org.junit.Test

/** Every status the simulator can show gets an intended tint; only normal running states read green. */
class StatusToneTest {
    @Test fun everyEmittedStatusHasAnIntendedTone() {
        val cases = ScenarioLoader.FILES.map { loadCase(it.removePrefix("content/")) }
        val healthy = setOf("NORMAL", "STANDBY", "BATTERY MODE")
        val seen = cases.flatMap { c -> listOf(Sim.faulted(c).inverterStatus, Sim.afterWindow(c).inverterStatus) }.toSet()
        for (s in seen) {
            val expected = when (s) { "LOCKOUT" -> Palette.Coral; in healthy -> Palette.Good; else -> Palette.Caution }
            assertEquals(s, expected, statusTone(s))
        }
        // Literal map over every status Sim.inverterStatus can emit, lockout included.
        val literal = mapOf(
            "LOCKOUT" to Palette.Coral, "GRID FAULT" to Palette.Caution, "WAITING" to Palette.Caution, "WARNING" to Palette.Caution,
            "GRID WAIT" to Palette.Caution, "BATTERY MODE" to Palette.Good, "STANDBY" to Palette.Good, "NORMAL" to Palette.Good,
        )
        for ((s, tone) in literal) assertEquals(s, tone, statusTone(s))
        val c = cases.first { it.repairs.isNotEmpty() }
        assertEquals("LOCKOUT", com.solarfaultdetective.game.core.engine.SimView(c.sim, faultActive = true, lockout = true, minutes = 0).inverterStatus)
    }
}

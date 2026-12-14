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
        for (s in listOf("GRID FAULT", "WAITING", "WARNING", "GRID WAIT")) assertEquals(s, Palette.Caution, statusTone(s))
    }
}

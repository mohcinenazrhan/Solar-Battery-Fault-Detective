package com.solarfaultdetective.game.feature.home

import com.solarfaultdetective.game.core.data.ScenarioLoader
import com.solarfaultdetective.game.core.engine.MissionState
import com.solarfaultdetective.game.core.engine.Phase
import com.solarfaultdetective.game.core.engine.loadCase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LessonDeckTest {
    private val cases = ScenarioLoader.FILES.map { loadCase(it.removePrefix("content/")) }

    @Test fun everyCaseNumberIsPracticedByExactlyOneLesson() {
        val linked = SOLAR_LESSONS.flatMap { it.cases }
        assertEquals((1..18).toList(), linked.sorted())
    }

    @Test fun linkedTopicsFollowTheAuthoredMechanics() {
        fun lessonFor(n: Int) = SOLAR_LESSONS.single { n in it.cases }.id
        assertEquals("clues", lessonFor(14))
        assertEquals("meter", lessonFor(17))
        assertEquals("meter", lessonFor(11))
        assertEquals("shade", lessonFor(10))
    }

    @Test fun everyBundledCalloutHasItsOwnBenchAndSpoilerFreeCue() {
        val ids = cases.map { it.id }
        assertTrue("C03" in ids && "C03B" in ids)
        val cues = cases.map { c ->
            assertNotNull("${c.id} has a hands-on bench", c.field)
            handsOnCue(c.field!!.kind)
        }
        // One distinct, short cue per bench kind; the C03 variants differ.
        assertEquals(cases.size, cues.toSet().size)
        cues.forEach { assertTrue(it, it.length <= 90 && !it.contains("fault", ignoreCase = true)) }
    }

    @Test fun actionFollowsEachCalloutsOwnSave() {
        assertEquals("Start", calloutAction(MissionState()))
        assertEquals("Resume", calloutAction(MissionState(phase = Phase.INSPECT)))
        assertEquals("Results", calloutAction(MissionState(phase = Phase.DEBRIEF, bestScore = 80)))
        assertEquals("Replay", calloutAction(MissionState(phase = Phase.BRIEFING, bestScore = 80)))
    }
}

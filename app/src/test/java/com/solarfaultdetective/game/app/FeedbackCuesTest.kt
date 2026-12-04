package com.solarfaultdetective.game.app

import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import com.solarfaultdetective.game.core.engine.MissionState
import com.solarfaultdetective.game.core.engine.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedbackCuesTest {
    @Test fun allChannelsDefaultToSilence() {
        assertEquals(CueOutputs(tone = false, caption = false, haptic = false), cueOutputs(false, false, false, false))
    }

    @Test fun captionsAreIndependentOfSound() {
        val out = cueOutputs(sound = false, captions = true, haptics = false, systemHapticsOff = false)
        assertTrue(out.caption)
        assertFalse(out.tone)
        assertFalse(out.haptic)
    }

    @Test fun hapticsNeedBothTheAppSwitchAndTheDeviceSetting() {
        assertTrue(cueOutputs(false, false, true, systemHapticsOff = false).haptic)
        assertFalse(cueOutputs(false, false, true, systemHapticsOff = true).haptic)
        assertFalse(cueOutputs(false, false, false, systemHapticsOff = false).haptic)
    }

    @Test fun gestureHapticsOnlyReachThePlatformWhileBothSettingsAllowIt() {
        val delivered = mutableListOf<HapticFeedbackType>()
        val platform = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                delivered += hapticFeedbackType
            }
        }
        var enabled = false
        var systemOff = false
        val feedback = gatedGestureHaptics(platform, { enabled }, { systemOff })
        feedback.performHapticFeedback(HapticFeedbackType.LongPress)
        enabled = true
        feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        systemOff = true
        feedback.performHapticFeedback(HapticFeedbackType.LongPress)
        assertEquals(listOf(HapticFeedbackType.TextHandleMove), delivered)
    }

    @Test fun debounceDropsRapidRepeatsOnly() {
        val d = CueDebounce(60)
        assertTrue(d.admit(1_000))
        assertFalse(d.admit(1_030))
        assertTrue(d.admit(1_060))
    }

    @Test fun newObservationGivesEvidenceCueAndSolvingGivesSuccess() {
        val inspecting = MissionState(phase = Phase.INSPECT)
        val oneReading = inspecting.copy(observations = listOf("o1"))
        assertEquals(Cue.Evidence, cueForTransition(inspecting, oneReading))
        // A repeat reading is deduped by the engine, so nothing grows and nothing plays.
        assertNull(cueForTransition(oneReading, oneReading.copy(duplicateTaps = 1)))
        val repaired = MissionState(phase = Phase.REPAIRED, observations = listOf("o1"))
        assertEquals(Cue.Success, cueForTransition(repaired, repaired.copy(phase = Phase.DEBRIEF)))
        // Reaching the debrief only once: staying there is silent.
        assertNull(cueForTransition(repaired.copy(phase = Phase.DEBRIEF), repaired.copy(phase = Phase.DEBRIEF)))
    }
}

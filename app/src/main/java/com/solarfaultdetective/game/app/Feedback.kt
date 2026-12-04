package com.solarfaultdetective.game.app

import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.R
import com.solarfaultdetective.game.core.engine.MissionState
import com.solarfaultdetective.game.core.engine.Phase
import com.solarfaultdetective.game.designsystem.Palette
import kotlinx.coroutines.delay

/** The three cues: a primary-action tap, a newly recorded observation, and a successful verification. */
enum class Cue { Click, Evidence, Success }

/** What one cue produces. Each channel is independent. */
internal data class CueOutputs(val tone: Boolean, val caption: Boolean, val haptic: Boolean)

/**
 * Pure routing. Captions are an accessibility channel and show even with sound off; haptics need both the in-app
 * switch and the device's own touch-feedback setting.
 */
internal fun cueOutputs(sound: Boolean, captions: Boolean, haptics: Boolean, systemHapticsOff: Boolean) =
    CueOutputs(tone = sound, caption = captions, haptic = haptics && !systemHapticsOff)

/** Applies the same opt-in to Compose gestures as to the activity's feedback cues. */
@Composable
internal fun MissionHaptics(settings: AppSettings, content: @Composable () -> Unit) {
    val platform = LocalHapticFeedback.current
    val gated = remember(settings, platform) {
        gatedGestureHaptics(platform, { settings.haptics }, settings::systemHapticsOff)
    }
    CompositionLocalProvider(LocalHapticFeedback provides gated, content = content)
}

internal fun gatedGestureHaptics(
    platform: HapticFeedback,
    enabled: () -> Boolean,
    systemOff: () -> Boolean,
): HapticFeedback = object : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
        if (enabled() && !systemOff()) platform.performHapticFeedback(hapticFeedbackType)
    }
}

/** Drops cues closer together than [minGapMs] (rapid taps). Pure so it can be tested with a fake clock. */
internal class CueDebounce(private val minGapMs: Long) {
    private var lastMs: Long? = null
    fun admit(nowMs: Long): Boolean {
        val last = lastMs
        if (last != null && nowMs - last < minGapMs) return false
        lastMs = nowMs
        return true
    }
}

/**
 * Which cue (if any) one engine step deserves. Success wins over evidence; a repeat observation is deduped by the
 * engine so the list does not grow and no cue plays.
 */
internal fun cueForTransition(before: MissionState, after: MissionState): Cue? = when {
    before.phase != Phase.DEBRIEF && after.phase == Phase.DEBRIEF -> Cue.Success
    after.observations.size > before.observations.size -> Cue.Evidence
    after.fieldClues.size > before.fieldClues.size -> Cue.Evidence
    else -> null
}

/** One caption occurrence; [serial] lets the same cue twice in a row restart the caption timer. */
data class CueCaption(val cue: Cue, val serial: Int)

private fun captionRes(cue: Cue): Int = when (cue) {
    Cue.Click -> R.string.caption_click
    Cue.Evidence -> R.string.caption_evidence
    Cue.Success -> R.string.caption_success
}

/**
 * Short, non-looping cues from the platform [ToneGenerator] (no assets, no permissions, no dependencies), plus optional
 * captions and haptics through the host [view]. Every call reads the live settings, so a switch always applies at once.
 * One generator exists at a time and is released shortly after each tone; [release] frees it immediately and is called
 * from the activity's onStop/onDestroy. Never throws: a device without audio simply stays silent.
 */
class FeedbackPlayer(private val settings: AppSettings, private val view: View) {
    private val handler = Handler(Looper.getMainLooper())
    private var generator: ToneGenerator? = null
    private val debounce = CueDebounce(MIN_GAP_MS)
    private val releaseRunnable = Runnable { releaseNow() }
    private var serial = 0

    /** Latest caption request, or null. Only ever set while Sound captions is on. */
    var caption by mutableStateOf<CueCaption?>(null)
        private set

    fun cue(kind: Cue) {
        val out = cueOutputs(settings.soundEnabled, settings.soundCaptions, settings.haptics, settings.systemHapticsOff())
        if (!out.tone && !out.caption && !out.haptic) return
        if (!debounce.admit(SystemClock.uptimeMillis())) return
        if (out.caption) caption = CueCaption(kind, ++serial)
        // No FLAG_IGNORE_GLOBAL_SETTING: the device's touch-feedback preference always wins.
        if (out.haptic) try { view.performHapticFeedback(hapticConstant(kind)) } catch (_: RuntimeException) {}
        if (out.tone) play(kind)
    }

    fun release() {
        handler.removeCallbacks(releaseRunnable)
        releaseNow()
    }

    private fun play(kind: Cue) {
        val (tone, ms) = when (kind) {
            Cue.Click -> ToneGenerator.TONE_PROP_BEEP to 35
            Cue.Evidence -> ToneGenerator.TONE_PROP_BEEP2 to 90
            Cue.Success -> ToneGenerator.TONE_PROP_ACK to 160
        }
        try {
            handler.removeCallbacks(releaseRunnable)
            releaseNow()
            val g = ToneGenerator(AudioManager.STREAM_MUSIC, VOLUME)
            generator = g
            if (!g.startTone(tone, ms)) releaseNow() else handler.postDelayed(releaseRunnable, ms + RELEASE_PAD_MS)
        } catch (_: RuntimeException) {
            releaseNow()
        }
    }

    private fun releaseNow() {
        try { generator?.release() } catch (_: RuntimeException) {}
        generator = null
    }

    private fun hapticConstant(kind: Cue): Int = when (kind) {
        Cue.Click -> HapticFeedbackConstants.KEYBOARD_TAP
        Cue.Evidence -> HapticFeedbackConstants.CONTEXT_CLICK
        Cue.Success -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK
    }

    private companion object {
        const val VOLUME = 40 // 0..100, deliberately quiet
        const val MIN_GAP_MS = 60L
        const val RELEASE_PAD_MS = 150L
    }
}

private const val CAPTION_MS = 1800L

/**
 * Caption strip for [FeedbackPlayer.caption]: a small pill at the top centre, below the status bar, that never takes
 * touches. The node stays in the tree as a polite live region so each new caption is announced without moving focus.
 * It fades only when motion is allowed.
 */
@Composable
fun CueCaptionHost(player: FeedbackPlayer, reduceMotion: Boolean, modifier: Modifier = Modifier) {
    val request = player.caption
    var shown by remember { mutableStateOf<Cue?>(null) }
    var last by remember { mutableStateOf<Cue?>(null) } // keeps the text during the fade-out
    LaunchedEffect(request) {
        val r = request ?: return@LaunchedEffect
        shown = r.cue
        last = r.cue
        delay(CAPTION_MS)
        shown = null
    }
    val alpha by animateFloatAsState(if (shown != null) 1f else 0f, tween(if (reduceMotion) 0 else 160), label = "cueCaption")
    val text = (shown ?: last)?.let { stringResource(captionRes(it)) }
    Box(
        modifier.fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(top = 6.dp, start = 64.dp, end = 64.dp)
            .clearAndSetSemantics {
                liveRegion = LiveRegionMode.Polite
                if (shown != null && text != null) contentDescription = text
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        if (alpha > 0f && text != null) {
            val shape = RoundedCornerShape(50)
            Text(
                text, color = Palette.Text, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 2,
                modifier = Modifier.graphicsLayer { this.alpha = alpha }.clip(shape)
                    .background(Palette.Card.copy(alpha = 0.96f)).border(1.dp, Palette.Line, shape)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
    }
}

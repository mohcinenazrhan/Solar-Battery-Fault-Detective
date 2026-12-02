package com.solarfaultdetective.game.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.solarfaultdetective.game.R
import com.solarfaultdetective.game.designsystem.launchEmblemId
import com.solarfaultdetective.game.designsystem.progressFill
import com.solarfaultdetective.game.designsystem.sceneDrawableId
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip

private val LaunchTrack = Color(0xFF2A3A52)
private val LaunchBrass = Color(0xFFE0A93B)

/** Decorative 4dp loader; ~54% of its local width, driven by the launch timeline. */
@Composable
private fun LaunchLoader(progress: () -> Float, modifier: Modifier = Modifier) {
    Box(modifier.height(4.dp).clip(RoundedCornerShape(2.dp)).background(LaunchTrack).clearAndSetSemantics { }) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(progress().coerceIn(0f, 1f)).progressFill(LaunchBrass, androidx.compose.ui.graphics.RectangleShape))
    }
}

private val LaunchNavy = Color(0xFF0B1B30)
private val LaunchCobalt = Color(0xFF1B3F6B)
private const val LAUNCH_HOLD_MS = 850L

/** Short branded hold shown on a genuine cold launch only; [onFinished] fires after ~850 ms without blocking the UI thread. */
@Composable
fun SolarLaunchScreen(onFinished: () -> Unit) {
    val finished by rememberUpdatedState(onFinished)
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        // One timeline: the bar fills over the existing hold, then the screen dismisses.
        progress.animateTo(1f, tween(LAUNCH_HOLD_MS.toInt(), easing = LinearEasing))
        finished()
    }
    val scene = sceneDrawableId()
    val emblem = launchEmblemId()
    val fullTitle = stringResource(R.string.launch_title_full)

    Box(
        Modifier.fillMaxSize().background(LaunchNavy)
            // Swallow touches so nothing underneath reacts during the hold.
            .pointerInput(Unit) { detectTapGestures { } }
            .semantics { contentDescription = fullTitle },
    ) {
        Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(LaunchCobalt.copy(alpha = 0.55f), Color.Transparent))))
        if (scene != 0) {
            // Existing scene art, tinted navy and pinned low so the wordmark stays readable.
            // The top edge is masked with a vertical alpha ramp (DstIn on an offscreen layer) so the art dissolves into the haze.
            Image(
                painterResource(scene), null,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.55f)
                    .alpha(0.34f)
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            Brush.verticalGradient(0f to Color.Transparent, 0.18f to Color.Black.copy(alpha = 0.25f), 0.6f to Color.Black),
                            blendMode = BlendMode.DstIn,
                        )
                    },
                contentScale = ContentScale.Crop, alignment = Alignment.BottomCenter,
                colorFilter = ColorFilter.tint(LaunchCobalt.copy(alpha = 0.55f), BlendMode.SrcAtop),
            )
        }
        // Navy wash keeps the wordmark contrast; it is dense behind the title and eases toward the bottom.
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to LaunchNavy.copy(alpha = 0f), 0.4f to LaunchNavy.copy(alpha = 0.45f), 0.7f to LaunchNavy.copy(alpha = 0.3f), 1f to LaunchNavy.copy(alpha = 0.7f))))

        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
            val wordmark = painterResource(R.drawable.launch_wordmark)
            val aspect = wordmark.intrinsicSize.let { if (it.isSpecified && it.height > 0f) it.width / it.height else 3f }
            val gap = 10.dp
            if (maxWidth > maxHeight * 1.5f) {
                // Short landscape: emblem beside the wordmark so neither has to shrink to fit the height.
                val emblemSize = minOf(maxHeight * 0.80f, 240.dp).coerceAtLeast(48.dp)
                val wordmarkWidth = minOf(maxWidth - emblemSize - gap * 2, 320.dp, maxHeight * 0.50f * aspect).coerceAtLeast(48.dp)
                Row(Modifier.clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap * 2)) {
                    if (emblem != 0) Image(painterResource(emblem), null, Modifier.size(emblemSize), contentScale = ContentScale.Fit)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(wordmark, null, Modifier.width(wordmarkWidth).aspectRatio(aspect), contentScale = ContentScale.Fit)
                        Spacer(Modifier.height(12.dp))
                        LaunchLoader({ progress.value }, Modifier.width(wordmarkWidth * 0.54f))
                    }
                }
            } else {
                // ~310dp wide on a 393dp portrait viewport (345dp content width), never above 320dp; the height cap
                // (with a small reserve so nothing touches the safe-area edges) keeps emblem + wordmark inside the screen.
                val wordmarkWidth = minOf(maxWidth * 0.9f, 320.dp, maxHeight * 0.30f * aspect)
                val wordmarkHeight = wordmarkWidth / aspect
                val emblemSize = minOf(maxWidth * 0.70f, 245.dp, maxHeight * 0.92f - gap - wordmarkHeight - 18.dp).coerceAtLeast(48.dp)
                // Lift the group slightly above centre only when the screen is tall enough to spare it.
                val lift = if (maxHeight > maxWidth * 1.7f) maxHeight * 0.07f else 0.dp
                Column(Modifier.padding(bottom = lift).clearAndSetSemantics { }, horizontalAlignment = Alignment.CenterHorizontally) {
                    if (emblem != 0) Image(painterResource(emblem), null, Modifier.size(emblemSize), contentScale = ContentScale.Fit)
                    Spacer(Modifier.height(gap))
                    // Decorative: the parent already exposes the full app title.
                    Image(wordmark, null, Modifier.width(wordmarkWidth).aspectRatio(aspect), contentScale = ContentScale.Fit)
                    Spacer(Modifier.height(14.dp))
                    LaunchLoader({ progress.value }, Modifier.width(wordmarkWidth * 0.54f))
                }
            }
        }
    }
}

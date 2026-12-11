package com.solarfaultdetective.game.feature.mission

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.designsystem.GhostButton
import com.solarfaultdetective.game.designsystem.LocalReduceMotion
import com.solarfaultdetective.game.designsystem.Palette
import com.solarfaultdetective.game.designsystem.Radius
import com.solarfaultdetective.game.designsystem.SolarFonts
import com.solarfaultdetective.game.designsystem.panel
import kotlinx.coroutines.launch
import java.util.Locale

// Where on the replay (0..1) the utility returns, the inverter's delay ends and its output has ramped up.
private const val T_BACK = 0.2f
private const val T_RECONNECT = 0.72f
private const val T_FULL = 0.88f

/** "15:52" less [minutes], as a clock label; the input unchanged if it is not a clock time. */
internal fun clockMinus(label: String, minutes: Int): String {
    val p = label.split(":").mapNotNull { it.toIntOrNull() }
    if (p.size != 2) return label
    val t = ((p[0] * 60 + p[1] - minutes) % 1440 + 1440) % 1440
    return "%02d:%02d".format(Locale.US, t / 60, t % 60)
}

/**
 * A replay of what a grid-tied inverter with no backup circuit does when the utility returns: the house is supplied at
 * once, while the inverter watches the grid through its reconnect delay and only then ramps its output up. An optional
 * [stalledTrack] stays flat throughout (C17's dashboard upload). Illustrative timing; nothing here is scored or saved.
 */
@Composable
internal fun ReconnectTracks(backLabel: String, reconnectLabel: String, delayMin: Int, outputW: Int, stalledTrack: String = "") {
    val reduce = LocalReduceMotion.current
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val t = progress.value
    val left = if (t < T_BACK) delayMin else if (t >= T_RECONNECT) 0 else
        Math.ceil(delayMin * (1.0 - (t - T_BACK) / (T_RECONNECT - T_BACK))).toInt().coerceIn(1, delayMin)
    val status = when {
        t < T_BACK -> "Utility out. House dark, inverter waiting."
        t < T_RECONNECT -> "$backLabel utility back. House on from the grid. Inverter checking the grid: $left min left."
        t < T_FULL -> "$reconnectLabel inverter reconnects and ramps up."
        else -> "$reconnectLabel onward: inverter delivering ${outputW} W again."
    }
    Column(
        Modifier.fillMaxWidth().padding(top = 10.dp).panel(Radius.Medium, fill = Palette.CardHi).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            "WHEN THE UTILITY RETURNS", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp,
            modifier = Modifier.semantics { heading() },
        )
        Column(
            Modifier.fillMaxWidth().clearAndSetSemantics {
                contentDescription = "Replay of the utility returning. $status" +
                    " The house is supplied the moment the utility is back; the inverter waits $delayMin minutes before delivering." +
                    if (stalledTrack.isNotBlank()) " $stalledTrack stays stalled throughout." else ""
            },
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Track("Utility supply", Palette.Good, t) { x -> if (x >= T_BACK) 1f else 0f }
            Track("House supply", Palette.Gold, t) { x -> if (x >= T_BACK) 1f else 0f }
            Track("Inverter output", FrameCyan, t) { x -> ((x - T_RECONNECT) / (T_FULL - T_RECONNECT)).coerceIn(0f, 1f) }
            if (stalledTrack.isNotBlank()) Track(stalledTrack, Palette.Coral, t) { 0f }
        }
        Text(status, color = Palette.Text, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
        GhostButton(if (t >= 1f) "Replay" else if (t > 0f) "Playing…" else "Play the return", Modifier.fillMaxWidth(), minHeight = MissionCtaHeight) {
            if (!progress.isRunning) scope.launch {
                progress.snapTo(0f)
                // Reduced motion shows the end state at once; the status line above still tells the sequence.
                if (reduce) progress.snapTo(1f) else progress.animateTo(1f, tween(7000, easing = LinearEasing))
            }
        }
        Text(
            "Model replay. The delay is this virtual site's setting ($delayMin min); real ones are set by the grid rules where the system is.",
            color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp,
        )
    }
}

/** One labelled track: a step or ramp drawn up to the playhead, with the rest of the lane left faint. */
@Composable
private fun Track(label: String, color: Color, t: Float, level: (Float) -> Float) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.width(112.dp), color = Palette.Muted, fontSize = 12.sp, lineHeight = 15.sp)
        Canvas(Modifier.weight(1f).height(26.dp)) {
            val base = size.height - 3.dp.toPx(); val top = 4.dp.toPx()
            drawLine(Palette.Line, Offset(0f, base), Offset(size.width, base), 1.dp.toPx())
            val path = Path().apply {
                moveTo(0f, base)
                val steps = 60
                for (i in 0..steps) {
                    val x = i / steps.toFloat()
                    if (x > t) break
                    lineTo(x * size.width, base - (base - top) * level(x))
                }
            }
            drawPath(path, color, style = Stroke(2.5.dp.toPx()))
            if (t > 0f && t < 1f) drawLine(Palette.Text.copy(alpha = 0.6f), Offset(t * size.width, 0f), Offset(t * size.width, size.height), 1.dp.toPx())
        }
    }
}

/**
 * Pack voltage and charge current at the recorder's cursor level. Near full the voltage levels off at its charge target
 * while the current falls away: the constant-voltage finish behind the taper. Bars animate as the cursor moves.
 */
@Composable
internal fun PackTaperBars(voltsNow: Double, voltsLow: Double, voltsTarget: Double, ampsNow: Double, ampsMax: Double) {
    val ms = if (LocalReduceMotion.current) 0 else 450
    val v by animateFloatAsState(((voltsNow - voltsLow) / (voltsTarget - voltsLow).coerceAtLeast(0.1)).toFloat().coerceIn(0.04f, 1f), tween(ms), label = "packV")
    val a by animateFloatAsState((ampsNow / ampsMax.coerceAtLeast(0.1)).toFloat().coerceIn(0f, 1f), tween(ms), label = "packA")
    val vText = "%.1f V".format(Locale.US, voltsNow)
    val aText = "%.1f A".format(Locale.US, ampsNow)
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp).panel(Radius.Medium, fill = Palette.CardHi).padding(12.dp)
            .clearAndSetSemantics {
                contentDescription = "Pack at the cursor level: modelled terminal voltage $vText, levelling off as the level rises, and $aText of charge current, falling near full."
            },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("PACK AT THE CURSOR", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
        Bar("Terminal voltage", vText, v, FrameCyan, target = false)
        Bar("Charge current", aText, a, Palette.Gold, target = false)
        Text(
            "Near the top the modelled terminal voltage levels off while the charge current falls away. Simplified virtual model.",
            color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp,
        )
    }
}

@Composable
private fun Bar(label: String, value: String, fraction: Float, color: Color, target: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.width(104.dp), color = Palette.Muted, fontSize = 12.sp, lineHeight = 15.sp)
        Canvas(Modifier.weight(1f).height(14.dp)) {
            val r = CornerRadius(size.height / 2)
            drawRoundRect(Palette.Line, size = size, cornerRadius = r)
            drawRoundRect(color, size = Size(size.width * fraction, size.height), cornerRadius = r)
            // The charge-voltage target sits at the end of the voltage bar.
            if (target) drawLine(Palette.Text, Offset(size.width - 1.dp.toPx(), -3.dp.toPx()), Offset(size.width - 1.dp.toPx(), size.height + 3.dp.toPx()), 2.dp.toPx())
        }
        Text(value, Modifier.width(64.dp), color = Palette.Text, fontSize = 13.sp, fontFamily = SolarFonts.Mono)
    }
}

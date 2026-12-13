package com.solarfaultdetective.game.feature.mission

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.designsystem.Palette
import com.solarfaultdetective.game.designsystem.Radius
import com.solarfaultdetective.game.designsystem.SolarFonts
import com.solarfaultdetective.game.designsystem.panel

/** Fixed colour scale for every pack image, so a cold pack and a warm pack read differently at a glance. */
private const val IR_MIN_C = -5f
private const val IR_MAX_C = 30f

/** Ironbow-style false colour: deep blue (cold) through purple and red to yellow (warm). */
private val IRONBOW = listOf(Color(0xFF0B1A4A), Color(0xFF3A1D8C), Color(0xFF9A1F8E), Color(0xFFE0452B), Color(0xFFF59E1B), Color(0xFFFCE38A))

private fun ironbow(c: Float): Color {
    val t = ((c - IR_MIN_C) / (IR_MAX_C - IR_MIN_C)).coerceIn(0f, 1f) * (IRONBOW.size - 1)
    val i = t.toInt().coerceAtMost(IRONBOW.size - 2)
    return lerp(IRONBOW[i], IRONBOW[i + 1], t - i)
}

/**
 * A virtual thermal image of the battery cabinet (C07, C15): the casing surface in false colour on a fixed scale, with the
 * BMS's own cell reading shown beside it. A camera sees only the surface, so the image never marks a cell or a sensor; the
 * cell value is the pack's own reading. [minC] is the pack's configured charge minimum, drawn on the scale only when the
 * case defines one. Values come from the model; nothing is measured.
 */
@Composable
internal fun PackThermal(surfaceC: Int, cellC: Int, minC: Int?, modifier: Modifier = Modifier) {
    val desc = "Virtual thermal image of the battery cabinet. Casing surface about $surfaceC degrees Celsius, even across the cabinet. " +
        "The BMS reports its cells at $cellC degrees" + (minC?.let { if (cellC < it) ", below the pack's $it degree charge minimum" else ", at or above the pack's $it degree charge minimum" } ?: "") + "."
    val stacked = LocalDensity.current.fontScale >= 1.3f
    Column(modifier.fillMaxWidth().panel(Radius.Medium, fill = Palette.CardHi).padding(10.dp)) {
        Text("THERMAL VIEW · VIRTUAL", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
        Spacer(Modifier.height(6.dp))
        val image: @Composable (Modifier) -> Unit = { m ->
            Row(m, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Canvas(Modifier.weight(1f).height(132.dp).semantics { contentDescription = desc }) {
                    drawRect(Color(0xFF070B16))
                    val cw = size.width * 0.42f; val ch = size.height * 0.86f
                    val left = (size.width - cw) / 2f; val top = (size.height - ch) / 2f
                    // One surface reading: an even casing with a slightly cooler rim, the way a cabinet in still air images.
                    drawRoundRect(
                        Brush.horizontalGradient(listOf(ironbow(surfaceC - 0.8f), ironbow(surfaceC.toFloat()), ironbow(surfaceC - 0.8f)), startX = left, endX = left + cw),
                        Offset(left, top), Size(cw, ch), CornerRadius(6.dp.toPx()),
                    )
                    drawRoundRect(Color.White.copy(alpha = 0.12f), Offset(left, top), Size(cw, ch), CornerRadius(6.dp.toPx()), style = Stroke(1.dp.toPx()))
                }
                // Scale bar: the casing reading, and the charge minimum when the pack defines one.
                Canvas(Modifier.width(14.dp).height(132.dp).clearAndSetSemantics { }) {
                    drawRoundRect(Brush.verticalGradient(IRONBOW.reversed()), size = size, cornerRadius = CornerRadius(4.dp.toPx()))
                    fun y(c: Float) = size.height * (1f - (c - IR_MIN_C) / (IR_MAX_C - IR_MIN_C))
                    minC?.let { drawLine(Palette.Caution, Offset(-4.dp.toPx(), y(it.toFloat())), Offset(size.width + 4.dp.toPx(), y(it.toFloat())), strokeWidth = 2.dp.toPx(), pathEffect = dash(6f, 4f)) }
                    drawLine(Color.White, Offset(0f, y(surfaceC.toFloat())), Offset(size.width, y(surfaceC.toFloat())), strokeWidth = 2.dp.toPx())
                }
            }
        }
        val values: @Composable (Modifier) -> Unit = { m ->
            Column(m.clearAndSetSemantics { }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ThermalValue("CASING (IMAGE)", "$surfaceC °C", if (surfaceC < 8) FrameCyan else Palette.Gold)
                ThermalValue("BMS CELLS", "$cellC °C", if (minC != null && cellC < minC) Palette.Coral else Palette.Good)
                minC?.let { ThermalValue("- - CHARGE MINIMUM", "$it °C", Palette.Caution) }
            }
        }
        if (stacked) {
            image(Modifier.fillMaxWidth()); Spacer(Modifier.height(8.dp)); values(Modifier.fillMaxWidth())
        } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            image(Modifier.weight(1f)); values(Modifier.width(112.dp))
        }
        Text(
            "Scale ${IR_MIN_C.toInt()} to ${IR_MAX_C.toInt()} °C. A thermal camera sees only the casing; the cell temperature is the BMS's own reading.",
            color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 6.dp).clearAndSetSemantics { },
        )
    }
}

@Composable
private fun ThermalValue(label: String, value: String, color: Color) {
    Column {
        Text(label, color = Palette.Muted, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold)
        Text(value, color = color, fontSize = 17.sp, fontWeight = FontWeight.Bold, fontFamily = SolarFonts.Mono, maxLines = 1)
    }
}

/**
 * The charge limit on each side of the battery link (C15): what the battery's own screen offers now, and the last limit the
 * inverter received, with when it was stamped and whether the link is still refreshing it.
 */
@Composable
internal fun LimitLink(bmsA: Int, invA: Int, invNote: String, fresh: Boolean, modifier: Modifier = Modifier) {
    // Equal values can still be stale: freshness comes from the link status, not from comparing the numbers.
    val stale = !fresh
    val desc = "Charge limit. Battery screen offers $bmsA amps. Inverter last received $invA amps, $invNote." +
        (if (stale) " Battery data at the inverter is stale." else " Battery data at the inverter is current.")
    Column(modifier.fillMaxWidth().panel(Radius.Medium, fill = Palette.CardHi).padding(10.dp).clearAndSetSemantics { contentDescription = desc }) {
        Text("CHARGE LIMIT ON EACH SIDE OF THE LINK", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Battery screen offers", color = Palette.Muted, fontSize = 12.sp)
                Text("$bmsA A", color = Palette.Good, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = SolarFonts.Mono)
                Text("now", color = Palette.Muted, fontSize = 12.sp)
            }
            Text(if (bmsA != invA) "≠" else "=", color = if (stale) Palette.Coral else Palette.Good, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
            Column(Modifier.weight(1f)) {
                Text("Inverter last received", color = Palette.Muted, fontSize = 12.sp)
                Text("$invA A", color = if (stale) Palette.Coral else Palette.Good, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = SolarFonts.Mono)
                Text((if (stale) "STALE · " else "LIVE · ") + invNote, color = if (stale) Palette.Caution else Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp)
            }
        }
    }
}

package com.solarfaultdetective.game.feature.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.core.engine.DailyChart
import com.solarfaultdetective.game.core.engine.DailyFlow
import com.solarfaultdetective.game.core.engine.DailyVisual
import com.solarfaultdetective.game.designsystem.*
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

private val CardShape = RoundedCornerShape(18.dp)

/** The callout's own scene art with one ring on today's inspection target, using the mission's crop maths. */
@Composable
internal fun DailyScenePreview(visual: DailyVisual, part: String) {
    val artId = sceneDrawableId(visual.scene)
    if (artId == 0) return
    BoxWithConstraints(
        Modifier.fillMaxWidth().clip(CardShape).border(1.dp, Palette.Line, CardShape)
            .semantics(mergeDescendants = true) { contentDescription = "Callout scene. Today's inspection target: $part." },
    ) {
        val painter = painterResource(artId)
        val iw = painter.intrinsicSize.width
        val ih = painter.intrinsicSize.height
        val aspect = if (iw > 0f && ih > 0f) iw / ih else 1.25f
        val w = maxWidth.value
        val fit = aspect >= 1.8f
        val h = if (fit) (w / aspect).coerceAtLeast(120f) else (w / aspect).coerceIn(150f, 190f)
        val drawnW = if (fit) minOf(w, h * aspect) else maxOf(w, h * aspect)
        val drawnH = drawnW / aspect
        val x = ((w - drawnW) / 2f + drawnW * visual.partX).coerceIn(22f, w - 22f)
        val y = ((h - drawnH) / 2f + drawnH * visual.partY).coerceIn(22f, h - 22f)
        Box(Modifier.fillMaxWidth().height(h.dp).background(Palette.NavyDeep)) {
            Image(painter, null, Modifier.fillMaxSize(), contentScale = if (fit) ContentScale.Fit else ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Palette.NavyDeep.copy(alpha = 0.55f)))))
            val ring = Palette.component(visual.partId)
            Box(
                Modifier.offset((x - 20f).dp, (y - 20f).dp).size(40.dp).border(3.dp, ring, CircleShape)
                    .padding(6.dp).background(ring.copy(alpha = 0.35f), CircleShape),
            )
            Text(
                "TARGET · " + part.uppercase(Locale.US), color = Palette.OnAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
                modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
                    .background(ring.copy(alpha = 0.92f), RoundedCornerShape(Radius.Small)).padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

/**
 * Simplified block picture of the modelled house: solar, house, battery and grid around the inverter. Line weight follows
 * modelled power; battery and grid stay dashed "?" until [revealed]. Symbolic only: no wiring, terminals or procedures.
 */
@Composable
internal fun PowerFlowCard(flow: DailyFlow, revealed: Boolean) {
    // Only states the simulation supports: it models battery charge/supply/idle and export, never grid import.
    val solarText = if (flow.solarW > 0) "Making ${flowW(flow.solarW)}" else "Idle · 0 W"
    val houseText = "Using ${flowW(flow.loadW)}"
    val batteryText = when {
        !revealed -> "?"
        flow.batteryW > 0 -> "Charging ${flowW(flow.batteryW)}"
        flow.batteryW < 0 -> "Supplying ${flowW(-flow.batteryW)}"
        else -> "Idle · 0 W"
    }
    val gridText = when {
        !revealed -> "?"
        !flow.gridConnected -> "Unavailable"
        flow.exportW > 0 -> "Exporting ${flowW(flow.exportW)}"
        else -> "Idle · 0 W"
    }
    val summary = buildString {
        append("Power picture. Solar $solarText, house $houseText, battery at ${"%.0f".format(Locale.US, flow.socPercent)} percent. ")
        if (revealed) {
            append("Battery $batteryText. Grid $gridText.")
            if (flow.heldW > 0) append(" ${flowW(flow.heldW)} held back.")
        } else append("Battery and grid flows unknown until you find the evidence.")
    }
    Column(
        Modifier.fillMaxWidth().background(HomePalette.Card, CardShape).border(1.dp, Palette.SolarBlue.copy(alpha = 0.45f), CardShape)
            .padding(14.dp).clearAndSetSemantics { contentDescription = summary },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(if (revealed) "POWER PICTURE · FROM THE MODEL" else "POWER PICTURE · FIND THE MISSING FLOWS",
            color = Palette.SolarBlue, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
        if (LocalDensity.current.fontScale > 1.35f) {
            val paths = listOf(
                "Solar to inverter" to flowW(flow.solarW),
                "House demand" to flowW(flow.loadW),
                "Battery" to if (revealed) batteryText else "Unknown",
                "Grid" to if (revealed) gridText else "Unknown",
            )
            paths.forEach { (label, reading) ->
                Text("$label · $reading", color = Palette.Text, fontSize = 13.sp, lineHeight = 18.sp)
            }
        } else {
            val max = maxOf(flow.solarW, flow.loadW, abs(flow.batteryW), flow.exportW, 1).toFloat()
            Box(Modifier.fillMaxWidth().heightIn(min = 168.dp)) {
                Canvas(Modifier.matchParentSize()) {
                    val hub = Offset(size.width / 2f, size.height / 2f)
                    val inset = 0.17f
                    val solar = Offset(size.width * inset, size.height * 0.2f)
                    val house = Offset(size.width * (1 - inset), size.height * 0.2f)
                    val batt = Offset(size.width * inset, size.height * 0.8f)
                    val grid = Offset(size.width * (1 - inset), size.height * 0.8f)
                    flowLine(solar, hub, flow.solarW / max, Palette.Gold, known = true)
                    flowLine(hub, house, flow.loadW / max, Palette.Text, known = true)
                    when {
                        !revealed -> flowLine(hub, batt, 0f, Palette.Muted, known = false)
                        flow.batteryW >= 0 -> flowLine(hub, batt, flow.batteryW / max, Palette.BatteryGreen, known = true)
                        else -> flowLine(batt, hub, -flow.batteryW / max, Palette.BatteryGreen, known = true)
                    }
                    if (!revealed) flowLine(hub, grid, 0f, Palette.Muted, known = false)
                    else if (!flow.gridConnected) flowLine(hub, grid, 0f, Palette.Coral, known = false)
                    else flowLine(hub, grid, flow.exportW / max, Palette.GridCoral, known = true)
                    drawCircle(Palette.NavyDeep, 26.dp.toPx(), hub)
                    drawCircle(Palette.InverterViolet, 26.dp.toPx(), hub, style = androidx.compose.ui.graphics.drawscope.Stroke(2.5.dp.toPx()))
                }
                FlowNode("Solar", flowW(flow.solarW), Palette.Gold, Modifier.align(Alignment.TopStart))
                FlowNode("House load", flowW(flow.loadW), Palette.Text, Modifier.align(Alignment.TopEnd))
                FlowNode(
                    when {
                        !revealed -> "Battery"
                        flow.batteryW > 0 -> "Battery charging"
                        flow.batteryW < 0 -> "Battery supplying"
                        else -> "Battery idle"
                    },
                    if (revealed) flowW(abs(flow.batteryW)) else "Unknown",
                    Palette.BatteryGreen, Modifier.align(Alignment.BottomStart),
                )
                FlowNode(
                    if (revealed && flow.exportW > 0) "Grid export" else if (revealed && flow.gridConnected) "Grid idle" else "Grid",
                    when {
                        !revealed -> "Unknown"
                        !flow.gridConnected -> "Unavailable"
                        else -> flowW(flow.exportW)
                    },
                    Palette.GridCoral, Modifier.align(Alignment.BottomEnd),
                )
                Text("Inverter", color = Palette.Text, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.Center))
            }
            Text(
                "Arrows show direction. Dashed links show no measured flow.",
                color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp,
            )
        }
        if (revealed && flow.heldW > 0) Text("${flowW(flow.heldW)} of spare solar is going nowhere.", color = Palette.Caution, fontSize = 13.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun FlowNode(label: String, value: String, tint: Color, modifier: Modifier) {
    Column(
        modifier.widthIn(max = 150.dp).background(Palette.NavyDeep.copy(alpha = 0.85f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, color = tint, fontSize = 11.sp, lineHeight = 14.sp, textAlign = TextAlign.Center)
        Text(value, color = Color.White, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, fontFamily = SolarFonts.Mono)
    }
}

private fun DrawScope.flowLine(from: Offset, to: Offset, fraction: Float, color: Color, known: Boolean) {
    val width = if (!known) 2.dp.toPx() else (2.dp.toPx() + 3.5.dp.toPx() * fraction.coerceIn(0f, 1f))
    val idle = known && fraction <= 0f
    drawLine(
        if (known && !idle) color else color.copy(alpha = 0.55f), from, to, width, StrokeCap.Round,
        pathEffect = if (!known || idle) PathEffect.dashPathEffect(floatArrayOf(10f, 10f)) else null,
    )
    if (known && !idle) {
        // Arrowhead at the midpoint, pointing along the flow.
        val mid = Offset((from.x + to.x) / 2f, (from.y + to.y) / 2f)
        val a = atan2(to.y - from.y, to.x - from.x)
        val len = 8.dp.toPx() + width * 0.5f
        val spread = 0.55f
        drawLine(color, mid, Offset(mid.x - len * cos(a - spread), mid.y - len * sin(a - spread)), width * 0.8f, StrokeCap.Round)
        drawLine(color, mid, Offset(mid.x - len * cos(a + spread), mid.y - len * sin(a + spread)), width * 0.8f, StrokeCap.Round)
    }
}

/** Job-specific comparison from modelled values; bar rows scale with text size. */
@Composable
internal fun EvidenceChartCard(chart: DailyChart, showTakeaway: Boolean = true) {
    Column(
        Modifier.fillMaxWidth().background(HomePalette.Card, CardShape).border(1.dp, Palette.Gold.copy(alpha = 0.45f), CardShape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("EVIDENCE · " + chart.title.uppercase(Locale.US), color = Palette.Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
        chart.bars.forEach { b ->
            Column(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "${b.label}: ${b.value}" + if (b.highlight) ", highlighted" else "" },
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(b.label, color = if (b.highlight) Color.White else Palette.Muted, fontSize = 13.sp, lineHeight = 17.sp,
                        fontWeight = if (b.highlight) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
                    Text(b.value, color = Palette.Text, fontSize = 13.sp, lineHeight = 17.sp, fontFamily = SolarFonts.Mono, textAlign = TextAlign.End)
                }
                Box(Modifier.fillMaxWidth().height(8.dp).background(Palette.Line, RoundedCornerShape(50))) {
                    if (b.fraction > 0f) Box(
                        Modifier.fillMaxWidth(b.fraction.coerceIn(0.02f, 1f)).fillMaxHeight()
                            .progressFill(if (b.highlight) Palette.Gold else Palette.SolarBlue),
                    )
                }
            }
        }
        Text(chart.caption, color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp)
        if (showTakeaway && chart.takeaway.isNotBlank()) Text(
            "Takeaway: " + chart.takeaway, color = Palette.Text, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold,
        )
    }
}

private fun flowW(watts: Int) = if (abs(watts) >= 1000) "%.1f kW".format(Locale.US, watts / 1000.0) else "$watts W"

package com.solarfaultdetective.game.feature.mission

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.Field
import com.solarfaultdetective.game.core.engine.FieldDef
import com.solarfaultdetective.game.core.engine.MissionState
import com.solarfaultdetective.game.core.engine.Sim
import com.solarfaultdetective.game.core.engine.SimView
import com.solarfaultdetective.game.designsystem.GhostButton
import com.solarfaultdetective.game.designsystem.Palette
import com.solarfaultdetective.game.designsystem.Radius
import com.solarfaultdetective.game.designsystem.SolarFonts
import com.solarfaultdetective.game.designsystem.drawableId
import com.solarfaultdetective.game.designsystem.panel
import kotlin.math.ceil
import kotlin.math.floor

// ---- Equipment photo -------------------------------------------------------------------------------

/** Both bench photographs are 3:2. */
internal const val PHOTO_ASPECT = 1.5f

/** Width at which the picture sits beside the instruments instead of above them (tablets, landscape phones). */
internal val SideBySide = 560.dp

/**
 * An original equipment photograph. [aspect] 1.5 shows the whole picture; a wider aspect crops a landscape banner, keeping the
 * band that starts [cropTop] of the way down the picture. Nothing is drawn over it: every reading sits in native text beside
 * or below it, so no legible data ever lands on an angled part of a screen in the photo. Absent artwork shows nothing.
 */
@Composable
internal fun BenchPhoto(res: String, aspect: Float, cropTop: Float, description: String, modifier: Modifier = Modifier) {
    val id = drawableId(res)
    if (id == 0) return
    val shape = RoundedCornerShape(Radius.Medium)
    val shown = (PHOTO_ASPECT / aspect).coerceIn(0.1f, 1f)
    val bias = if (shown >= 0.999f) 0f else 2f * (cropTop / (1f - shown)).coerceIn(0f, 1f) - 1f
    Image(
        painterResource(id), description, modifier.aspectRatio(aspect).clip(shape).border(1.dp, Palette.Line, shape),
        alignment = BiasAlignment(0f, bias), contentScale = ContentScale.Crop,
    )
}

/** A single panel of native readouts, in rows; stacked one per line at large text. */
@Composable
internal fun MonitorPanel(desc: String, big: Boolean, vararg rows: List<Triple<String, String, Color>>) {
    Column(
        Modifier.fillMaxWidth().panel(Radius.Medium, fill = Palette.CardHi).padding(12.dp).clearAndSetSemantics { contentDescription = desc },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (big) rows.flatMap { it }.forEach { (l, v, c) -> BigValue(l, v, c, Modifier) }
        else rows.forEach { r -> Row(Modifier.fillMaxWidth()) { r.forEach { (l, v, c) -> BigValue(l, v, c, Modifier.weight(1f)) } } }
    }
}

internal fun DrawScope.label(m: TextMeasurer, s: String, style: TextStyle, x: Float, y: Float, alignX: Float = 0f, alignY: Float = 0f) {
    val r = m.measure(s, style)
    drawText(r, topLeft = Offset(x - r.size.width * alignX, y - r.size.height * alignY))
}

internal fun dash(on: Float = 10f, off: Float = 8f) = PathEffect.dashPathEffect(floatArrayOf(on, off))

/** Sizes the in-canvas axis text to stay legible at large system text without growing past its plot. */
@Composable
internal fun CappedText(content: @Composable () -> Unit) {
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(1.15f)), content = content)
}

// ---- Cold morning log (C07) ------------------------------------------------------------------------

private const val COLD_PHOTO = "Photograph: a wall-standing battery cabinet and a handheld monitor on a workbench in a utility bay. Decorative; every reading is in the text."

/**
 * C07: a recorded morning. A horizontal log of the battery's own temperature and the outdoor air, with charge power and
 * permission underneath, all computed through the shared model. Drag across the log, tap it, or use a time button to move the
 * cursor; the readings beside the photo follow the selected sample. Nothing says which sample is "the answer".
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColdLogBench(case: CaseDef, f: FieldDef, state: MissionState, onSelect: (String) -> Unit) {
    val cur = Field.current(case, state) ?: return
    val samples = f.temps.mapNotNull { Field.sampleAt(case, it.id) }
    val idx = samples.indexOfFirst { it.key == cur.key }.coerceAtLeast(0)
    val logged = state.fieldSamples.toSet()
    val big = LocalDensity.current.fontScale >= 1.3f
    val perm = if (cur.permitted) "active" else "withheld"
    val desc = "Sample ${cur.time}. Battery ${cur.battC} degrees Celsius. Outdoor air ${cur.ambC} degrees Celsius. Charge permission $perm. " +
        "Charging ${cur.batteryW} watts of ${cur.surplusW} watts spare solar. Model charge minimum ${cur.limitC} degrees."
    fun go(i: Int) { samples.getOrNull(i)?.takeIf { it.key != cur.key }?.let { onSelect(it.key) } }

    val monitor: @Composable () -> Unit = {
        MonitorPanel(
            desc, big,
            listOf(Triple("BATTERY", "${cur.battC} °C", Palette.Gold), Triple("OUTDOOR AIR", "${cur.ambC} °C", FrameCyan), Triple("MODEL MINIMUM", "${cur.limitC} °C", Palette.Text)),
            listOf(
                Triple("PERMISSION", if (cur.permitted) "Active" else "Withheld", if (cur.permitted) Palette.Good else Palette.Coral),
                Triple("CHARGE", "${cur.batteryW} W", if (cur.batteryW > 0) Palette.Good else Palette.Coral),
                Triple("SPARE SOLAR", "${cur.surplusW} W", Palette.Text),
            ),
        )
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide = maxWidth >= SideBySide && !big
        Column(Modifier.fillMaxWidth()) {
            Text(
                "RECORDED MORNING · ${samples.first().time} TO ${samples.last().time}", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp, modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(6.dp))
            if (wide) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BenchPhoto("bench_cold_battery", PHOTO_ASPECT, 0f, COLD_PHOTO, Modifier.weight(0.46f))
                Column(Modifier.weight(0.54f)) { monitor() }
            } else {
                BenchPhoto("bench_cold_battery", 1.75f, 0.01f, COLD_PHOTO, Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                monitor()
            }
            Spacer(Modifier.height(8.dp))
            // The pack has stood in the cold all night, so casing and cells read alike (see the battery thermal observation).
            PackThermal(surfaceC = cur.battC, cellC = cur.battC, minC = case.sim.chargeMinTempC)
            Spacer(Modifier.height(8.dp))
            // Legend, native so it scales with text; wraps rather than scrolls.
            FlowRow(
                Modifier.fillMaxWidth().clearAndSetSemantics { },
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text("● Battery", color = Palette.Gold, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text("◇ Outdoor air", color = FrameCyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text("- - Minimum", color = Palette.Caution, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text("▬ Charge: green on, red off", color = Palette.Muted, fontSize = 12.sp, maxLines = 1)
            }
            Spacer(Modifier.height(4.dp))
            ColdChart(samples, idx, logged, desc + " Sample ${idx + 1} of ${samples.size}. Drag sideways or use the time buttons.", ::go)
            Text(
                "Drag or tap the log to move the cursor. A gold flag marks a logged time.",
                color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp).clearAndSetSemantics { },
            )
            Spacer(Modifier.height(6.dp))
            val scroll = rememberScrollState()
            val chipPx = with(LocalDensity.current) { 78.dp.roundToPx() }
            LaunchedEffect(idx) { scroll.animateScrollTo(((idx - 1).coerceAtLeast(0)) * chipPx) }
            Row(Modifier.fillMaxWidth().horizontalScroll(scroll).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                samples.forEach { s ->
                    Chip(
                        (if (s.key in logged) "⚑ " else "") + s.time, s.key == cur.key, Modifier.widthIn(min = 72.dp),
                        "${s.time}, battery ${s.battC} degrees, permission ${if (s.permitted) "active" else "withheld"}${if (s.key in logged) ", logged" else ""}",
                    ) { onSelect(s.key) }
                }
            }
            Text(
                "Fixed all morning: ${cur.pvW} W solar, ${cur.houseW} W house. Only temperatures change. Fictional model values.",
                color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun ColdChart(samples: List<Field.Sample>, idx: Int, logged: Set<String>, desc: String, onSelect: (Int) -> Unit) {
    val n = samples.size
    if (n < 2) return
    val limit = samples.first().limitC
    val maxCharge = samples.maxOf { it.surplusW }.coerceAtLeast(1)
    val tTop = (((maxOf(samples.maxOf { maxOf(it.battC, it.ambC) }, limit) + 1) + 3) / 4) * 4
    val tBot = Math.floorDiv(minOf(samples.minOf { minOf(it.battC, it.ambC) }, 0), 4) * 4
    val select by rememberUpdatedState(onSelect)
    val shape = RoundedCornerShape(Radius.Medium)
    CappedText {
        val m = rememberTextMeasurer()
        Box(
            Modifier.fillMaxWidth().height(244.dp).clip(shape).background(Palette.NavyDeep, shape).border(1.dp, Palette.Line, shape)
                .pointerInput(n) {
                    fun at(x: Float): Int {
                        val l = 40.dp.toPx(); val r = 14.dp.toPx()
                        return Math.round((x - l) / (size.width - l - r).coerceAtLeast(1f) * (n - 1)).coerceIn(0, n - 1)
                    }
                    detectTapGestures { p -> select(at(p.x)) }
                }
                .pointerInput(n) {
                    fun at(x: Float): Int {
                        val l = 40.dp.toPx(); val r = 14.dp.toPx()
                        return Math.round((x - l) / (size.width - l - r).coerceAtLeast(1f) * (n - 1)).coerceIn(0, n - 1)
                    }
                    detectHorizontalDragGestures { change, _ -> change.consume(); select(at(change.position.x)) }
                }
                .semantics(mergeDescendants = true) {
                    contentDescription = desc
                    stateDescription = samples[idx].time
                    customActions = listOfNotNull(
                        if (idx > 0) CustomAccessibilityAction("Earlier sample: ${samples[idx - 1].time}") { onSelect(idx - 1); true } else null,
                        if (idx < n - 1) CustomAccessibilityAction("Later sample: ${samples[idx + 1].time}") { onSelect(idx + 1); true } else null,
                    )
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val left = 40.dp.toPx(); val right = 14.dp.toPx(); val span = size.width - left - right
                fun px(i: Int) = left + span * i / (n - 1)
                val t0 = 22.dp.toPx(); val t1 = t0 + 112.dp.toPx()
                val c0 = t1 + 36.dp.toPx(); val c1 = c0 + 46.dp.toPx()
                fun ty(t: Int) = t1 - (t - tBot).toFloat() / (tTop - tBot) * (t1 - t0)
                fun cy(w: Int) = c1 - w.toFloat() / maxCharge * (c1 - c0)
                val tick = TextStyle(color = Palette.Muted, fontSize = 11.sp, fontFamily = SolarFonts.Mono)
                val cap = TextStyle(color = Palette.Muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp)

                label(m, "TEMPERATURE, °C", cap, left, 4.dp.toPx())
                label(m, "CHARGE POWER, W", cap, left, t1 + 12.dp.toPx())
                // Gridlines and temperature ticks.
                var t = tBot
                while (t <= tTop) {
                    drawLine(Palette.LineSoft, Offset(left, ty(t)), Offset(left + span, ty(t)), strokeWidth = 1.dp.toPx())
                    label(m, "$t", tick, left - 6.dp.toPx(), ty(t), alignX = 1f, alignY = 0.5f)
                    t += 4
                }
                // The model's charge minimum.
                drawLine(Palette.Caution, Offset(left, ty(limit)), Offset(left + span, ty(limit)), strokeWidth = 2.dp.toPx(), pathEffect = dash())
                label(m, "minimum $limit °C", tick.copy(color = Palette.Caution, fontWeight = FontWeight.Bold), left + 8.dp.toPx(), ty(limit) - 3.dp.toPx(), alignX = 0f, alignY = 1f)
                // Outdoor air first, then the battery on top: two distinct readings.
                val air = Path().apply { samples.forEachIndexed { i, s -> if (i == 0) moveTo(px(i), ty(s.ambC)) else lineTo(px(i), ty(s.ambC)) } }
                drawPath(air, FrameCyan, style = Stroke(2.5.dp.toPx(), pathEffect = dash(9f, 7f)))
                val batt = Path().apply { samples.forEachIndexed { i, s -> if (i == 0) moveTo(px(i), ty(s.battC)) else lineTo(px(i), ty(s.battC)) } }
                drawPath(batt, Palette.Gold, style = Stroke(3.dp.toPx()))
                samples.forEachIndexed { i, s ->
                    val c = Offset(px(i), ty(s.ambC)); val r = 5.dp.toPx()
                    val dia = Path().apply { moveTo(c.x, c.y - r); lineTo(c.x + r, c.y); lineTo(c.x, c.y + r); lineTo(c.x - r, c.y); close() }
                    drawPath(dia, Palette.NavyDeep); drawPath(dia, FrameCyan, style = Stroke(2.dp.toPx()))
                    drawCircle(Palette.Gold, 4.5.dp.toPx(), Offset(px(i), ty(s.battC)))
                }
                // Charge lane: a step per sample, held to the next one.
                drawLine(Palette.LineSoft, Offset(left, c0), Offset(left + span, c0), strokeWidth = 1.dp.toPx(), pathEffect = dash(6f, 6f))
                drawLine(Palette.Line, Offset(left, c1), Offset(left + span, c1), strokeWidth = 1.dp.toPx())
                label(m, "$maxCharge", tick, left - 6.dp.toPx(), c0, alignX = 1f, alignY = 0.5f)
                label(m, "0", tick, left - 6.dp.toPx(), c1, alignX = 1f, alignY = 0.5f)
                samples.forEachIndexed { i, s ->
                    val x0 = px(i)
                    val x1 = if (i < n - 1) px(i + 1) else left + span
                    val y = minOf(cy(s.batteryW), c1 - 2.dp.toPx())
                    val col = if (s.permitted) Palette.Good else Palette.Coral
                    if (s.permitted) drawRect(Palette.Good.copy(alpha = 0.18f), Offset(x0, y), Size(x1 - x0, c1 - y))
                    drawLine(col, Offset(x0, y), Offset(x1, y), strokeWidth = 4.dp.toPx())
                    if (i < n - 1) {
                        val yn = minOf(cy(samples[i + 1].batteryW), c1 - 2.dp.toPx())
                        drawLine(Palette.Steel, Offset(x1, y), Offset(x1, yn), strokeWidth = 2.dp.toPx())
                    }
                }
                // Cursor.
                val cx = px(idx)
                drawLine(Palette.Text, Offset(cx, t0 - 4.dp.toPx()), Offset(cx, c1 + 2.dp.toPx()), strokeWidth = 1.5.dp.toPx())
                drawCircle(FrameCyan, 8.5.dp.toPx(), Offset(cx, ty(samples[idx].battC)), style = Stroke(2.dp.toPx()))
                // Time axis: every label when they fit, else every other one. Logged times carry a gold flag.
                // Priority: cursor, then logged times, then the regular ticks; a label that would touch one already drawn is skipped
                // (a logged time still shows its flag).
                val w = m.measure("00:00", tick).size.width
                val every = if (span / (n - 1) >= w + 8.dp.toPx()) 1 else 2
                val drawn = mutableListOf<Float>()
                val order = listOf(idx) + samples.indices.filter { it != idx && samples[it].key in logged } +
                    samples.indices.filter { it != idx && samples[it].key !in logged && it % every == 0 }
                order.forEach { i ->
                    val x = px(i)
                    if (drawn.none { kotlin.math.abs(it - x) < w + 6.dp.toPx() }) {
                        val style = when {
                            i == idx -> tick.copy(color = Palette.Text, fontWeight = FontWeight.Bold)
                            samples[i].key in logged -> tick.copy(color = Palette.Gold, fontWeight = FontWeight.Bold)
                            else -> tick
                        }
                        label(m, samples[i].time, style, x, c1 + 16.dp.toPx(), alignX = 0.5f)
                        drawn += x
                    }
                }
                samples.forEachIndexed { i, s ->
                    if (s.key in logged) {
                        val fx = px(i); val fy = c1 + 3.dp.toPx()
                        drawPath(Path().apply { moveTo(fx, fy); lineTo(fx + 9.dp.toPx(), fy + 4.dp.toPx()); lineTo(fx, fy + 8.dp.toPx()); close() }, Palette.Gold)
                        drawLine(Palette.Gold, Offset(fx, fy), Offset(fx, fy + 12.dp.toPx()), strokeWidth = 2.dp.toPx())
                    }
                }
            }
        }
    }
}

// ---- Charge recorder (C08) -------------------------------------------------------------------------

private const val RECORDER_PHOTO = "Photograph: a rugged black and brass data recorder on a workbench, with a battery cabinet behind it. Decorative; every reading is in the text."

/**
 * C08: a data recorder. The trace plots what the modelled battery accepts at each level from the same solar and house load.
 * A cursor moves along it (drag the trace, tap it, or use the level buttons) and its reading is captured into slot A or B.
 * The player then logs the pair. The trace is a neutral model before interpretation: no stage or answer is labelled on it.
 */
@Composable
internal fun ChargeRecorderBench(case: CaseDef, f: FieldDef, state: MissionState, onCursor: (String) -> Unit, onCapture: (String, String) -> Unit) {
    val setting = Field.setting(case, state)
    val readings = f.points.sortedBy { it.socPercent }.mapNotNull { p -> Field.sampleAt(case, "pt:${p.id}")?.let { p.id to it } }
    val idx = readings.indexOfFirst { it.first == setting[0] }
    if (idx < 0) return
    val cur = readings[idx].second
    val a = readings.firstOrNull { it.first == setting[1] }?.second
    val b = readings.firstOrNull { it.first == setting[2] }?.second
    val big = LocalDensity.current.fontScale >= 1.3f
    val now = Sim.faulted(case)
    val desc = "Cursor at ${SimView.pct(cur.soc)}: charging ${cur.batteryW} watts of ${cur.surplusW} watts available."
    fun go(i: Int) { readings.getOrNull(i)?.takeIf { it.first != setting[0] }?.let { onCursor(it.first) } }

    val readout: @Composable () -> Unit = {
        MonitorPanel(
            desc, big,
            listOf(
                Triple("CURSOR LEVEL", SimView.pct(cur.soc), Palette.Text),
                Triple("CHARGE", "${cur.batteryW} W", Palette.Gold),
                Triple("AVAILABLE", "${cur.surplusW} W", Palette.Muted),
            ),
        )
    }
    val slots: @Composable () -> Unit = {
        val twoUp = !big
        val slot: @Composable (String, String, Field.Sample?, Modifier) -> Unit = { name, slotId, held, mod ->
            CaptureSlot(name, held, cur, holdsCursor = held != null && held.soc == cur.soc, modifier = mod) {
                if (held != null && held.soc == cur.soc) onCapture(readings[idx].first, Field.TRAY) else onCapture(readings[idx].first, slotId)
            }
        }
        if (twoUp) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            slot("A", Field.SLOT_A, a, Modifier.weight(1f)); slot("B", Field.SLOT_B, b, Modifier.weight(1f))
        } else Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            slot("A", Field.SLOT_A, a, Modifier.fillMaxWidth()); slot("B", Field.SLOT_B, b, Modifier.fillMaxWidth())
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide = maxWidth >= SideBySide && !big
        Column(Modifier.fillMaxWidth()) {
            if (wide) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BenchPhoto("bench_charge_recorder", PHOTO_ASPECT, 0f, RECORDER_PHOTO, Modifier.weight(0.44f))
                Column(Modifier.weight(0.56f), verticalArrangement = Arrangement.spacedBy(8.dp)) { readout(); slots() }
            } else BenchPhoto("bench_charge_recorder", 2.4f, 0.22f, RECORDER_PHOTO, Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            RecorderChart(
                readings, idx, setting[1], setting[2], availableW = cur.surplusW, nowSoc = now.startSocPercent, nowW = now.chargeW,
                desc = "$desc Level ${idx + 1} of ${readings.size}. Slot A ${a?.let { SimView.pct(it.soc) } ?: "empty"}, slot B ${b?.let { SimView.pct(it.soc) } ?: "empty"}. Drag sideways or use the level buttons.",
                onSelect = ::go,
            )
            Text(
                "Available ${cur.surplusW} W = ${cur.pvW} W solar − ${cur.houseW} W house, the same at every level. Fictional controller, simplified model: not a rule for real equipment.",
                color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp),
            )
            run {
                fun at(soc: Double) = SimView(case.sim.copy(socPercent = soc), faultActive = true, lockout = false, minutes = 0)
                val views = readings.map { at(it.second.soc) }
                PackTaperBars(
                    voltsNow = views[idx].batteryV, voltsLow = views.minOf { it.batteryV } - 0.5, voltsTarget = views.maxOf { it.batteryV },
                    ampsNow = views[idx].batteryA, ampsMax = views.maxOf { it.batteryA },
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton("Lower level", Modifier.weight(1f), minHeight = MissionCtaHeight) { go(idx - 1) }
                GhostButton("Higher level", Modifier.weight(1f), minHeight = MissionCtaHeight) { go(idx + 1) }
            }
            if (!wide) {
                Spacer(Modifier.height(8.dp))
                readout()
                Spacer(Modifier.height(8.dp))
                slots()
            }
        }
    }
}

/** A capture slot: tap to capture the cursor's level here, or to empty it when it already holds the cursor's level. 64 dp or taller. */
@Composable
private fun CaptureSlot(name: String, held: Field.Sample?, cursor: Field.Sample, holdsCursor: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Radius.Medium)
    val value = held?.let { "${SimView.pct(it.soc)} · ${it.batteryW} W" } ?: "Empty"
    val hint = if (holdsCursor) "Tap to empty" else "Tap to capture ${SimView.pct(cursor.soc)}"
    Column(
        modifier.heightIn(min = 64.dp).clip(shape)
            .background(if (holdsCursor) Palette.Selected else Palette.Card, shape)
            .border(if (held != null) 2.dp else 1.dp, if (held != null) Palette.Accent else Palette.Line, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = "Slot $name, " + (held?.let { "holds ${SimView.pct(it.soc)}, charging ${it.batteryW} watts" } ?: "empty") + ". " +
                    if (holdsCursor) "Double tap to empty." else "Double tap to capture the cursor level, ${SimView.pct(cursor.soc)}."
            }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("SLOT $name", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
        Text(value, color = if (held != null) Palette.Gold else Palette.Muted, fontSize = 16.sp, fontWeight = FontWeight.Medium, fontFamily = SolarFonts.Mono)
        Text(hint, color = Palette.Text, fontSize = 12.sp, lineHeight = 16.sp)
    }
}

@Composable
private fun RecorderChart(
    readings: List<Pair<String, Field.Sample>>, idx: Int, slotA: String, slotB: String, availableW: Int, nowSoc: Double, nowW: Int,
    desc: String, onSelect: (Int) -> Unit,
) {
    val n = readings.size
    if (n < 2) return
    val socs = readings.map { it.second.soc }
    val xMin = floor((socs.min() - 1) / 5.0).toFloat() * 5f
    val xMax = 100f
    val yTop = (ceil(availableW / 500.0) * 500.0).toFloat().coerceAtLeast(500f)
    val select by rememberUpdatedState(onSelect)
    val shape = RoundedCornerShape(Radius.Medium)
    CappedText {
        val m = rememberTextMeasurer()
        Box(
            Modifier.fillMaxWidth().height(226.dp).clip(shape).background(Palette.NavyDeep, shape).border(1.dp, Palette.Line, shape)
                .pointerInput(readings) {
                    fun at(x: Float): Int {
                        val l = 46.dp.toPx(); val r = 18.dp.toPx(); val span = (size.width - l - r).coerceAtLeast(1f)
                        val v = xMin + (x - l) / span * (xMax - xMin)
                        return socs.indices.minBy { kotlin.math.abs(socs[it] - v) }
                    }
                    detectTapGestures { p -> select(at(p.x)) }
                }
                .pointerInput(readings) {
                    fun at(x: Float): Int {
                        val l = 46.dp.toPx(); val r = 18.dp.toPx(); val span = (size.width - l - r).coerceAtLeast(1f)
                        val v = xMin + (x - l) / span * (xMax - xMin)
                        return socs.indices.minBy { kotlin.math.abs(socs[it] - v) }
                    }
                    detectHorizontalDragGestures { change, _ -> change.consume(); select(at(change.position.x)) }
                }
                .semantics(mergeDescendants = true) {
                    contentDescription = desc
                    stateDescription = SimView.pct(socs[idx])
                    customActions = listOfNotNull(
                        if (idx > 0) CustomAccessibilityAction("Lower level: ${SimView.pct(socs[idx - 1])}") { onSelect(idx - 1); true } else null,
                        if (idx < n - 1) CustomAccessibilityAction("Higher level: ${SimView.pct(socs[idx + 1])}") { onSelect(idx + 1); true } else null,
                    )
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val left = 46.dp.toPx(); val right = 18.dp.toPx(); val span = size.width - left - right
                val y0 = 24.dp.toPx(); val y1 = y0 + 150.dp.toPx()
                fun xs(p: Double) = left + ((p.toFloat() - xMin) / (xMax - xMin)) * span
                fun ys(w: Int) = y1 - (w / yTop) * (y1 - y0)
                val tick = TextStyle(color = Palette.Muted, fontSize = 11.sp, fontFamily = SolarFonts.Mono)
                val cap = TextStyle(color = Palette.Muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp)
                label(m, "CHARGE POWER, W", cap, left, 5.dp.toPx())
                var w = 0
                while (w <= yTop.toInt()) {
                    drawLine(Palette.LineSoft, Offset(left, ys(w)), Offset(left + span, ys(w)), strokeWidth = 1.dp.toPx())
                    label(m, "$w", tick, left - 6.dp.toPx(), ys(w), alignX = 1f, alignY = 0.5f)
                    w += 500
                }
                var xv = ceil(xMin / 10.0).toInt() * 10
                while (xv <= xMax.toInt()) {
                    drawLine(Palette.LineSoft, Offset(xs(xv.toDouble()), y0), Offset(xs(xv.toDouble()), y1 + 4.dp.toPx()), strokeWidth = 1.dp.toPx())
                    label(m, "$xv", tick, xs(xv.toDouble()), y1 + 7.dp.toPx(), alignX = 0.5f)
                    xv += 10
                }
                label(m, "BATTERY LEVEL, %", cap, left + span / 2, y1 + 24.dp.toPx(), alignX = 0.5f)

                // The recorded trace, held from each level to the next: a step, not a smoothed curve.
                val trace = Path().apply {
                    readings.forEachIndexed { i, (_, s) ->
                        if (i == 0) moveTo(xs(s.soc), ys(s.batteryW))
                        else { lineTo(xs(s.soc), ys(readings[i - 1].second.batteryW)); lineTo(xs(s.soc), ys(s.batteryW)) }
                    }
                }
                drawPath(trace, Palette.SolarBlue, style = Stroke(3.5.dp.toPx()))
                // Reference: what the same solar and house load could give.
                drawLine(Palette.Gold, Offset(left, ys(availableW)), Offset(left + span, ys(availableW)), strokeWidth = 1.5.dp.toPx(), pathEffect = dash(10f, 7f))
                label(m, "available $availableW W", tick.copy(color = Palette.Gold, fontWeight = FontWeight.Bold), left + span, 4.dp.toPx(), alignX = 1f) // on the caption row, above the cursor line's reach
                readings.forEach { (_, s) -> drawCircle(Palette.SolarBlue, 3.5.dp.toPx(), Offset(xs(s.soc), ys(s.batteryW))) }
                // Reference: the inspected battery.
                val nowAt = Offset(xs(nowSoc), ys(nowW))
                drawCircle(Palette.Caution, 9.dp.toPx(), nowAt, style = Stroke(2.dp.toPx()))
                label(m, "inspected ${SimView.pct(nowSoc)} · $nowW W", tick.copy(color = Palette.Caution, fontWeight = FontWeight.Bold),
                    // Beside the ring, on whichever side has room, so it never runs under the cursor or the trace's last drop.
                    if (nowAt.x - left > span / 2) nowAt.x - 14.dp.toPx() else nowAt.x + 14.dp.toPx(), nowAt.y,
                    alignX = if (nowAt.x - left > span / 2) 1f else 0f, alignY = 0.5f)

                // Cursor, then the captured readings with their letters.
                val cur = readings[idx].second
                val cx = xs(cur.soc)
                drawLine(Palette.Text, Offset(cx, y0 - 4.dp.toPx()), Offset(cx, y1), strokeWidth = 1.5.dp.toPx())
                drawCircle(FrameCyan, 8.5.dp.toPx(), Offset(cx, ys(cur.batteryW)), style = Stroke(2.dp.toPx()))
                val letter = TextStyle(color = Palette.OnAccent, fontSize = 11.sp, fontWeight = FontWeight.Black)
                readings.firstOrNull { it.first == slotA }?.second?.let { s ->
                    val c = Offset(xs(s.soc) - 10.dp.toPx(), (ys(s.batteryW) - 18.dp.toPx()).coerceAtLeast(y0 + 6.dp.toPx()))
                    drawCircle(Palette.Gold, 9.dp.toPx(), c)
                    label(m, "A", letter, c.x, c.y, alignX = 0.5f, alignY = 0.5f)
                }
                readings.firstOrNull { it.first == slotB }?.second?.let { s ->
                    val c = Offset(xs(s.soc) + 10.dp.toPx(), (ys(s.batteryW) - 18.dp.toPx()).coerceAtLeast(y0 + 6.dp.toPx()))
                    drawRoundRect(FrameCyan, Offset(c.x - 9.dp.toPx(), c.y - 9.dp.toPx()), Size(18.dp.toPx(), 18.dp.toPx()), CornerRadius(3.dp.toPx()))
                    label(m, "B", letter, c.x, c.y, alignX = 0.5f, alignY = 0.5f)
                }
            }
        }
    }
}

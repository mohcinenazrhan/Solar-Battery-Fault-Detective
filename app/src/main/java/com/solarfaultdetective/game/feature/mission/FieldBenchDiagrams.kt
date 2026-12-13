package com.solarfaultdetective.game.feature.mission

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
import com.solarfaultdetective.game.designsystem.*
import kotlin.math.abs
import kotlin.math.hypot

private val DiagramShape = RoundedCornerShape(Radius.Medium)

private fun kw(w: Int) = "%.1f kW".format(java.util.Locale.US, w / 1000.0)
private fun flowTitle(w: Int) = Field.flow(w).replaceFirstChar { it.uppercase() }

// ---- Daylight dial (C01) ---------------------------------------------------------------------------

/**
 * C01: a day strip with a draggable sun. Drag or tap along the strip, or use the time chips, to move between logged times of
 * day. The readouts show the light, the solar output and what the battery does at that moment; the player compares a dark
 * and a daylight sample. Logged times carry a gold flag.
 */
@Composable
internal fun DialBench(case: CaseDef, f: FieldDef, state: MissionState, onLog: () -> Unit, onSelect: (String) -> Unit) {
    val cur = Field.current(case, state) ?: return
    val slots = f.slots
    val idx = slots.indexOfFirst { it.id == cur.key }.coerceAtLeast(0)
    val logged = state.fieldSamples.toSet()
    val select by rememberUpdatedState(onSelect)
    val selected by rememberUpdatedState(idx)
    val maxLight = slots.maxOf { it.lightWm2 }.coerceAtLeast(1)
    val dark = cur.lightWm2 <= Field.DARK_WM2
    val bright = cur.lightWm2 >= Field.DAY_WM2
    val phase = if (dark) "Dark" else if (bright) "Daylight" else "Dim light"
    val desc = "Day strip from midnight to midnight. Sun at ${cur.time}: $phase, light ${cur.lightWm2} watts per square metre. ${logged.size} times logged. " +
        "Swipe sideways to move the sun, or use the time buttons below."

    fun nearest(x: Float, width: Float, pad: Float): Int {
        val target = ((x - pad) / (width - 2 * pad).coerceAtLeast(1f)).coerceIn(0f, 1f) * 1440f
        return slots.indices.minBy { abs(Field.minutes(slots[it].time) - target) }
    }

    Text("SUN AT  ${cur.time} · ${phase.uppercase()}", color = Palette.Gold, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp, modifier = Modifier.semantics { heading() })
    Spacer(Modifier.height(6.dp))
    Box(
        Modifier.fillMaxWidth().height(150.dp).clip(DiagramShape).background(Palette.NavyDeep, DiagramShape).border(1.dp, Palette.Line, DiagramShape)
            .pointerInput(slots) { detectTapGestures { t -> select(slots[nearest(t.x, size.width.toFloat(), 18.dp.toPx())].id) } }
            .pointerInput(slots) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val i = nearest(change.position.x, size.width.toFloat(), 18.dp.toPx())
                    if (i != selected) select(slots[i].id)
                }
            }
            .semantics(mergeDescendants = true) {
                contentDescription = desc
                stateDescription = "${cur.time}, $phase"
                customActions = listOfNotNull(
                    slots.getOrNull(idx - 1)?.let { s -> CustomAccessibilityAction("Earlier: ${s.time}") { onSelect(s.id); true } },
                    slots.getOrNull(idx + 1)?.let { s -> CustomAccessibilityAction("Later: ${s.time}") { onSelect(s.id); true } },
                )
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val pad = 18.dp.toPx(); val span = size.width - 2 * pad
            val ground = size.height * 0.72f; val arc = size.height * 0.52f
            fun x(t: String) = pad + span * Field.minutes(t) / 1440f
            fun y(light: Int) = if (light <= 0) ground + 16.dp.toPx() else ground - arc * light / maxLight
            // Day band: the stretch of the day with any light at all.
            val lit = slots.filter { it.lightWm2 > 0 }
            if (lit.isNotEmpty()) drawRect(Palette.Gold.copy(alpha = 0.10f), Offset(x(lit.first().time), 0f), Size(x(lit.last().time) - x(lit.first().time), ground))
            drawLine(Palette.Steel, Offset(pad, ground), Offset(size.width - pad, ground), strokeWidth = 2.dp.toPx())
            // The light curve through the day's times.
            slots.zipWithNext().forEach { (a, b) -> drawLine(Palette.Gold.copy(alpha = 0.45f), Offset(x(a.time), y(a.lightWm2)), Offset(x(b.time), y(b.lightWm2)), strokeWidth = 2.dp.toPx()) }
            slots.forEach { s ->
                val p = Offset(x(s.time), y(s.lightWm2))
                if (s.id in logged) {
                    drawLine(Palette.Gold, Offset(p.x, 4.dp.toPx()), Offset(p.x, ground), strokeWidth = 2.dp.toPx())
                    val flag = androidx.compose.ui.graphics.Path().apply { moveTo(p.x, 4.dp.toPx()); lineTo(p.x + 14.dp.toPx(), 9.dp.toPx()); lineTo(p.x, 14.dp.toPx()); close() }
                    drawPath(flag, Palette.Gold)
                    drawCircle(Palette.Gold, 5.dp.toPx(), p)
                } else drawCircle(Palette.Muted, 4.dp.toPx(), p, style = Stroke(1.5.dp.toPx()))
            }
            val c = Offset(x(cur.time), y(cur.lightWm2))
            drawLine(FrameCyan.copy(alpha = 0.6f), Offset(c.x, 0f), Offset(c.x, size.height), strokeWidth = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
            if (dark) {
                drawCircle(Palette.Steel, 11.dp.toPx(), c)
                drawCircle(Palette.NavyDeep, 7.dp.toPx(), c + Offset(4.dp.toPx(), -3.dp.toPx()))
            } else {
                drawCircle(Palette.Gold.copy(alpha = 0.25f), 20.dp.toPx(), c)
                drawCircle(Palette.Gold, 12.dp.toPx(), c)
            }
            drawCircle(FrameCyan, 14.dp.toPx(), c, style = Stroke(2.5.dp.toPx()))
        }
        // Decorative axis ticks (the time chips below carry the values): scale capped at 1.3× so they stay clear of the sun handle.
        val fs = LocalDensity.current.fontScale
        val tick = (10f * (if (fs > 1.3f) 1.3f / fs else 1f)).sp
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp).clearAndSetSemantics { }) {
            Text("00:00", color = Palette.Muted, fontSize = tick, modifier = Modifier.weight(1f))
            Text("12:00", color = Palette.Muted, fontSize = tick)
            Text("24:00", color = Palette.Muted, fontSize = tick, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
    }
    Text(
        "Drag the sun along the day, or tap a time. Gold flags mark logged times.",
        color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp).clearAndSetSemantics { },
    )
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        slots.forEach { s ->
            val here = s.id in logged
            Chip(
                (if (here) "⚑ " else "") + s.time, s.id == cur.key, Modifier.widthIn(min = 68.dp),
                "${s.time}, light ${s.lightWm2} watts per square metre${if (here) ", logged" else ""}",
            ) { onSelect(s.id) }
        }
    }
    GhostButton(
        if (cur.key in logged) "Logged · ${cur.time}" else "Log ${cur.time} sample", Modifier.fillMaxWidth().padding(top = 6.dp),
        icon = IconKind.Notebook, minHeight = MissionCtaHeight, onClick = onLog,
    )
    LogRefusalNote()
    Spacer(Modifier.height(8.dp))
    val big = LocalDensity.current.fontScale >= 1.3f
    ReadoutRow(
        "Sun at ${cur.time}: light ${cur.lightWm2} watts per square metre, solar ${cur.pvW} watts, house ${cur.houseW} watts, battery ${Field.flow(cur.batteryW)}.",
        big,
        Triple("LIGHT", "${cur.lightWm2} W/m²", Palette.Text),
        Triple("SOLAR", kw(cur.pvW), if (cur.pvW > 0) Palette.Gold else Palette.Muted),
        Triple("BATTERY", flowTitle(cur.batteryW), if (cur.batteryW > 0) Palette.Good else Palette.Caution),
    )
    Text(
        "House load ${cur.houseW} W at every time of day. Battery started at ${"%.0f".format(case.sim.socPercent)}% in the model.",
        color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp),
    )
    Spacer(Modifier.height(6.dp))
    Pill(phase.uppercase(), if (dark) Palette.Steel else if (bright) Palette.Gold else Palette.Caution)
}

// ---- Charge-path trace (C03A) ----------------------------------------------------------------------

private data class Pt(val x: Float, val y: Float)
private data class Seg(val id: String, val a: Pt, val b: Pt, val signal: Boolean)

private val TraceNodes = mapOf(
    "solar" to (Pt(0.14f, 0.2f) to "SOLAR"), "inv" to (Pt(0.5f, 0.5f) to "INVERTER"), "house" to (Pt(0.86f, 0.2f) to "HOUSE"),
    "grid" to (Pt(0.86f, 0.62f) to "GRID"), "batt" to (Pt(0.5f, 0.88f) to "BATTERY"), "ctrl" to (Pt(0.14f, 0.82f) to "CONTROL"),
)

private val TraceSegments = listOf(
    Seg("pv", TraceNodes.getValue("solar").first, TraceNodes.getValue("inv").first, false),
    Seg("house", TraceNodes.getValue("inv").first, TraceNodes.getValue("house").first, false),
    Seg("grid", TraceNodes.getValue("inv").first, TraceNodes.getValue("grid").first, false),
    Seg("battery", TraceNodes.getValue("inv").first, TraceNodes.getValue("batt").first, false),
    Seg("permit", TraceNodes.getValue("ctrl").first, TraceNodes.getValue("batt").first, true),
)

private fun distToSegment(p: Offset, a: Offset, b: Offset): Float {
    val dx = b.x - a.x; val dy = b.y - a.y
    val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / (dx * dx + dy * dy).coerceAtLeast(1e-3f)).coerceIn(0f, 1f)
    return hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
}

/** What a logged branch shows on the diagram itself: short, and only for branches the player has traced. */
private fun shortState(s: Field.Sample): String = when {
    s.link == "permit" -> if (s.linkOk) "GRANTED" else "WITHHELD"
    s.link == "battery" -> if (s.linkOk) "CLOSED · ${s.linkW} W" else "OPEN · ${s.linkW} W"
    else -> kw(s.linkW)
}

/**
 * C03A: a symbolic block diagram of the virtual system. Tap or drag on the diagram, or use the branch buttons, to highlight a
 * branch and read what it carries. Branches the player has logged keep their colour and a short reading, so the open battery
 * branch and the granted controller signal can be compared on the picture. Purely illustrative; nothing is wired.
 */
@Composable
internal fun TraceBench(case: CaseDef, f: FieldDef, state: MissionState, onLog: () -> Unit, onSelect: (String) -> Unit) {
    val cur = Field.current(case, state) ?: return
    val links = f.links
    val idx = links.indexOfFirst { it.id == cur.key }.coerceAtLeast(0)
    val loggedKeys = state.fieldSamples.toSet()
    val loggedSamples = loggedKeys.mapNotNull { Field.sampleAt(case, it) }.associateBy { it.link }
    val select by rememberUpdatedState(onSelect)
    val known = TraceSegments.filter { sg -> links.any { it.id == sg.id } }
    val desc = "Block diagram. Solar feeds the inverter, which feeds the house, the grid and the battery branch. A controller signal reaches the battery. " +
        "Highlighted: ${cur.label}. ${loggedKeys.size} branches logged. Tap or drag to highlight a branch, or use the branch buttons below."

    fun nearest(p: Offset, w: Float, h: Float, maxPx: Float): String? =
        known.map { it to distToSegment(p, Offset(it.a.x * w, it.a.y * h), Offset(it.b.x * w, it.b.y * h)) }
            .filter { it.second <= maxPx }.minByOrNull { it.second }?.first?.id

    Text("HIGHLIGHTED  ${cur.label.uppercase()}", color = Palette.Gold, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp, modifier = Modifier.semantics { heading() })
    Spacer(Modifier.height(6.dp))
    // The diagram's own labels keep a legible size at large text; every readout and button around it scales fully.
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(1.15f))) {
        val measurer = rememberTextMeasurer()
        Box(
            Modifier.fillMaxWidth().height(210.dp).clip(DiagramShape).background(Palette.NavyDeep, DiagramShape).border(1.dp, Palette.Line, DiagramShape)
                .pointerInput(known) {
                    detectTapGestures { t -> nearest(t, size.width.toFloat(), size.height.toFloat(), 44.dp.toPx())?.let(select) }
                }
                .pointerInput(known) {
                    detectDragGestures(
                        onDragStart = { o -> nearest(o, size.width.toFloat(), size.height.toFloat(), 44.dp.toPx())?.let(select) },
                        onDrag = { change, _ ->
                            change.consume()
                            nearest(change.position, size.width.toFloat(), size.height.toFloat(), 44.dp.toPx())?.let(select)
                        },
                    )
                }
                .semantics(mergeDescendants = true) {
                    contentDescription = desc
                    stateDescription = cur.label
                    customActions = listOfNotNull(
                        links.getOrNull(idx - 1)?.let { l -> CustomAccessibilityAction("Previous branch: ${l.label}") { onSelect(l.id); true } },
                        links.getOrNull(idx + 1)?.let { l -> CustomAccessibilityAction("Next branch: ${l.label}") { onSelect(l.id); true } },
                    )
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width; val h = size.height
                fun o(p: Pt) = Offset(p.x * w, p.y * h)
                known.forEach { sg ->
                    val a = o(sg.a); val b = o(sg.b)
                    val on = sg.id == cur.key
                    val seen = loggedSamples[sg.id]
                    val color = when { seen == null -> Palette.Steel; seen.linkOk -> Palette.Good; else -> Palette.Coral }
                    if (on) drawLine(FrameCyan.copy(alpha = 0.35f), a, b, strokeWidth = 14.dp.toPx())
                    val effect = if (sg.signal) PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null
                    drawLine(if (on && seen == null) FrameCyan else color, a, b, strokeWidth = (if (on) 5 else 3).dp.toPx(), pathEffect = effect)
                    val mid = Offset((a.x + b.x) / 2, (a.y + b.y) / 2)
                    if (seen != null && !seen.linkOk) {
                        // A break in the branch: a gap marker with a cross.
                        drawCircle(Palette.NavyDeep, 11.dp.toPx(), mid)
                        drawLine(Palette.Coral, mid + Offset(-6.dp.toPx(), -6.dp.toPx()), mid + Offset(6.dp.toPx(), 6.dp.toPx()), strokeWidth = 3.dp.toPx())
                        drawLine(Palette.Coral, mid + Offset(-6.dp.toPx(), 6.dp.toPx()), mid + Offset(6.dp.toPx(), -6.dp.toPx()), strokeWidth = 3.dp.toPx())
                    }
                    if (seen != null) {
                        val r = measurer.measure(shortState(seen), TextStyle(color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold))
                        val at = mid + Offset(10.dp.toPx(), if (sg.id == "battery") -4.dp.toPx() else -r.size.height - 6.dp.toPx())
                        val clamped = Offset(at.x.coerceIn(2f, (w - r.size.width - 2f).coerceAtLeast(2f)), at.y.coerceIn(2f, (h - r.size.height - 2f).coerceAtLeast(2f)))
                        drawRect(Palette.NavyDeep.copy(alpha = 0.85f), clamped - Offset(3.dp.toPx(), 1.dp.toPx()), Size(r.size.width + 6.dp.toPx(), r.size.height + 2.dp.toPx()))
                        drawText(r, topLeft = clamped)
                    }
                }
                TraceNodes.forEach { (id, v) ->
                    val (p, label) = v
                    val r = measurer.measure(label, TextStyle(color = Palette.Text, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp))
                    val nw = r.size.width + 16.dp.toPx(); val nh = r.size.height + 10.dp.toPx()
                    val tl = Offset(p.x * w - nw / 2, p.y * h - nh / 2)
                    val hot = id == "inv"
                    drawRoundRect(if (hot) Palette.CardHi else Palette.Card, tl, Size(nw, nh), androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()))
                    drawRoundRect(if (hot) FrameCyan else Palette.Line, tl, Size(nw, nh), androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()), style = Stroke(1.5.dp.toPx()))
                    drawText(r, topLeft = tl + Offset(8.dp.toPx(), 5.dp.toPx()))
                }
            }
        }
    }
    Text(
        "Tap or drag on a line to highlight it. Solid lines carry power; the dashed line is the controller's permission signal. Traced lines keep their colour.",
        color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp).clearAndSetSemantics { },
    )
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        links.forEach { l ->
            val here = l.id in loggedKeys
            Chip((if (here) "⚑ " else "") + l.label, l.id == cur.key, Modifier, "${l.label} branch${if (here) ", logged" else ""}") { onSelect(l.id) }
        }
    }
    GhostButton(
        if (cur.key in loggedKeys) "Logged · ${cur.label}" else "Log ${cur.label.lowercase()}", Modifier.fillMaxWidth().padding(top = 6.dp),
        icon = IconKind.Notebook, minHeight = MissionCtaHeight, onClick = onLog,
    )
    LogRefusalNote()
    Spacer(Modifier.height(8.dp))
    val big = LocalDensity.current.fontScale >= 1.3f
    val tint = if (cur.linkOk) Palette.Good else Palette.Coral
    if (cur.link == "battery") ReadoutRow(
        "${cur.label}: ${cur.linkState}. Spare solar ${cur.houseW} watts.", big,
        Triple("BRANCH", "Battery", Palette.Text), Triple("READS", cur.linkState, tint), Triple("SPARE SOLAR", kw(cur.houseW), Palette.Gold),
    ) else ReadoutRow(
        "${cur.label}: ${cur.linkState}.", big,
        Triple("BRANCH", cur.label, Palette.Text), Triple("READS", cur.linkState, tint),
    )
}

// ---- Charge requests (C03B) ------------------------------------------------------------------------

/**
 * C03B: a short sequence of charge requests and the controller's answers. Scrub, step with the buttons or tap a time to move
 * between requests; then pick the controller log line from the same moment and log the pair. The path state is the model's.
 */
@Composable
internal fun RequestBench(case: CaseDef, f: FieldDef, state: MissionState, onLog: () -> Unit, onSelect: (String) -> Unit) {
    val cur = Field.current(case, state) ?: return
    val reqs = f.requests
    val idx = reqs.indexOfFirst { cur.key.removePrefix("pair:").startsWith(it.id + ":") }.coerceAtLeast(0)
    val req = reqs[idx]
    val loggedSamples = state.fieldSamples.mapNotNull { Field.sampleAt(case, it) }
    val loggedReqs = loggedSamples.filter { it.logId.isNotBlank() }.map { s -> reqs.firstOrNull { it.time == s.time }?.id }.toSet()
    val select by rememberUpdatedState(onSelect)
    val selected by rememberUpdatedState(idx)
    val desc = "Charge request ${idx + 1} of ${reqs.size} at ${req.time}: ${req.watts} watts, ${req.response}. Path ${if (cur.pathClosed) "closed" else "open"}. " +
        "${loggedReqs.size} pairs logged. Swipe sideways to scrub, or use the earlier and later buttons."

    fun nearest(x: Float, width: Float, pad: Float) =
        Math.round(((x - pad) / (width - 2 * pad).coerceAtLeast(1f)) * (reqs.size - 1)).coerceIn(0, reqs.lastIndex)

    Text("REQUEST ${idx + 1} OF ${reqs.size} · ${req.time}", color = Palette.Gold, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp, modifier = Modifier.semantics { heading() })
    Spacer(Modifier.height(6.dp))
    Box(
        Modifier.fillMaxWidth().height(86.dp).clip(DiagramShape).background(Palette.NavyDeep, DiagramShape).border(1.dp, Palette.Line, DiagramShape)
            .pointerInput(reqs) { detectTapGestures { t -> select(reqs[nearest(t.x, size.width.toFloat(), 28.dp.toPx())].id) } }
            .pointerInput(reqs) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val i = nearest(change.position.x, size.width.toFloat(), 28.dp.toPx())
                    if (i != selected) select(reqs[i].id)
                }
            }
            .semantics(mergeDescendants = true) {
                contentDescription = desc
                stateDescription = "${req.time}, ${req.response}"
                customActions = listOfNotNull(
                    reqs.getOrNull(idx - 1)?.let { r -> CustomAccessibilityAction("Earlier request: ${r.time}") { onSelect(r.id); true } },
                    reqs.getOrNull(idx + 1)?.let { r -> CustomAccessibilityAction("Later request: ${r.time}") { onSelect(r.id); true } },
                )
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val pad = 28.dp.toPx(); val span = size.width - 2 * pad
            fun x(i: Int) = pad + span * i / (reqs.size - 1).coerceAtLeast(1)
            val lineY = size.height * 0.5f
            drawLine(Palette.Line, Offset(x(0), lineY), Offset(x(reqs.lastIndex), lineY), strokeWidth = 3.dp.toPx())
            reqs.forEachIndexed { i, r ->
                val c = if (r.granted) Palette.Good else Palette.Coral
                drawCircle(c, 9.dp.toPx(), Offset(x(i), lineY))
                drawCircle(Palette.NavyDeep, 4.dp.toPx(), Offset(x(i), lineY))
                if (r.id in loggedReqs) {
                    drawLine(Palette.Gold, Offset(x(i), 6.dp.toPx()), Offset(x(i), lineY - 11.dp.toPx()), strokeWidth = 2.dp.toPx())
                    val flag = androidx.compose.ui.graphics.Path().apply { moveTo(x(i), 6.dp.toPx()); lineTo(x(i) + 12.dp.toPx(), 10.dp.toPx()); lineTo(x(i), 14.dp.toPx()); close() }
                    drawPath(flag, Palette.Gold)
                }
            }
            val cx = x(idx)
            drawCircle(FrameCyan, 15.dp.toPx(), Offset(cx, lineY), style = Stroke(3.dp.toPx()))
            drawLine(FrameCyan, Offset(cx, lineY + 15.dp.toPx()), Offset(cx, size.height - 4.dp.toPx()), strokeWidth = 3.dp.toPx())
        }
    }
    Text(
        "Swipe along the line to scrub, or step with the buttons. Red = refused, green = granted. Gold flags mark requests you have paired.",
        color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp).clearAndSetSemantics { },
    )
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GhostButton("◀ Earlier", Modifier.weight(1f), minHeight = MissionCtaHeight) { reqs.getOrNull(idx - 1)?.let { onSelect(it.id) } }
        GhostButton("Later ▶", Modifier.weight(1f), minHeight = MissionCtaHeight) { reqs.getOrNull(idx + 1)?.let { onSelect(it.id) } }
    }
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        reqs.forEach { r ->
            Chip(
                (if (r.id in loggedReqs) "⚑ " else "") + r.time, r.id == req.id, Modifier.widthIn(min = 68.dp),
                "Request at ${r.time}, ${r.response}${if (r.id in loggedReqs) ", paired" else ""}",
            ) { onSelect(r.id) }
        }
    }
    Spacer(Modifier.height(8.dp))
    val big = LocalDensity.current.fontScale >= 1.3f
    ReadoutRow(
        "Request at ${req.time}: ${req.watts} watts. Controller answer: ${req.response}. Charge path ${if (cur.pathClosed) "closed" else "open"}.", big,
        Triple("REQUEST", kw(req.watts), Palette.Text),
        Triple("ANSWER", req.response, if (req.granted) Palette.Good else Palette.Coral),
        Triple("PATH", if (cur.pathClosed) "Closed" else "Open", Palette.Steel),
    )
    Spacer(Modifier.height(10.dp))
    Text("CONTROLLER LOG · pick the line from the same moment", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.semantics { heading() })
    Column(Modifier.fillMaxWidth().padding(top = 4.dp).selectableGroup(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        f.logLines.forEach { l ->
            val on = l.id == cur.logId
            val shape = RoundedCornerShape(Radius.Medium)
            Column(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape)
                    .background(if (on) Palette.NavyDeep else Palette.Card, shape)
                    .border(if (on) 2.dp else 1.dp, if (on) FrameCyan else Palette.Line, shape)
                    .selectable(selected = on, role = Role.RadioButton, onClick = { onSelect(l.id) })
                    .semantics { contentDescription = "Log line at ${l.time}: ${l.code}. ${l.text}"; stateDescription = if (on) "Paired with the request at ${req.time}" else "Not paired" }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text("${l.time} · ${l.code}", color = if (on) Palette.Gold else Palette.Text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = SolarFonts.Mono)
                Text(l.text, color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp)
            }
        }
    }
    val canLog = cur.logId.isNotBlank()
    GhostButton(
        when {
            cur.key in state.fieldSamples -> "Logged · ${req.time} paired with ${cur.logTime}"
            canLog -> "Log pair: ${req.time} request, ${cur.logTime} line"
            else -> "Pick a log line to pair"
        },
        Modifier.fillMaxWidth().padding(top = 8.dp), icon = IconKind.Notebook, minHeight = MissionCtaHeight,
    ) { onLog() } // the engine refuses an unpaired request and says why
    LogRefusalNote()
}

package com.solarfaultdetective.game.feature.mission

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.Field
import com.solarfaultdetective.game.core.engine.FieldCondition
import com.solarfaultdetective.game.core.engine.FieldDef
import com.solarfaultdetective.game.core.engine.MissionState
import com.solarfaultdetective.game.core.engine.Sim
import com.solarfaultdetective.game.core.engine.SimView
import com.solarfaultdetective.game.designsystem.GhostButton
import com.solarfaultdetective.game.designsystem.IconKind
import com.solarfaultdetective.game.designsystem.Palette
import com.solarfaultdetective.game.designsystem.Pill
import com.solarfaultdetective.game.designsystem.Radius
import com.solarfaultdetective.game.designsystem.SolarFonts
import com.solarfaultdetective.game.designsystem.panel
import kotlin.math.abs

// ---- Grid response station (C06) -------------------------------------------------------------------

private const val GRID_PHOTO = "Photograph: a sealed utility meter box on an outside wall. Decorative; every reading is in the text."

/**
 * C06: two stored simulator conditions, the house as found (utility interrupted) and a utility-present reference, at the same
 * light and house load. A virtual probe sits on one of two ports, the utility feed or the inverter response; drag it, tap a port,
 * or use the screen reader actions to move it. The readout under it is the model's reading for that condition and port. The log
 * button stores it. Nothing says which reading is "the answer", and the reference never changes the house.
 */
@Composable
internal fun GridStationBench(case: CaseDef, f: FieldDef, state: MissionState, onLog: () -> Unit, onAdjust: (String) -> Unit) {
    val cur = Field.current(case, state) ?: return
    val ports = f.links
    val portIdx = ports.indexOfFirst { it.id == cur.port }.coerceAtLeast(0)
    val logged = state.fieldSamples.toSet()
    val loggedHere = cur.key in logged
    val big = LocalDensity.current.fontScale >= 1.3f
    val isFeed = cur.port == Field.PORT_FEED
    val condition = f.conditions.first { it.id == cur.cond }
    val supply = if (cur.localGrid) "Present" else "Not available"

    val readout: @Composable () -> Unit = {
        val desc = "${condition.label}, ${condition.note}. Probe on the ${ports[portIdx].label.lowercase()}. " + if (isFeed)
            "Utility supply ${supply.lowercase()}. Log event ${cur.event}. Light available ${cur.lightWm2} watts per square metre, house demand ${cur.houseW} watts."
        else "Inverter mode ${cur.inverter}. Solar delivered ${cur.pvW} watts, exported ${cur.exportW} watts. Array voltage ${cur.arrayV} volts and light available ${cur.lightWm2} watts per square metre. House demand ${cur.houseW} watts."
        if (isFeed) MonitorPanel(
            desc, big,
            listOf(Triple("UTILITY SUPPLY", supply, if (cur.localGrid) Palette.Good else Palette.Coral), Triple("LOG EVENT", cur.event.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }, Palette.Text)),
            listOf(Triple("LIGHT AVAILABLE", "${cur.lightWm2} W/m²", Palette.Text), Triple("HOUSE DEMAND", "${cur.houseW} W", Palette.Text)),
        ) else MonitorPanel(
            desc, big,
            listOf(
                Triple("INVERTER MODE", cur.inverter, if (cur.inverter == "NORMAL") Palette.Good else Palette.Caution),
                Triple("SOLAR DELIVERED", "${cur.pvW} W", if (cur.pvW > 0) Palette.Gold else Palette.Muted),
                Triple("EXPORTED", "${cur.exportW} W", if (cur.exportW > 0) Palette.Good else Palette.Muted),
            ),
            listOf(
                Triple("ARRAY VOLTAGE", "${cur.arrayV} V", FrameCyan),
                Triple("LIGHT AVAILABLE", "${cur.lightWm2} W/m²", Palette.Text),
                Triple("HOUSE DEMAND", "${cur.houseW} W", Palette.Text),
            ),
        )
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide = maxWidth >= SideBySide && !big
        Column(Modifier.fillMaxWidth()) {
            if (wide) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BenchPhoto("bench_grid_meter", PHOTO_ASPECT, 0f, GRID_PHOTO, Modifier.weight(0.42f))
                Column(Modifier.weight(0.58f), verticalArrangement = Arrangement.spacedBy(8.dp)) { ConditionTabs(f, cur.cond, logged, big, onAdjust) }
            } else {
                BenchPhoto("bench_grid_meter", 2.4f, 0.2f, GRID_PHOTO, Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                ConditionTabs(f, cur.cond, logged, big, onAdjust)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "SAME ${cur.lightWm2} W/m² LIGHT · SAME ${cur.houseW} W DEMAND", color = Palette.Muted, fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(6.dp))
            ProbeStation(
                ports.map { it.id to it.label }, portIdx,
                ports.associate { p -> p.id to f.conditions.count { c -> "gp:${c.id}:${p.id}" in logged } }, f.conditions.size, onAdjust,
            )
            Text(
                "Drag the probe, or tap a port. The probe reads that port in the condition above.", color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp,
                modifier = Modifier.padding(top = 4.dp).clearAndSetSemantics { },
            )
            Spacer(Modifier.height(8.dp))
            readout()
            Spacer(Modifier.height(6.dp))
            Pill(
                if (cur.cond == Field.COND_REFERENCE) "STORED REFERENCE · THE HOUSE IS UNCHANGED" else "AS FOUND · INSPECTED STATE",
                if (cur.cond == Field.COND_REFERENCE) Palette.Steel else Palette.Gold,
            )
            GhostButton(
                if (loggedHere) "Logged · ${cur.label}" else "Log ${ports[portIdx].label.lowercase()} · ${condition.label.lowercase()}",
                Modifier.fillMaxWidth().padding(top = 8.dp), icon = IconKind.Notebook, minHeight = MissionCtaHeight, onClick = onLog,
            )
            LogRefusalNote()
            // Once the comparison is on record, the player can watch what the return of the utility looks like.
            if (state.fieldRecord.isNotBlank()) ReconnectTracks(
                clockMinus(case.sim.afterTimeLabel, RECONNECT_DELAY_MIN), case.sim.afterTimeLabel, RECONNECT_DELAY_MIN, case.sim.afterPvPowerW,
            )
        }
    }
}

/** This virtual site's reconnect delay, as shown in the C06 return replay. */
private const val RECONNECT_DELAY_MIN = 5

/** The two stored conditions as a radio pair. Each says how many of the ports are logged in it. 56 dp or taller. */
@Composable
private fun ConditionTabs(f: FieldDef, selected: String, logged: Set<String>, big: Boolean, onSelect: (String) -> Unit) {
    val tab: @Composable (FieldCondition, Modifier) -> Unit = { c, m ->
        val on = c.id == selected
        val n = f.links.count { "gp:${c.id}:${it.id}" in logged }
        val shape = RoundedCornerShape(Radius.Medium)
        Column(
            m.heightIn(min = 56.dp).clip(shape)
                .background(if (on) Palette.Accent else Palette.Card, shape)
                .border(1.dp, if (on) Palette.Accent else Palette.Line, shape)
                .selectable(selected = on, role = Role.RadioButton, onClick = { onSelect(c.id) })
                .semantics { contentDescription = "${c.label}, ${c.note}. $n of ${f.links.size} ports logged." }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(c.label, color = if (on) Palette.OnAccent else Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(c.note, color = if (on) Palette.OnAccent else Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp)
            Text(
                if (n == 0) "Nothing logged" else "⚑ $n of ${f.links.size} logged", color = if (on) Palette.OnAccent else Palette.Gold,
                fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
            )
        }
    }
    if (big) Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        f.conditions.forEach { tab(it, Modifier.fillMaxWidth()) }
    } else Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        f.conditions.forEach { tab(it, Modifier.weight(1f).fillMaxHeight()) }
    }
}

/**
 * Two port pads joined by a link, and the probe above them. Drag the probe sideways and it follows your finger, reading
 * whichever port it is over; tapping a pad puts it there. The pads are also screen reader radio buttons. Only the port under
 * the probe is dispatched (and saved): the in-between drag position is visual.
 */
@Composable
private fun ProbeStation(ports: List<Pair<String, String>>, selected: Int, loggedIn: Map<String, Int>, conditions: Int, onSelect: (String) -> Unit) {
    var dragX by remember { mutableStateOf<Float?>(null) }
    val sel by rememberUpdatedState(selected)
    val select by rememberUpdatedState(onSelect)
    val n = ports.size
    val shape = RoundedCornerShape(Radius.Medium)
    BoxWithConstraints(
        Modifier.fillMaxWidth().clip(shape).background(Palette.NavyDeep, shape).border(1.dp, Palette.Line, shape)
            .pointerInput(ports) {
                detectTapGestures { t -> select(ports[(t.x / (size.width.toFloat() / n)).toInt().coerceIn(0, n - 1)].first) }
            }
            .pointerInput(ports) {
                detectDragGestures(
                    onDragStart = { dragX = it.x },
                    onDrag = { change, amount ->
                        change.consume()
                        val x = ((dragX ?: change.position.x) + amount.x).coerceIn(0f, size.width.toFloat())
                        dragX = x
                        val i = (x / (size.width.toFloat() / n)).toInt().coerceIn(0, n - 1)
                        if (i != sel) select(ports[i].first)
                    },
                    onDragEnd = { dragX = null },
                    onDragCancel = { dragX = null },
                )
            }
            .semantics {
                customActions = ports.filterIndexed { i, _ -> i != selected }.map { (id, label) ->
                    CustomAccessibilityAction("Move probe to ${label.lowercase()}") { onSelect(id); true }
                }
            },
    ) {
        val gap = 36.dp
        val padW = (maxWidth - gap - 16.dp) / n.coerceAtLeast(1)
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 44.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(gap)) {
            ports.forEachIndexed { i, (id, label) ->
                val on = i == selected
                val count = loggedIn[id] ?: 0
                Column(
                    Modifier.weight(1f).heightIn(min = 72.dp).clip(RoundedCornerShape(Radius.Small))
                        .background(if (on) Palette.CardHi else Palette.Card, RoundedCornerShape(Radius.Small))
                        .border(if (on) 2.dp else 1.dp, if (on) FrameCyan else Palette.Line, RoundedCornerShape(Radius.Small))
                        .semantics(mergeDescendants = true) {
                            role = Role.RadioButton; this.selected = on
                            contentDescription = "$label port. $count of $conditions conditions logged."
                            stateDescription = if (on) "Probe here" else "Probe elsewhere"
                            onClick(label = "Put the probe on the ${label.lowercase()}") { select(id); true }
                        }
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(label.uppercase(), color = if (on) Palette.Text else Palette.Muted, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, textAlign = TextAlign.Center)
                    Text(if (on) "Probe here" else "Tap to probe", color = if (on) FrameCyan else Palette.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    if (count > 0) Text("⚑ $count of $conditions logged", color = Palette.Gold, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Canvas(Modifier.matchParentSize()) {
            val top = 44.dp.toPx(); val pad = 8.dp.toPx(); val g = gap.toPx(); val pw = padW.toPx()
            val cy = top + (size.height - top - 10.dp.toPx()) / 2
            fun centre(i: Int) = pad + pw / 2 + i * (pw + g)
            // The link between the ports: two plugs and a line, the same in every condition.
            for (i in 0 until n - 1) {
                val x0 = pad + pw * (i + 1) + g * i; val x1 = x0 + g
                drawLine(Palette.Steel, Offset(x0, cy), Offset(x1, cy), strokeWidth = 3.dp.toPx())
                drawCircle(Palette.Steel, 4.dp.toPx(), Offset(x0, cy)); drawCircle(Palette.Steel, 4.dp.toPx(), Offset(x1, cy))
            }
            // The probe: a cyan handle on a stem that ends in a tip touching the pad. It follows the finger while dragging.
            val px = dragX?.coerceIn(pad + 10.dp.toPx(), size.width - pad - 10.dp.toPx()) ?: centre(selected)
            val hy = 17.dp.toPx()
            drawLine(FrameCyan, Offset(px, hy), Offset(px, top - 2.dp.toPx()), strokeWidth = 3.dp.toPx())
            val tip = Path().apply { moveTo(px - 6.dp.toPx(), top - 10.dp.toPx()); lineTo(px + 6.dp.toPx(), top - 10.dp.toPx()); lineTo(px, top + 1.dp.toPx()); close() }
            drawPath(tip, FrameCyan)
            drawRoundRect(FrameCyan, Offset(px - 15.dp.toPx(), hy - 11.dp.toPx()), Size(30.dp.toPx(), 22.dp.toPx()), CornerRadius(6.dp.toPx()))
            for (k in -1..1) drawLine(Palette.OnAccent, Offset(px + k * 6.dp.toPx(), hy - 5.dp.toPx()), Offset(px + k * 6.dp.toPx(), hy + 5.dp.toPx()), strokeWidth = 2.dp.toPx())
        }
    }
}

// ---- Evening energy ledger (C13) -------------------------------------------------------------------

private const val EVENING_PHOTO = "Photograph: a family home at blue hour with the lights on. Decorative; every reading is in the text."

/**
 * C13: an interval ledger. The chart shows the evening's load steps in kW against time. Both ends of the range are draggable
 * (or use the 48 dp time buttons), and the readout gives the energy inside it in kWh with the arithmetic, so kW (how fast) and
 * kWh (how much) are never confused. Only logged ranges count, and only the whole evening can be set against the whole fall.
 */
@Composable
internal fun EnergyLedgerBench(case: CaseDef, f: FieldDef, state: MissionState, onLog: () -> Unit, onAdjust: (String) -> Unit) {
    val cur = Field.current(case, state) ?: return
    val ticks = Field.ticks(f)
    val setting = Field.setting(case, state)
    val si = ticks.indexOfFirst { it.id == setting[0] }.coerceAtLeast(0)
    val ei = ticks.indexOfFirst { it.id == setting[1] }.coerceAtLeast(si + 1)
    val loggedHere = cur.key in state.fieldSamples
    val big = LocalDensity.current.fontScale >= 1.3f
    val now = Sim.faulted(case)
    val mins = ticks[ei].min - ticks[si].min
    val avgW = Math.round(cur.energyWh * 60.0 / mins).toInt()
    val drawn = Field.drawnWh(cur.energyWh)
    val share = Math.round(drawn * 100.0 / cur.fallWh.coerceAtLeast(1)).toInt()
    val whole = cur.fullWindow

    val snapshot: @Composable () -> Unit = {
        MonitorPanel(
            "Inspected at ${now.timeLabel}: house load ${now.loadW} watts, solar ${now.pvPowerW} watts, battery ${SimView.pct(now.socPercent)}.", big,
            listOf(Triple("HOUSE DEMAND", "${now.loadW} W", Palette.Text), Triple("SOLAR", "${now.pvPowerW} W", if (now.pvPowerW > 0) Palette.Gold else Palette.Muted), Triple("BATTERY", SimView.pct(now.socPercent), Palette.Coral)),
        )
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide = maxWidth >= SideBySide && !big
        val stackSteppers = big || maxWidth < 340.dp
        Column(Modifier.fillMaxWidth()) {
            Text(
                "INSPECTED AT ${now.timeLabel}", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(6.dp))
            if (wide) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BenchPhoto(case.scene, PHOTO_ASPECT, 0f, EVENING_PHOTO, Modifier.weight(0.4f))
                Column(Modifier.weight(0.6f)) { snapshot() }
            } else {
                BenchPhoto(case.scene, 3.4f, 0.3f, EVENING_PHOTO, Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                snapshot()
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "EVENING LOAD · ${ticks.first().time} TO ${ticks.last().time}", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp, modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(6.dp))
            LedgerChart(
                f, ticks, si, ei, cur.energyWh,
                "Evening load steps. " + f.intervals.joinToString(" ") { "${it.start} to ${it.end}, ${Field.kwText(it.watts)}." } +
                    " Window ${cur.fromTime} to ${cur.toTime}, ${Field.kwhText(cur.energyWh)}. Drag the start and end handles, or use the time buttons below.",
                onStart = { onAdjust(Field.START + ticks[it].id) }, onEnd = { onAdjust(Field.END + ticks[it].id) },
            )
            Text(
                "The shaded area is the energy used. Drag the cyan handles, or use the buttons.", color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp,
                modifier = Modifier.padding(top = 4.dp).clearAndSetSemantics { },
            )
            Spacer(Modifier.height(8.dp))
            val startStepper: @Composable (Modifier) -> Unit = { m ->
                RangeStepper("START", ticks[si].time, m, canEarlier = si > 0, canLater = si + 1 < ei, stepMin = f.stepMin,
                    onEarlier = { onAdjust(Field.START + ticks[si - 1].id) }, onLater = { onAdjust(Field.START + ticks[si + 1].id) })
            }
            val endStepper: @Composable (Modifier) -> Unit = { m ->
                RangeStepper("END", ticks[ei].time, m, canEarlier = ei - 1 > si, canLater = ei < ticks.lastIndex, stepMin = f.stepMin,
                    onEarlier = { onAdjust(Field.END + ticks[ei - 1].id) }, onLater = { onAdjust(Field.END + ticks[ei + 1].id) })
            }
            if (stackSteppers) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) { startStepper(Modifier.fillMaxWidth()); endStepper(Modifier.fillMaxWidth()) }
            else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) { startStepper(Modifier.weight(1f)); endStepper(Modifier.weight(1f)) }
            GhostButton(
                if (loggedHere) "Logged · ${cur.label}" else "Log ${cur.label}", Modifier.fillMaxWidth().padding(top = 8.dp),
                icon = IconKind.Notebook, minHeight = MissionCtaHeight, onClick = onLog,
            )
            LogRefusalNote()
            Spacer(Modifier.height(8.dp))
            MonitorPanel(
                "Window ${cur.fromTime} to ${cur.toTime}, ${Field.hoursText(mins)}, average ${Field.kwText(avgW)}. Energy used ${Field.kwhText(cur.energyWh)}. " +
                    "Battery ${SimView.pct(cur.startPct)} at the start and ${SimView.pct(cur.endPct)} at the end. Delivering it took about ${Field.kwhText(drawn)} from the battery, with conversion losses: $share percent of the ${Field.kwhText(cur.fallWh)} it fell.",
                big,
                listOf(Triple("WINDOW", "${cur.fromTime}–${cur.toTime}", Palette.Text), Triple("LENGTH", Field.hoursText(mins), Palette.Text), Triple("AVERAGE POWER", Field.kwText(avgW), Palette.Steel)),
                listOf(Triple("ENERGY USED", Field.kwhText(cur.energyWh), FrameCyan), Triple("BATTERY AT START", SimView.pct(cur.startPct), Palette.Text), Triple("BATTERY AT END", SimView.pct(cur.endPct), Palette.Coral)),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "House ${Field.kwhText(cur.energyWh)} + losses = ${Field.kwhText(drawn)} of the ${Field.kwhText(cur.fallWh)} the battery fell ($share%).",
                color = if (whole) Palette.Good else Palette.Caution, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(8.dp))
            Text("THE ARITHMETIC · kW × HOURS = kWh", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.semantics { heading() })
            cur.parts.forEach { p ->
                val line = "${Field.kwText(p.watts)} × ${Field.hoursText(p.minutes)} = ${Field.kwhText(p.wh)}"
                Column(Modifier.padding(top = 4.dp).clearAndSetSemantics { contentDescription = "${p.from} to ${p.to}: $line" }) {
                    Text("${p.from}–${p.to}", color = Palette.Muted, fontSize = 11.sp)
                    Text(line, color = Palette.Text, fontSize = 14.sp, lineHeight = 20.sp, fontFamily = SolarFonts.Mono)
                }
            }
            if (cur.parts.size > 1) Text(
                "Total ${Field.kwhText(cur.energyWh)}", color = FrameCyan, fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = SolarFonts.Mono,
                modifier = Modifier.padding(top = 4.dp),
            )
            Text(
                "kW is how fast energy is used. kWh is how much, power × time.", color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/** A start or end control: a 48 dp earlier button, the time, and a 48 dp later button. A disabled end says why in its description. */
@Composable
private fun RangeStepper(
    title: String, time: String, modifier: Modifier, canEarlier: Boolean, canLater: Boolean, stepMin: Int,
    onEarlier: () -> Unit, onLater: () -> Unit,
) {
    val noun = title.lowercase()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RangeStepButton("‹", "Move the $noun $stepMin minutes earlier", canEarlier, onEarlier)
            Text(
                time, color = FrameCyan, fontSize = 16.sp, fontWeight = FontWeight.Medium, fontFamily = SolarFonts.Mono, textAlign = TextAlign.Center, maxLines = 1, softWrap = false,
                modifier = Modifier.weight(1f).clearAndSetSemantics { contentDescription = "$title $time" },
            )
            RangeStepButton("›", "Move the $noun $stepMin minutes later", canLater, onLater)
        }
    }
}

@Composable
private fun RangeStepButton(glyph: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Radius.Medium)
    Box(
        Modifier.size(48.dp).alpha(if (enabled) 1f else 0.4f).clip(shape).background(Palette.Card, shape).border(1.dp, if (enabled) Palette.Accent.copy(alpha = 0.7f) else Palette.Line, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description; if (!enabled) disabled() },
        contentAlignment = Alignment.Center,
    ) { Text(glyph, color = Palette.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clearAndSetSemantics { }) }
}

/**
 * Step-load chart with two draggable range handles. Bars are the load steps (kW against time); the part inside the range is
 * filled cyan, which is the energy. Dragging moves whichever handle is nearer the finger, snapping to the model's times and
 * never letting the ends cross. Only a changed end is dispatched (and saved).
 */
@Composable
private fun LedgerChart(
    f: FieldDef, ticks: List<Field.Tick>, si: Int, ei: Int, energyWh: Int, desc: String, onStart: (Int) -> Unit, onEnd: (Int) -> Unit,
) {
    val n = ticks.size
    if (n < 2) return
    val sIdx by rememberUpdatedState(si)
    val eIdx by rememberUpdatedState(ei)
    val setStart by rememberUpdatedState(onStart)
    val setEnd by rememberUpdatedState(onEnd)
    val t0 = ticks.first().min; val t1 = ticks.last().min
    val topW = (kotlin.math.ceil(f.intervals.maxOf { it.watts } / 500.0) * 500.0).toInt().coerceAtLeast(500)
    val shape = RoundedCornerShape(Radius.Medium)
    CappedText {
        val m = rememberTextMeasurer()
        Box(
            Modifier.fillMaxWidth().height(206.dp).clip(shape).background(Palette.NavyDeep, shape).border(1.dp, Palette.Line, shape)
                .pointerInput(ticks) {
                    val l = 44.dp.toPx(); val r = 26.dp.toPx()
                    fun at(x: Float) = Math.round((x - l) / (size.width - l - r).coerceAtLeast(1f) * (n - 1)).coerceIn(0, n - 1)
                    detectTapGestures { p ->
                        val i = at(p.x)
                        // The nearer end moves; a tap inside the range moves the nearer end in, never past the other.
                        if (abs(i - sIdx) <= abs(i - eIdx)) { if (i < eIdx) setStart(i) } else { if (i > sIdx) setEnd(i) }
                    }
                }
                .pointerInput(ticks) {
                    val l = 44.dp.toPx(); val r = 26.dp.toPx()
                    fun at(x: Float) = Math.round((x - l) / (size.width - l - r).coerceAtLeast(1f) * (n - 1)).coerceIn(0, n - 1)
                    var endActive = false
                    detectDragGestures(
                        onDragStart = { p ->
                            val sx = l + (size.width - l - r) * sIdx / (n - 1); val ex = l + (size.width - l - r) * eIdx / (n - 1)
                            endActive = if (p.x <= sx) false else if (p.x >= ex) true else (p.x - sx) > (ex - p.x)
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val i = at(change.position.x)
                            if (endActive) { val j = i.coerceIn(sIdx + 1, n - 1); if (j != eIdx) setEnd(j) }
                            else { val j = i.coerceIn(0, eIdx - 1); if (j != sIdx) setStart(j) }
                        },
                    )
                }
                .semantics(mergeDescendants = true) {
                    contentDescription = desc
                    stateDescription = "${ticks[si].time} to ${ticks[ei].time}"
                    customActions = listOfNotNull(
                        if (si > 0) CustomAccessibilityAction("Start earlier: ${ticks[si - 1].time}") { onStart(si - 1); true } else null,
                        if (si + 1 < ei) CustomAccessibilityAction("Start later: ${ticks[si + 1].time}") { onStart(si + 1); true } else null,
                        if (ei - 1 > si) CustomAccessibilityAction("End earlier: ${ticks[ei - 1].time}") { onEnd(ei - 1); true } else null,
                        if (ei < n - 1) CustomAccessibilityAction("End later: ${ticks[ei + 1].time}") { onEnd(ei + 1); true } else null,
                    )
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val left = 44.dp.toPx(); val right = 26.dp.toPx(); val span = size.width - left - right
                val y0 = 22.dp.toPx(); val y1 = size.height - 36.dp.toPx()
                fun x(min: Int) = left + span * (min - t0) / (t1 - t0).coerceAtLeast(1)
                fun y(w: Int) = y1 - (y1 - y0) * w / topW
                val tick = TextStyle(color = Palette.Muted, fontSize = 11.sp, fontFamily = SolarFonts.Mono)
                val cap = TextStyle(color = Palette.Muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp)
                val a = ticks[si].min; val b = ticks[ei].min

                label(m, "POWER, kW", cap, left, 4.dp.toPx())
                val totalStyle = tick.copy(color = FrameCyan, fontWeight = FontWeight.Bold)
                label(m, Field.kwhText(energyWh), totalStyle, left + span, 4.dp.toPx(), alignX = 1f)
                var w = 0
                while (w <= topW) {
                    drawLine(Palette.LineSoft, Offset(left, y(w)), Offset(left + span, y(w)), strokeWidth = 1.dp.toPx())
                    label(m, "%.1f".format(java.util.Locale.US, w / 1000.0), tick, left - 6.dp.toPx(), y(w), alignX = 1f, alignY = 0.5f)
                    w += 500
                }
                // The load steps: a faint bar for the whole step, and the cyan energy fill where the range overlaps it.
                f.intervals.forEach { i ->
                    val xs = x(Field.minutes(i.start)); val xe = x(Field.minutes(i.end))
                    drawRect(Palette.Steel.copy(alpha = 0.2f), Offset(xs, y(i.watts)), Size(xe - xs, y1 - y(i.watts)))
                    val os = maxOf(xs, x(a)); val oe = minOf(xe, x(b))
                    if (oe > os) drawRect(FrameCyan.copy(alpha = 0.5f), Offset(os, y(i.watts)), Size(oe - os, y1 - y(i.watts)))
                }
                val outline = Path().apply {
                    f.intervals.forEachIndexed { k, i ->
                        val xs = x(Field.minutes(i.start)); val xe = x(Field.minutes(i.end))
                        if (k == 0) moveTo(xs, y(i.watts)) else lineTo(xs, y(i.watts))
                        lineTo(xe, y(i.watts))
                    }
                }
                drawPath(outline, Palette.Steel, style = Stroke(2.5.dp.toPx()))
                drawLine(Palette.Line, Offset(left, y1), Offset(left + span, y1), strokeWidth = 1.5.dp.toPx())
                f.intervals.forEach { i ->
                    val cx = (x(Field.minutes(i.start)) + x(Field.minutes(i.end))) / 2
                    label(m, Field.kwText(i.watts), tick.copy(color = Palette.Text, fontWeight = FontWeight.Bold), cx, y(i.watts) + 5.dp.toPx(), alignX = 0.5f)
                }
                // Minor ticks at every place an end can sit.
                ticks.forEach { t -> drawLine(Palette.Line, Offset(x(t.min), y1), Offset(x(t.min), y1 + 4.dp.toPx()), strokeWidth = 1.dp.toPx()) }
                // Place each range grip near the time axis so it stays clear of the power labels.
                listOf(a to true, b to false).forEach { (min, isStart) ->
                    val hx = x(min)
                    drawLine(FrameCyan, Offset(hx, y0 - 2.dp.toPx()), Offset(hx, y1), strokeWidth = 3.dp.toPx())
                    val mid = y1 - 25.dp.toPx()
                    val gx = if (isStart) hx else hx - 22.dp.toPx()
                    drawRoundRect(FrameCyan, Offset(gx, mid - 20.dp.toPx()), Size(22.dp.toPx(), 40.dp.toPx()), CornerRadius(6.dp.toPx()))
                    for (k in -1..1) drawLine(Palette.OnAccent, Offset(gx + 5.dp.toPx(), mid + k * 7.dp.toPx()), Offset(gx + 17.dp.toPx(), mid + k * 7.dp.toPx()), strokeWidth = 2.dp.toPx())
                }
                // Time axis: the two ends first, then the step boundaries that do not touch an end label.
                val drawn = mutableListOf<Float>()
                val tw = m.measure("00:00", tick).size.width
                val order = listOf(a to true, b to true) + f.intervals.flatMap { listOf(Field.minutes(it.start), Field.minutes(it.end)) }.distinct().map { it to false }
                order.forEach { (min, strong) ->
                    val px = x(min)
                    if (drawn.none { abs(it - px) < tw + 6.dp.toPx() }) {
                        label(m, Field.clock(min), if (strong) tick.copy(color = FrameCyan, fontWeight = FontWeight.Bold) else tick, px, y1 + 9.dp.toPx(), alignX = 0.5f)
                        drawn += px
                    }
                }
            }
        }
    }
}

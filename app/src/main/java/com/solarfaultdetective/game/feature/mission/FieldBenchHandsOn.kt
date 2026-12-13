package com.solarfaultdetective.game.feature.mission

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.Engine
import com.solarfaultdetective.game.core.engine.Field
import com.solarfaultdetective.game.core.engine.FieldCard
import com.solarfaultdetective.game.core.engine.FieldDef
import com.solarfaultdetective.game.core.engine.MissionState
import com.solarfaultdetective.game.core.engine.SimView
import com.solarfaultdetective.game.designsystem.GhostButton
import com.solarfaultdetective.game.designsystem.Palette
import com.solarfaultdetective.game.designsystem.Pill
import com.solarfaultdetective.game.designsystem.Radius
import com.solarfaultdetective.game.designsystem.SolarFonts
import com.solarfaultdetective.game.designsystem.panel
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private fun kw(w: Int) = "%.1f kW".format(Locale.US, w / 1000.0)

// ---- Reference load bench (C04) --------------------------------------------------------------------

/**
 * C04: a stepped demand control for the modelled house (drag the knob along the detents, or tap a labelled level) and two
 * gauges: the local meter, which follows the demand, and the dashboard's saved sample, which keeps its authored value and stamp.
 * Nothing says which is right; the player logs two demands and says what the dashboard is doing.
 */
@Composable
internal fun ReferenceLoadBench(case: CaseDef, f: FieldDef, state: MissionState, onSelect: (String) -> Unit) {
    val cur = Field.current(case, state) ?: return
    val levels = f.levels.sortedBy { it.loadW }
    val idx = levels.indexOfFirst { it.id == cur.key }.coerceAtLeast(0)
    val logged = state.fieldSamples.toSet()
    val select by rememberUpdatedState(onSelect)
    val selectedIdx by rememberUpdatedState(idx)
    val haptic = LocalHapticFeedback.current
    val big = LocalDensity.current.fontScale >= 1.3f
    val top = (maxOf(levels.maxOf { it.loadW }, cur.dashboardW, cur.pvW) / 500f).let { kotlin.math.ceil(it) * 500f }.coerceAtLeast(500f)

    Row(Modifier.fillMaxWidth().semantics { heading() }, verticalAlignment = Alignment.CenterVertically) {
        Text("HOUSE DEMAND IN THE MODEL", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
        Text(kw(cur.houseW), color = Palette.Gold, fontSize = 16.sp, fontWeight = FontWeight.Medium, fontFamily = SolarFonts.Mono)
    }
    Spacer(Modifier.height(6.dp))
    val shape = RoundedCornerShape(Radius.Medium)
    val trackDesc = "Demand control with ${levels.size} steps: " + levels.joinToString(", ") { "${it.label} ${it.loadW} watts" } +
        ". Set to ${levels[idx].label}, ${cur.houseW} watts. Swipe sideways to step, or use the level buttons below."
    Box(
        Modifier.fillMaxWidth().height(96.dp).clip(shape).background(Palette.NavyDeep, shape).border(1.dp, Palette.Line, shape)
            .pointerInput(levels) {
                fun nearest(x: Float): Int {
                    val pad = 36.dp.toPx(); val span = (size.width - 2 * pad).coerceAtLeast(1f)
                    return Math.round(((x - pad) / span) * (levels.size - 1)).coerceIn(0, levels.lastIndex)
                }
                detectTapGestures { t -> val i = nearest(t.x); if (i != selectedIdx) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); select(levels[i].id) } }
            }
            .pointerInput(levels) {
                fun nearest(x: Float): Int {
                    val pad = 36.dp.toPx(); val span = (size.width - 2 * pad).coerceAtLeast(1f)
                    return Math.round(((x - pad) / span) * (levels.size - 1)).coerceIn(0, levels.lastIndex)
                }
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val i = nearest(change.position.x)
                    if (i != selectedIdx) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); select(levels[i].id) }
                }
            }
            .semantics(mergeDescendants = true) {
                contentDescription = trackDesc
                stateDescription = "${levels[idx].label}, ${cur.houseW} watts"
                customActions = listOfNotNull(
                    levels.getOrNull(idx - 1)?.let { l -> CustomAccessibilityAction("Lower demand: ${l.label}") { onSelect(l.id); true } },
                    levels.getOrNull(idx + 1)?.let { l -> CustomAccessibilityAction("Higher demand: ${l.label}") { onSelect(l.id); true } },
                )
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val pad = 36.dp.toPx(); val span = size.width - 2 * pad
            val base = size.height - 16.dp.toPx()
            fun x(i: Int) = pad + span * i / (levels.size - 1).coerceAtLeast(1)
            fun postH(i: Int) = 14.dp.toPx() + 34.dp.toPx() * levels[i].loadW / levels.last().loadW.coerceAtLeast(1)
            drawLine(Palette.Steel, Offset(pad - 14.dp.toPx(), base), Offset(size.width - pad + 14.dp.toPx(), base), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
            levels.indices.forEach { i ->
                val on = i == idx
                val h = postH(i); val w = 14.dp.toPx()
                drawRoundRect(if (on) Palette.Gold else Palette.Line, Offset(x(i) - w / 2, base - h), Size(w, h), CornerRadius(4.dp.toPx()))
                if (levels[i].id in logged) {
                    val fx = x(i); val fy = base - h - 22.dp.toPx()
                    drawLine(Palette.Gold, Offset(fx, fy), Offset(fx, base - h - 2.dp.toPx()), strokeWidth = 2.dp.toPx())
                    drawPath(Path().apply { moveTo(fx, fy); lineTo(fx + 12.dp.toPx(), fy + 4.dp.toPx()); lineTo(fx, fy + 8.dp.toPx()); close() }, Palette.Gold)
                }
            }
            val k = Offset(x(idx), base - postH(idx) - 6.dp.toPx())
            drawCircle(FrameCyan.copy(alpha = 0.25f), 20.dp.toPx(), k)
            drawCircle(Palette.Gold, 12.dp.toPx(), k)
            drawCircle(FrameCyan, 15.dp.toPx(), k, style = Stroke(2.5.dp.toPx()))
        }
    }
    Text(
        "Drag the knob along the steps, or tap a level. Gold flags mark logged levels.",
        color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp).clearAndSetSemantics { },
    )
    Spacer(Modifier.height(6.dp))
    fun stepDesc(l: com.solarfaultdetective.game.core.engine.FieldLevel) = "${l.label}, modelled demand ${l.loadW} watts${if (l.id in logged) ", logged" else ""}"
    if (big) Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        levels.forEach { l -> LevelStep(l.label, kw(l.loadW), l.id == cur.key, l.id in logged, Modifier.fillMaxWidth(), stepDesc(l)) { onSelect(l.id) } }
    } else Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        levels.forEach { l -> LevelStep(l.label, kw(l.loadW), l.id == cur.key, l.id in logged, Modifier.weight(1f).fillMaxHeight(), stepDesc(l)) { onSelect(l.id) } }
    }

    Spacer(Modifier.height(10.dp))
    val age = SimView.age(cur.feedAgeMin)
    val desc = "Model time ${cur.time}. Local meter reads ${cur.houseW} watts and follows the demand. " +
        "Dashboard shows ${cur.dashboardW} watts, stamped ${cur.feedTime}, ${age} old."
    val local: @Composable (Modifier) -> Unit = { m ->
        Gauge("LOCAL METER", "Live · updates with demand", cur.houseW, top, Palette.Good, frozen = false, m)
    }
    val dash: @Composable (Modifier) -> Unit = { m ->
        Gauge("DASHBOARD", "Saved sample · stamped ${cur.feedTime}", cur.dashboardW, top, Palette.Caution, frozen = true, m)
    }
    val card = Modifier.fillMaxWidth().panel(Radius.Medium, fill = Palette.CardHi).padding(12.dp).clearAndSetSemantics { contentDescription = desc }
    if (big) Column(card, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        local(Modifier.fillMaxWidth()); Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.LineSoft)); dash(Modifier.fillMaxWidth())
    } else Row(card.height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
        local(Modifier.weight(1f)); Box(Modifier.fillMaxHeight().width(1.dp).background(Palette.LineSoft)); dash(Modifier.weight(1f))
    }
    Spacer(Modifier.height(6.dp))
    Text(
        "Model time ${cur.time} · dashboard stamp ${cur.feedTime} · sample age $age",
        color = Palette.Text, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clearAndSetSemantics { },
    )
}

/** A labelled, 56 dp-high step the player can tap instead of dragging. */
@Composable
private fun LevelStep(label: String, value: String, selected: Boolean, logged: Boolean, modifier: Modifier, description: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Radius.Medium)
    Column(
        modifier.heightIn(min = 56.dp).clip(shape)
            .background(if (selected) Palette.Accent else Palette.Card, shape)
            .border(1.dp, if (selected) Palette.Accent else Palette.Line, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Text(label, color = if (selected) Palette.OnAccent else Palette.Muted, fontSize = 12.sp, lineHeight = 15.sp, textAlign = TextAlign.Center)
        Text((if (logged) "⚑ " else "") + value, color = if (selected) Palette.OnAccent else Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = SolarFonts.Mono)
    }
}

/** A half-dial gauge on the 0..[top] W scale with a needle. A frozen gauge is drawn dashed and carries a hold mark; it has no live motion. */
@Composable
private fun Gauge(title: String, caption: String, watts: Int, top: Float, color: Color, frozen: Boolean, modifier: Modifier) {
    Column(modifier.padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp)
        Canvas(Modifier.width(116.dp).height(68.dp)) {
            val stroke = 9.dp.toPx()
            val d = size.width - stroke
            val tl = Offset(stroke / 2, stroke / 2)
            val frac = (watts / top).coerceIn(0f, 1f)
            val dash = if (frozen) PathEffect.dashPathEffect(floatArrayOf(9f, 7f)) else null
            drawArc(Palette.Line, 180f, 180f, false, tl, Size(d, d), style = Stroke(stroke, cap = StrokeCap.Butt, pathEffect = dash))
            drawArc(color, 180f, 180f * frac, false, tl, Size(d, d), style = Stroke(stroke, cap = StrokeCap.Butt, pathEffect = dash))
            val c = Offset(size.width / 2, size.width / 2)
            val a = PI * (1.0 + frac)
            val tip = Offset(c.x + (d / 2 - stroke) * cos(a).toFloat(), c.y + (d / 2 - stroke) * sin(a).toFloat())
            drawLine(Palette.Text, c, tip, strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(Palette.Text, 5.dp.toPx(), c)
        }
        Text("$watts W", color = color, fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium, fontFamily = SolarFonts.Mono)
        Text(caption, color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp, textAlign = TextAlign.Center)
    }
}

// ---- Profile comparison mat (C05) ------------------------------------------------------------------

/**
 * C05: sourced evidence cards, two drop slots and an export check. A card goes into a slot by press-and-hold then drag (a quick
 * swipe still scrolls the sheet), by tapping the card and then the slot, or from a card's accessibility actions. Placement is
 * decided by the engine, which refuses swapped, duplicate and unrelated cards with the reason. Profiles shown on cards come
 * straight from the case's own fields.
 */
@Composable
internal fun ProfileMatBench(case: CaseDef, f: FieldDef, state: MissionState, rejection: String?, onPlace: (String, String) -> Unit, onExport: () -> Unit) {
    val cur = Field.current(case, state) ?: return
    val setting = Field.setting(case, state)
    val slotOf = mapOf(Field.SLOT_COMMISSIONED to setting[0], Field.SLOT_LOADED to setting[1])
    val big = LocalDensity.current.fontScale >= 1.3f
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val armed = selected?.takeIf { id -> id !in setting.take(2) && f.cards.any { it.id == id } }
    var dragId by remember { mutableStateOf<String?>(null) }
    var dragPos by remember { mutableStateOf(Offset.Zero) }
    var matCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val slotCoords = remember { mutableMapOf<String, LayoutCoordinates>() }
    val cardCoords = remember { mutableMapOf<String, LayoutCoordinates>() }
    val place by rememberUpdatedState(onPlace)

    fun hover(p: Offset): String? {
        val slop = with(density) { 14.dp.toPx() }
        return slotCoords.entries.firstOrNull { (_, c) -> c.isAttached && c.boundsInRoot().inflate(slop).contains(p) }?.key
    }
    val hot = dragId?.let { hover(dragPos) }
    val cardById = f.cards.associateBy { it.id }
    val tray = f.cards.filter { it.id !in setting.take(2) }

    Box(Modifier.fillMaxWidth().onGloballyPositioned { matCoords = it }) {
        Column(Modifier.fillMaxWidth()) {
            Text("PROFILE SLOTS", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(4.dp))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val stacked = big || maxWidth < 340.dp
                val slotItem: @Composable (String, String, Modifier) -> Unit = { id, label, mod ->
                    MatSlot(
                        case, label, cardById[slotOf[id].orEmpty()], hot = hot == id, armed = armed != null,
                        armedTitle = armed?.let { cardById[it]?.title }, modifier = mod,
                        onCoords = { slotCoords[id] = it },
                        onTap = {
                            val held = slotOf[id].orEmpty()
                            if (armed != null) { place(armed, id); selected = null }
                            else if (held.isNotBlank()) place(held, Field.TRAY)
                        },
                    )
                }
                if (stacked) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    slotItem(Field.SLOT_COMMISSIONED, "COMMISSIONED", Modifier.fillMaxWidth())
                    slotItem(Field.SLOT_LOADED, "LOADED NOW", Modifier.fillMaxWidth())
                } else Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    slotItem(Field.SLOT_COMMISSIONED, "COMMISSIONED", Modifier.weight(1f).fillMaxHeight())
                    slotItem(Field.SLOT_LOADED, "LOADED NOW", Modifier.weight(1f).fillMaxHeight())
                }
            }
            // Shown only after the engine refuses a card or export check, right where the player is looking.
            if (!rejection.isNullOrBlank()) {
                Text(
                    rejection, color = Palette.Caution, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }

            Spacer(Modifier.height(10.dp))
            GhostButton(
                if (cur.exportObserved) "Export checked for this pair" else "Check export for this pair", Modifier.fillMaxWidth(),
                minHeight = MissionCtaHeight, onClick = onExport,
            )
            Spacer(Modifier.height(6.dp))
            val seen = cur.exportObserved
            ReadoutRow(
                "Modelled conditions held fixed: solar ${cur.pvW} watts, house ${cur.houseW} watts, spare ${cur.surplusW} watts. " +
                    if (seen) "Export observed: ${cur.exportW} watts, ${cur.heldW} watts held back." else "Export not checked for this pair yet.",
                big,
                Triple("EXPORT", if (seen) "${cur.exportW} W" else "—", if (seen) Palette.Caution else Palette.Muted),
                Triple("HELD BACK", if (seen) kw(cur.heldW) else "—", if (seen) Palette.Gold else Palette.Muted),
                Triple("SPARE SOLAR", kw(cur.surplusW), Palette.Text),
            )
            Text(
                "Same modelled conditions every time: solar ${kw(cur.pvW)}, house ${kw(cur.houseW)}. Only the cards you place change.",
                color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp),
            )

            Spacer(Modifier.height(12.dp))
            Text("EVIDENCE CARDS", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.semantics { heading() })
            Text(
                "Press and hold a card, then drag it onto a slot. Or tap a card, then tap a slot.",
                color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 2.dp, bottom = 6.dp).clearAndSetSemantics { },
            )
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val cols = if (big || maxWidth < 340.dp) 1 else 2
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    tray.chunked(cols).forEach { rowCards ->
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowCards.forEach { c ->
                                MatCard(
                                    case, c, selected = armed == c.id, dragging = dragId == c.id,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    onCoords = { cardCoords[c.id] = it },
                                    onTap = { selected = if (selected == c.id) null else c.id },
                                    onDragStart = { off ->
                                        val o = cardCoords[c.id]?.takeIf { it.isAttached }?.positionInRoot() ?: Offset.Zero
                                        dragId = c.id; dragPos = o + off; selected = null
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                    onDrag = { dragPos += it },
                                    onDragEnd = {
                                        val target = hover(dragPos)
                                        val id = dragId
                                        dragId = null
                                        if (id != null && target != null) place(id, target)
                                    },
                                    onDragCancel = { dragId = null },
                                    onPlaceIn = { slot -> place(c.id, slot); selected = null },
                                )
                            }
                            if (rowCards.size < cols) Spacer(Modifier.weight((cols - rowCards.size).toFloat()))
                        }
                    }
                }
            }
        }
        // The card in flight follows the finger above everything else.
        dragId?.let { id ->
            cardById[id]?.let { c ->
                Box(
                    Modifier.offset {
                        val o = matCoords?.takeIf { it.isAttached }?.positionInRoot() ?: Offset.Zero
                        IntOffset((dragPos.x - o.x - 80.dp.toPx()).roundToInt(), (dragPos.y - o.y - 72.dp.toPx()).roundToInt())
                    }.zIndex(10f).width(160.dp).alpha(0.95f).clearAndSetSemantics { }
                        .background(Palette.CardHi, RoundedCornerShape(Radius.Medium)).border(2.dp, FrameCyan, RoundedCornerShape(Radius.Medium)).padding(10.dp),
                ) {
                    Column {
                        Text(c.title, color = Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text(Engine.render(case, c.source), color = Palette.Gold, fontSize = 11.sp, lineHeight = 14.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun MatSlot(
    case: CaseDef, label: String, card: FieldCard?, hot: Boolean, armed: Boolean, armedTitle: String?, modifier: Modifier,
    onCoords: (LayoutCoordinates) -> Unit, onTap: () -> Unit,
) {
    val shape = RoundedCornerShape(Radius.Medium)
    val edge = when { hot -> FrameCyan; armed -> Palette.Accent; card != null -> Palette.Good.copy(alpha = 0.75f); else -> Palette.Steel }
    val profile = card?.let { Field.cardProfile(case, it) }.orEmpty()
    val desc = "$label slot. " + when {
        card != null -> "Holds ${card.title}${if (profile.isNotBlank()) ": $profile" else ""}. Activate to return it to the tray."
        armedTitle != null -> "Empty. Activate to place $armedTitle here."
        else -> "Empty. Select a card first, or drag one here."
    }
    Column(
        modifier.heightIn(min = 96.dp).clip(shape).background(if (hot) Palette.CardHi else Palette.NavyDeep, shape)
            .drawBehind {
                val w = (if (hot || armed) 2.5f else 1.5f).dp.toPx()
                drawRoundRect(
                    edge, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(Radius.Medium.toPx()),
                    style = Stroke(w, pathEffect = if (card == null) PathEffect.dashPathEffect(floatArrayOf(14f, 9f)) else null),
                )
            }
            .onGloballyPositioned(onCoords)
            .clickable(role = Role.Button, onClick = onTap)
            .semantics(mergeDescendants = true) { contentDescription = desc }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(label, color = Palette.Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        if (card == null) {
            Text(if (armed) "Tap to place the selected card" else "Drop a card here", color = if (armed) Palette.Text else Palette.Muted, fontSize = 14.sp, lineHeight = 19.sp)
        } else {
            Text(card.title, color = Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 18.sp)
            if (profile.isNotBlank()) Text(profile, color = Palette.Gold, fontSize = 13.sp, lineHeight = 17.sp, fontFamily = SolarFonts.Mono)
            Text("Tap to return to the tray", color = Palette.Muted, fontSize = 11.sp, lineHeight = 14.sp)
        }
    }
}

@Composable
private fun MatCard(
    case: CaseDef, card: FieldCard, selected: Boolean, dragging: Boolean, modifier: Modifier,
    onCoords: (LayoutCoordinates) -> Unit, onTap: () -> Unit,
    onDragStart: (Offset) -> Unit, onDrag: (Offset) -> Unit, onDragEnd: () -> Unit, onDragCancel: () -> Unit,
    onPlaceIn: (String) -> Unit,
) {
    val shape = RoundedCornerShape(Radius.Medium)
    val tap by rememberUpdatedState(onTap)
    val start by rememberUpdatedState(onDragStart)
    val move by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onDragEnd)
    val cancel by rememberUpdatedState(onDragCancel)
    val profile = Field.cardProfile(case, card)
    val source = Engine.render(case, card.source)
    val text = Engine.render(case, card.text)
    Column(
        modifier.heightIn(min = 72.dp).alpha(if (dragging) 0.35f else 1f).clip(shape)
            .background(Palette.Card, shape)
            .border(if (selected) 2.dp else 1.dp, if (selected) Palette.Accent else Palette.Line, shape)
            .onGloballyPositioned(onCoords)
            .pointerInput(card.id) { detectTapGestures { tap() } }
            .pointerInput(card.id) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { start(it) },
                    onDrag = { change, amount -> change.consume(); move(amount) },
                    onDragEnd = { end() },
                    onDragCancel = { cancel() },
                )
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = "${card.title}. Source: $source. ${if (profile.isNotBlank()) "$profile. " else ""}$text"
                stateDescription = if (selected) "Selected. Activate a slot to place it." else "Not selected"
                customActions = listOf(
                    CustomAccessibilityAction("Place in Commissioned") { onPlaceIn(Field.SLOT_COMMISSIONED); true },
                    CustomAccessibilityAction("Place in Loaded now") { onPlaceIn(Field.SLOT_LOADED); true },
                )
            }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(source, color = Palette.Gold, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold)
        Text(card.title, color = Palette.Text, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold)
        if (profile.isNotBlank()) Text(profile, color = Palette.Text, fontSize = 13.sp, lineHeight = 17.sp, fontFamily = SolarFonts.Mono)
        Text(text, color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp)
    }
}

package com.solarfaultdetective.game.feature.mission

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.Engine
import com.solarfaultdetective.game.core.engine.Field
import com.solarfaultdetective.game.core.engine.FieldDef
import com.solarfaultdetective.game.core.engine.FieldEvent
import com.solarfaultdetective.game.core.engine.MissionState
import com.solarfaultdetective.game.designsystem.GhostButton
import com.solarfaultdetective.game.designsystem.IconKind
import com.solarfaultdetective.game.designsystem.Palette
import com.solarfaultdetective.game.designsystem.Pill
import com.solarfaultdetective.game.designsystem.Radius
import com.solarfaultdetective.game.designsystem.SolarFonts
import com.solarfaultdetective.game.designsystem.drawableId
import com.solarfaultdetective.game.designsystem.panel
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val SERVICE_PHOTO = "Photograph: a clipboard with a paper service record beside a closed battery on a workbench. Decorative; every entry is in the text."
private const val ANALYZER_PHOTO = "Photograph: a battery controller analyzer on a workbench. Decorative; every reading is in the text."

private fun degrees(c: Int) = "$c °C"

/** A 48 dp (or taller) text button with a real disabled state: the engine would only refuse a move off either end. */
@Composable
private fun StepButton(text: String, description: String, enabled: Boolean, modifier: Modifier = Modifier, action: () -> Unit) {
    val shape = RoundedCornerShape(Radius.Medium)
    val fire by rememberUpdatedState(action)
    Box(
        modifier.heightIn(min = MissionCtaHeight).alpha(if (enabled) 1f else 0.4f).clip(shape)
            .background(Palette.Card, shape).border(1.dp, Palette.Line, shape)
            .pointerInput(enabled) { if (enabled) detectTapGestures { fire() } }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = description
                if (!enabled) disabled() else onClick(label = description) { fire(); true }
            }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center) }
}

// ---- Visit chronology board (C14) -------------------------------------------------------------------

/**
 * C14: sourced, time-stamped evidence entries and a board of ordered slots grouped under before / during / after the work. An entry
 * goes into a slot by press-and-hold then drag, by tapping it and then the slot, or from its accessibility actions. A placed entry
 * is reordered by dragging it onto another slot, or by selecting it and using the 48 dp Earlier / Later buttons. The board is judged
 * only when it is logged and recorded; the claim cards are refused with the reason. The panel under it sets the closeout's written
 * claim against the model's readings, computed through the shared simulation.
 */
@Composable
internal fun ChronologyBench(
    case: CaseDef, f: FieldDef, state: MissionState, rejection: String?,
    onPlace: (String, String) -> Unit, onMove: (String) -> Unit, onLog: () -> Unit,
) {
    val cur = Field.current(case, state) ?: return
    val setting = Field.setting(case, state)
    val big = LocalDensity.current.fontScale >= 1.3f
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val byId = f.events.associateBy { it.id }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val armed = selected?.takeIf { it in byId }
    val armedAt = armed?.let { setting.indexOf(it) } ?: -1
    var dragId by remember { mutableStateOf<String?>(null) }
    var dragPos by remember { mutableStateOf(Offset.Zero) }
    var rootCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val slotCoords = remember { mutableMapOf<String, LayoutCoordinates>() }
    val cardCoords = remember { mutableMapOf<String, LayoutCoordinates>() }
    val place by rememberUpdatedState(onPlace)
    val tray = f.events.filter { it.id !in setting }
    val trayOrder = tray.sortedWith(compareBy({ Engine.render(case, it.source) }, { it.title }))
    val logged = cur.key in state.fieldSamples
    val hasPhoto = drawableId("bench_service_record") != 0

    fun hover(p: Offset): String? {
        val slop = with(density) { 14.dp.toPx() }
        return slotCoords.entries.firstOrNull { (_, c) -> c.isAttached && c.boundsInRoot().inflate(slop).contains(p) }?.key
    }
    val hot = dragId?.let { hover(dragPos) }

    fun tapSlot(i: Int) {
        val here = setting[i]
        when {
            armed != null && armed == here -> selected = null
            armed != null -> { place(armed, f.beats[i].id); selected = null }
            here.isNotBlank() -> selected = here
        }
    }
    fun dragSource(id: String): Modifier = Modifier.pointerInput(id) {
        detectDragGesturesAfterLongPress(
            onDragStart = { off ->
                val o = cardCoords[id]?.takeIf { it.isAttached }?.positionInRoot() ?: Offset.Zero
                dragId = id; dragPos = o + off; selected = null
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            },
            onDrag = { change, amount -> change.consume(); dragPos += amount },
            onDragEnd = {
                val target = hover(dragPos); val id2 = dragId
                dragId = null
                if (id2 != null && target != null) place(id2, target)
            },
            onDragCancel = { dragId = null },
        )
    }

    BoxWithConstraints(Modifier.fillMaxWidth().onGloballyPositioned { rootCoords = it }) {
        val compact = !big && maxWidth >= 340.dp
        Column(Modifier.fillMaxWidth()) {
            // A landscape banner crop at every width: the board below needs the room, and no entry is ever drawn on the photo.
            if (hasPhoto) { BenchPhoto("bench_service_record", 2.4f, 0.25f, SERVICE_PHOTO, Modifier.fillMaxWidth()); Spacer(Modifier.height(8.dp)) }
            Text("TIMELINE · BEFORE, DURING, AFTER", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.semantics { heading() })
            Text(
                "Tap an entry, then a slot, or press and hold to drag.",
                color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 2.dp, bottom = 6.dp).clearAndSetSemantics { },
            )
            // Slots, grouped by the phase heading they share.
            var i = 0
            while (i < f.beats.size) {
                val phase = f.beats[i].phase
                var j = i
                while (j < f.beats.size && f.beats[j].phase == phase) j++
                val paired = compact && j - i > 1
                Text(phase.uppercase(), color = Palette.Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.padding(top = 6.dp, bottom = 4.dp).semantics { heading() })
                val slotAt: @Composable (Int, Modifier) -> Unit = { k, mod ->
                    val beat = f.beats[k]
                    val entry = byId[setting[k]]
                    BoardSlot(
                        case, "Slot ${k + 1} of ${f.beats.size}", phase, entry, hot = hot == beat.id, selected = entry != null && entry.id == armed, armedTitle = armed?.let { byId[it]?.title },
                        dragging = entry != null && dragId == entry.id, modifier = mod, compact = paired,
                        onCoords = { slotCoords[beat.id] = it }, onCardCoords = { entry?.let { e -> cardCoords[e.id] = it } },
                        onTap = { tapSlot(k) }, drag = entry?.let { dragSource(it.id) } ?: Modifier,
                        actions = entry?.let { e ->
                            listOf(
                                CustomAccessibilityAction("Move earlier") { onMove(Field.EARLIER + e.id); true },
                                CustomAccessibilityAction("Move later") { onMove(Field.LATER + e.id); true },
                                CustomAccessibilityAction("Return to tray") { place(e.id, Field.TRAY); true },
                            )
                        }.orEmpty(),
                    )
                }
                val controlsAt: @Composable (Int) -> Unit = { k ->
                    val entry = byId[setting[k]]
                    if (entry != null && entry.id == armed) Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StepButton("↑ Earlier", "Move the ${entry.time} entry one slot earlier", enabled = k > 0, modifier = Modifier.weight(1f)) { onMove(Field.EARLIER + entry.id) }
                        StepButton("↓ Later", "Move the ${entry.time} entry one slot later", enabled = k < f.beats.size - 1, modifier = Modifier.weight(1f)) { onMove(Field.LATER + entry.id) }
                        StepButton("To tray", "Return the ${entry.time} entry to the tray", enabled = true, modifier = Modifier.weight(1f)) { place(entry.id, Field.TRAY); selected = null }
                    }
                }
                if (paired) {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (k in i until j) slotAt(k, Modifier.weight(1f).fillMaxHeight())
                    }
                    for (k in i until j) controlsAt(k)
                    Spacer(Modifier.height(6.dp))
                } else {
                    for (k in i until j) { slotAt(k, Modifier.fillMaxWidth()); controlsAt(k); Spacer(Modifier.height(6.dp)) }
                }
                i = j
            }
            // Shown only after the engine refuses an entry or a move, right where the player is looking.
            if (!rejection.isNullOrBlank()) {
                Text(
                    rejection, color = Palette.Caution, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            GhostButton(
                if (logged) "Logged · ${cur.label}" else "Log board · ${cur.label.substringAfter("· ")}", Modifier.fillMaxWidth().padding(top = 4.dp),
                icon = IconKind.Notebook, minHeight = MissionCtaHeight, onClick = onLog,
            )
            LogRefusalNote()

            Spacer(Modifier.height(12.dp))
            Text("EVIDENCE TRAY", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.semantics { heading() })
            if (tray.isEmpty()) Text("Every entry is on the board.", color = Palette.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            if (tray.size > 1 && compact) Text("Swipe sideways for more entries. Sorted by source.", color = Palette.Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp).clearAndSetSemantics { })
            val card: @Composable (FieldEvent, Modifier) -> Unit = { e, mod ->
                TrayEntry(
                    case, e, f, selected = armed == e.id, dragging = dragId == e.id, modifier = mod,
                    onCoords = { cardCoords[e.id] = it }, onTap = { selected = if (selected == e.id) null else e.id },
                    drag = dragSource(e.id), onPlaceIn = { slot -> place(e.id, slot); selected = null },
                )
            }
            if (!compact) {
                Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { trayOrder.forEach { card(it, Modifier.fillMaxWidth()) } }
            } else {
                Row(Modifier.fillMaxWidth().padding(top = 6.dp).horizontalScroll(rememberScrollState()).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    trayOrder.forEach { card(it, Modifier.width(220.dp).fillMaxHeight()) }
                }
            }

            Spacer(Modifier.height(14.dp))
            ClaimVersusReadings(case, f, cur, big)
        }
        // The entry in flight follows the finger above everything else.
        dragId?.let { id ->
            byId[id]?.let { e ->
                Box(
                    Modifier.offset {
                        val o = rootCoords?.takeIf { it.isAttached }?.positionInRoot() ?: Offset.Zero
                        IntOffset((dragPos.x - o.x - 80.dp.toPx()).roundToInt(), (dragPos.y - o.y - 72.dp.toPx()).roundToInt())
                    }.zIndex(10f).width(170.dp).alpha(0.95f).clearAndSetSemantics { }
                        .background(Palette.CardHi, RoundedCornerShape(Radius.Medium)).border(2.dp, FrameCyan, RoundedCornerShape(Radius.Medium)).padding(10.dp),
                ) {
                    Column {
                        Text(listOf(e.time, e.source).filter { it.isNotBlank() }.joinToString(" · "), color = Palette.Gold, fontSize = 11.sp, lineHeight = 14.sp)
                        Text(e.title, color = Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun EntryFace(case: CaseDef, e: FieldEvent, compact: Boolean = false) {
    Text(listOf(e.time, Engine.render(case, e.source)).filter { it.isNotBlank() }.joinToString(" · "), color = Palette.Gold, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold)
    Text(e.title, color = Palette.Text, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold)
    if (!compact) Text(Engine.render(case, e.text), color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp)
}

private fun entrySpeech(case: CaseDef, e: FieldEvent) =
    "${e.title}. ${if (e.time.isBlank()) "No time stamp" else "Time ${e.time}"}. Source: ${Engine.render(case, e.source)}. ${Engine.render(case, e.text)}"

@Composable
private fun BoardSlot(
    case: CaseDef, name: String, phase: String, entry: FieldEvent?, hot: Boolean, selected: Boolean, armedTitle: String?, dragging: Boolean, modifier: Modifier, compact: Boolean,
    onCoords: (LayoutCoordinates) -> Unit, onCardCoords: (LayoutCoordinates) -> Unit, onTap: () -> Unit, drag: Modifier, actions: List<CustomAccessibilityAction>,
) {
    val shape = RoundedCornerShape(Radius.Medium)
    val tap by rememberUpdatedState(onTap)
    val armed = armedTitle != null
    val edge = when { hot -> FrameCyan; selected -> Palette.Accent; armed -> Palette.Accent.copy(alpha = 0.8f); entry != null -> Palette.Good.copy(alpha = 0.75f); else -> Palette.Steel }
    val desc = "$name, ${phase.lowercase()}. " + when {
        entry != null && selected -> "Holds ${entrySpeech(case, entry)} Selected: use Earlier, Later or To tray, or activate another slot to swap."
        entry != null -> "Holds ${entrySpeech(case, entry)} Activate to select it for moving."
        armedTitle != null -> "Empty. Activate to place $armedTitle here."
        else -> "Empty. Select an entry first, or drag one here."
    }
    Column(
        modifier.heightIn(min = 64.dp).alpha(if (dragging) 0.35f else 1f).clip(shape).background(if (hot) Palette.CardHi else Palette.NavyDeep, shape)
            .drawBehind {
                val w = (if (hot || armed || selected) 2.5f else 1.5f).dp.toPx()
                drawRoundRect(
                    edge, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(Radius.Medium.toPx()),
                    style = Stroke(w, pathEffect = if (entry == null) PathEffect.dashPathEffect(floatArrayOf(14f, 9f)) else null),
                )
            }
            .onGloballyPositioned { onCoords(it); onCardCoords(it) }
            .pointerInput(entry?.id) { detectTapGestures { tap() } }
            .then(drag)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = desc
                onClick(label = if (entry == null) "Place the selected entry here" else "Select this entry") { tap(); true }
                customActions = actions
            }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(name.uppercase(), color = Palette.Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        if (entry == null) Text(if (compact) (if (armed) "Tap to place" else "Drop here") else if (armed) "Tap to place the selected entry" else "Drop an entry here", color = if (armed) Palette.Text else Palette.Muted, fontSize = 14.sp, lineHeight = 19.sp)
        else EntryFace(case, entry, compact)
    }
}

@Composable
private fun TrayEntry(
    case: CaseDef, e: FieldEvent, f: FieldDef, selected: Boolean, dragging: Boolean, modifier: Modifier,
    onCoords: (LayoutCoordinates) -> Unit, onTap: () -> Unit, drag: Modifier, onPlaceIn: (String) -> Unit,
) {
    val shape = RoundedCornerShape(Radius.Medium)
    val tap by rememberUpdatedState(onTap)
    Column(
        modifier.heightIn(min = 72.dp).alpha(if (dragging) 0.35f else 1f).clip(shape).background(Palette.Card, shape)
            .border(if (selected) 2.dp else 1.dp, if (selected) Palette.Accent else Palette.Line, shape)
            .onGloballyPositioned(onCoords)
            .pointerInput(e.id) { detectTapGestures { tap() } }
            .then(drag)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = entrySpeech(case, e)
                stateDescription = if (selected) "Selected. Activate a slot to place it." else "Not selected"
                customActions = f.beats.mapIndexed { k, b -> CustomAccessibilityAction("Place in slot ${k + 1}, ${b.phase.lowercase()}") { onPlaceIn(b.id); true } }
            }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) { EntryFace(case, e) }
}

/** The closeout's written claim beside what the model reads at the inspection. Nothing here is typed in: every figure is from [Field.Sample]. */
@Composable
private fun ClaimVersusReadings(case: CaseDef, f: FieldDef, cur: Field.Sample, big: Boolean) {
    val claim = f.events.firstOrNull { it.claim }
    Column(Modifier.fillMaxWidth().panel(Radius.Large, border = Palette.Line).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("WRITTEN CLAIM VS READINGS", color = Palette.Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.semantics { heading() })
        if (claim != null) Column(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "Closeout claim. ${Engine.render(case, claim.text)}" }) {
            Text("CLOSEOUT SAYS", color = Palette.Muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp)
            Text("“${Engine.render(case, claim.text)}”", color = Palette.Text, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium)
        }
        Text("READINGS${if (cur.time.isBlank()) "" else " AT ${cur.time}"}", color = Palette.Muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp)
        val link = if (cur.pathClosed) "Closed" else "OPEN"
        ReadoutRow(
            "Readings: battery link $link. Battery charging ${cur.batteryW} watts. Controller ${if (cur.permitted) "permits" else "withholds"} charging.",
            big,
            Triple("BATTERY LINK", link, if (cur.pathClosed) Palette.Good else Palette.Coral),
            Triple("CHARGING", "${cur.batteryW} W", if (cur.batteryW > 0) Palette.Good else Palette.Coral),
            Triple("CONTROLLER", if (cur.permitted) "Permits" else "Withholds", if (cur.permitted) Palette.Good else Palette.Coral),
        )
        ReadoutRow(
            "Spare solar ${cur.surplusW} watts. Exporting ${cur.exportW} watts. Inverter ${cur.inverter}.",
            big,
            Triple("SPARE SOLAR", "${cur.surplusW} W", Palette.Gold),
            Triple("EXPORTING", "${cur.exportW} W", Palette.Caution),
            Triple("INVERTER", cur.inverter, if (cur.inverter == "NORMAL") Palette.Good else Palette.Caution),
        )
        Text(
            "A closeout is what someone wrote. The readings are the model's. When they disagree, the readings decide.",
            color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp,
        )
    }
}

// ---- Controller analyzer (C15) ----------------------------------------------------------------------

/**
 * C15: a virtual controller analyzer with a rotary mode selector. Turn the knob (drag around it, tap a position), use the 48 dp
 * Previous / Next buttons, or pick a position from the list. Positions: two stored controller-log entries (the cold night and the
 * moment the cold cleared) and two model states with the same battery temperature, spare solar and closed path: the incident as
 * found and a normal reference. History shows only what the log stored; nothing is invented for it. Turning the knob never changes
 * the house: the reference is a stored run of the same model.
 */
@Composable
internal fun AnalyzerBench(case: CaseDef, f: FieldDef, state: MissionState, onLog: () -> Unit, onAdjust: (String) -> Unit) {
    val cur = Field.current(case, state) ?: return
    val modes = f.modes
    val idx = modes.indexOfFirst { it.id == cur.mode }.coerceAtLeast(0)
    val mode = modes[idx]
    val logged = state.fieldSamples.toSet()
    val loggedAt = modes.map { "mode:${it.id}" in logged }
    val loggedHere = cur.key in logged
    val big = LocalDensity.current.fontScale >= 1.3f
    val hasPhoto = drawableId("bench_bms_analyzer") != 0

    val controls: @Composable () -> Unit = {
        val dial: @Composable () -> Unit = {
            ModeDial(
                count = modes.size, selected = idx, loggedAt = loggedAt, name = mode.label,
                onSelect = { onAdjust(modes[it].id) }, onPrev = { onAdjust(Field.PREV) }, onNext = { onAdjust(Field.NEXT) },
            )
        }
        val steps: @Composable (Modifier) -> Unit = { m ->
            Column(m, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("POSITION ${idx + 1} OF ${modes.size}", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                Text(mode.label, color = Palette.Text, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
                StepButton("‹ Previous", "Previous mode", enabled = idx > 0, modifier = Modifier.fillMaxWidth()) { onAdjust(Field.PREV) }
                StepButton("Next ›", "Next mode", enabled = idx < modes.size - 1, modifier = Modifier.fillMaxWidth()) { onAdjust(Field.NEXT) }
            }
        }
        if (big) Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            dial(); steps(Modifier.fillMaxWidth())
        } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            dial(); steps(Modifier.weight(1f))
        }
    }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide = hasPhoto && maxWidth >= SideBySide && !big
        Column(Modifier.fillMaxWidth()) {
            if (wide) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                BenchPhoto("bench_bms_analyzer", PHOTO_ASPECT, 0f, ANALYZER_PHOTO, Modifier.weight(0.42f))
                Column(Modifier.weight(0.58f)) { controls() }
            } else {
                if (hasPhoto) { BenchPhoto("bench_bms_analyzer", 2.4f, 0.2f, ANALYZER_PHOTO, Modifier.fillMaxWidth()); Spacer(Modifier.height(8.dp)) }
                controls()
            }
            Spacer(Modifier.height(8.dp))
            Pill(
                when (mode.source) {
                    Field.MODE_HISTORY -> "STORED HISTORY · A LOG ENTRY, NOT A MEASUREMENT"
                    Field.COND_REFERENCE -> "STORED REFERENCE · THE HOUSE IS UNCHANGED"
                    else -> "AS FOUND · INSPECTED STATE"
                },
                if (mode.source == Field.COND_FOUND) Palette.Gold else Palette.Steel,
            )
            Spacer(Modifier.height(6.dp))
            val perm = if (cur.permitted) "Active" else "Withheld"
            if (!cur.recorded) {
                MonitorPanel(
                    "${mode.label}, ${mode.note}. Battery ${cur.battC} degrees Celsius. Charge permission $perm. Event ${cur.event}. Reason: ${cur.reason}. No charge, solar or path figures were stored.",
                    big,
                    listOf(Triple("STORED AT", cur.time, Palette.Text), Triple("BATTERY", degrees(cur.battC), Palette.Gold), Triple("PERMISSION", perm, Palette.Coral)),
                    listOf(Triple("EVENT", cur.event, Palette.Text)),
                    listOf(Triple("REASON", cur.reason, Palette.Text)),
                )
                Text(
                    Engine.render(case, mode.detail), color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 6.dp),
                )
            } else {
                MonitorPanel(
                    "${mode.label}, ${mode.note}. Battery ${cur.battC} degrees Celsius. Charge permission $perm. Charging ${cur.batteryW} watts of ${cur.surplusW} watts spare solar. " +
                        "Charge path ${if (cur.pathClosed) "closed" else "open"}. Event ${cur.event}. Reason: ${cur.reason}.",
                    big,
                    listOf(
                        Triple("BATTERY", degrees(cur.battC), Palette.Gold),
                        Triple("PERMISSION", perm, if (cur.permitted) Palette.Good else Palette.Coral),
                        Triple("CHARGING", "${cur.batteryW} W", if (cur.batteryW > 0) Palette.Good else Palette.Coral),
                    ),
                    listOf(
                        Triple("SPARE SOLAR", "${cur.surplusW} W", Palette.Text),
                        Triple("CHARGE PATH", if (cur.pathClosed) "Closed" else "OPEN", if (cur.pathClosed) Palette.Good else Palette.Coral),
                    ),
                    listOf(Triple("EVENT", cur.event, Palette.Text)),
                    listOf(Triple("REASON", cur.reason, Palette.Text)),
                )
                Spacer(Modifier.height(8.dp))
                // A warm pack in a cooler room: the casing images between the cells and the room air. The case sets no charge
                // minimum, so none is drawn (07:10 is only when the cold inhibit was logged clearing).
                PackThermal(surfaceC = (cur.battC + cur.ambC + 1) / 2, cellC = cur.battC, minC = case.sim.chargeMinTempC)
                if (mode.bmsLimitA >= 0 && mode.invLimitA >= 0) {
                    Spacer(Modifier.height(8.dp))
                    LimitLink(mode.bmsLimitA, mode.invLimitA, Engine.render(case, mode.invLimitNote), fresh = mode.invLimitFresh)
                }
            }
            GhostButton(
                if (loggedHere) "Logged · ${mode.label}" else "Log ${mode.label.lowercase()}", Modifier.fillMaxWidth().padding(top = 8.dp),
                icon = IconKind.Notebook, minHeight = MissionCtaHeight, onClick = onLog,
            )
            LogRefusalNote()

            Spacer(Modifier.height(12.dp))
            Text("SELECTOR POSITIONS", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.semantics { heading() })
            Column(Modifier.fillMaxWidth().padding(top = 4.dp).selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                modes.forEachIndexed { i, m ->
                    val on = i == idx
                    val shape = RoundedCornerShape(Radius.Medium)
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(shape)
                            .background(if (on) Palette.Accent else Palette.Card, shape).border(1.dp, if (on) Palette.Accent else Palette.Line, shape)
                            .selectable(selected = on, role = Role.RadioButton, onClick = { onAdjust(m.id) })
                            .semantics { contentDescription = "Position ${i + 1}, ${m.label}, ${m.note}. ${if (loggedAt[i]) "Logged." else "Not logged."}" }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("${i + 1}", color = if (on) Palette.OnAccent else Palette.Gold, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = SolarFonts.Mono)
                        Column(Modifier.weight(1f)) {
                            Text(m.label, color = if (on) Palette.OnAccent else Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text(m.note, color = if (on) Palette.OnAccent else Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp)
                        }
                        if (loggedAt[i]) Text("⚑ Logged", color = if (on) Palette.OnAccent else Palette.Gold, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Text(
                "The reference is a stored run of the same model at the same temperature, spare solar and closed path. Turning the selector never changes the house.",
                color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

private const val DIAL_START = -135f
private const val DIAL_SWEEP = 270f

/**
 * The rotary knob: a body with a grip ring that turns with the pointer, detent ticks and numbers around it. Drag around it and it
 * follows the finger, clicking into the nearest detent (only a detent change is dispatched and saved); tap a detent to jump there.
 * Screen readers get a slider-style adjustable control plus Previous / Next actions. The dead zone at the bottom clamps to the ends.
 */
@Composable
private fun ModeDial(count: Int, selected: Int, loggedAt: List<Boolean>, name: String, onSelect: (Int) -> Unit, onPrev: () -> Unit, onNext: () -> Unit) {
    var dragAngle by remember { mutableStateOf<Float?>(null) }
    val sel by rememberUpdatedState(selected)
    val select by rememberUpdatedState(onSelect)
    val measurer = rememberTextMeasurer()
    fun angleOf(i: Int) = if (count <= 1) 0f else DIAL_START + DIAL_SWEEP * i / (count - 1)
    fun nearest(a: Float) = if (count <= 1) 0 else ((a - DIAL_START) / DIAL_SWEEP * (count - 1)).roundToInt().coerceIn(0, count - 1)
    // 0 degrees is straight up, positive is clockwise; the bottom dead zone clamps to the nearest end stop.
    fun turn(p: Offset, w: Int, h: Int): Float {
        val deg = Math.toDegrees(atan2((p.x - w / 2f).toDouble(), -(p.y - h / 2f).toDouble())).toFloat()
        return deg.coerceIn(DIAL_START, -DIAL_START)
    }
    val text = Palette.Text; val muted = Palette.Muted; val gold = Palette.Gold; val steel = Palette.Steel
    val body = Palette.CardHi; val inner = Palette.Card; val line = Palette.Line
    CappedText {
        Box(
            Modifier.size(176.dp)
                .pointerInput(count) { detectTapGestures { p -> select(nearest(turn(p, size.width, size.height))) } }
                .pointerInput(count) {
                    detectDragGestures(
                        onDragStart = { dragAngle = turn(it, size.width, size.height) },
                        onDrag = { change, _ ->
                            change.consume()
                            val a = turn(change.position, size.width, size.height)
                            dragAngle = a
                            val i = nearest(a)
                            if (i != sel) select(i)
                        },
                        onDragEnd = { dragAngle = null },
                        onDragCancel = { dragAngle = null },
                    )
                }
                .semantics {
                    contentDescription = "Mode selector, position ${selected + 1} of $count: $name"
                    stateDescription = "Position ${selected + 1} of $count"
                    progressBarRangeInfo = ProgressBarRangeInfo(selected.toFloat(), 0f..(count - 1).coerceAtLeast(1).toFloat(), (count - 2).coerceAtLeast(0))
                    setProgress { v -> select(v.roundToInt().coerceIn(0, count - 1)); true }
                    customActions = listOf(
                        CustomAccessibilityAction("Previous mode") { onPrev(); true },
                        CustomAccessibilityAction("Next mode") { onNext(); true },
                    )
                },
        ) {
            Canvas(Modifier.matchParentSize()) {
                val c = Offset(size.width / 2, size.height / 2)
                fun at(deg: Float, r: Float): Offset { val a = deg * PI.toFloat() / 180f; return Offset(c.x + r * sin(a), c.y - r * cos(a)) }
                val live = dragAngle ?: angleOf(selected)
                // Detent ticks and numbers.
                for (i in 0 until count) {
                    val a = angleOf(i)
                    val on = i == selected
                    drawCircle(if (on) FrameCyan else if (loggedAt.getOrElse(i) { false }) gold else steel, if (on) 6.dp.toPx() else 4.dp.toPx(), at(a, 68.dp.toPx()))
                    label(measurer, "${i + 1}", TextStyle(color = if (on) text else muted, fontSize = 13.sp, fontWeight = FontWeight.Bold), at(a, 82.dp.toPx()).x, at(a, 82.dp.toPx()).y, 0.5f, 0.5f)
                }
                // The knob: body, grip notches that turn with it, inner cap and pointer.
                drawCircle(body, 52.dp.toPx(), c)
                drawCircle(line, 52.dp.toPx(), c, style = Stroke(2.dp.toPx()))
                for (k in 0 until 12) {
                    val a = live + k * 30f
                    drawLine(line, at(a, 44.dp.toPx()), at(a, 50.dp.toPx()), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
                }
                drawCircle(inner, 38.dp.toPx(), c)
                drawLine(gold, at(live, 12.dp.toPx()), at(live, 44.dp.toPx()), strokeWidth = 5.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(gold, 5.dp.toPx(), c)
            }
        }
    }
}

package com.solarfaultdetective.game.feature.mission

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import com.solarfaultdetective.game.core.engine.FieldSlot
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.text.drawText
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.Engine
import com.solarfaultdetective.game.core.engine.Field
import com.solarfaultdetective.game.core.engine.FieldDef
import com.solarfaultdetective.game.core.engine.FieldKind
import com.solarfaultdetective.game.core.engine.FieldZone
import com.solarfaultdetective.game.core.engine.Intent
import com.solarfaultdetective.game.core.engine.MissionState
import com.solarfaultdetective.game.core.engine.SimView
import com.solarfaultdetective.game.designsystem.SolarFonts
import com.solarfaultdetective.game.designsystem.*
import java.util.Locale

private fun kw(w: Int) = "%.1f kW".format(Locale.US, w / 1000.0)
private fun signed(w: Int) = (if (w > 0) "+" else "") + "$w W"

/** True once the bench clue is held in this run (from the bench, or from an older save's observation). */
internal fun benchDone(case: CaseDef, s: MissionState) = case.field?.let { it.clue in Engine.cluesFound(case, s) } == true

/** A refused log on a bench with its own Log control, shown right under that control (see [LogRefusalNote]). */
internal data class LogRefusal(val reason: String, val tap: Int)
internal val LocalLogRefusal = compositionLocalOf<LogRefusal?> { null }

/** The refusal to show under a bench's own Log button: only right after a refused log on such a bench, else null. */
internal fun inlineLogRefusal(kind: FieldKind, acted: Boolean, last: Intent?, tone: Tone, feedback: String, tap: Int): LogRefusal? =
    feedback.takeIf { benchHasOwnLog(kind) && acted && last == Intent.FieldLog && tone == Tone.Caution && it.isNotBlank() }
        ?.let { LogRefusal(it, tap) }

/** Announce a refusal only when it repeats the shown one: a first show or a changed reason is read by the live region. */
internal fun shouldAnnounceRefusal(shownTap: Int, shownReason: String, refusal: LogRefusal): Boolean =
    refusal.tap != shownTap && refusal.reason == shownReason

/** The engine's reason for a refused log, placed under a bench's own Log button so it shows where the player tapped. */
@Composable
internal fun LogRefusalNote() {
    val refusal = LocalLogRefusal.current ?: return
    // The button may sit at the bottom edge: bring the note into view on every refused tap (focus stays on the button).
    val bring = remember { BringIntoViewRequester() }
    val view = LocalView.current
    var shownTap by remember { mutableIntStateOf(refusal.tap) }
    var shownReason by remember { mutableStateOf(refusal.reason) }
    LaunchedEffect(refusal.tap) {
        // The live region reads new text; an identical repeat changes no text, so announce it.
        // Deprecated at API 36, but a live region cannot fire for unchanged text.
        @Suppress("DEPRECATION")
        if (shouldAnnounceRefusal(shownTap, shownReason, refusal)) view.announceForAccessibility("Not conclusive yet. ${refusal.reason}")
        shownTap = refusal.tap; shownReason = refusal.reason
        bring.bringIntoView()
    }
    FeedbackPanel(
        "Not conclusive yet",
        Modifier.fillMaxWidth().padding(top = 8.dp).bringIntoViewRequester(bring).semantics { liveRegion = LiveRegionMode.Polite },
        tone = Tone.Caution, body = refusal.reason,
    )
}

/** Bench kinds that draw their own Log control, so the sheet footer must not add a second one. */
internal fun benchHasOwnLog(kind: FieldKind): Boolean = kind in setOf(
    FieldKind.RECOVERY_TIMELINE, FieldKind.TRIAL_BENCH, FieldKind.DAYLIGHT_DIAL, FieldKind.PATH_TRACE, FieldKind.REQUEST_STEPS,
    FieldKind.GRID_PROBE, FieldKind.ENERGY_LEDGER, FieldKind.CHRONOLOGY, FieldKind.CONTROLLER_ANALYZER,
)

/** Inline launcher under the readouts while inspecting: what the bench is for, its state, and one button to open it. */
@Composable
internal fun FieldBenchCard(case: CaseDef, state: MissionState, onOpen: () -> Unit) {
    val f = case.field ?: return
    val done = benchDone(case, state)
    val status = if (done) "Comparison recorded in your notebook" else Field.progress(case, state)
    Column(
        Modifier.fillMaxWidth().panel(Radius.Large, border = if (done) Palette.Good.copy(alpha = 0.7f) else Palette.Accent.copy(alpha = 0.8f))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Pill first, title below at full width: a long title never breaks mid-word next to the pill at large text.
        if (LocalDensity.current.fontScale >= 1.3f) {
            Pill(if (done) "RECORDED" else "VIRTUAL MODEL", if (done) Palette.Good else Palette.Steel)
            Text(f.title.uppercase(Locale.US), color = Palette.Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(f.title.uppercase(Locale.US), color = Palette.Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
            Pill(if (done) "RECORDED" else "VIRTUAL MODEL", if (done) Palette.Good else Palette.Steel)
        }
        Text(f.intro, color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp)
        Text(status, color = if (done) Palette.Good else Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        if (done) GhostButton(f.cta, Modifier.fillMaxWidth(), minHeight = MissionCtaHeight, onClick = onOpen)
        else CtaButton(f.cta, Modifier.fillMaxWidth(), status = status, minHeight = MissionCtaHeight, onClick = onOpen)
    }
}

/**
 * The learn-by-doing bench. Every control dispatches a pure engine intent, so the setting and logged readings are saved
 * after each step and survive process death. The clue is recorded only when the engine accepts the comparison.
 */
@Composable
internal fun FieldBenchSheet(case: CaseDef, state: MissionState, dispatch: (Intent) -> Unit, onDiagnose: () -> Unit, onClose: () -> Unit) {
    val f = case.field ?: return
    val done = benchDone(case, state)
    // Engine feedback is shared with the rest of the mission; show it only after an action taken in this sheet.
    var acted by remember { mutableStateOf(false) }
    var tone by remember { mutableStateOf(Tone.Neutral) }
    var last by remember { mutableStateOf<Intent?>(null) }
    // The mat setting just before a card or export action: unchanged afterwards means the engine refused it.
    var before by remember { mutableStateOf<List<String>>(emptyList()) }
    val needed = when (f.kind) {
        FieldKind.PROFILE_MAT, FieldKind.CHARGE_TRACE, FieldKind.ENERGY_LEDGER, FieldKind.CHRONOLOGY -> 1
        FieldKind.GRID_PROBE -> f.conditions.size * f.links.size
        // The cold night, the incident as found and the reference: the three states the comparison needs.
        FieldKind.CONTROLLER_ANALYZER -> 3
        // C17: one outage moment and two after the restore, to see whether the dashboard's stamp moves.
        FieldKind.RECOVERY_TIMELINE -> 3
        else -> 2
    }
    // Board actions: the engine leaves the board untouched when it refuses an entry (a claim, or a move off either end).
    val boardAction = f.kind == FieldKind.CHRONOLOGY && acted && (last is Intent.FieldPlace || last is Intent.FieldAdjust)
    val boardRefused = boardAction && state.feedback.isNotBlank() && state.fieldSetting == before
    val captureAction = f.kind == FieldKind.CHARGE_TRACE && acted && last is Intent.FieldPlace
    val captureRefused = captureAction && state.feedback.isNotBlank() && state.fieldSetting == before
    // On footer-log benches a refused log's caution lands below the bench: each refused tap asks once for it to be
    // scrolled into view. Benches with their own Log button show the refusal under it instead (LogRefusalNote).
    // The request is consumed when served and dropped by any other action, so it never fires for later feedback.
    var refusalTap by remember { mutableIntStateOf(0) }
    var scrollPending by remember { mutableStateOf(false) }
    fun act(i: Intent, t: Tone = Tone.Neutral) { acted = true; tone = t; last = i; scrollPending = false; dispatch(i) }
    // A refused log (the engine says why) is shown as a caution, the same on every bench.
    fun log() {
        val refused = Field.logBlocked(case, state) != null
        act(Intent.FieldLog, if (refused) Tone.Caution else Tone.Neutral)
        if (refused) { refusalTap++; scrollPending = !benchHasOwnLog(f.kind) }
    }
    // Mat actions: the engine leaves the setting untouched when it refuses a card; a repeated export check is not a refusal.
    val matAction = f.kind == FieldKind.PROFILE_MAT && acted && (last is Intent.FieldPlace || last == Intent.FieldAdjust(Field.EXPORT))
    val matRefused = matAction && state.feedback.isNotBlank() && state.fieldSetting == before &&
        (last is Intent.FieldPlace || before.getOrNull(2) != Field.EXPORT)
    SolarSheet(onDismiss = onClose) {
        SheetTitle(f.title, f.intro) { Pill(if (done) "RECORDED" else "VIRTUAL", if (done) Palette.Good else Palette.Steel) }
        // A refused log on a bench with its own Log button is shown under that button, not in the panel below.
        val logRefusal = inlineLogRefusal(f.kind, acted, last, tone, state.feedback, refusalTap)
        CompositionLocalProvider(LocalLogRefusal provides logRefusal) {
            when (f.kind) {
                FieldKind.LOAD_TOGGLE -> LoadBench(case, f, state) { act(Intent.FieldAdjust(it)) }
                FieldKind.TIME_SCRUB -> TimeBench(case, f, state) { act(Intent.FieldAdjust(it)) }
                // Same scrub-and-log bench without the roof shade picture: nothing on these roofs casts a shadow.
                FieldKind.INPUT_COMPARE -> TimeBench(case, f, state, showScene = false) { act(Intent.FieldAdjust(it)) }
                FieldKind.VOLTAGE_TRACE -> TimeBench(case, f, state, showScene = false) { act(Intent.FieldAdjust(it)) }
                FieldKind.START_LOG -> TimeBench(case, f, state, showScene = false) { act(Intent.FieldAdjust(it)) }
                FieldKind.METER_COMPARE -> MeterBench(case, f, state) { act(Intent.FieldAdjust(it)) }
                FieldKind.CLIP_CURVE -> CurveBench(case, f, state) { act(Intent.FieldAdjust(it)) }
                FieldKind.RECOVERY_TIMELINE -> TimelineBench(case, f, state, onLog = { log() }) { act(Intent.FieldAdjust(it)) }
                FieldKind.FLOW_COMPARE -> FlowBench(case, f, state) { act(Intent.FieldAdjust(it)) }
                FieldKind.SHADE_FRAME -> FrameBench(case, f, state) { act(Intent.FieldAdjust(it)) }
                FieldKind.TRIAL_BENCH -> TrialBench(case, f, state, onLog = { log() }) { act(Intent.FieldAdjust(it)) }
                FieldKind.DAYLIGHT_DIAL -> DialBench(case, f, state, onLog = { log() }) { act(Intent.FieldAdjust(it)) }
                FieldKind.PATH_TRACE -> TraceBench(case, f, state, onLog = { log() }) { act(Intent.FieldAdjust(it)) }
                FieldKind.REQUEST_STEPS -> RequestBench(case, f, state, onLog = { log() }) { act(Intent.FieldAdjust(it)) }
                FieldKind.REFERENCE_LOAD -> ReferenceLoadBench(case, f, state) { act(Intent.FieldAdjust(it)) }
                FieldKind.GRID_PROBE -> GridStationBench(case, f, state, onLog = { log() }) { act(Intent.FieldAdjust(it)) }
                FieldKind.ENERGY_LEDGER -> EnergyLedgerBench(case, f, state, onLog = { log() }) { act(Intent.FieldAdjust(it)) }
                FieldKind.CHRONOLOGY -> ChronologyBench(
                    case, f, state, rejection = if (boardRefused) state.feedback else null,
                    onPlace = { entry, slot -> before = state.fieldSetting; act(Intent.FieldPlace(entry, slot)) },
                    onMove = { id -> before = state.fieldSetting; act(Intent.FieldAdjust(id)) },
                    onLog = { log() },
                )
                FieldKind.CONTROLLER_ANALYZER -> AnalyzerBench(case, f, state, onLog = { log() }) { act(Intent.FieldAdjust(it)) }
                FieldKind.TEMP_LOG -> ColdLogBench(case, f, state) { act(Intent.FieldAdjust(it)) }
                FieldKind.CHARGE_TRACE -> ChargeRecorderBench(
                    case, f, state,
                    onCursor = { act(Intent.FieldAdjust(it)) },
                    onCapture = { point, slot -> before = state.fieldSetting; act(Intent.FieldPlace(point, slot)) },
                )
                FieldKind.PROFILE_MAT -> ProfileMatBench(
                    case, f, state, rejection = if (matRefused) state.feedback else null,
                    onPlace ={ card, slot -> before = state.fieldSetting; act(Intent.FieldPlace(card, slot)) },
                    onExport = { before = state.fieldSetting; act(Intent.FieldAdjust(Field.EXPORT)) },
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        val current = Field.current(case, state)
        val logged = current != null && current.key in state.fieldSamples
        val primary: @Composable (Modifier) -> Unit = { m ->
            if (done && Engine.missingRequired(case, state).isEmpty()) CtaButton("Choose diagnosis", m, minHeight = MissionCtaHeight, onClick = onDiagnose)
            else if (done) CtaButton("Back to inspecting", m, minHeight = MissionCtaHeight, onClick = onClose)
            else CtaButton(
                if (state.fieldAsk) "Comparison ready" else "Record comparison", m, status = "${state.fieldSamples.size} readings logged",
                locked = state.fieldSamples.size < needed || state.fieldAsk, minHeight = MissionCtaHeight,
            ) { act(Intent.FieldRecord, Tone.Caution) }
        }
        // Benches with their own log control (beside what is being logged) get no second, generic Log button here.
        if (benchHasOwnLog(f.kind)) primary(Modifier.fillMaxWidth())
        else ActionRow(
            secondary = { m -> GhostButton(if (logged) "Logged" else "Log reading", m, icon = IconKind.Notebook, minHeight = MissionCtaHeight) { log() } },
            primary = primary,
        )
        // A valid comparison on a bench with interpretations: the player says what it shows before the clue is recorded.
        if (!done && state.fieldAsk && f.interpretations.isNotEmpty()) InterpretPanel(Engine.render(case, f.question).ifBlank { "What do your readings show?" } + Field.verdict(case, state).pair.let { if (it.isBlank()) "" else "\n\nYour comparison: $it." }, f, state) { act(Intent.FieldInterpret(it), Tone.Caution) }
        // A refused mat action is shown inline under the slots instead.
        if (acted && state.feedback.isNotBlank() && logRefusal == null && !matRefused && !boardRefused && !(state.fieldAsk && last == Intent.FieldRecord)) {
            val recorded = done && state.feedback == state.fieldRecord
            val bringLog = remember { BringIntoViewRequester() }
            LaunchedEffect(refusalTap) { if (scrollPending) { scrollPending = false; bringLog.bringIntoView() } }
            FeedbackPanel(
                when {
                    recorded -> "New clue recorded"
                    last is Intent.FieldInterpret -> "Not quite"
                    matAction -> if (last is Intent.FieldPlace) "Card placed" else "Export checked"
                    boardAction -> "Board updated"
                    captureAction -> if (captureRefused) "Not captured" else "Level captured"
                    tone == Tone.Caution -> "Not conclusive yet"
                    else -> "Bench"
                },
                // Polite live region: TalkBack reads a refusal (or any bench note) without moving focus off the button.
                Modifier.padding(top = 10.dp).bringIntoViewRequester(bringLog).semantics { liveRegion = LiveRegionMode.Polite },
                tone = if (recorded) Tone.Success else if (captureRefused) Tone.Caution else if (matAction || captureAction || boardAction) Tone.Neutral else tone,
                body = state.feedback,
            )
        } else if (done && state.fieldRecord.isNotBlank()) {
            FeedbackPanel("Recorded comparison", Modifier.padding(top = 10.dp), tone = Tone.Success, body = state.fieldRecord)
        }
        Spacer(Modifier.height(12.dp))
        LoggedTable(case, f, state)
        if (state.fieldSamples.isNotEmpty()) {
            GhostButton("Clear logged readings", Modifier.fillMaxWidth().padding(top = 8.dp), minHeight = MissionCtaHeight) { act(Intent.FieldClear) }
        }
        SimulationNote("Virtual model only. Values are fictional and nothing at a real house is switched or measured.", Modifier.padding(top = 10.dp))
    }
}

// ---- Load bench (C09) ------------------------------------------------------------------------------

@Composable
private fun LoadBench(case: CaseDef, f: FieldDef, state: MissionState, onToggle: (String) -> Unit) {
    val v = Field.current(case, state) ?: return
    val paused = Field.setting(case, state)
    FlowReadout(v.houseW, v.pvW, v.batteryW)
    Spacer(Modifier.height(10.dp))
    Text("APPLIANCES IN THE MODEL", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
    Column(Modifier.padding(top = 4.dp)) {
        f.loads.forEach { l ->
            val on = l.id !in paused
            Row(
                Modifier.fillMaxWidth().padding(vertical = 3.dp).heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(Radius.Medium))
                    .background(if (on) Palette.Card else Palette.NavyDeep, RoundedCornerShape(Radius.Medium))
                    .border(1.dp, if (on) Palette.Line else Palette.Accent.copy(alpha = 0.7f), RoundedCornerShape(Radius.Medium))
                    .toggleable(value = on, role = Role.Switch, onValueChange = { onToggle(l.id) })
                    .semantics { contentDescription = "${l.label}, ${l.watts} watts in the model"; stateDescription = if (on) "Running" else "Paused in the model" }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(l.label, color = Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text("${l.watts} W · ${if (on) "running" else "paused in the model"}", color = Palette.Muted, fontSize = 12.sp)
                }
                ToggleKnob(on)
            }
        }
        val base = case.sim.loadW - f.loads.sumOf { it.watts }
        if (base > 0 && f.baseLabel.isNotBlank()) {
            Text("${f.baseLabel}: $base W", color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp, start = 4.dp))
        }
    }
}

@Composable
private fun ToggleKnob(on: Boolean) {
    Box(
        Modifier.size(width = 46.dp, height = 26.dp).background(if (on) Palette.Good.copy(alpha = 0.85f) else Palette.Line, CircleShape),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) { Box(Modifier.padding(3.dp).size(20.dp).background(Palette.Text, CircleShape)) }
}

/** House / solar / battery readout with a coloured battery-direction bar. */
@Composable
private fun FlowReadout(houseW: Int, pvW: Int, batteryW: Int) {
    val batt = if (batteryW < 0) Palette.Coral else if (batteryW > 0) Palette.Good else Palette.Muted
    Column(
        Modifier.fillMaxWidth().panel(Radius.Medium, fill = Palette.CardHi).padding(12.dp)
            .clearAndSetSemantics { contentDescription = "Model now: house ${houseW} watts, solar ${pvW} watts, battery ${Field.flow(batteryW)}" },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth()) {
            BigValue("HOUSE", kw(houseW), Palette.Text, Modifier.weight(1f))
            BigValue("SOLAR", kw(pvW), Palette.Gold, Modifier.weight(1f))
            BigValue("BATTERY", Field.flow(batteryW).replaceFirstChar { it.uppercase() }, batt, Modifier.weight(1.3f))
        }
        // Bar: centre is zero; left coral = supplying, right green = charging.
        Box(Modifier.fillMaxWidth().height(10.dp).background(Palette.LineSoft, CircleShape)) {
            val frac = (kotlin.math.abs(batteryW) / 2500f).coerceIn(0.04f, 1f) / 2f
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    if (batteryW < 0) Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(frac * 2).background(Palette.Coral, CircleShape))
                }
                Box(Modifier.width(2.dp).fillMaxHeight().background(Palette.Text))
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    if (batteryW > 0) Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(frac * 2).background(Palette.Good, CircleShape))
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            Text("← battery supplying", color = Palette.Muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
            Text("battery charging →", color = Palette.Muted, fontSize = 11.sp, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
internal fun BigValue(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier.padding(end = 6.dp)) {
        Text(label, color = Palette.Muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp)
        Text(value, color = color, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, fontFamily = SolarFonts.Mono)
    }
}

// ---- Day timeline (C10) ----------------------------------------------------------------------------

@Composable
private fun TimeBench(case: CaseDef, f: FieldDef, state: MissionState, showScene: Boolean = true, onSelect: (String) -> Unit) {
    val cur = Field.current(case, state) ?: return
    val days = f.slots.map { it.day }.distinct()
    val daySlots = f.slots.filter { it.day == cur.day }
    val idx = daySlots.indexOfFirst { it.id == cur.key }.coerceAtLeast(0)
    val times = f.slots.map { it.time }.distinct().sorted()
    if (showScene) {
        ShadeScene(case, cur, times.indexOf(cur.time).toFloat() / (times.size - 1).coerceAtLeast(1), f.stringLabels, Engine.shadeRevealed(case, state))
        Spacer(Modifier.height(8.dp))
    }
    // Day selector: keeps the same time on the new day when it exists, otherwise its latest slot.
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        days.forEach { d ->
            Chip(d, d == cur.day, Modifier.weight(1f), "Day $d") {
                val target = f.slots.firstOrNull { it.day == d && it.time == cur.time } ?: f.slots.last { it.day == d }
                onSelect(target.id)
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    // Scrub gesture: discrete steps over the day's slots. Only a changed slot is dispatched (and saved).
    var drag by rememberSaveable(cur.day) { mutableStateOf<Float?>(null) }
    Slider(
        value = drag ?: idx.toFloat(),
        onValueChange = { v ->
            drag = v
            val i = Math.round(v).coerceIn(0, daySlots.lastIndex)
            if (daySlots[i].id != cur.key) onSelect(daySlots[i].id)
        },
        onValueChangeFinished = { drag = null },
        valueRange = 0f..daySlots.lastIndex.coerceAtLeast(1).toFloat(),
        steps = (daySlots.size - 2).coerceAtLeast(0),
        enabled = daySlots.size > 1,
        colors = SliderDefaults.colors(thumbColor = Palette.Gold, activeTrackColor = Palette.Gold, inactiveTrackColor = Palette.Line),
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Time of day on ${cur.day}"; stateDescription = cur.time },
    )
    // Tap alternative to the gesture: one chip per logged time.
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        daySlots.forEach { s -> Chip(s.time, s.id == cur.key, Modifier.widthIn(min = 64.dp), "${s.day} ${s.time}") { onSelect(s.id) } }
    }
    Spacer(Modifier.height(8.dp))
    val outLabel = outputWords(f.kind, cur.preTripW).label
    Row(
        Modifier.fillMaxWidth().panel(Radius.Medium, fill = Palette.CardHi).padding(12.dp)
            .clearAndSetSemantics {
                contentDescription = "${cur.label}: light ${cur.lightWm2} watts per square metre, ${outputWords(f.kind, cur.preTripW).spoken} ${cur.pvW} watts, " +
                    if (cur.belowStart) "Waiting for start light" else "normally about ${cur.expectedPvW} at this light. ${if (cur.low) "Low for the light" else "Normal for the light"}"
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (LocalDensity.current.fontScale >= 1.3f) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BigValue("LIGHT", "${cur.lightWm2} W/m²", Palette.Text, Modifier)
                BigValue(outLabel, kw(cur.pvW), if (cur.low) Palette.Coral else Palette.Gold, Modifier)
                BigValue("NORMAL HERE", if (cur.belowStart) "—" else "≈ ${kw(cur.expectedPvW)}", Palette.Muted, Modifier)
            }
        } else {
            BigValue("LIGHT", "${cur.lightWm2} W/m²", Palette.Text, Modifier.weight(1f))
            BigValue(outLabel, kw(cur.pvW), if (cur.low) Palette.Coral else Palette.Gold, Modifier.weight(1f))
            BigValue("NORMAL HERE", if (cur.belowStart) "—" else "≈ ${kw(cur.expectedPvW)}", Palette.Muted, Modifier.weight(1f))
        }
    }
    Spacer(Modifier.height(6.dp))
    if (cur.belowStart) Pill("WAITING FOR START LIGHT", Palette.Muted)
    else Pill(if (cur.low) "LOW FOR THE LIGHT" else "NORMAL FOR THE LIGHT", if (cur.low) Palette.Coral else Palette.Good)
    val big = LocalDensity.current.fontScale >= 1.3f
    if (cur.tripV > 0) {
        Spacer(Modifier.height(8.dp))
        ReadoutRow(
            voltageReadoutDescription(cur.preTripW, cur.meterV, cur.inverterV, cur.tripV), big,
            // Every voltage-trace slot shows four cells, so the layout doesn't jump while scrubbing.
            Triple("BEFORE STOP", if (cur.preTripW > 0) kw(cur.preTripW) else "—", if (cur.preTripW > 0) Palette.Text else Palette.Muted),
            Triple("METER", "${cur.meterV} V", Palette.Text),
            Triple("INVERTER AC", "${cur.inverterV} V", if (cur.inverterV >= cur.tripV) Palette.Coral else Palette.Text),
            Triple("TRIP LIMIT", "${cur.tripV} V", Palette.Muted),
        )
        Text(
            voltageReadoutCaption(cur.preTripW),
            color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp).clearAndSetSemantics { },
        )
    }
    if (cur.isoLimit > 0) {
        Spacer(Modifier.height(8.dp))
        ReadoutRow(
            "Weather ${cur.weather}. " + (if (cur.isoKohm > 0) "Insulation reading ${cur.isoKohm} kilo-ohms" else "No start check yet") +
                ", start limit ${cur.isoLimit} kilo-ohms", big,
            Triple("WEATHER", cur.weather, Palette.Text),
            if (cur.isoKohm > 0) Triple("INSULATION", "${cur.isoKohm} kΩ", if (cur.isoKohm < cur.isoLimit) Palette.Coral else Palette.Text)
            else Triple("INSULATION", "—", Palette.Muted),
            Triple("START LIMIT", "${cur.isoLimit} kΩ", Palette.Muted),
        )
    }
    if (f.stringLabels.size == 2 && daySlots.any { it.stringW.size == 2 }) {
        Spacer(Modifier.height(8.dp))
        StringTraces(f.stringLabels, daySlots, times, cur)
    }
}

@Composable
internal fun Chip(text: String, selected: Boolean, modifier: Modifier, description: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Radius.Medium)
    Box(
        modifier.heightIn(min = 48.dp).clip(shape)
            .background(if (selected) Palette.Accent else Palette.Card, shape)
            .border(1.dp, if (selected) Palette.Accent else Palette.Line, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (selected) Palette.OnAccent else Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 6.dp)) }
}

/** One shaded patch on the roof array, in array coordinates: u runs along the rows (0..1), v down the slope (0..1). */
internal data class ShadeQuad(val u0: Float, val u1: Float, val v0: Float, val v1: Float)

/**
 * Where the shade bench draws shadow. The band falls away from the sun (morning sun on the left puts it to the right).
 * [split] (C10): a band on the lower row that widens and deepens with the lower string's [loss]. Otherwise (C12): a band
 * over the array scaled by [loss], always leaving the upper-east quarter in sun, as the case's inspection reports.
 */
internal fun shadeQuads(loss: Float, dayFraction: Float, split: Boolean): List<ShadeQuad> {
    if (split) {
        val width = (0.2f + 0.8f * loss).coerceAtMost(1f)
        val start = ((1f - dayFraction) * (1f - width)).coerceIn(0f, 1f - width)
        return listOf(ShadeQuad(start, start + width, 1f - 0.5f * (0.35f + 0.65f * loss), 1f))
    }
    val depth = (0.25f + loss).coerceAtMost(0.95f)
    val width = (0.3f + loss).coerceAtMost(1f)
    val start = ((1f - dayFraction) * (1f - width)).coerceIn(0f, 1f - width)
    val end = start + width
    val top = 1f - depth
    if (top >= 0.5f || end <= 0.5f) return listOf(ShadeQuad(start, end, top, 1f))
    return listOfNotNull(
        if (start < 0.5f) ShadeQuad(start, 0.5f, top, 1f) else null,
        ShadeQuad(maxOf(start, 0.5f), end, 0.5f, 1f),
    )
}

private fun quadPath(q: ShadeQuad, at: (Float, Float) -> Offset) = Path().apply {
    val a = at(q.u0, q.v0); val b = at(q.u1, q.v0); val c = at(q.u1, q.v1); val d = at(q.u0, q.v1)
    moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); lineTo(d.x, d.y); close()
}

/**
 * Screen-reader summary of the shade scene. It describes what is drawn (a shadow and the string outputs) but never names
 * what casts it: the source is for the player to work out, as a sighted player must from the art.
 */
internal fun shadeSceneDescription(cur: Field.Sample, stringLabels: List<String> = emptyList(), showShadow: Boolean = true): String {
    val split = stringLabels.size == 2 && cur.stringW.size == 2
    val lowerLoss = if (split) (1f - cur.stringW[1].toFloat() / cur.stringW[0].coerceAtLeast(1)).coerceIn(0f, 1f) else 0f
    val share = Math.round((1f - lowerLoss) * 100)
    return "${cur.label}. " + when {
        split && lowerLoss > 0.05f && showShadow -> "A shadow lies across the ${stringLabels[1].lowercase()}, which gives $share percent of the ${stringLabels[0].lowercase()}'s output"
        split && lowerLoss > 0.05f -> "The ${stringLabels[1].lowercase()} gives $share percent of the ${stringLabels[0].lowercase()}'s output"
        split -> "Both strings give matching output"
        cur.shade > 0.05f -> "A shadow lies across the array"
        else -> "The array is in full light"
    } + "."
}

/**
 * The case's own scene art with the shadow line drawn over the roof array, scaled by how much output is lost at the
 * selected time, and the sun's position across the day. Anchors are normalised to the artwork (see ARTWORK.md).
 */
@Composable
private fun ShadeScene(case: CaseDef, cur: Field.Sample, dayFraction: Float, stringLabels: List<String> = emptyList(), showShadow: Boolean = true) {
    // The bench draws its own shadow, so it uses the case's shadow-free scene (its afterScene).
    val artId = sceneDrawableId(case.afterScene.ifBlank { case.scene })
    // With a two-string split (C10) the shadow is drawn on the string that loses output; otherwise on the array as a whole.
    val split = stringLabels.size == 2 && cur.stringW.size == 2
    val lowerLoss = if (split) (1f - cur.stringW[1].toFloat() / cur.stringW[0].coerceAtLeast(1)).coerceIn(0f, 1f) else 0f
    val desc = shadeSceneDescription(cur, stringLabels, showShadow)
    if (artId == 0) {
        Text(desc, color = Palette.Muted, fontSize = 13.sp)
        return
    }
    val painter = painterResource(artId)
    val aspect = painter.intrinsicSize.let { if (it.width > 0 && it.height > 0) it.width / it.height else 1.5f }
    Box(
        Modifier.fillMaxWidth().aspectRatio(aspect).clip(RoundedCornerShape(Radius.Medium)).border(1.dp, Palette.Line, RoundedCornerShape(Radius.Medium))
            .clearAndSetSemantics { contentDescription = desc },
    ) {
        Image(painter, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            // Roof array corners in the partial-shade artwork: top-left, top-right, bottom-right, bottom-left.
            val tl = Offset(0.23f * w, 0.17f * h)
            val tr = Offset(0.53f * w, 0.08f * h)
            val br = Offset(0.43f * w, 0.275f * h)
            val bl = Offset(0.08f * w, 0.35f * h)
            fun at(u: Float, v: Float): Offset {
                val top = tl + (tr - tl) * u
                val bottom = bl + (br - bl) * u
                return top + (bottom - top) * v
            }
            val outline = Path().apply { moveTo(tl.x, tl.y); lineTo(tr.x, tr.y); lineTo(br.x, br.y); lineTo(bl.x, bl.y); close() }
            drawPath(outline, Palette.Gold.copy(alpha = 0.9f), style = Stroke(width = 2.dp.toPx()))
            if (split) {
                // The two strings are the two panel rows. A thin rule divides them; the shadow sweeps along the lower row
                // with the sun and covers more of its cell groups as that string's output falls.
                val m0 = at(0f, 0.5f); val m1 = at(1f, 0.5f)
                drawLine(FrameCyan.copy(alpha = 0.9f), m0, m1, strokeWidth = 1.5.dp.toPx(), pathEffect = dash(8f, 6f))
                if (showShadow && lowerLoss > 0.02f) {
                    shadeQuads(lowerLoss, dayFraction, split = true).forEach { q ->
                        drawPath(quadPath(q, ::at), Color(0xFF0B1220).copy(alpha = 0.4f + 0.4f * lowerLoss))
                    }
                }
            } else if (cur.shade > 0.02f) {
                shadeQuads(cur.shade, dayFraction, split = false).forEach { q ->
                    drawPath(quadPath(q, ::at), Color(0xFF0B1220).copy(alpha = 0.35f + 0.4f * cur.shade))
                }
            }
            // Sun across the sky, left (morning) to right (afternoon).
            val sun = Offset(w * (0.66f + 0.3f * dayFraction), h * (0.16f - 0.08f * (1f - kotlin.math.abs(dayFraction * 2f - 1f))))
            drawCircle(Palette.Gold.copy(alpha = 0.35f), radius = 18.dp.toPx(), center = sun)
            drawCircle(Palette.Gold, radius = 10.dp.toPx(), center = sun)
        }
        Text(
            cur.label, color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.BottomStart).padding(8.dp)
                .background(Palette.NavyDeep.copy(alpha = 0.8f), RoundedCornerShape(Radius.Small)).padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

// ---- Meter compare (C11) ---------------------------------------------------------------------------

@Composable
private fun MeterBench(case: CaseDef, f: FieldDef, state: MissionState, onSelect: (String) -> Unit) {
    val cur = Field.current(case, state) ?: return
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MeterFace("Dashboard feed", "kit_gateway", cur.dashboardW, Palette.Caution, Modifier.weight(1f).fillMaxHeight())
        MeterFace("Local meter", "kit_meter", cur.houseW, Palette.Good, Modifier.weight(1f).fillMaxHeight())
    }
    Text(
        "Gap now: ${signed(cur.offsetW)} · dashboard is ${SimView.scaleText(cur.ratioPercent)} the meter", color = if (cur.offsetW != 0) Palette.Caution else Palette.Good,
        fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp),
    )
    Spacer(Modifier.height(8.dp))
    MeterPlot(Field.samples(case, state), cur, f.levels.maxOf { it.loadW })
    Spacer(Modifier.height(8.dp))
    Text("MODELLED HOUSE LOAD", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
    Column(Modifier.fillMaxWidth().padding(top = 4.dp).selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        f.levels.forEach { l ->
            Chip("${l.label} · ${kw(l.loadW)}", l.id == cur.key, Modifier.fillMaxWidth(), "${l.label}, modelled load ${l.loadW} watts") { onSelect(l.id) }
        }
    }
}

/**
 * Dashboard watts plotted against meter watts. The dashed diagonal is where the two would agree; logged pairs are joined
 * from the origin, so a fixed offset shows as a parallel line and a scale error as a steeper one.
 */
@Composable
private fun MeterPlot(logged: List<Field.Sample>, cur: Field.Sample, maxLoadW: Int) {
    val pts = (logged + cur).distinctBy { it.key }.sortedBy { it.houseW }
    val top = (maxOf(maxLoadW, pts.maxOf { maxOf(it.dashboardW, it.houseW) }) * 1.1f).coerceAtLeast(1f)
    val grow by animateFloatAsState(1f, tween(if (LocalReduceMotion.current) 0 else 500), label = "plot")
    val measurer = rememberTextMeasurer()
    val label = TextStyle(color = Palette.Muted, fontSize = 11.sp)
    val summary = "Chart of dashboard against local meter. " + pts.joinToString(". ") {
        "${if (logged.any { l -> l.key == it.key }) "Logged" else "On screen, not logged"}: meter ${it.houseW} watts, dashboard ${it.dashboardW} watts"
    } + ". The dashed line marks where the two would agree."
    Column(Modifier.fillMaxWidth().panel(Radius.Medium, fill = Palette.CardHi).padding(10.dp)) {
        Text("DASHBOARD AGAINST METER", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
        Canvas(Modifier.fillMaxWidth().height(150.dp).padding(top = 6.dp).clearAndSetSemantics { contentDescription = summary }) {
            val left = 6.dp.toPx(); val bottom = size.height - 2.dp.toPx(); val w = size.width - left - 6.dp.toPx(); val h = bottom - 4.dp.toPx()
            // The meter axis spans the modelled loads; the dashboard axis has room for a reading well above them.
            val xTop = maxLoadW * 1.1f
            fun at(x: Int, y: Float) = Offset(left + w * x / xTop, bottom - h * (y * grow) / top)
            drawLine(Palette.Line, Offset(left, bottom), Offset(left + w, bottom), 1.dp.toPx())
            drawLine(Palette.Line, Offset(left, bottom), Offset(left, bottom - h), 1.dp.toPx())
            // Where a correct dashboard would sit.
            drawLine(
                Palette.Good.copy(alpha = 0.8f), Offset(left, bottom), Offset(left + w, bottom - h * xTop / top), 1.5.dp.toPx(),
                pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
            )
            drawText(measurer, "agree", Offset(left + w - 40.dp.toPx(), bottom - h * xTop / top + 6.dp.toPx()), label.copy(color = Palette.Good))
            val real = pts.filter { it.key in logged.map { l -> l.key } }
            if (real.size >= 2) {
                val path = Path().apply { real.forEachIndexed { i, p -> at(p.houseW, p.dashboardW.toFloat()).let { o -> if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } } }
                drawPath(path, Palette.Caution, style = Stroke(2.dp.toPx()))
            }
            pts.forEach { p ->
                val o = at(p.houseW, p.dashboardW.toFloat())
                val isLogged = logged.any { it.key == p.key }
                // The reading on screen is a ring until it is logged.
                if (isLogged) drawCircle(Palette.Caution, 5.dp.toPx(), o) else drawCircle(Palette.Caution, 5.dp.toPx(), o, style = Stroke(2.dp.toPx()))
                // Drop line to the agree diagonal shows the gap at that load.
                drawLine(Palette.Caution.copy(alpha = 0.35f), o, at(p.houseW, p.houseW.toFloat()), 1.dp.toPx())
            }
        }
        Text("Across: local meter, W. Up: dashboard, W.", color = Palette.Muted, fontSize = 11.sp, lineHeight = 14.sp)
        Text(
            if (logged.size < 2) "Log pairs at different loads to see whether the points run beside the dashed line or pull away from it."
            else "Beside the dashed line: a fixed offset. Pulling away as load rises: a scale error.",
            color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp,
        )
    }
}

@Composable
private fun MeterFace(title: String, art: String, watts: Int, color: Color, modifier: Modifier) {
    val id = drawableId(art)
    Column(
        modifier.panel(Radius.Medium, fill = Palette.CardHi).padding(10.dp)
            .clearAndSetSemantics { contentDescription = "$title reads $watts watts" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (id != 0) Image(painterResource(id), null, Modifier.size(52.dp), contentScale = ContentScale.Fit)
        Text(title, color = Palette.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text("$watts W", color = color, fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium, fontFamily = SolarFonts.Mono)
    }
}

// ---- Output curve (C16) ----------------------------------------------------------------------------

@Composable
private fun CurveBench(case: CaseDef, f: FieldDef, state: MissionState, onSelect: (String) -> Unit) {
    val cur = Field.current(case, state) ?: return
    val slots = f.slots
    val idx = slots.indexOfFirst { it.id == cur.key }.coerceAtLeast(0)
    val readings = slots.mapNotNull { slot -> Field.sampleAt(case, slot.id) }
    val topW = readings.maxOf { maxOf(it.expectedPvW, it.pvW, cur.ratingW) }
    val shown = readings.filter { it.key == cur.key || it.key in state.fieldSamples }
    CurveChart(shown, state.fieldSamples, readings.first().time, readings.last().time, cur, topW)
    Spacer(Modifier.height(6.dp))
    var drag by rememberSaveable { mutableStateOf<Float?>(null) }
    Slider(
        value = drag ?: idx.toFloat(),
        onValueChange = { v ->
            drag = v
            val i = Math.round(v).coerceIn(0, slots.lastIndex)
            if (slots[i].id != cur.key) onSelect(slots[i].id)
        },
        onValueChangeFinished = { drag = null },
        valueRange = 0f..slots.lastIndex.coerceAtLeast(1).toFloat(),
        steps = (slots.size - 2).coerceAtLeast(0),
        colors = SliderDefaults.colors(thumbColor = Palette.Gold, activeTrackColor = Palette.Gold, inactiveTrackColor = Palette.Line),
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Time of day"; stateDescription = cur.time },
    )
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        slots.forEach { s -> Chip(s.time, s.id == cur.key, Modifier.widthIn(min = 64.dp), "${s.day} ${s.time}") { onSelect(s.id) } }
    }
    Spacer(Modifier.height(8.dp))
    Text(cur.time, color = Palette.Steel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 4.dp))
    MonitorPanel(
        "${cur.label}: light ${cur.lightWm2} watts per square metre, the light could give about ${cur.expectedPvW} watts, " +
            "output ${cur.pvW} watts. Inverter rating ${cur.ratingW} watts.",
        LocalDensity.current.fontScale >= 1.3f,
        listOf(
            Triple("LIGHT", "${cur.lightWm2} W/m²", Palette.Text),
            Triple("POTENTIAL", "≈ ${kw(cur.expectedPvW)}", Palette.Muted),
            Triple("OUTPUT", kw(cur.pvW), Palette.Gold),
        ),
    )
}

/** Plots only the current and logged samples on a fixed power and time scale. */
@Composable
private fun CurveChart(
    shown: List<Field.Sample>, loggedKeys: List<String>, start: String, end: String, current: Field.Sample, topW: Int,
) {
    val logged = shown.filter { it.key in loggedKeys }
    val startMin = Field.minutes(start)
    val endMin = Field.minutes(end)
    val spanMin = (endMin - startMin).coerceAtLeast(1)
    val topKw = (topW / 1000 + 1).coerceAtLeast(2)
    val spoken = if (logged.isEmpty()) "No readings logged yet." else
        "${logged.size} logged: " + logged.joinToString(". ") {
            "${it.time}, light ${it.lightWm2} watts per square metre, potential ${it.expectedPvW} watts, output ${it.pvW} watts"
        } + "."
    Column(Modifier.fillMaxWidth().panel(Radius.Medium, fill = Palette.NavyDeep).padding(8.dp)) {
        CappedText {
            val m = rememberTextMeasurer()
            Canvas(Modifier.fillMaxWidth().height(156.dp).clearAndSetSemantics {
                contentDescription = "Output chart, $start to $end. Inverter rating ${current.ratingW} watts. $spoken"
            }) {
                val left = 28.dp.toPx()
                val right = size.width - 19.dp.toPx()
                val top = 23.dp.toPx()
                val bottom = size.height - 21.dp.toPx()
                fun x(minute: Int) = left + (right - left) * (minute - startMin) / spanMin
                fun y(watts: Int) = bottom - (bottom - top) * watts / (topKw * 1000)
                val tick = TextStyle(color = Palette.Muted, fontSize = 10.sp, fontFamily = SolarFonts.Mono)
                val caption = tick.copy(color = Palette.Steel, fontWeight = FontWeight.SemiBold)
                label(m, "POWER, kW", caption, left, 0f)
                label(m, "Rating ${kw(current.ratingW)}", caption, right, 0f, alignX = 1f)
                for (level in 0..topKw step (topKw / 3).coerceAtLeast(1)) {
                    val lineY = y(level * 1000)
                    drawLine(Palette.LineSoft, Offset(left, lineY), Offset(right, lineY), strokeWidth = 1.dp.toPx())
                    label(m, "$level", tick, left - 6.dp.toPx(), lineY, alignX = 1f, alignY = 0.5f)
                }
                val ratingY = y(current.ratingW)
                drawLine(Palette.Steel, Offset(left, ratingY), Offset(right, ratingY), strokeWidth = 1.5.dp.toPx(), pathEffect = dash())
                val selectedX = x(Field.minutes(current.time))
                drawLine(Palette.Text.copy(alpha = 0.45f), Offset(selectedX, top), Offset(selectedX, bottom), strokeWidth = 1.dp.toPx())
                val mid = ((startMin + spanMin / 2 + 30) / 60 * 60).coerceIn(startMin, endMin)
                for ((minute, time) in listOf(startMin to start, mid to Field.clock(mid), endMin to end)) {
                    label(m, time, tick, x(minute), bottom + 5.dp.toPx(), alignX = 0.5f)
                }
                logged.zipWithNext().forEach { (a, b) ->
                    drawLine(Palette.Gold.copy(alpha = 0.7f), Offset(x(Field.minutes(a.time)), y(a.pvW)),
                        Offset(x(Field.minutes(b.time)), y(b.pvW)), strokeWidth = 2.dp.toPx())
                }
                shown.forEach { sample ->
                    val sampleX = x(Field.minutes(sample.time))
                    drawCircle(Palette.Muted, 6.dp.toPx(), Offset(sampleX, y(sample.expectedPvW)), style = Stroke(1.5.dp.toPx()))
                    drawCircle(Palette.Gold, 4.dp.toPx(), Offset(sampleX, y(sample.pvW)),
                        style = if (sample.key in loggedKeys) androidx.compose.ui.graphics.drawscope.Fill else Stroke(2.dp.toPx()))
                }
            }
        }
        Text("● Output   ○ Potential", color = Palette.Muted, fontSize = 11.sp, modifier = Modifier.padding(start = 6.dp))
    }
}

// ---- Recovery timeline (C17) -----------------------------------------------------------------------

/**
 * C17: two synchronised lanes (the house, and the dashboard's newest sample) over the same moments. Drag across the lanes or
 * tap a time to move the cursor; both lanes and both readouts follow it. Readings are neutral values: the player does the
 * interpreting. A gold flag marks every logged moment, and the log button sits right under the scrubber.
 */
@Composable
private fun TimelineBench(case: CaseDef, f: FieldDef, state: MissionState, onLog: () -> Unit, onSelect: (String) -> Unit) {
    val cur = Field.current(case, state) ?: return
    val moments = f.moments
    val idx = moments.indexOfFirst { it.id == cur.key }.coerceAtLeast(0)
    val logged = state.fieldSamples.toSet()
    val loggedHere = cur.key in logged
    val select by rememberUpdatedState(onSelect)
    val selectedIdx by rememberUpdatedState(idx)
    fun age(min: Int) = com.solarfaultdetective.game.core.engine.SimView.age(min)
    val laneDesc = "Timeline of ${moments.first().time} to ${moments.last().time}. Cursor at ${cur.time}. " +
        "House grid ${if (cur.localGrid) "on" else "off"}; dashboard sample from ${cur.feedTime}, ${if (cur.feedAgeMin > 0) age(cur.feedAgeMin) + " old" else "fresh"}. " +
        "${logged.size} moments flagged. Swipe sideways to scrub, or use the time buttons below."
    Text("NOW  ${cur.time} · ${moments[idx].label}", color = Palette.Gold, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp, modifier = Modifier.semantics { heading() })
    Spacer(Modifier.height(6.dp))
    val shape = RoundedCornerShape(Radius.Medium)
    Box(
        Modifier.fillMaxWidth().height(138.dp).clip(shape).background(Palette.NavyDeep, shape).border(1.dp, Palette.Line, shape)
            .pointerInput(moments) {
                fun nearest(x: Float): Int {
                    val pad = 18.dp.toPx(); val span = (size.width - 2 * pad).coerceAtLeast(1f)
                    return Math.round(((x - pad) / span) * (moments.size - 1)).coerceIn(0, moments.lastIndex)
                }
                detectTapGestures { t -> select(moments[nearest(t.x)].id) }
            }
            .pointerInput(moments) {
                fun nearest(x: Float): Int {
                    val pad = 18.dp.toPx(); val span = (size.width - 2 * pad).coerceAtLeast(1f)
                    return Math.round(((x - pad) / span) * (moments.size - 1)).coerceIn(0, moments.lastIndex)
                }
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val i = nearest(change.position.x)
                    if (i != selectedIdx) select(moments[i].id)
                }
            }
            .semantics(mergeDescendants = true) {
                contentDescription = laneDesc
                stateDescription = "${cur.time}, ${moments[idx].label}"
                customActions = listOfNotNull(
                    moments.getOrNull(idx - 1)?.let { m -> CustomAccessibilityAction("Earlier: ${m.time}") { onSelect(m.id); true } },
                    moments.getOrNull(idx + 1)?.let { m -> CustomAccessibilityAction("Later: ${m.time}") { onSelect(m.id); true } },
                )
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val pad = 18.dp.toPx(); val span = size.width - 2 * pad
            fun x(i: Int) = pad + span * i / (moments.size - 1).coerceAtLeast(1)
            val laneH = 28.dp.toPx(); val houseTop = 24.dp.toPx(); val dashTop = 84.dp.toPx()
            fun lane(top: Float, on: (Int) -> Boolean) {
                for (i in 0 until moments.lastIndex) {
                    val c = if (on(i)) Palette.Good else Palette.Coral
                    drawRect(c.copy(alpha = 0.55f), Offset(x(i), top), Size(x(i + 1) - x(i), laneH))
                }
                drawRect(Palette.Line, Offset(x(0), top), Size(x(moments.lastIndex) - x(0), laneH), style = Stroke(1.dp.toPx()))
                moments.indices.forEach { i ->
                    drawCircle(if (on(i)) Palette.Good else Palette.Coral, 5.dp.toPx(), Offset(x(i), top + laneH / 2))
                    drawCircle(Palette.NavyDeep, 2.dp.toPx(), Offset(x(i), top + laneH / 2))
                }
            }
            lane(houseTop) { moments[it].localGrid }
            lane(dashTop) { moments[it].feedGrid }
            // The dashboard's sample age: a bracket from the moment its newest sample was taken to the cursor.
            val feedIdx = moments.indexOfLast { Field.minutes(it.time) <= Field.minutes(cur.feedTime) }.coerceAtLeast(0)
            if (feedIdx < idx) {
                val y = dashTop + laneH + 8.dp.toPx()
                drawLine(Palette.Caution, Offset(x(feedIdx), y), Offset(x(idx), y), strokeWidth = 3.dp.toPx())
                drawLine(Palette.Caution, Offset(x(feedIdx), y - 5.dp.toPx()), Offset(x(feedIdx), y + 5.dp.toPx()), strokeWidth = 3.dp.toPx())
                drawLine(Palette.Caution, Offset(x(idx), y - 5.dp.toPx()), Offset(x(idx), y + 5.dp.toPx()), strokeWidth = 3.dp.toPx())
            }
            // Logged flags: a pole through both lanes with a gold pennant at the top.
            moments.forEachIndexed { i, m ->
                if (m.id in logged) {
                    val fx = x(i)
                    drawLine(Palette.Gold, Offset(fx, 4.dp.toPx()), Offset(fx, dashTop + laneH + 2.dp.toPx()), strokeWidth = 2.dp.toPx())
                    val flag = Path().apply { moveTo(fx, 4.dp.toPx()); lineTo(fx + 14.dp.toPx(), 9.dp.toPx()); lineTo(fx, 14.dp.toPx()); close() }
                    drawPath(flag, Palette.Gold)
                }
            }
            // Cursor.
            val cx = x(idx)
            drawLine(FrameCyan, Offset(cx, 0f), Offset(cx, size.height - 14.dp.toPx()), strokeWidth = 3.dp.toPx())
            drawCircle(FrameCyan, 8.dp.toPx(), Offset(cx, size.height - 12.dp.toPx()))
            drawCircle(Palette.Text, 3.dp.toPx(), Offset(cx, size.height - 12.dp.toPx()))
        }
        Text("AT THE HOUSE · grid", color = Palette.Muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp, modifier = Modifier.align(Alignment.TopStart).padding(start = 18.dp, top = 52.dp))
        Text("DASHBOARD · newest sample", color = Palette.Muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp, modifier = Modifier.align(Alignment.TopStart).padding(start = 18.dp, top = 112.dp))
    }
    Text(
        "Swipe across the lanes to scrub, or tap a time. Green = grid on, red = grid off. Gold flags mark logged moments.",
        color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp).clearAndSetSemantics { },
    )
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        moments.forEach { m ->
            Chip(
                (if (m.id in logged) "⚑ " else "") + m.time, m.id == cur.key, Modifier.widthIn(min = 68.dp),
                "${m.time}, ${m.label}${if (m.id in logged) ", flagged" else ""}",
            ) { onSelect(m.id) }
        }
    }
    GhostButton(
        if (loggedHere) "Flagged · ${cur.time} logged" else "Log ${cur.time} reading", Modifier.fillMaxWidth().padding(top = 6.dp),
        icon = IconKind.Notebook, minHeight = MissionCtaHeight, onClick = onLog,
    )
    LogRefusalNote()
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StateFace(
            "At the house", "kit_meter", "Grid ${if (cur.localGrid) "on" else "off"}", "Inverter ${cur.inverter} · solar ${kw(cur.pvW)}",
            if (cur.localGrid) Palette.Good else Palette.Coral, Modifier.weight(1f).fillMaxHeight(),
        )
        StateFace(
            "Dashboard shows", "kit_gateway", if (cur.feedGrid) "Online" else "Offline",
            "Sample stamped ${cur.feedTime}",
            if (cur.feedGrid) Palette.Good else Palette.Coral, Modifier.weight(1f).fillMaxHeight(),
        )
    }
    Spacer(Modifier.height(6.dp))
    Pill("NOW ${cur.time} · SAMPLE AGE ${if (cur.feedAgeMin > 0) age(cur.feedAgeMin).uppercase(Locale.US) else "UNDER 1 MIN"}", Palette.Steel)
}

@Composable
private fun StateFace(title: String, art: String, value: String, detail: String, color: Color, modifier: Modifier) {
    val id = drawableId(art)
    Column(
        modifier.panel(Radius.Medium, fill = Palette.CardHi).padding(10.dp).clearAndSetSemantics { contentDescription = "$title: $value. $detail" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (id != 0) Image(painterResource(id), null, Modifier.size(48.dp), contentScale = ContentScale.Fit)
        Text(title, color = Palette.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(value, color = color, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium, fontFamily = SolarFonts.Mono)
        Text(detail, color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp, textAlign = TextAlign.Center)
    }
}

// ---- Flow compare (C18) ----------------------------------------------------------------------------

private fun flowShort(w: Int) = when {
    w > 0 -> "export ${kw(w)}"
    w < 0 -> "import ${kw(-w)}"
    else -> "0 kW"
}

private fun sameWay(a: Int, b: Int) = (a > 0) == (b > 0) && (a < 0) == (b < 0)

@Composable
private fun FlowBench(case: CaseDef, f: FieldDef, state: MissionState, onSelect: (String) -> Unit) {
    val cur = Field.current(case, state) ?: return
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StateFace(
            "Dashboard grid", "kit_gateway", flowShort(cur.dashGridW).replaceFirstChar { it.uppercase() },
            if (cur.dashGridW >= 0) "→ to the grid" else "← from the grid", Palette.Caution, Modifier.weight(1f).fillMaxHeight(),
        )
        StateFace(
            "Local meter", "kit_meter", flowShort(cur.gridW).replaceFirstChar { it.uppercase() },
            if (cur.gridW >= 0) "→ to the grid" else "← from the grid", Palette.Good, Modifier.weight(1f).fillMaxHeight(),
        )
    }
    Text(
        "Solar ${kw(cur.pvW)} · house ${kw(cur.houseW)} · ${if (sameWay(cur.gridW, cur.dashGridW)) "same direction" else "opposite directions"}",
        color = if (sameWay(cur.gridW, cur.dashGridW)) Palette.Good else Palette.Caution,
        fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp),
    )
    Spacer(Modifier.height(8.dp))
    Text("MODELLED OPERATING POINT", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
    Column(Modifier.fillMaxWidth().padding(top = 4.dp).selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        f.levels.forEach { l ->
            Chip("${l.label} · house ${kw(l.loadW)}", l.id == cur.key, Modifier.fillMaxWidth(), "${l.label}, modelled house load ${l.loadW} watts") { onSelect(l.id) }
        }
    }
}

// ---- Inspection frame (C02) ------------------------------------------------------------------------

/** Roof array outline in the partial-shade artwork, normalised: top-left, top-right, bottom-right, bottom-left. */
private val ROOF_TL = Offset(0.23f, 0.17f)
private val ROOF_TR = Offset(0.53f, 0.08f)
private val ROOF_BR = Offset(0.43f, 0.275f)
private val ROOF_BL = Offset(0.08f, 0.35f)
internal val FrameCyan = Color(0xFF5FD8EE)

/** Point at (u along the array, v down it) inside the roof outline, in normalised art coordinates. */
private fun roofAt(u: Float, v: Float): Offset {
    val top = ROOF_TL + (ROOF_TR - ROOF_TL) * u
    val bottom = ROOF_BL + (ROOF_BR - ROOF_BL) * u
    return top + (bottom - top) * v
}

/** Inverse of [roofAt] by a few Newton steps; returns (u, v), which lie in 0..1 when the point is on the array. */
internal fun roofUv(p: Offset): Offset {
    var u = 0.5f; var v = 0.5f
    repeat(8) {
        val f = roofAt(u, v) - p
        val du = (ROOF_TR - ROOF_TL) * (1 - v) + (ROOF_BR - ROOF_BL) * v
        val dv = (ROOF_BL - ROOF_TL) * (1 - u) + (ROOF_BR - ROOF_TR) * u
        val det = du.x * dv.y - du.y * dv.x
        if (kotlin.math.abs(det) < 1e-6f) return Offset(u, v)
        u -= (f.x * dv.y - f.y * dv.x) / det
        v -= (du.x * f.y - du.y * f.x) / det
    }
    return Offset(u, v)
}

/** The panel group under a normalised art point, or null when the point is off the array. */
internal fun zoneAt(zones: List<FieldZone>, p: Offset): FieldZone? {
    val uv = roofUv(p)
    if (uv.x !in 0f..1f || uv.y !in 0f..1f) return null
    return zones.firstOrNull { uv.x >= it.u0 && uv.x <= it.u1 && uv.y >= it.v0 && uv.y <= it.v1 }
}

private fun zoneCenter(z: FieldZone) = roofAt((z.u0 + z.u1) / 2f, (z.v0 + z.v1) / 2f)

/**
 * The roof art with a genuinely draggable inspection frame. Dragging (or tapping the roof) reads the panel group under the
 * frame at once; the 48 dp group buttons below select the same groups without a gesture. Only the selected group is
 * dispatched (and saved); the frame's in-between drag position is visual and snaps to the group's centre on release.
 */
@Composable
private fun FrameBench(case: CaseDef, f: FieldDef, state: MissionState, onSelect: (String) -> Unit) {
    val cur = Field.current(case, state) ?: return
    val zone = f.zones.firstOrNull { it.id == cur.key } ?: return
    val shadeCoverage = if (zone.shaded) "Tree shadow present" else "Full sun"
    val hasInput = zone.input.isNotBlank()
    val artId = sceneDrawableId(case.scene)
    var drag by remember { mutableStateOf<Offset?>(null) }
    // The gesture keeps running across zone changes, so it reads the latest selection and callback instead of restarting.
    val selected by rememberUpdatedState(zone)
    val select by rememberUpdatedState(onSelect)
    val offArray = drag?.let { zoneAt(f.zones, it) == null } == true
    if (artId != 0) {
        val painter = painterResource(artId)
        val aspect = painter.intrinsicSize.let { if (it.width > 0 && it.height > 0) it.width / it.height else 1.5f }
        val pos = drag ?: zoneCenter(zone)
        val shape = RoundedCornerShape(Radius.Medium)
        Box(
            Modifier.fillMaxWidth().aspectRatio(aspect).clip(shape).border(1.dp, Palette.Line, shape)
                .pointerInput(f.zones) {
                    detectTapGestures { t ->
                        val p = Offset(t.x / size.width, t.y / size.height)
                        zoneAt(f.zones, p)?.let { select(it.id) }
                    }
                }
                .pointerInput(f.zones) {
                    detectDragGestures(
                        onDragStart = { start ->
                            val c = zoneCenter(selected)
                            val near = kotlin.math.abs(start.x - c.x * size.width) < 64.dp.toPx() && kotlin.math.abs(start.y - c.y * size.height) < 64.dp.toPx()
                            drag = if (near) c else Offset(start.x / size.width, start.y / size.height)
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            val d = (drag ?: zoneCenter(selected)) + Offset(amount.x / size.width, amount.y / size.height)
                            val next = Offset(d.x.coerceIn(0f, 1f), d.y.coerceIn(0f, 1f))
                            drag = next
                            zoneAt(f.zones, next)?.let { z -> if (z.id != selected.id) select(z.id) }
                        },
                        onDragEnd = { drag = null },
                        onDragCancel = { drag = null },
                    )
                }
                .semantics(mergeDescendants = true) {
                    contentDescription = "Roof with inspection frame on the ${zone.label.lowercase(Locale.US)} panel group. " +
                        "Drag the frame or tap a panel group to view its shade coverage. Group buttons below do the same."
                    customActions = f.zones.filter { it.id != zone.id }.map { z ->
                        CustomAccessibilityAction("Move frame to ${z.label.lowercase(Locale.US)}") { onSelect(z.id); true }
                    }
                },
        ) {
            Image(painter, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width; val h = size.height
                fun px(o: Offset) = Offset(o.x * w, o.y * h)
                // Group outlines inside the array, and the tree's shadow where the model shades the panels.
                f.zones.forEach { z ->
                    val a = px(roofAt(z.u0, z.v0)); val b = px(roofAt(z.u1, z.v0)); val c = px(roofAt(z.u1, z.v1)); val d = px(roofAt(z.u0, z.v1))
                    val path = Path().apply { moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); lineTo(d.x, d.y); close() }
                    if (z.shaded) drawPath(path, Color(0xFF0B1220).copy(alpha = 0.28f))
                    drawPath(path, Palette.Gold.copy(alpha = if (z.id == zone.id) 0.95f else 0.45f), style = Stroke(width = (if (z.id == zone.id) 2.5f else 1.2f).dp.toPx()))
                }
                // The frame: a cyan viewfinder with corner ticks, centred on the finger or the selected group.
                val c = px(pos)
                val fw = 64.dp.toPx(); val fh = 46.dp.toPx()
                val tl = Offset(c.x - fw / 2, c.y - fh / 2)
                drawRect(Color(0xFF0B1220).copy(alpha = 0.25f), topLeft = tl, size = Size(fw, fh))
                drawRect(if (offArray) Palette.Coral else FrameCyan, topLeft = tl, size = Size(fw, fh), style = Stroke(width = 3.dp.toPx()))
                val t = 10.dp.toPx()
                listOf(tl, Offset(tl.x + fw, tl.y), Offset(tl.x, tl.y + fh), Offset(tl.x + fw, tl.y + fh)).forEach { k ->
                    val sx = if (k.x > c.x) -t else t; val sy = if (k.y > c.y) -t else t
                    drawLine(Palette.Text, k, Offset(k.x + sx, k.y), strokeWidth = 3.dp.toPx())
                    drawLine(Palette.Text, k, Offset(k.x, k.y + sy), strokeWidth = 3.dp.toPx())
                }
                drawCircle(Palette.Text, radius = 2.dp.toPx(), center = c)
            }
            Text(
                if (offArray) "Off the array" else zone.label, color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp)
                    .background(Palette.NavyDeep.copy(alpha = 0.85f), RoundedCornerShape(Radius.Small)).padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        Text(
            "Drag the frame across the roof, or tap a group below.", color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp,
            modifier = Modifier.padding(top = 4.dp).clearAndSetSemantics { },
        )
    }
    Spacer(Modifier.height(8.dp))
    Text("PANEL GROUPS", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.semantics { heading() })
    val big = LocalDensity.current.fontScale >= 1.3f
    Column(Modifier.fillMaxWidth().padding(top = 4.dp).selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Two per row on a phone at normal text; one per row at large text so labels never truncate.
        f.zones.chunked(if (big) 1 else 2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { z ->
                    val description = if (z.input.isBlank()) "${z.label} panel group" else "${z.label} panel group, ${z.input}"
                    Chip(z.label, z.id == zone.id, Modifier.weight(1f), description) { onSelect(z.id) }
                }
                if (row.size == 1 && !big) Spacer(Modifier.weight(1f))
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Text("Visible shade coverage: $shadeCoverage", color = Palette.Text, fontSize = 13.sp)
    val source = if (hasInput) "Inverter ${zone.input}" else "${zone.label} panel group"
    val desc = "$source, ${cur.panels} panels, ${cur.pvW} watts, ${cur.perPanelW} watts per panel. " +
        "Ambient light ${cur.lightWm2} watts per square metre, the same for every reading."
    if (hasInput) {
        Text(
            "${zone.input} · ${cur.panels} panels · ${cur.pvW} W", color = Palette.Gold, fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 4.dp).clearAndSetSemantics { },
        )
    }
    val readings = buildList {
        add(Triple("AMBIENT LIGHT", "${cur.lightWm2} W/m²", Palette.Text))
        if (!hasInput) add(Triple("GROUP OUTPUT", "${cur.pvW} W", Palette.Gold))
        add(Triple("PER PANEL", "${cur.perPanelW} W", Palette.Gold))
    }
    ReadoutRow(desc, big, *readings.toTypedArray())
    Text(
        if (hasInput) "Power readings come from the inverter. Ambient light stays the same across inputs."
        else "Ambient light stays the same across panel groups.",
        color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp),
    )
}

/** Three big values side by side; stacked at large text so nothing truncates. One spoken summary for TalkBack. */
@Composable
internal fun ReadoutRow(desc: String, big: Boolean, vararg cells: Triple<String, String, Color>) {
    val m = Modifier.fillMaxWidth().panel(Radius.Medium, fill = Palette.CardHi).padding(12.dp).clearAndSetSemantics { contentDescription = desc }
    if (big) Column(m, verticalArrangement = Arrangement.spacedBy(6.dp)) { cells.forEach { (l, v, c) -> BigValue(l, v, c, Modifier) } }
    // Four cells don't fit one row on a phone: two rows of two.
    else if (cells.size > 3) Column(m, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        cells.toList().chunked(2).forEach { pair -> Row { pair.forEach { (l, v, c) -> BigValue(l, v, c, Modifier.weight(1f)) } } }
    }
    else Row(m, verticalAlignment = Alignment.CenterVertically) { cells.forEach { (l, v, c) -> BigValue(l, v, c, Modifier.weight(1f)) } }
}

// ---- Controlled trials (C12) -----------------------------------------------------------------------

/**
 * C12: two independent switches in the model, shade and battery charge path, both starting as found. The player changes one
 * at a time and logs each trial; the readout and the roof art follow the setting. Logging is right under the switches.
 */
@Composable
private fun TrialBench(case: CaseDef, f: FieldDef, state: MissionState, onLog: () -> Unit, onToggle: (String) -> Unit) {
    val cur = Field.current(case, state) ?: return
    val on = Field.setting(case, state)
    val logged = cur.key in state.fieldSamples
    ShadeScene(case, cur, 0.5f)
    Spacer(Modifier.height(8.dp))
    Text("CHANGES IN THE MODEL", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.semantics { heading() })
    Column(Modifier.padding(top = 4.dp)) {
        f.factors.forEach { fac ->
            val changed = fac.id in on
            Row(
                Modifier.fillMaxWidth().padding(vertical = 3.dp).heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(Radius.Medium))
                    .background(if (changed) Palette.NavyDeep else Palette.Card, RoundedCornerShape(Radius.Medium))
                    .border(1.dp, if (changed) Palette.Accent.copy(alpha = 0.7f) else Palette.Line, RoundedCornerShape(Radius.Medium))
                    .toggleable(value = changed, role = Role.Switch, onValueChange = { onToggle(fac.id) })
                    .semantics { contentDescription = "${fac.label} in the model"; stateDescription = if (changed) fac.onLabel else fac.offLabel }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(fac.label, color = Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (changed) fac.onLabel else fac.offLabel, color = if (changed) Palette.Gold else Palette.Muted, fontSize = 12.sp)
                }
                ToggleKnob(changed)
            }
        }
    }
    GhostButton(
        if (logged) "Logged · ${cur.label}" else "Log this trial", Modifier.fillMaxWidth().padding(top = 4.dp),
        icon = IconKind.Notebook, minHeight = MissionCtaHeight, onClick = onLog,
    )
    LogRefusalNote()
    Spacer(Modifier.height(8.dp))
    val big = LocalDensity.current.fontScale >= 1.3f
    val spare = Field.spareW(cur)
    ReadoutRow(
        "Trial: ${cur.label}. Ambient light ${cur.lightWm2} watts per square metre. Solar ${cur.pvW} watts, house ${cur.houseW} watts, spare $spare watts, battery ${Field.flow(cur.batteryW)}.",
        big,
        Triple("SOLAR", kw(cur.pvW), Palette.Gold),
        Triple("SPARE", kw(spare), Palette.Text),
        Triple("BATTERY", Field.flow(cur.batteryW).replaceFirstChar { it.uppercase() }, if (cur.batteryW > 0) Palette.Good else Palette.Coral),
    )
    Text(
        "Trial: ${cur.label}. Ambient light ${cur.lightWm2} W/m² and house load ${cur.houseW} W are the same in every trial.",
        color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp),
    )
}

// ---- Interpretation --------------------------------------------------------------------------------

/** Asked once the logged readings make a valid comparison. Each option is a 48 dp radio row; wrong picks stay marked. */
@Composable
private fun InterpretPanel(question: String, f: FieldDef, state: MissionState, onPick: (String) -> Unit) {
    // The question appears below the record button: scroll it into view and announce it so TalkBack and large-font players find it.
    val bring = remember { BringIntoViewRequester() }
    LaunchedEffect(Unit) { bring.bringIntoView() }
    Column(
        Modifier.fillMaxWidth().padding(top = 10.dp).bringIntoViewRequester(bring).panel(Radius.Large, border = Palette.Accent.copy(alpha = 0.8f)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("YOUR READING", color = Palette.Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.semantics { heading() })
        Text(question.ifBlank { "What do your readings show?" }, color = Palette.Text, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            f.interpretations.forEach { c ->
                val ruled = c.id in state.fieldWrong
                val shape = RoundedCornerShape(Radius.Medium)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape)
                        .background(Palette.Card, shape).border(1.dp, if (ruled) Palette.Coral.copy(alpha = 0.6f) else Palette.Line, shape)
                        .selectable(selected = false, role = Role.RadioButton, onClick = { onPick(c.id) })
                        .semantics { stateDescription = if (ruled) "Ruled out" else "Not chosen" }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(c.label, color = if (ruled) Palette.Muted else Palette.Text, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.weight(1f))
                    if (ruled) Text("Ruled out", color = Palette.Coral, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp).clearAndSetSemantics { })
                }
            }
        }
    }
}

// ---- Logged readings -------------------------------------------------------------------------------

/** The empty-table hint names the bench's own Log control, or the footer's "Log reading". */
internal fun emptyLogHint(kind: FieldKind): String = when {
    kind == FieldKind.TRIAL_BENCH -> "Nothing logged yet. Set the model, then tap Log this trial."
    benchHasOwnLog(kind) -> "Nothing logged yet. Set the bench, then use its log button above."
    else -> "Nothing logged yet. Set the bench, then tap Log reading."
}

@Composable
private fun LoggedTable(case: CaseDef, f: FieldDef, state: MissionState) {
    val rows = Field.samples(case, state)
    Text("LOGGED READINGS · ${rows.size} of ${Field.MAX_SAMPLES}", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
    if (rows.isEmpty()) {
        Text(emptyLogHint(f.kind), color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp))
        return
    }
    // C20 rows carry their averaging window, too long for a third of the row: stack them at every scale.
    val big = stackLoggedRows(LocalDensity.current.fontScale, f.kind)
    Column(Modifier.fillMaxWidth().padding(top = 4.dp).panel(Radius.Medium).padding(horizontal = 12.dp, vertical = 4.dp)) {
        rows.forEachIndexed { i, r ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.LineSoft))
            val (a, b, c, tint) = when (f.kind) {
                FieldKind.LOAD_TOGGLE -> Quad(r.label, "House ${r.houseW} W", Field.flow(r.batteryW).replaceFirstChar { it.uppercase() }, if (r.batteryW < 0) Palette.Coral else Palette.Good)
                FieldKind.TIME_SCRUB -> Quad(r.label, "${r.lightWm2} W/m²", "${r.pvW} W${if (r.low) " · low" else ""}", if (r.low) Palette.Coral else Palette.Gold)
                FieldKind.METER_COMPARE -> Quad("${r.label} · meter ${r.houseW} W", "Dashboard ${r.dashboardW} W", "Gap ${signed(r.offsetW)} · ${SimView.scaleText(r.ratioPercent)}", if (r.offsetW != 0) Palette.Caution else Palette.Good)
                FieldKind.CLIP_CURVE -> Quad(r.label, "${r.lightWm2} W/m² · could ${r.expectedPvW} W", "${r.pvW} W", Palette.Gold)
                FieldKind.INPUT_COMPARE -> Quad(
                    r.label, "${r.lightWm2} W/m²", f.stringLabels.zip(r.stringW).joinToString(" · ") { (n, w) -> "$n $w W" },
                    if (r.stringW.any { it == 0 }) Palette.Coral else Palette.Gold,
                )
                FieldKind.VOLTAGE_TRACE -> Quad(
                    r.label, voltageRowDetail(r.lightWm2, r.preTripW, r.meterV, r.inverterV), "${r.pvW} W${outputWords(f.kind, r.preTripW).rowSuffix}", if (r.pvW == 0) Palette.Coral else Palette.Gold,
                )
                FieldKind.START_LOG -> Quad(
                    "${r.label} · ${r.weather}", "${r.lightWm2} W/m² · ${if (r.isoKohm > 0) "insulation ${r.isoKohm} kΩ" else "no start check yet"}", "${r.pvW} W", if (r.pvW == 0) Palette.Coral else Palette.Gold,
                )
                FieldKind.TRIAL_BENCH -> Quad(
                    r.label, "Solar ${r.pvW} W · spare ${Field.spareW(r)} W", Field.flow(r.batteryW).replaceFirstChar { it.uppercase() },
                    if (r.batteryW > 0) Palette.Good else Palette.Coral,
                )
                FieldKind.DAYLIGHT_DIAL -> Quad(
                    "${r.time} · ${r.lightWm2} W/m²", "Solar ${r.pvW} W", Field.flow(r.batteryW).replaceFirstChar { it.uppercase() },
                    if (r.lightWm2 <= Field.DARK_WM2) Palette.Steel else Palette.Gold,
                )
                FieldKind.PATH_TRACE -> Quad(r.label, r.linkState, if (r.linkOk) "OK" else "OPEN", if (r.linkOk) Palette.Good else Palette.Coral)
                FieldKind.REQUEST_STEPS -> Quad(
                    r.label, if (r.logId.isBlank()) "No log line chosen" else "${r.logTime} ${r.logCode}",
                    when { r.logId.isBlank() -> "Unpaired"; !r.holdLogged -> "Not a hold"; r.matched -> "Same moment" else -> "Other moment" },
                    if (r.matched && r.holdLogged) Palette.Good else Palette.Caution,
                )
                FieldKind.REFERENCE_LOAD -> Quad(
                    "${r.label} · meter ${r.houseW} W", "Dashboard ${r.dashboardW} W · ${r.feedTime}", "Gap ${signed(r.offsetW)}",
                    if (r.offsetW != 0) Palette.Caution else Palette.Good,
                )
                FieldKind.PROFILE_MAT -> Quad(
                    r.label, "${r.commissionedProfile} vs ${r.loadedProfile}", if (r.exportObserved) "Export ${r.exportW} W" else "No export check",
                    if (r.cardsOk && r.exportObserved) Palette.Good else Palette.Caution,
                )
                FieldKind.TEMP_LOG -> Quad(
                    "${r.time} · battery ${r.battC} °C", "Outdoor ${r.ambC} °C",
                    if (r.permitted) "Charging ${r.batteryW} W" else "Withheld · ${r.batteryW} W", if (r.permitted) Palette.Good else Palette.Coral,
                )
                FieldKind.CHARGE_TRACE -> Quad(
                    r.label, "A ${r.aW} W · B ${r.bW} W", "of ${r.surplusW} W spare", Palette.Gold,
                )
                FieldKind.GRID_PROBE -> if (r.port == Field.PORT_FEED) Quad(
                    r.label, if (r.localGrid) "Supply present" else "Supply unavailable", "${r.lightWm2} W/m²",
                    if (r.localGrid) Palette.Good else Palette.Caution,
                ) else Quad(
                    r.label, r.inverter, "${r.pvW} W delivered · ${r.exportW} W export",
                    if (r.localGrid) Palette.Good else Palette.Caution,
                )
                FieldKind.ENERGY_LEDGER -> Quad(
                    r.label, Field.kwhText(r.energyWh), if (r.fullWindow) "Whole evening" else "Partial range",
                    if (r.fullWindow && r.reconciled) Palette.Good else Palette.Gold,
                )
                FieldKind.CHRONOLOGY -> {
                    val n = r.placed.count { it.isNotBlank() }
                    val times = r.placed.filter { it.isNotBlank() }.joinToString(" → ") { id -> f.events.first { e -> e.id == id }.time }
                    Quad(
                        r.label, times.ifBlank { "Empty" },
                        when { r.matched -> "In order"; n < r.placed.size -> "Incomplete"; else -> "Out of order" }, if (r.matched) Palette.Good else Palette.Caution,
                    )
                }
                FieldKind.CONTROLLER_ANALYZER -> Quad(
                    r.label, "${r.battC} °C · permission ${if (r.permitted) "active" else "withheld"}",
                    if (r.recorded) "${r.batteryW} W of ${r.surplusW} W" else "Log entry",
                    if (r.permitted) Palette.Good else Palette.Coral,
                )
                FieldKind.SHADE_FRAME -> Quad("${r.label} · ${r.panels} panels", "${r.lightWm2} W/m² · ${r.pvW} W", "${r.perPanelW} W/panel", Palette.Gold)
                FieldKind.RECOVERY_TIMELINE -> Quad(
                    r.label, "House grid ${if (r.localGrid) "on" else "off"}",
                    "Dash ${r.feedTime}: ${if (r.feedGrid) "online" else "offline"}${if (r.feedAgeMin > 0) " · ${com.solarfaultdetective.game.core.engine.SimView.age(r.feedAgeMin)} old" else ""}", if (r.localGrid != r.feedGrid) Palette.Caution else Palette.Good,
                )
                FieldKind.FLOW_COMPARE -> Quad(
                    "${r.label} · meter ${flowShort(r.gridW)}", "Dashboard ${flowShort(r.dashGridW)}",
                    if (sameWay(r.gridW, r.dashGridW)) "Same way" else "Opposite", if (sameWay(r.gridW, r.dashGridW)) Palette.Good else Palette.Caution,
                )
            }
            val desc = "Reading ${i + 1}: $a, $b, $c"
            if (big) {
                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).clearAndSetSemantics { contentDescription = desc }) {
                    Text(a, color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("$b · $c", color = tint, fontSize = 13.sp, fontFamily = SolarFonts.Mono, fontWeight = FontWeight.Medium)
                }
            } else {
                Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).clearAndSetSemantics { contentDescription = desc }, verticalAlignment = Alignment.CenterVertically) {
                    Text(a, color = Palette.Text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, lineHeight = 16.sp, modifier = Modifier.weight(1.4f))
                    Text(b, color = Palette.Muted, fontSize = 12.5.sp, lineHeight = 16.sp, modifier = Modifier.weight(1f))
                    Text(c, color = tint, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, fontFamily = SolarFonts.Mono, lineHeight = 16.sp, textAlign = TextAlign.End, modifier = Modifier.weight(1.1f))
                }
            }
        }
    }
}

private data class Quad(val a: String, val b: String, val c: String, val tint: Color)

/**
 * The inverter's two string inputs over the selected day (C10): one line per string, the cursor on the selected time. A
 * recurring shadow shows as one string dropping while the other keeps following the light. Points sit at their clock time
 * on the span of every logged time, so the same time lines up on every day; a slot without a reading leaves a gap.
 */
@Composable
private fun StringTraces(labels: List<String>, daySlots: List<FieldSlot>, allTimes: List<String>, cur: Field.Sample) {
    val measurer = rememberTextMeasurer()
    fun mins(t: String) = t.substringBefore(':').toIntOrNull()?.times(60)?.plus(t.substringAfter(':').toIntOrNull() ?: 0) ?: 0
    val t0 = allTimes.minOf(::mins); val t1 = allTimes.maxOf(::mins)
    fun reading(s: FieldSlot, i: Int): Int? = if (s.stringW.size == labels.size) s.stringW[i] else null
    val top = (daySlots.maxOf { it.stringW.maxOrNull() ?: 0 } * 1.15f).coerceAtLeast(1f)
    val colors = listOf(Palette.Gold, FrameCyan)
    val summary = "String inputs on ${cur.day}. " + daySlots.joinToString(". ") { s ->
        "${s.time}: " + labels.indices.joinToString(", ") { i -> reading(s, i)?.let { "${labels[i]} $it watts" } ?: "${labels[i]} not recorded" }
    } + ". Selected ${cur.time}."
    val tick = TextStyle(color = Palette.Muted, fontSize = 11.sp, fontFamily = SolarFonts.Mono)
    val tickH = with(LocalDensity.current) { measurer.measure("00:00", tick).size.height.toDp() }
    Column(Modifier.fillMaxWidth().panel(Radius.Medium, fill = Palette.CardHi).padding(10.dp)) {
        Text("INVERTER STRING INPUTS", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            labels.forEachIndexed { i, l ->
                val w = cur.stringW.getOrNull(i)
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(colors[i % colors.size], RoundedCornerShape(50)))
                    Spacer(Modifier.width(6.dp))
                    Column {
                        Text(l, color = Palette.Muted, fontSize = 12.sp)
                        Text(w?.let { kw(it) } ?: "—", color = colors[i % colors.size], fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = SolarFonts.Mono)
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Canvas(Modifier.fillMaxWidth().height(100.dp + tickH + 6.dp).semantics { contentDescription = summary }) {
            val pad = 6.dp.toPx(); val y0 = 6.dp.toPx(); val y1 = size.height - tickH.toPx() - 6.dp.toPx()
            val span = (size.width - 2 * pad).coerceAtLeast(1f)
            fun xs(t: String) = pad + if (t1 > t0) span * (mins(t) - t0) / (t1 - t0) else span / 2
            fun ys(w: Int) = y1 - (w / top) * (y1 - y0)
            drawLine(Palette.LineSoft, Offset(pad, y1), Offset(pad + span, y1), strokeWidth = 1.dp.toPx())
            if (daySlots.any { it.time == cur.time }) drawLine(Palette.Text.copy(alpha = 0.7f), Offset(xs(cur.time), y0), Offset(xs(cur.time), y1), strokeWidth = 1.5.dp.toPx())
            labels.indices.forEach { li ->
                val c = colors[li % colors.size]
                daySlots.zipWithNext().forEach { (a, b) ->
                    val wa = reading(a, li); val wb = reading(b, li)
                    if (wa != null && wb != null) drawLine(c, Offset(xs(a.time), ys(wa)), Offset(xs(b.time), ys(wb)), strokeWidth = 3.dp.toPx())
                }
                daySlots.forEach { s -> reading(s, li)?.let { drawCircle(c, if (s.time == cur.time) 5.dp.toPx() else 3.dp.toPx(), Offset(xs(s.time), ys(it))) } }
            }
            // Time labels: measured, kept inside the canvas, and skipped where they would collide with the previous one.
            var lastRight = Float.NEGATIVE_INFINITY
            daySlots.forEach { s ->
                val t = measurer.measure(s.time, tick)
                if (t.size.width > size.width) return@forEach
                val x = (xs(s.time) - t.size.width / 2f).coerceIn(0f, size.width - t.size.width)
                if (x >= lastRight + 4.dp.toPx()) {
                    drawText(t, topLeft = Offset(x, y1 + 4.dp.toPx()))
                    lastRight = x + t.size.width
                }
            }
        }
    }
}

/** How a timeline bench names its output: C20's voltage trace says which values are 10-minute averages and which is the reading at a stop. */
internal data class OutputWords(val label: String, val spoken: String, val rowSuffix: String)
internal fun outputWords(kind: FieldKind, preTripW: Int): OutputWords = when {
    kind != FieldKind.VOLTAGE_TRACE -> OutputWords("OUTPUT", "output", "")
    preTripW > 0 -> OutputWords("AT STOP", "output at the stop", " at stop")
    else -> OutputWords("10-MIN OUTPUT", "10-minute average output", " avg")
}

/** C20 logged row: the voltages always say which 10-minute window they average, on screen and to TalkBack. */
internal fun voltageRowDetail(lightWm2: Int, preTripW: Int, meterV: Int, inverterV: Int): String =
    if (preTripW > 0) "$lightWm2 W/m² · 10-min average before the stop: $preTripW W, meter $meterV V, inverter $inverterV V"
    else "$lightWm2 W/m² · 10-min average: meter $meterV V, inverter $inverterV V"

/** C20 live readout, spoken: which window the output and voltages average. */
internal fun voltageReadoutDescription(preTripW: Int, meterV: Int, inverterV: Int, tripV: Int): String =
    (if (preTripW > 0) "10-minute average before the stop: output $preTripW watts, " else "10-minute averages: ") +
        "meter $meterV volts, inverter AC voltage $inverterV volts. Trip limit, a fixed setting: $tripV volts"

/** C20 live readout caption under the four cells. */
internal fun voltageReadoutCaption(preTripW: Int): String =
    if (preTripW > 0) "Before stop, meter and inverter: 10-minute averages before the stop." else "Meter and inverter: 10-minute averages."

/** Logged rows stack at large text, and always on the voltage trace, whose rows carry their averaging window. */
internal fun stackLoggedRows(fontScale: Float, kind: FieldKind): Boolean = fontScale >= 1.3f || kind == FieldKind.VOLTAGE_TRACE

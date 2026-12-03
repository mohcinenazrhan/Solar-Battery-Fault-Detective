package com.solarfaultdetective.game.feature.mission

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.Engine
import com.solarfaultdetective.game.core.engine.Field
import com.solarfaultdetective.game.core.engine.FieldDef
import com.solarfaultdetective.game.core.engine.FieldKind
import com.solarfaultdetective.game.core.engine.Intent
import com.solarfaultdetective.game.core.engine.MissionState
import com.solarfaultdetective.game.designsystem.SolarFonts
import com.solarfaultdetective.game.designsystem.*
import java.util.Locale

private fun kw(w: Int) = "%.1f kW".format(Locale.US, w / 1000.0)
private fun signed(w: Int) = (if (w > 0) "+" else "") + "$w W"

/** True once the bench clue is held in this run (from the bench, or from an older save's observation). */
internal fun benchDone(case: CaseDef, s: MissionState) = case.field?.let { it.clue in Engine.cluesFound(case, s) } == true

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
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
    fun act(i: Intent, t: Tone = Tone.Neutral) { acted = true; tone = t; dispatch(i) }
    SolarSheet(onDismiss = onClose) {
        SheetTitle(f.title, f.intro) { Pill(if (done) "RECORDED" else "VIRTUAL", if (done) Palette.Good else Palette.Steel) }
        when (f.kind) {
            FieldKind.LOAD_TOGGLE -> LoadBench(case, f, state) { act(Intent.FieldAdjust(it)) }
            FieldKind.TIME_SCRUB -> TimeBench(case, f, state) { act(Intent.FieldAdjust(it)) }
            FieldKind.METER_COMPARE -> MeterBench(case, f, state) { act(Intent.FieldAdjust(it)) }
            FieldKind.CLIP_CURVE -> CurveBench(case, f, state) { act(Intent.FieldAdjust(it)) }
            FieldKind.RECOVERY_TIMELINE -> TimelineBench(case, f, state) { act(Intent.FieldAdjust(it)) }
            FieldKind.FLOW_COMPARE -> FlowBench(case, f, state) { act(Intent.FieldAdjust(it)) }
        }
        Spacer(Modifier.height(10.dp))
        val current = Field.current(case, state)
        val logged = current != null && current.key in state.fieldSamples
        ActionRow(
            secondary = { m -> GhostButton(if (logged) "Logged" else "Log reading", m, icon = IconKind.Notebook, minHeight = MissionCtaHeight) { act(Intent.FieldLog) } },
            primary = { m ->
                if (done && Engine.missingRequired(case, state).isEmpty()) CtaButton("Choose diagnosis", m, minHeight = MissionCtaHeight, onClick = onDiagnose)
                else if (done) CtaButton("Back to inspecting", m, minHeight = MissionCtaHeight, onClick = onClose)
                else CtaButton(
                    "Record comparison", m, status = "${state.fieldSamples.size} readings logged", locked = state.fieldSamples.size < 2,
                    minHeight = MissionCtaHeight,
                ) { act(Intent.FieldRecord, Tone.Caution) }
            },
        )
        if (acted && state.feedback.isNotBlank()) {
            val recorded = done && state.feedback == state.fieldRecord
            FeedbackPanel(
                if (recorded) "New clue recorded" else if (tone == Tone.Caution) "Not conclusive yet" else "Bench",
                Modifier.padding(top = 10.dp),
                tone = if (recorded) Tone.Success else tone,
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
private fun BigValue(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier.padding(end = 6.dp)) {
        Text(label, color = Palette.Muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp)
        Text(value, color = color, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, fontFamily = SolarFonts.Mono)
    }
}

// ---- Day timeline (C10) ----------------------------------------------------------------------------

@Composable
private fun TimeBench(case: CaseDef, f: FieldDef, state: MissionState, onSelect: (String) -> Unit) {
    val cur = Field.current(case, state) ?: return
    val days = f.slots.map { it.day }.distinct()
    val daySlots = f.slots.filter { it.day == cur.day }
    val idx = daySlots.indexOfFirst { it.id == cur.key }.coerceAtLeast(0)
    val times = f.slots.map { it.time }.distinct().sorted()
    ShadeScene(case, cur, times.indexOf(cur.time).toFloat() / (times.size - 1).coerceAtLeast(1))
    Spacer(Modifier.height(8.dp))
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
    Row(
        Modifier.fillMaxWidth().panel(Radius.Medium, fill = Palette.CardHi).padding(12.dp)
            .clearAndSetSemantics {
                contentDescription = "${cur.label}: light ${cur.lightWm2} watts per square metre, output ${cur.pvW} watts, " +
                    "normally about ${cur.expectedPvW} at this light. ${if (cur.low) "Low for the light" else "Normal for the light"}"
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BigValue("LIGHT", "${cur.lightWm2} W/m²", Palette.Text, Modifier.weight(1f))
        BigValue("OUTPUT", kw(cur.pvW), if (cur.low) Palette.Coral else Palette.Gold, Modifier.weight(1f))
        BigValue("NORMAL HERE", "≈ ${kw(cur.expectedPvW)}", Palette.Muted, Modifier.weight(1f))
    }
    Spacer(Modifier.height(6.dp))
    Pill(if (cur.low) "LOW FOR THE LIGHT" else "NORMAL FOR THE LIGHT", if (cur.low) Palette.Coral else Palette.Good)
}

@Composable
private fun Chip(text: String, selected: Boolean, modifier: Modifier, description: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Radius.Medium)
    Box(
        modifier.heightIn(min = 48.dp).clip(shape)
            .background(if (selected) Palette.Accent else Palette.Card, shape)
            .border(1.dp, if (selected) Palette.Accent else Palette.Line, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (selected) Palette.OnAccent else Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

/**
 * The case's own scene art with the shadow line drawn over the roof array, scaled by how much output is lost at the
 * selected time, and the sun's position across the day. Anchors are normalised to the artwork (see ARTWORK.md).
 */
@Composable
private fun ShadeScene(case: CaseDef, cur: Field.Sample, dayFraction: Float) {
    val artId = sceneDrawableId(case.scene)
    val desc = "${cur.label}. ${if (cur.shade > 0.05f) "A shadow covers about ${Math.round(cur.shade * 100)} percent of the array's output" else "The array is in full light"}."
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
            if (cur.shade > 0.02f) {
                // The band deepens up the lower panels and widens with the loss, sweeping with the sun.
                val depth = (0.25f + cur.shade).coerceAtMost(0.95f)
                val width = (0.3f + cur.shade).coerceAtMost(1f)
                val start = (dayFraction * (1f - width)).coerceIn(0f, 1f - width)
                val band = Path().apply {
                    val a = at(start, 1f - depth); val b = at(start + width, 1f - depth); val c = at(start + width, 1f); val d = at(start, 1f)
                    moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); lineTo(d.x, d.y); close()
                }
                drawPath(band, Color(0xFF0B1220).copy(alpha = 0.35f + 0.4f * cur.shade))
            }
            // Sun across the sky, left (morning) to right (afternoon).
            val sun = Offset(w * (0.6f + 0.35f * dayFraction), h * (0.16f - 0.08f * (1f - kotlin.math.abs(dayFraction * 2f - 1f))))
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
        "Gap now: ${signed(cur.offsetW)} (dashboard minus meter)", color = if (cur.offsetW != 0) Palette.Caution else Palette.Good,
        fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp),
    )
    Spacer(Modifier.height(8.dp))
    Text("MODELLED HOUSE LOAD", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
    Column(Modifier.fillMaxWidth().padding(top = 4.dp).selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        f.levels.forEach { l ->
            Chip("${l.label} · ${kw(l.loadW)}", l.id == cur.key, Modifier.fillMaxWidth(), "${l.label}, modelled load ${l.loadW} watts") { onSelect(l.id) }
        }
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
    val samples = slots.mapNotNull { Field.sampleAt(case, it.id) }
    val idx = slots.indexOfFirst { it.id == cur.key }.coerceAtLeast(0)
    CurveChart(samples, idx, cur.ratingW)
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
    Row(
        Modifier.fillMaxWidth().panel(Radius.Medium, fill = Palette.CardHi).padding(12.dp)
            .clearAndSetSemantics {
                contentDescription = "${cur.label}: light ${cur.lightWm2} watts per square metre, the light could give about ${cur.expectedPvW} watts, " +
                    "output ${cur.pvW} watts. ${if (cur.atRating) "Held at the ${cur.ratingW} watt rating" else "Below the rating, following the light"}"
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BigValue("LIGHT", "${cur.lightWm2} W/m²", Palette.Text, Modifier.weight(1f))
        BigValue("COULD GIVE", "≈ ${kw(cur.expectedPvW)}", Palette.Muted, Modifier.weight(1f))
        BigValue("OUTPUT", kw(cur.pvW), if (cur.atRating) Palette.Caution else Palette.Gold, Modifier.weight(1f))
    }
    Spacer(Modifier.height(6.dp))
    Pill(if (cur.atRating) "HELD AT ${kw(cur.ratingW).uppercase(Locale.US)} RATING" else "BELOW RATING · FOLLOWS LIGHT", if (cur.atRating) Palette.Caution else Palette.Good)
}

/** Output (solid gold) against what the light could give (dashed), with the inverter rating line and the selected time. */
@Composable
private fun CurveChart(samples: List<Field.Sample>, selected: Int, ratingW: Int) {
    if (samples.isEmpty()) return
    val top = (samples.maxOf { maxOf(it.expectedPvW, it.pvW) }.coerceAtLeast(ratingW) * 1.1f).coerceAtLeast(1f)
    Box(
        Modifier.fillMaxWidth().height(150.dp).panel(Radius.Medium, fill = Palette.NavyDeep).padding(10.dp)
            .clearAndSetSemantics { contentDescription = "Output curve chart. Output flattens at the ${ratingW} watt rating around midday while the light could give more." },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            fun x(i: Int) = if (samples.size < 2) w / 2 else w * i / (samples.size - 1)
            fun y(v: Int) = h - h * v / top
            val ry = y(ratingW)
            drawLine(Palette.Caution.copy(alpha = 0.8f), Offset(0f, ry), Offset(w, ry), strokeWidth = 1.5.dp.toPx(),
                pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
            val avail = Path().apply { samples.forEachIndexed { i, s -> if (i == 0) moveTo(x(i), y(s.expectedPvW)) else lineTo(x(i), y(s.expectedPvW)) } }
            drawPath(avail, Palette.Muted, style = Stroke(width = 2.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6f, 6f))))
            val out = Path().apply { samples.forEachIndexed { i, s -> if (i == 0) moveTo(x(i), y(s.pvW)) else lineTo(x(i), y(s.pvW)) } }
            drawPath(out, Palette.Gold, style = Stroke(width = 3.dp.toPx()))
            samples.forEachIndexed { i, s -> drawCircle(if (s.atRating) Palette.Caution else Palette.Gold, radius = 4.dp.toPx(), center = Offset(x(i), y(s.pvW))) }
            val sx = x(selected.coerceIn(0, samples.lastIndex))
            drawLine(Palette.Text.copy(alpha = 0.6f), Offset(sx, 0f), Offset(sx, h), strokeWidth = 1.dp.toPx())
        }
        Text("Rating ${kw(ratingW)}", color = Palette.Caution, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.TopEnd))
        Text("— output   - - light could give", color = Palette.Muted, fontSize = 11.sp, modifier = Modifier.align(Alignment.BottomStart))
    }
}

// ---- Recovery timeline (C17) -----------------------------------------------------------------------

@Composable
private fun TimelineBench(case: CaseDef, f: FieldDef, state: MissionState, onSelect: (String) -> Unit) {
    val cur = Field.current(case, state) ?: return
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        f.moments.forEach { m ->
            Chip("${m.time} · ${m.label}", m.id == cur.key, Modifier.fillMaxWidth(), "${m.time}, ${m.label}") { onSelect(m.id) }
        }
    }
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StateFace(
            "At the house", "kit_meter", "Grid ${if (cur.localGrid) "on" else "off"}", "Inverter ${cur.inverter} · solar ${kw(cur.pvW)}",
            if (cur.localGrid) Palette.Good else Palette.Coral, Modifier.weight(1f).fillMaxHeight(),
        )
        StateFace(
            "Dashboard shows", "kit_gateway", if (cur.feedGrid) "Online" else "Offline",
            "Sample ${cur.feedTime}${if (cur.feedAgeMin > 0) " · ${com.solarfaultdetective.game.core.engine.SimView.age(cur.feedAgeMin)} old" else " · fresh"}",
            if (cur.feedGrid) Palette.Good else Palette.Coral, Modifier.weight(1f).fillMaxHeight(),
        )
    }
    val agree = cur.localGrid == cur.feedGrid
    Spacer(Modifier.height(6.dp))
    Pill(if (agree) "HOUSE AND DASHBOARD AGREE" else "DASHBOARD BEHIND THE HOUSE", if (agree) Palette.Good else Palette.Caution)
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

// ---- Logged readings -------------------------------------------------------------------------------

@Composable
private fun LoggedTable(case: CaseDef, f: FieldDef, state: MissionState) {
    val rows = Field.samples(case, state)
    Text("LOGGED READINGS · ${rows.size} of ${Field.MAX_SAMPLES}", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
    if (rows.isEmpty()) {
        Text("Nothing logged yet. Set the model, then tap Log reading.", color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp))
        return
    }
    val big = LocalDensity.current.fontScale > 1.3f
    Column(Modifier.fillMaxWidth().padding(top = 4.dp).panel(Radius.Medium).padding(horizontal = 12.dp, vertical = 4.dp)) {
        rows.forEachIndexed { i, r ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.LineSoft))
            val (a, b, c, tint) = when (f.kind) {
                FieldKind.LOAD_TOGGLE -> Quad(r.label, "House ${r.houseW} W", Field.flow(r.batteryW).replaceFirstChar { it.uppercase() }, if (r.batteryW < 0) Palette.Coral else Palette.Good)
                FieldKind.TIME_SCRUB -> Quad(r.label, "${r.lightWm2} W/m²", "${r.pvW} W${if (r.low) " · low" else ""}", if (r.low) Palette.Coral else Palette.Gold)
                FieldKind.METER_COMPARE -> Quad("${r.label} · meter ${r.houseW} W", "Dashboard ${r.dashboardW} W", "Gap ${signed(r.offsetW)}", if (r.offsetW != 0) Palette.Caution else Palette.Good)
                FieldKind.CLIP_CURVE -> Quad(r.label, "${r.lightWm2} W/m² · could ${r.expectedPvW} W", "${r.pvW} W${if (r.atRating) " · at rating" else ""}", if (r.atRating) Palette.Caution else Palette.Gold)
                FieldKind.RECOVERY_TIMELINE -> Quad(
                    r.label, "House grid ${if (r.localGrid) "on" else "off"}",
                    "Dash ${r.feedTime}: ${if (r.feedGrid) "online" else "offline"}", if (r.localGrid != r.feedGrid) Palette.Caution else Palette.Good,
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

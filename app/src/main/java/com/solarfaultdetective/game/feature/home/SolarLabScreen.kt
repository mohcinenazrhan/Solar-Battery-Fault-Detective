@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.solarfaultdetective.game.feature.home

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.core.engine.Lab
import com.solarfaultdetective.game.core.engine.LabFlow
import com.solarfaultdetective.game.core.engine.LabLoad
import com.solarfaultdetective.game.core.engine.LabNode
import com.solarfaultdetective.game.core.engine.LabPreset
import com.solarfaultdetective.game.core.engine.LabReading
import com.solarfaultdetective.game.core.engine.LabState
import com.solarfaultdetective.game.core.engine.LabSun
import com.solarfaultdetective.game.core.engine.LabTemp
import com.solarfaultdetective.game.core.engine.SimView
import com.solarfaultdetective.game.designsystem.SolarFonts
import com.solarfaultdetective.game.designsystem.*
import java.util.Locale

internal fun w(watts: Int) = String.format(Locale.US, "%,d W", watts)
internal fun wh(value: Double) = if (value >= 1000) String.format(Locale.US, "%.1f kWh", value / 1000) else String.format(Locale.US, "%,d Wh", value.toInt())
internal fun clock(min: Int) = if (min < 60) "$min min" else "${min / 60} h" + if (min % 60 == 0) "" else " ${min % 60} min"
internal fun stepLabel(min: Int) = if (min % 60 == 0) "${min / 60} h" else "$min min"

internal fun LabNode.art() = when (this) {
    LabNode.SOLAR -> "kit_pv_array"
    LabNode.BATTERY -> "kit_battery"
    LabNode.GRID -> "kit_grid"
    LabNode.HOUSE -> "diag_house_load"
}

internal fun LabNode.tint(): Color = when (this) {
    LabNode.SOLAR -> Palette.Gold
    LabNode.BATTERY -> Palette.BatteryGreen
    LabNode.GRID -> Palette.GridCoral
    LabNode.HOUSE -> Palette.SolarBlue
}

/**
 * Solar Lab: an unscored, virtual-only sandbox. Lab state lives in one saveable string (rotation and process recreation keep
 * it); it never reaches the callout snapshots, score, XP, badges or the daily job. Readouts come from [Lab], which reuses the
 * callouts' pure simulation model.
 */
@Composable
fun SolarLabScreen(scroll: ScrollState, onOpenPro: () -> Unit, onBack: () -> Unit) {
    var raw by rememberSaveable { mutableStateOf(Lab.encode(LabState())) }
    // Which sheet is open survives rotation; swipe, scrim, Done and system Back all close it.
    var sheet by rememberSaveable { mutableStateOf(LabSheet.NONE) }
    val s = Lab.decode(raw)
    val update: (LabState) -> Unit = { raw = Lab.encode(it) }
    val r = Lab.read(s)

    LabWorkspace(
        title = "Solar Lab",
        status = "${clock(s.minutes)} · Battery ${SimView.pct(s.soc)} · ${r.inverter}",
        statusColor = if (r.unservedW > 0) Palette.Caution else HomePalette.BrassLight,
        onBack = onBack,
        scroll = scroll,
        dock = {
            DockFeedback(stepFeedback(s), if (s.lastStepFromSoc >= 0) Palette.Text else Palette.Muted)
            DockActions(
                first = { m -> GhostButton("Inputs", m, minHeight = DockHeight) { sheet = LabSheet.INPUTS } },
                second = { m -> GhostButton("Reset", m, minHeight = DockHeight) { update(Lab.reset(s)) } },
                primary = { m ->
                    CtaButton("Step +${stepLabel(s.stepMinutes)}", m, status = "Advance virtual time by ${stepLabel(s.stepMinutes)}", minHeight = DockHeight) {
                        update(Lab.step(s))
                    }
                },
            )
        },
    ) {
        Board(s, r)
        GhostButton("Energy balance and run totals", Modifier.fillMaxWidth(), icon = IconKind.List, minHeight = DockHeight) { sheet = LabSheet.DETAILS }
        SolarLabProCard(onOpenPro)
        SimulationNote(
            "Unscored practice: nothing here changes your cases, score, XP or daily run. Every value is simulated for a fictional " +
                "house; the lab does not describe how to work on real equipment.",
            Modifier.fillMaxWidth(),
        )
    }

    when (sheet) {
        LabSheet.INPUTS -> SolarSheet({ sheet = LabSheet.NONE }) {
            SheetTitle("Inputs", "Virtual conditions apply from now on; the charge carries over.")
            OptionRow("Time per step", Lab.STEP_CHOICES, s.stepMinutes, label = { stepLabel(it) }) { update(s.copy(stepMinutes = it)) }
            SheetGroup("Presets") { Presets(s) { update(it); sheet = LabSheet.NONE } }
            SheetGroup("Conditions") { Conditions(s, update) }
            SheetDone { sheet = LabSheet.NONE }
        }
        LabSheet.DETAILS -> SolarSheet({ sheet = LabSheet.NONE }) {
            SheetTitle("Readings", "Now · ${clock(s.minutes)}")
            Details(s, r)
            SheetDone { sheet = LabSheet.NONE }
        }
        else -> Unit
    }
}

/** Sheets shared by both labs; stored by name so the open sheet survives rotation and process recreation. */
internal enum class LabSheet { NONE, INPUTS, DETAILS, BOARDS, BLOCK }

internal fun stepFeedback(s: LabState): String {
    if (s.lastStepFromSoc < 0) return "Step adds ${stepLabel(s.stepMinutes)} of virtual time. Reset returns to ${s.startSoc}% at 0 min."
    val delta = s.soc - s.lastStepFromSoc
    val verb = when {
        delta > 0.0 -> "charged"
        delta < 0.0 -> "drained"
        else -> "held"
    }
    val end = if (s.soc >= 100.0 && delta > 0) ", now full" else if (s.soc <= 0.0 && delta < 0) ", now empty" else ""
    return "+${stepLabel(s.lastStepMinutes)} → ${clock(s.minutes)}: battery $verb ${SimView.pct(s.lastStepFromSoc)} → ${SimView.pct(s.soc)}$end."
}

@Composable
internal fun LabSection(text: String) {
    Text(
        text.uppercase(Locale.US), color = HomePalette.BrassLight, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold,
        letterSpacing = 1.2.sp, modifier = Modifier.padding(top = 2.dp).semantics { heading() },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Presets(s: LabState, update: (LabState) -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LabPreset.entries.forEach { p ->
            val shape = RoundedCornerShape(Radius.Medium)
            Column(
                Modifier.heightIn(min = 48.dp).clip(shape).background(HomePalette.Card, shape).border(1.dp, HomePalette.Line, shape)
                    .clickable(role = Role.Button, onClickLabel = "Load preset ${p.label}") { update(Lab.preset(p, s.stepMinutes)) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(p.label, color = Palette.Text, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(p.detail, color = Palette.Muted, fontSize = 11.sp, lineHeight = 14.sp)
            }
        }
    }
}

/**
 * The workspace: battery gauge with inverter and battery state, four node readouts, the live energy paths and a plain
 * explanation. Readouts are unbordered fills inside the one card; balance, event and totals live in the Readings sheet.
 */
@Composable
private fun Board(s: LabState, r: LabReading) {
    Column(
        Modifier.fillMaxWidth().panel(Radius.Large, HomePalette.Line, HomePalette.Card).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
                contentDescription = "Battery ${SimView.pct(s.soc)}, ${r.stage}. Inverter ${r.inverter}."
            },
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Battery ${SimView.pct(s.soc)}", color = Palette.Text, fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.Medium, style = TextStyle(fontFamily = SolarFonts.Mono, fontFeatureSettings = "tnum"), modifier = Modifier.weight(1f))
                Text(r.stage, color = if (r.chargeAllowed) Palette.Steel else Palette.Caution, fontSize = 12.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End)
            }
            XpBar((s.soc / 100.0).toFloat(), Palette.BatteryGreen, height = 8.dp)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val fontScale = LocalDensity.current.fontScale
            val cols = when {
                fontScale >= 1.5f -> 1
                maxWidth >= 560.dp -> 4
                else -> 2
            }
            val tiles = listOf(LabNode.SOLAR, LabNode.HOUSE, LabNode.BATTERY, LabNode.GRID)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                tiles.chunked(cols).forEach { row ->
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { n -> NodeTile(n, s, r, Modifier.weight(1f).fillMaxHeight()) }
                    }
                }
            }
        }
        val flows = r.flows()
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("ENERGY FLOW", color = Palette.Muted, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
            if (flows.isEmpty()) Text(
                if (!s.gridOn) "Nothing is flowing while the inverter waits for the grid." else "Nothing is flowing.",
                color = Palette.Text, fontSize = 13.sp, lineHeight = 18.sp,
            )
            flows.forEach { FlowLine(it) }
        }
        if (r.unservedW > 0) Text("The house load is not being supplied in this state.", color = Palette.Caution, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
            SolarIcon(IconKind.Info, Palette.Gold, 16.dp, Modifier.padding(top = 2.dp))
            Text(Lab.explain(s, r), color = Palette.Text, fontSize = 13.5.sp, lineHeight = 19.sp, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun NodeTile(node: LabNode, s: LabState, r: LabReading, modifier: Modifier) {
    val (value, detail) = when (node) {
        LabNode.SOLAR -> when {
            r.pvAvailableW == 0 -> w(0) to "No sunlight"
            !s.gridOn -> w(0) to "${w(r.pvAvailableW)} possible · idle"
            else -> w(r.pvW) to "Producing · ${r.lightWm2} W/m²"
        }
        LabNode.HOUSE -> if (r.unservedW > 0) w(0) to "No supply · needs ${w(r.loadW)}" else w(r.servedW) to "Using · ${s.load.label.lowercase(Locale.US)} load"
        LabNode.BATTERY -> when {
            r.chargeW > 0 -> "+${w(r.chargeW)}" to "Charging · ${r.stage.lowercase(Locale.US)}"
            r.dischargeW > 0 -> "−${w(r.dischargeW)}" to "Supplying the house"
            else -> w(0) to r.stage
        }
        LabNode.GRID -> when {
            !s.gridOn -> "Off" to "Unavailable"
            r.exportW > 0 -> w(r.exportW) to "Exporting · out"
            r.importW > 0 -> w(r.importW) to "Importing · in"
            else -> w(0) to "Connected · idle"
        }
    }
    val shape = RoundedCornerShape(Radius.Medium)
    Row(
        modifier.clip(shape).background(node.tint().copy(alpha = 0.10f), shape)
            .padding(8.dp).clearAndSetSemantics { contentDescription = "${node.label}: $value, $detail" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ArtImage(node.art(), Modifier.background(HomePalette.Paper, RoundedCornerShape(10.dp)).padding(4.dp).size(32.dp))
        Column(Modifier.weight(1f)) {
            Text(node.label.uppercase(Locale.US), color = node.tint(), fontSize = 10.5.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
            Text(value, color = Palette.Text, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, style = TextStyle(fontFamily = SolarFonts.Mono, fontFeatureSettings = "tnum"))
            Text(detail, color = Palette.Muted, fontSize = 11.sp, lineHeight = 14.sp)
        }
    }
}

@Composable
internal fun FlowLine(f: LabFlow) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 28.dp).clearAndSetSemantics { contentDescription = "${f.from.label} to ${f.to.label}, ${w(f.watts)}" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(f.from.label, color = f.from.tint(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        SolarIcon(IconKind.Arrow, Palette.Muted, 16.dp)
        Text(f.to.label, color = f.to.tint(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Text(w(f.watts), color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium, style = TextStyle(fontFamily = SolarFonts.Mono, fontFeatureSettings = "tnum"))
    }
}

/** Readings sheet: the instant's balance and synthetic event, then what the run has moved since 0 min. */
@Composable
private fun Details(s: LabState, r: LabReading) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        LabSection("Power now")
        Total("Solar", w(r.pvW))
        Total("From battery", w(r.dischargeW))
        Total("From grid", w(r.importW))
        Total("House", w(r.servedW))
        Total("Into battery", w(r.chargeW))
        Total("To grid", w(r.exportW))
        Text("Sources equal uses: solar + battery + grid = house + charge + export.", color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp)
        Total("Event", "${r.event} (synthetic)")
    }
    SheetGroup("Since 0 min") {
        if (s.minutes == 0) Text("Step time to collect totals.", color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp)
        else Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Total("Solar made", wh(s.solarWh))
            Total("House used", wh(s.loadWh))
            Total("Into battery", wh(s.chargeWh))
            Total("From battery", wh(s.dischargeWh))
            Total("From grid", wh(s.importWh))
            Total("To grid", wh(s.exportWh))
            if (s.unservedWh > 0) Total("Not supplied", wh(s.unservedWh))
        }
        Text("Reset returns the battery to the starting ${s.startSoc}% at 0 min and keeps your settings.", color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp)
    }
}

@Composable
internal fun Total(label: String, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(label, color = Palette.Muted, fontSize = 12.5.sp, lineHeight = 17.sp, modifier = Modifier.weight(1f))
        Text(value, color = Palette.Text, fontSize = 12.5.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium, style = TextStyle(fontFamily = SolarFonts.Mono, fontFeatureSettings = "tnum"))
    }
}

@Composable
private fun Conditions(s: LabState, update: (LabState) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        OptionRow("Sunlight", LabSun.entries, s.sun, art = "kit_pv_array", label = { it.label }, sub = { "${it.lightWm2} W/m²" }) { update(s.copy(sun = it)) }
        OptionRow("House load", LabLoad.entries, s.load, art = "diag_house_load", label = { it.label }, sub = { w(it.watts) }) { update(s.copy(load = it)) }
        SocStepper(s, update)
        OptionRow("Grid", listOf(true, false), s.gridOn, art = "kit_grid", label = { if (it) "Connected" else "Unavailable" }) { update(s.copy(gridOn = it)) }
        OptionRow("Battery temperature", LabTemp.entries, s.temp, label = { it.label }, sub = { "${it.batteryC} °C" }) { update(s.copy(temp = it)) }
        Text(
            "Virtual system: ${Lab.ARRAY_KWP} kWp array, ${Lab.BATTERY_KWH} kWh battery rated ${Lab.BATTERY_KW} kW. " +
                "Charging is held below ${Lab.CHARGE_MIN_C} °C and tapers above ${Lab.TAPER_START.toInt()}%. About 10% is lost on a round trip through the battery.",
            color = Palette.Muted, fontSize = 11.5.sp, lineHeight = 15.sp,
        )
    }
}

/** Accessible single-choice chips: a radio group with 48dp targets that wraps at large text. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> OptionRow(
    title: String, options: List<T>, selected: T, art: String? = null,
    label: (T) -> String, sub: ((T) -> String)? = null, onSelect: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (art != null) ArtImage(art, Modifier.background(HomePalette.Paper, RoundedCornerShape(7.dp)).padding(2.dp).size(20.dp))
            Text(title, color = Palette.Text, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
        }
        FlowRow(
            Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            options.forEach { o ->
                val on = o == selected
                val shape = RoundedCornerShape(Radius.Small + 2.dp)
                Column(
                    Modifier.heightIn(min = 48.dp).widthIn(min = 64.dp).clip(shape)
                        .background(if (on) HomePalette.PanelBlue else Palette.NavyDeep.copy(alpha = 0.5f), shape)
                        .border(if (on) 1.5.dp else 1.dp, if (on) HomePalette.BrassLight else Palette.Line, shape)
                        .selectable(selected = on, role = Role.RadioButton, onClick = { onSelect(o) })
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Text(label(o), color = if (on) HomePalette.Cream else Palette.Text, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    sub?.let { Text(it(o), color = if (on) HomePalette.BrassLight else Palette.Muted, fontSize = 10.5.sp, lineHeight = 13.sp, textAlign = TextAlign.Center) }
                }
            }
        }
    }
}

/** Starting charge in 5% steps; changing it starts a fresh run from that charge. */
@Composable
internal fun SocStepper(s: LabState, update: (LabState) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ArtImage("kit_battery", Modifier.background(HomePalette.Paper, RoundedCornerShape(7.dp)).padding(2.dp).size(20.dp))
            Text("Starting battery charge", color = Palette.Text, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StepButton("−${Lab.SOC_STEP}%", "Lower starting charge to ${(s.startSoc - Lab.SOC_STEP).coerceAtLeast(0)}%", s.startSoc > 0) {
                update(Lab.withStartSoc(s, s.startSoc - Lab.SOC_STEP))
            }
            Text(
                "${s.startSoc}%", color = Palette.Text, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
                style = TextStyle(fontFamily = SolarFonts.Mono, fontFeatureSettings = "tnum"),
                modifier = Modifier.weight(1f).semantics { contentDescription = "Starting charge ${s.startSoc} percent" },
            )
            StepButton("+${Lab.SOC_STEP}%", "Raise starting charge to ${(s.startSoc + Lab.SOC_STEP).coerceAtMost(100)}%", s.startSoc < 100) {
                update(Lab.withStartSoc(s, s.startSoc + Lab.SOC_STEP))
            }
        }
        Text("Changing it restarts the run from 0 min.", color = Palette.Muted, fontSize = 11.5.sp, lineHeight = 15.sp)
    }
}

@Composable
internal fun StepButton(text: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Radius.Medium)
    Box(
        Modifier.heightIn(min = 48.dp).widthIn(min = 72.dp).clip(shape).alpha(if (enabled) 1f else 0.4f)
            .background(Palette.Card, shape).border(1.dp, Palette.Line, shape)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = description, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
}

/** Shared white art tile for the Lab, Lab Pro and lesson entry cards. */
@Composable
internal fun LabCardArt(name: String) {
    HomeEntryArt(name)
}

/** Home entry below the Casebook: opens the unscored lab. */
@Composable
internal fun SolarLabCard(onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).panel(Radius.Large, HomePalette.Line, HomePalette.Card)
            .clickable(role = Role.Button, onClickLabel = "Open Solar Lab", onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LabCardArt("home_lab")
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text("Solar Lab", color = Palette.Text, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
                HomeChip("Unscored")
            }
            Text("Play with sun, load, battery and grid, then step time.", color = HomePalette.Body, fontSize = 14.sp, lineHeight = 19.sp)
        }
        SolarIcon(IconKind.Chevron, HomePalette.BrassLight, 18.dp)
    }
}

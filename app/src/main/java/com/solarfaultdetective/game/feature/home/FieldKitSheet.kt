package com.solarfaultdetective.game.feature.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.MissionState
import com.solarfaultdetective.game.designsystem.HomePalette
import com.solarfaultdetective.game.designsystem.IconKind
import com.solarfaultdetective.game.designsystem.Palette
import com.solarfaultdetective.game.designsystem.SegmentBar
import com.solarfaultdetective.game.designsystem.SimulationNote
import com.solarfaultdetective.game.designsystem.SolarIcon
import com.solarfaultdetective.game.designsystem.SolarSheet

/** Field kit drawer sections. */
internal enum class KitSection(val title: String) { TOOLS("Tools"), EQUIPMENT("Equipment"), SIGNS("Status signs") }

/**
 * One entry in the Field kit. [matches] are the tool or hotspot ids that count as "used" for it; empty means a
 * reference entry with no usage (status signs). Copy is simulation-only and never describes real procedures.
 */
internal data class KitEntry(
    val id: String, val section: KitSection, val name: String, val art: String,
    val info: String, val shows: String, val note: String, val matches: Set<String> = emptySet(),
)

internal val FIELD_KIT: List<KitEntry> = listOf(
    KitEntry("multimeter", KitSection.TOOLS, "Multimeter", "tool_multimeter",
        "Reads voltage at virtual test points, next to the part's own screen (BMS, inverter, meter).",
        "Array and battery voltage, plus the state of charge and permission the part's screen reports.",
        "Virtual test points only. The game never shows real probe steps.", setOf("multimeter")),
    KitEntry("thermal", KitSection.TOOLS, "Thermal camera", "tool_thermal",
        "Shows relative warmth so you can compare unusual temperatures.",
        "Hot spots, battery and room temperature, idle versus working parts.",
        "Heat alone never proves a fault. Back it up with another clue.", setOf("thermal")),
    KitEntry("clamp", KitSection.TOOLS, "Power clamp", "tool_clamp",
        "Jaws read the current in a cable; with its voltage leads it also shows power.",
        "Amps and watts for solar, house, battery and grid cables. AC amps here assume a power factor of 1 at 230 V.",
        "Flow values are fictional and never tied to real equipment.", setOf("clamp")),
    KitEntry("diagram", KitSection.TOOLS, "Wiring diagram", "tool_diagram",
        "Shows how the simulated parts connect. Live branch states come from the inverter's own pages.",
        "Which branch is active, idle, open or held.",
        "A concept diagram, not an installation or wiring plan.", setOf("diagram")),
    KitEntry("log", KitSection.TOOLS, "Event log", "tool_log",
        "Lists recent simulated events, codes and the state of each path.",
        "Timestamped events, synthetic codes, service and history records.",
        "All codes are invented for the game.", setOf("log")),
    KitEntry("visual", KitSection.TOOLS, "Visual check", "tool_visual",
        "A quick look at the part before you measure anything.",
        "Status lights, symbols, labels, frost, shade and what is running nearby.",
        "Looking only. The game never asks you to open or touch equipment.", setOf("visual")),

    KitEntry("pv", KitSection.EQUIPMENT, "PV array", "kit_pv_array",
        "Turns daylight into power. Output follows the light it receives.",
        "Is there enough light, and does output match it?", "Night and shade give low output without any fault.", setOf("pv")),
    KitEntry("inverter", KitSection.EQUIPMENT, "Inverter", "kit_inverter",
        "Shares solar between the house, battery and grid, and logs what it does.",
        "Warnings, operating mode, where the power goes.", "Waiting for the grid is a mode, not a failure.", setOf("inverter")),
    KitEntry("battery", KitSection.EQUIPMENT, "Battery", "kit_battery",
        "Stores spare solar and covers the house when solar is short.",
        "State of charge, charge permission, temperature.", "Cold, a full battery or a held command can all stop charging.", setOf("battery")),
    KitEntry("grid", KitSection.EQUIPMENT, "Grid connection", "kit_grid",
        "The utility supply. Takes spare solar and tops up the house.",
        "Connected or unavailable, export flow.", "When the grid is off, the inverter waits.", setOf("grid")),
    KitEntry("gateway", KitSection.EQUIPMENT, "Gateway", "kit_gateway",
        "Sends readings to the homeowner's app and keeps records.",
        "Sample age, gateway figures, commissioning record.", "An app figure can be stale or biased; compare it locally.", setOf("gateway", "monitor")),
    KitEntry("meter", KitSection.EQUIPMENT, "Local meter", "kit_meter",
        "Measures what really flows at the house, independent of the app.",
        "House load and export at the connection.", "A trusted second source when two numbers disagree.", setOf("meter", "dryer")),
    KitEntry("weather", KitSection.EQUIPMENT, "Weather & time", "kit_weather",
        "Light level and clock for the sample you are reading.",
        "Sunrise, sunset, light in W/m², shade history.", "Rules out the sky before blaming the system.", setOf("weather")),
    KitEntry("disconnect", KitSection.EQUIPMENT, "Virtual safe state", "kit_disconnect",
        "The symbolic lockout set before any virtual repair.",
        "Locked-out state: charge and export read 0 W.", "Simulation only. The game never gives real isolation steps."),

    KitEntry("healthy", KitSection.SIGNS, "Healthy", "kit_status_healthy",
        "The part reads normal with no event.", "Look elsewhere for the cause.", "Normal can still be surprising: night, full or idle."),
    KitEntry("warning", KitSection.SIGNS, "Warning", "kit_status_warning",
        "The system reported something worth checking.", "Read the event log next.", "A warning names a symptom, not always the cause."),
    KitEntry("disconnected", KitSection.SIGNS, "Unavailable", "kit_status_disconnected",
        "A supply or link is not there.", "Grid off, or a path reading open.", "Check whether it is a fault or an outside event."),
    KitEntry("locked", KitSection.SIGNS, "Safety locked", "kit_status_locked",
        "The virtual safe state is set.", "Repairs are allowed only now.", "Every service repair needs this first."),
    KitEntry("unknown", KitSection.SIGNS, "Unknown or stale", "kit_status_unknown",
        "A reading cannot be trusted yet.", "Old samples, biased sensors.", "Confirm with an independent reading."),
)

/** Distinct tool and hotspot ids the player has actually used across every saved callout. */
internal fun usedKitIds(cases: List<CaseDef>, states: Map<String, MissionState>): Set<String> = buildSet {
    for (c in cases) {
        val seen = states[c.id]?.observations.orEmpty().toSet()
        for (o in c.observations) if (o.id in seen) { add(o.tool); add(o.hotspot) }
    }
}

/**
 * Field kit drawer, in the style of a collection: progress header, section chips, a three-column grid of white
 * tool wells and an expanding detail card for the tapped entry.
 */
@Composable
internal fun FieldKitSheet(cases: List<CaseDef>, states: Map<String, MissionState>, disclaimer: String, onClose: () -> Unit) {
    val used = remember(cases, states) { usedKitIds(cases, states) }
    val counted = FIELD_KIT.filter { it.matches.isNotEmpty() }
    val usedCount = counted.count { e -> e.matches.any { it in used } }
    var section by rememberSaveable { mutableStateOf(KitSection.TOOLS) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    // Keeps the last card on screen while it animates away.
    var shownId by remember { mutableStateOf<String?>(null) }
    if (selectedId != null) shownId = selectedId

    SolarSheet(onDismiss = onClose) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            KitHeader(usedCount, counted.size, onClose)
            SectionChips(section) { section = it; selectedId = null }
            AnimatedVisibility(
                visible = selectedId != null,
                enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
            ) {
                FIELD_KIT.firstOrNull { it.id == shownId }?.let { e ->
                    KitDetail(e, used = e.matches.any { it in used }) { selectedId = null }
                }
            }
            KitGrid(FIELD_KIT.filter { it.section == section }, used, selectedId) { id -> selectedId = if (selectedId == id) null else id }
            SimulationNote(disclaimer, Modifier.fillMaxWidth().padding(top = 4.dp))
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun KitHeader(used: Int, total: Int, onClose: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ArtImage("ui_toolbox", Modifier.size(54.dp).clearAndSetSemantics { })
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("FIELD KIT", color = HomePalette.BrassLight, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
            Text("$used of $total used", color = Color.White, fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
            SegmentBar(used, total, color = HomePalette.BrassLight)
        }
        Box(
            Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Close field kit", onClick = onClose)
                .semantics { contentDescription = "Close field kit" },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(38.dp).background(Color.White.copy(alpha = 0.1f), CircleShape), contentAlignment = Alignment.Center) {
                SolarIcon(IconKind.Close, Palette.Text, 15.dp)
            }
        }
    }
}

@Composable
private fun SectionChips(current: KitSection, onSelect: (KitSection) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        KitSection.entries.forEach { s ->
            val on = s == current
            val fill by animateColorAsState(if (on) Palette.Gold else Color.White.copy(alpha = 0.1f), label = "chipFill")
            val ink by animateColorAsState(if (on) Palette.NavyDeep else Color.White, label = "chipInk")
            Box(
                Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(50)).background(fill)
                    .selectable(selected = on, role = Role.Tab, onClick = { onSelect(s) })
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) { Text(s.title, color = ink, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
        }
    }
}

@Composable
private fun KitGrid(items: List<KitEntry>, used: Set<String>, selectedId: String?, onTap: (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cols = if (LocalDensity.current.fontScale >= 1.3f || maxWidth < 300.dp) 2 else 3
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items.chunked(cols).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { e -> KitTile(e, e.matches.any { it in used }, e.id == selectedId, Modifier.weight(1f)) { onTap(e.id) } }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** White tool well with the art and a dark label; a gold ring marks the open entry, a small gold dot marks one used in play. */
@Composable
private fun KitTile(e: KitEntry, used: Boolean, selected: Boolean, modifier: Modifier, onTap: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val stroke by animateColorAsState(if (selected) Palette.Gold else Color.Transparent, label = "tileStroke")
    val state = if (e.matches.isEmpty()) "" else if (used) ", used in the field" else ", not used yet"
    Column(
        modifier.clip(shape).background(HomePalette.Paper, shape).border(3.dp, stroke, shape)
            .clickable(role = Role.Button, onClickLabel = "Show details", onClick = onTap)
            .clearAndSetSemantics { contentDescription = e.name + state }
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.fillMaxWidth()) {
            ArtImage(e.art, Modifier.fillMaxWidth().height(66.dp))
            if (used) Box(Modifier.align(Alignment.TopEnd).size(10.dp).background(Palette.Gold, CircleShape).border(1.5.dp, Color.White, CircleShape))
        }
        Box(Modifier.fillMaxWidth().heightIn(min = 30.dp), contentAlignment = Alignment.Center) {
            Text(e.name, color = Palette.NavyDeep, fontSize = 11.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2)
        }
    }
}

@Composable
private fun KitDetail(e: KitEntry, used: Boolean, onClose: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier.fillMaxWidth().background(HomePalette.Card, shape).border(1.dp, HomePalette.Line, shape).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Header row: art, title, close. The close target sits inside the card padding so it is never clipped.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(72.dp).background(HomePalette.Paper, RoundedCornerShape(16.dp)).padding(6.dp)) {
                ArtImage(e.art, Modifier.size(60.dp).clearAndSetSemantics { })
            }
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(e.section.title.uppercase(), color = Palette.SolarBlue, fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text(e.name, color = Color.White, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
                if (e.matches.isNotEmpty()) Text(
                    if (used) "Used in the field" else "Not used yet",
                    color = if (used) Palette.Good else Palette.Muted, fontSize = 11.5.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold,
                )
            }
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Close details", onClick = onClose)
                    .semantics { contentDescription = "Close details" },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(36.dp).background(Color.White.copy(alpha = 0.1f), CircleShape), contentAlignment = Alignment.Center) {
                    SolarIcon(IconKind.Close, Palette.Text, 14.dp)
                }
            }
        }
        // Body runs the full card width under the art.
        Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(e.info, color = HomePalette.Body, fontSize = 13.sp, lineHeight = 18.sp)
            Text((if (e.section == KitSection.SIGNS) "What to do: " else "Shows: ") + e.shows, color = Palette.Text, fontSize = 12.5.sp, lineHeight = 17.sp)
            Text(e.note, color = HomePalette.BrassLight, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
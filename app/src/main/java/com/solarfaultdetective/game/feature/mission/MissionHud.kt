package com.solarfaultdetective.game.feature.mission

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.Engine
import com.solarfaultdetective.game.core.engine.MissionState
import com.solarfaultdetective.game.core.engine.Phase
import com.solarfaultdetective.game.core.engine.Telemetry
import com.solarfaultdetective.game.core.engine.TraceRow
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.solarfaultdetective.game.designsystem.SolarFonts
import com.solarfaultdetective.game.designsystem.*
import java.util.Locale

internal val STEPS = listOf("Inspect", "Diagnose", "Safe state", "Repair", "Verify")
/** Observation cases have no safe state or repair: they confirm the finding, then compare against a virtual sample. */
internal val OBSERVE_STEPS = listOf("Inspect", "Diagnose", "Confirm", "Compare")

internal fun stepsFor(case: CaseDef) = if (case.isService) STEPS else OBSERVE_STEPS

internal fun stepIndex(case: CaseDef, s: MissionState) = when (s.phase) {
    Phase.BRIEFING -> 0
    Phase.INSPECT -> if (Engine.missingRequired(case, s).isEmpty()) 1 else 0
    Phase.DIAGNOSED -> 2
    Phase.SAFE -> 3
    Phase.REPAIRED -> if (case.isService) 4 else 3
    Phase.DEBRIEF -> stepsFor(case).size
}

internal fun goalText(case: CaseDef, s: MissionState): String = when (s.phase) {
    Phase.BRIEFING, Phase.INSPECT -> {
        val missing = Engine.missingRequired(case, s).size
        when {
            missing == case.requiredClues.size -> "Goal: find ${case.requiredClues.size} independent clues"
            missing > 0 -> "Goal: $missing more clue${if (missing == 1) "" else "s"} to unlock diagnosis"
            else -> "Evidence ready: choose a diagnosis"
        }
    }
    Phase.DIAGNOSED -> if (case.isService) "Goal: set the virtual safe state" else "Goal: confirm the finding"
    Phase.SAFE -> "Goal: choose the virtual repair"
    Phase.REPAIRED ->
        if (s.sampleMinutes > 0) "Goal: add the missing proof from the sample window"
        else if (case.isService) "Goal: pick checks and run the virtual sample window"
        else "Goal: pick checks and compare with a virtual sample"
    Phase.DEBRIEF -> "Case complete"
}

/** Persistent compact bar: pause, case + goal, notebook with evidence count. */
@Composable
internal fun MissionTopBar(
    case: CaseDef, state: MissionState, onPause: () -> Unit, onNotebook: () -> Unit, onHint: (() -> Unit)? = null,
) {
    val found = Engine.cluesFound(case, state)
    val req = case.requiredClues.count { it in found }
    // Large text: the goal moves under the bar at full width instead of wrapping to one word per line beside the icons.
    val large = LocalDensity.current.fontScale >= 1.3f
    Column(Modifier.fillMaxWidth()) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        IconAction(IconKind.Pause, "Pause mission", onClick = onPause)
        Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
            Text(
                if (case.shortTitle.isBlank()) case.label else "${case.label} · ${case.shortTitle}",
                color = Palette.Text, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            // No line cap: at 200% text the goal wraps rather than clipping.
            if (!large) Text(goalText(case, state), color = Palette.Gold, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
        }
        if (onHint != null) IconAction(
            IconKind.Help, if (state.hintText.isNotBlank()) "Hint ${state.hintLevel} of 3, open" else "Hint, costs 1 efficiency point",
            tint = Palette.Caution, art = HINT_ART, onClick = onHint,
        )
        IconAction(
            IconKind.Notebook, "Notebook. $req of ${case.requiredClues.size} key clues found, ${state.observations.size} observations",
            badge = "$req/${case.requiredClues.size}", onClick = onNotebook,
        )
    }
    if (large) Text(goalText(case, state), color = Palette.Gold, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 4.dp))
    }
}

private val STEP_BADGE = 24.dp

/**
 * Compact connected 5-step progression. Every badge is the same size with the same border width in every state,
 * its glyph is centred by [CenteredNumeral], and the connector is drawn at exactly the badge's vertical centre, so the
 * line passes through all five centres. Labels sit below on a fixed two-line box and never move the badge.
 */
@Composable
internal fun MissionStepper(steps: List<String>, current: Int, compact: Boolean = false) {
    val description = "Progress: step ${(current + 1).coerceAtMost(steps.size)} of ${steps.size}, ${steps.getOrElse(current) { "Complete" }}"
    if (compact) {
        // 200% text or a short landscape window: one line of text instead of five badges with wrapping labels.
        Text(
            "Step ${(current + 1).coerceAtMost(steps.size)} of ${steps.size} · ${steps.getOrElse(current) { "Complete" }}",
            color = Palette.Gold, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description },
        )
        return
    }
    Row(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description }) {
        steps.forEachIndexed { i, label ->
            val active = i == current
            val done = i < current
            Column(
                Modifier.weight(1f).drawBehind {
                    val cy = STEP_BADGE.toPx() / 2f
                    val lineW = 2.dp.toPx()
                    if (i > 0) drawLine(if (i <= current) Palette.Good else Palette.Line, Offset(0f, cy), Offset(size.width / 2, cy), lineW)
                    if (i < steps.lastIndex) drawLine(if (i < current) Palette.Good else Palette.Line, Offset(size.width / 2, cy), Offset(size.width, cy), lineW)
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(STEP_BADGE)
                        .background(if (active) Palette.Gold else if (done) Palette.Good else Palette.Card, CircleShape)
                        .border(2.dp, if (active) Palette.Gold else if (done) Palette.Good else Palette.Line, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        done -> SolarIcon(IconKind.Check, Palette.OnAccent, 14.dp)
                        else -> CenteredNumeral("${i + 1}", if (active) Palette.OnAccent else Palette.Muted, 12.sp, weight = FontWeight.Bold)
                    }
                }
                Text(
                    label, color = if (active) Palette.Gold else if (done) Palette.Text else Palette.Muted,
                    fontSize = 11.sp, lineHeight = 13.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    textAlign = TextAlign.Center, minLines = 2, maxLines = 2,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp, start = 2.dp, end = 2.dp),
                )
            }
        }
    }
}

private fun kw(w: Int) = "%.1f kW".format(Locale.US, w / 1000.0)
private fun pct(d: Double) = "%.1f".format(Locale.US, d).removeSuffix(".0") + "%"

/** Tint for an inverter status: amber for anything that needs attention, coral for a lockout, green only for normal running states. */
internal fun statusTone(status: String): Color = when (status) {
    "LOCKOUT" -> Palette.Coral
    "NORMAL", "STANDBY", "BATTERY MODE" -> Palette.Good
    else -> Palette.Caution
}

/** Three-metric strip: PV / SOC / System. Whole strip opens System Info. */
@Composable
internal fun TelemetryStrip(t: Telemetry, onOpen: () -> Unit) {
    val sysColor = statusTone(t.inverterStatus)
    val sysText = t.inverterStatus.lowercase().replaceFirstChar { it.uppercase() }
    val frame = Modifier.fillMaxWidth().panel(Radius.Large, border = Palette.Line, fill = Palette.CardHi)
        .clickable(role = Role.Button, onClickLabel = "Open system info", onClick = onOpen)
        .semantics(mergeDescendants = true) {
            contentDescription = "System info. PV ${kw(t.pvPowerW)}, battery ${pct(t.socPercent)}, system ${sysText.lowercase()}. Opens details."
        }
        .heightIn(min = 52.dp).padding(vertical = 6.dp)
    if (LocalDensity.current.fontScale >= 1.3f) {
        // Large text: one metric per line so no value or caption is clipped by a narrow third of the width.
        Column(frame.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            MetricLine(IconKind.Sun, "PV", kw(t.pvPowerW), "${t.pvVoltageV} V", Palette.Gold, Palette.Text)
            MetricLine(IconKind.Battery, "SOC", pct(t.socPercent), "Charge ${t.batteryChargeW} W", Palette.Good, Palette.Text)
            MetricLine(IconKind.Bolt, "System", sysText, "Tap for info", sysColor, sysColor)
        }
        return
    }
    Row(frame, verticalAlignment = Alignment.CenterVertically) {
        Metric(Modifier.weight(1f), IconKind.Sun, "PV", kw(t.pvPowerW), "${t.pvVoltageV} V", Palette.Gold, Palette.Text)
        MetricDivider()
        Metric(Modifier.weight(1f), IconKind.Battery, "SOC", pct(t.socPercent), "Charge ${t.batteryChargeW} W", Palette.Good, Palette.Text)
        MetricDivider()
        Metric(Modifier.weight(1f), IconKind.Bolt, "System", sysText, "Tap for info", sysColor, sysColor)
    }
}

/** One readout item: a short label and its value. */
internal data class ReadoutItem(val label: String, val value: String)

/** Signed grid flow as a short readout: "Export 2.7 kW", "Import 1.5 kW" or "0.0 kW". */
private fun gridFlow(w: Int) = when {
    w > 0 -> "Export ${kw(w)}"
    w < 0 -> "Import ${kw(-w)}"
    else -> kw(0)
}

/** Resolves the case's readout keys against current telemetry. Unknown keys and unmodelled values are skipped. */
internal fun readoutItems(keys: List<String>, t: Telemetry): List<ReadoutItem> = keys.mapNotNull { key ->
    when (key) {
        "BATT_TEMP" -> t.batteryTempC?.let { ReadoutItem("Battery temp", "$it °C") }
        "AMBIENT" -> t.ambientC?.let { ReadoutItem("Outdoor temp", "$it °C") }
        "LOAD" -> ReadoutItem("House load", kw(t.loadW))
        "PV" -> ReadoutItem("Solar", kw(t.pvPowerW))
        "SOC" -> ReadoutItem("Battery level", pct(t.socPercent))
        "SURPLUS" -> ReadoutItem("Spare solar", kw((t.pvPowerW - t.loadW).coerceAtLeast(0)))
        "STAGE" -> t.chargeStage.takeIf { it.isNotBlank() }?.let { ReadoutItem("Charge stage", it) }
        "LIGHT" -> t.lightWm2.takeIf { it >= 0 }?.let { ReadoutItem("Light", "$it W/m²") }
        "DASHBOARD" -> t.gatewayLoadW.takeIf { it >= 0 }?.let { ReadoutItem("Dashboard feed", kw(it)) }
        "LOCAL" -> if (t.gatewayLoadW >= 0) ReadoutItem("Local meter", kw(t.loadW)) else null
        "RATING" -> t.ratingW.takeIf { it > 0 }?.let { ReadoutItem("Inverter rating", kw(it)) }
        "FEED_STATUS" -> t.feedStatusText.takeIf { it.isNotBlank() }?.let { ReadoutItem("Dashboard says", it.substringBefore(" ·")) }
        "GRID" -> ReadoutItem("Local grid", if (t.gridConnected) "Connected" else "Off")
        "GRID_LOCAL" -> t.gridFlowW?.let { ReadoutItem("Local meter", gridFlow(it)) }
        "GRID_DASH" -> t.dashGridW?.let { ReadoutItem("Dashboard grid", gridFlow(it)) }
        "FEED_AGE" -> t.feedAgeText.takeIf { it.isNotBlank() }?.let { ReadoutItem("Feed age", it) }
        "BATTERY" -> when {
            t.dischargeW > 0 -> ReadoutItem("Battery supplying", "${t.dischargeW} W")
            t.batteryChargeW > 0 -> ReadoutItem("Battery charging", "${t.batteryChargeW} W")
            else -> ReadoutItem("Battery flow", "0 W")
        }
        else -> null
    }
}

/**
 * Small passive status readout of the modelled inputs the case is about. Plain text columns: no card, no borders,
 * not tappable. Values change with the shared simulation, including after the comparison sample.
 */
@Composable
internal fun ContextReadout(items: List<ReadoutItem>) {
    if (items.isEmpty()) return
    val summary = "Context. " + items.joinToString(". ") { "${it.label} ${it.value}" }
    val modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp).clearAndSetSemantics { contentDescription = summary }
    if (LocalDensity.current.fontScale >= 1.3f) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items.forEach { Text("${it.label}: ${it.value}", color = Palette.Text, fontSize = 13.sp, lineHeight = 17.sp) }
        }
        return
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items.forEach {
            Column(Modifier.weight(1f)) {
                Text(it.label.uppercase(), color = Palette.Muted, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp)
                Text(it.value, color = Palette.Text, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, fontFamily = SolarFonts.Mono)
            }
        }
    }
}

/**
 * Compact generation trace: one plain row per sample with its light and an output bar. Rows well below what their light
 * normally gives are coral; the sample on screen is marked. Passive: no borders, not tappable.
 */
@Composable
internal fun TraceCard(rows: List<TraceRow>) {
    if (rows.isEmpty()) return
    val top = rows.maxOf { it.pvPowerW }.coerceAtLeast(1)
    val summary = "Generation trace. " + rows.joinToString(". ") {
        "${it.label}: ${kw(it.pvPowerW)} at ${it.lightWm2} watts per square metre, ${if (it.low) "low for the light" else "normal"}"
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp).clearAndSetSemantics { contentDescription = summary }) {
        Text("GENERATION TRACE · LIGHT AND OUTPUT", color = Palette.Muted, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp)
        rows.forEach { r ->
            val tint = if (r.low) Palette.Coral else Palette.Gold
            Row(Modifier.fillMaxWidth().heightIn(min = 22.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(r.label, color = if (r.current) Palette.Text else Palette.Muted, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = if (r.current) FontWeight.Bold else FontWeight.Medium, modifier = Modifier.weight(0.9f))
                Text("${r.lightWm2} W/m²", color = Palette.Muted, fontSize = 11.sp, lineHeight = 14.sp, fontFamily = SolarFonts.Mono, fontWeight = FontWeight.Medium, modifier = Modifier.weight(0.8f))
                Box(Modifier.weight(1.1f).height(8.dp).background(Palette.LineSoft, CircleShape)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(r.pvPowerW.toFloat() / top).background(tint, CircleShape))
                }
                Text(kw(r.pvPowerW), color = tint, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, fontFamily = SolarFonts.Mono, textAlign = TextAlign.End, modifier = Modifier.width(52.dp))
            }
        }
    }
}

@Composable
private fun MetricLine(icon: IconKind, label: String, value: String, sub: String, iconColor: Color, valueColor: Color) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SolarIcon(icon, iconColor, 14.dp)
        Text(label.uppercase(), color = Palette.Muted, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp)
        Text(value, color = valueColor, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, fontFamily = if (icon == IconKind.Bolt) SolarFonts.Sans else SolarFonts.Mono)
        Text(sub, color = Palette.Muted, fontSize = 12.sp, lineHeight = 15.sp, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
}

/** Compact evidence summary: found/remaining count, latest revealed reading, opens Notebook. */
@Composable
internal fun EvidencePanel(case: CaseDef, state: MissionState, guided: Boolean = false, onNotebook: () -> Unit) {
    val found = Engine.cluesFound(case, state)
    val need = case.requiredClues.size
    val have = case.requiredClues.count { it in found }
    val remaining = need - have
    val latest = state.observations.lastOrNull()?.let { id -> case.observations.firstOrNull { it.id == id } }
    val status = if (remaining > 0) "$have of $need key clues · $remaining to go" else "All $need key clues found"
    // Guided mode picks the tool itself, so the empty state only states the fact.
    val emptyText = if (guided) "No readings yet" else "No readings yet. Pick a tool and tap a marker."
    val latestText = latest?.title ?: emptyText
    Row(
        Modifier.fillMaxWidth().panel(Radius.Large).heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClickLabel = "Open notebook", onClick = onNotebook)
            .semantics(mergeDescendants = true) {
                contentDescription = "Evidence. $status. " + (if (latest != null) "Latest: ${latest.title}. " else "$emptyText. ") + "Opens notebook."
            }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Large text: drop the "Notebook" word (the whole strip opens it; the chevron and label say so) and let lines wrap.
        val large = LocalDensity.current.fontScale >= 1.3f
        val notebookArt = drawableId("ui_notebook")
        if (notebookArt != 0) Image(painterResource(notebookArt), null, Modifier.size(36.dp), contentScale = ContentScale.Fit)
        else SolarIcon(IconKind.Notebook, Palette.Violet, 22.dp)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("EVIDENCE", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                Spacer(Modifier.width(8.dp))
                repeat(need) { i ->
                    Box(
                        Modifier.padding(end = 4.dp).size(width = 18.dp, height = 6.dp)
                            .background(if (i < have) Palette.Gold else Palette.Line, CircleShape),
                    )
                }
            }
            Text(status, color = Palette.Muted, fontSize = 11.5.sp, lineHeight = 14.sp, maxLines = if (large) 3 else 1, overflow = TextOverflow.Ellipsis)
            Text(latestText, color = Palette.Text, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = if (large) 3 else 1, overflow = TextOverflow.Ellipsis)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!large) Text("Notebook", color = Palette.Violet, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            SolarIcon(IconKind.Chevron, Palette.Violet, 14.dp)
        }
    }
}

/**
 * Free-play hint ladder, opened from the top-bar Hint action: nudge, direction, explanation.
 * Each new step costs one efficiency point, which the action labels state up front.
 */
@Composable
internal fun HintPanel(state: MissionState, onHint: () -> Unit) {
    if (state.hintText.isBlank()) return
    val art = drawableId(HINT_ART) != 0
    val big = LocalDensity.current.fontScale >= 1.5f
    Row(
        Modifier.fillMaxWidth().panel(Radius.Medium, border = Palette.Caution.copy(alpha = 0.65f)).padding(12.dp),
        verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (art) Image(painterResource(drawableId(HINT_ART)), null, Modifier.size(if (big) 44.dp else 60.dp), contentScale = ContentScale.Fit)
        else SolarIcon(IconKind.Help, Palette.Caution, 20.dp, Modifier.padding(top = 2.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("FIELD NOTES", color = Palette.Caution, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                Text("Hint ${state.hintLevel} of 3", color = Palette.Text, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
                Text(state.hintText, color = Palette.Muted, fontSize = 14.sp, lineHeight = 20.sp)
            }
            if (state.hintLevel < 3) GhostButton("More help · 1 point", Modifier.padding(top = 4.dp), minHeight = MissionCtaHeight, onClick = onHint)
        }
    }
}

/** Hint ladder artwork (a field notebook with a lit bulb); the panel and the top-bar entry fall back to the native Help icon. */
internal const val HINT_ART = "hint_field_assistant"

@Composable
private fun MetricDivider() {
    Box(Modifier.width(1.dp).height(34.dp).background(Palette.LineSoft))
}

@Composable
private fun Metric(modifier: Modifier, icon: IconKind, label: String, value: String, sub: String, iconColor: Color, valueColor: Color) {
    Column(modifier.padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SolarIcon(icon, iconColor, 12.dp)
            Spacer(Modifier.width(4.dp))
            Text(label.uppercase(), color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp, maxLines = 1)
        }
        Text(value, color = valueColor, fontSize = 18.sp, fontWeight = FontWeight.Medium, fontFamily = if (icon == IconKind.Bolt) SolarFonts.Sans else SolarFonts.Mono, maxLines = 1, lineHeight = 22.sp)
        Text(sub, color = Palette.Muted, fontSize = 12.sp, lineHeight = 14.sp, textAlign = TextAlign.Center)
    }
}

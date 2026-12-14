package com.solarfaultdetective.game.feature.mission

import com.solarfaultdetective.game.designsystem.Words
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.Engine
import com.solarfaultdetective.game.core.engine.Guide
import com.solarfaultdetective.game.core.engine.MissionState
import com.solarfaultdetective.game.core.engine.Observation
import com.solarfaultdetective.game.core.engine.Telemetry
import com.solarfaultdetective.game.designsystem.*
import java.util.Locale
import androidx.compose.ui.graphics.graphicsLayer

/** What the player just tried: used to present the finding in a compact sheet. */
internal data class Probe(
    val hotspotId: String, val toolId: String, val observation: Observation?, val repeat: Boolean,
    /** True when this observation supplied a clue no earlier observation had. */
    val newClue: Boolean = false,
)

private fun CaseDef.hotspotIndex(id: String) = hotspots.indexOfFirst { it.id == id }

@Composable
internal fun ObservationSheet(
    case: CaseDef, state: MissionState, probe: Probe,
    onClose: () -> Unit, onNotebook: () -> Unit, onDiagnose: () -> Unit,
    guided: Boolean = false,
    onField: () -> Unit = {},
) {
    val idx = case.hotspotIndex(probe.hotspotId)
    val hs = case.hotspots.getOrNull(idx)
    val tool = case.tools.firstOrNull { it.id == probe.toolId }
    val obs = probe.observation
    val need = case.requiredClues.size
    val have = need - Engine.missingRequired(case, state).size
    SolarSheet(onDismiss = onClose) {
        // Tool artwork + readable label, so the player recognises which instrument produced this reading.
        val toolChip: @Composable () -> Unit = {
            val toolArt = drawableId("tool_${probe.toolId}")
            Row(
                Modifier.clip(RoundedCornerShape(Radius.Small)).background(Palette.Card).border(1.dp, Palette.Line, RoundedCornerShape(Radius.Small))
                    .padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (toolArt != 0) androidx.compose.foundation.Image(
                    androidx.compose.ui.res.painterResource(toolArt), null,
                    Modifier.size(32.dp).clip(RoundedCornerShape(6.dp)).background(HomePalette.Cream),
                )
                Text(tool?.label ?: "Tool", color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
        // Large text: the tool chip drops below the name so the component name never breaks mid-word.
        val large = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumberBadge(idx + 1)
            Text(hs?.label ?: "Component", color = Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (!large) toolChip()
            // Dismiss affordance with a 48dp target; the same as tapping outside the sheet.
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Close reading", onClick = onClose)
                    .semantics { contentDescription = "Close reading" },
                contentAlignment = Alignment.Center,
            ) { SolarIcon(IconKind.Close, Palette.Muted, 18.dp) }
        }
        if (large) Box(Modifier.padding(top = 6.dp)) { toolChip() }
        Spacer(Modifier.height(6.dp))
        Text(obs?.title ?: "No finding", color = Palette.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(obs?.let { Words.plain(Engine.render(case, it.text)) } ?: case.fallbackObservation, color = Palette.Text, fontSize = 16.sp, lineHeight = 23.sp)
        val meaning = if (guided) Guide.stepForClue(case, obs?.clue)?.meaning else null
        if (meaning != null) {
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier.fillMaxWidth().panel(Radius.Medium).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text("WHAT THIS TELLS YOU", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                Text(Engine.render(case, meaning), color = Palette.Text, fontSize = 14.sp, lineHeight = 20.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        // One acknowledgement panel: status line, key-clue count and progress.
        val bench = case.field
        // On a gated run this reading points at the bench clue but cannot record it: say where it is earned.
        val benchNote = bench != null && obs != null && obs.clue == bench.clue && Engine.clueOf(case, state, obs) == null && bench.clue !in Engine.cluesFound(case, state)
        val (ackTitle, ackTone) = when {
            obs == null -> "Nothing notable here" to Tone.Neutral
            benchNote -> "Noted. Prove it on the ${bench!!.title.lowercase(Locale.US)} to count it as a clue" to Tone.Caution
            probe.repeat -> "Already in notebook" to Tone.Neutral
            probe.newClue -> "New clue found" to Tone.Success
            obs.clue != null -> "Clue already held" to Tone.Neutral
            else -> "Noted in notebook" to Tone.Neutral
        }
        FeedbackPanel(ackTitle, tone = ackTone) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) { SegmentBar(have, need, if (have >= need) Palette.Good else Palette.Gold) }
                Text("Key clues $have/$need", color = Palette.Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        }
        Spacer(Modifier.height(16.dp))
        val next = if (guided) Guide.next(case, state) else null
        if (have >= need) {
            ActionRow(
                secondary = { m -> GhostButton(if (guided) "Notebook" else "Keep inspecting", m, minHeight = MissionCtaHeight, onClick = if (guided) onNotebook else onClose) },
                primary = { m -> CtaButton("Choose diagnosis", m, minHeight = MissionCtaHeight, onClick = onDiagnose) },
            )
        } else if (next != null) {
            // Closes the sheet; the next target is then highlighted. It never runs the inspection for the player.
            // A bench step opens the bench itself, where the player still has to make the comparison.
            ActionRow(
                secondary = { m -> GhostButton("Notebook", m, icon = IconKind.Notebook, minHeight = MissionCtaHeight, onClick = onNotebook) },
                primary = { m -> CtaButton(next.cta, m, status = "Key clues $have of $need found", minHeight = MissionCtaHeight, onClick = if (next.field) onField else onClose) },
            )
        } else if (benchNote) {
            ActionRow(
                secondary = { m -> GhostButton("Keep inspecting", m, minHeight = MissionCtaHeight, onClick = onClose) },
                primary = { m -> CtaButton(bench!!.cta, m, minHeight = MissionCtaHeight, onClick = onField) },
            )
        } else {
            ActionRow(
                secondary = { m -> GhostButton("Notebook", m, icon = IconKind.Notebook, minHeight = MissionCtaHeight, onClick = onNotebook) },
                primary = { m -> CtaButton("Keep inspecting", m, minHeight = MissionCtaHeight, onClick = onClose) },
            )
        }
    }
}

@Composable
internal fun NotebookSheet(case: CaseDef, state: MissionState, onClose: () -> Unit) {
    val found = Engine.cluesFound(case, state)
    val need = case.requiredClues.size
    val have = case.requiredClues.count { it in found }
    val entries = state.observations.mapNotNull { id -> case.observations.firstOrNull { it.id == id } }
    SolarSheet(onDismiss = onClose) {
        SheetTitle("Notebook", "${entries.size} observation${if (entries.size == 1) "" else "s"} · $have of $need key clues") {
            Pill("$have/$need", if (have >= need) Palette.Good else Palette.Gold, filled = true)
        }
        SegmentBar(have, need, if (have >= need) Palette.Good else Palette.Gold)
        Spacer(Modifier.height(14.dp))
        if (entries.isEmpty() && state.fieldRecord.isBlank()) {
            // Empty state: what goes here and how to fill it, with the notebook art.
            Row(
                Modifier.fillMaxWidth().panel(Radius.Medium).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val art = drawableId("ui_notebook")
                if (art != 0) androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(art), null, Modifier.size(64.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("No readings yet", color = Palette.Text, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
                    Text("Pick a tool, then tap a numbered marker on the house. Every reading lands here.", color = Palette.Muted, fontSize = 14.sp, lineHeight = 20.sp)
                }
            }
        }
        if (found.any { it in case.clues.map { c -> c.id } }) {
            Text("KEY CLUES", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.padding(bottom = 6.dp))
        }
        case.clues.filter { it.id in found }.forEach { c ->
            Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                SolarIcon(IconKind.Check, Palette.Good, 18.dp)
                Spacer(Modifier.width(8.dp))
                Text(c.label, color = Palette.Text, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (state.fieldRecord.isNotBlank()) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 5.dp).panel(Radius.Medium, border = Palette.Good.copy(alpha = 0.6f)).padding(12.dp),
            ) {
                Text(case.field?.title ?: "Field bench", color = Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(state.fieldRecord, color = Palette.Text, fontSize = 14.sp, lineHeight = 19.sp)
                Text("Virtual model · your logged comparison", color = Palette.Muted, fontSize = 11.5.sp, modifier = Modifier.padding(top = 3.dp))
            }
        }
        if (entries.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text("READINGS", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
        }
        entries.forEach { o ->
            val i = case.hotspotIndex(o.hotspot)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 5.dp).panel(Radius.Medium).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                NumberBadge(i + 1, 24.dp)
                Column(Modifier.weight(1f)) {
                    Text(o.title, color = Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(Words.plain(Engine.render(case, o.text)), color = Palette.Text, fontSize = 14.sp, lineHeight = 19.sp)
                    // Source line with the tool's own art, so each reading shows which instrument took it.
                    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val toolArt = drawableId("tool_${o.tool}")
                        if (toolArt != 0) androidx.compose.foundation.Image(
                            androidx.compose.ui.res.painterResource(toolArt), null,
                            Modifier.size(24.dp).clip(RoundedCornerShape(5.dp)).background(HomePalette.Cream),
                        )
                        Text(
                            "${case.hotspots.getOrNull(i)?.label ?: o.hotspot} · ${case.tools.firstOrNull { it.id == o.tool }?.label ?: o.tool}",
                            color = Palette.Muted, fontSize = 13.sp, lineHeight = 17.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ComponentsSheet(
    case: CaseDef, state: MissionState, selected: String?, toolId: String, inspecting: Boolean,
    onTool: (String) -> Unit, onPick: (String) -> Unit, onClose: () -> Unit,
) {
    val toolLabel = case.tools.first { it.id == toolId }.label
    SolarSheet(onDismiss = onClose) {
        SheetTitle("Components", if (inspecting) "Pick one to inspect with $toolLabel" else "Select a component to highlight it")
        if (inspecting) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                case.tools.forEach { t ->
                    val on = t.id == toolId
                    val chip = RoundedCornerShape(Radius.Medium)
                    Box(
                        Modifier.heightIn(min = 48.dp).clip(chip)
                            .background(if (on) Palette.Accent else Palette.Card, chip)
                            .border(1.dp, if (on) Palette.Accent else Palette.Line, chip)
                            .clickable(role = Role.RadioButton) { onTool(t.id) }.padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(t.label, color = if (on) Palette.OnAccent else Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
        case.hotspots.forEachIndexed { i, hs ->
            val noted = state.observations.count { id -> case.observations.firstOrNull { it.id == id }?.hotspot == hs.id }
            val sel = hs.id == selected
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp).heightIn(min = 60.dp)
                    .clip(RoundedCornerShape(Radius.Medium))
                    .background(if (sel) Palette.CardHi else Palette.Card, RoundedCornerShape(Radius.Medium))
                    .border(if (sel) 2.dp else 1.dp, if (sel) Palette.Accent else Palette.Line, RoundedCornerShape(Radius.Medium))
                    .clickable(role = Role.Button, onClickLabel = if (inspecting) "Inspect with $toolLabel" else "Select") { onPick(hs.id) }
                    .semantics { contentDescription = "${i + 1}, ${hs.label}. ${if (noted == 0) "Not inspected" else "$noted readings noted"}" }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                NumberBadge(i + 1, 30.dp)
                Column(Modifier.weight(1f)) {
                    Text(hs.label, color = Palette.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (noted == 0) "Not inspected yet" else "$noted reading${if (noted == 1) "" else "s"} noted", color = Palette.Muted, fontSize = 12.sp)
                }
                if (inspecting) Pill("USE ${toolLabel.uppercase(Locale.US)}", Palette.Muted)
                SolarIcon(IconKind.Chevron, Palette.Muted, 18.dp)
            }
        }
    }
}

@Composable
internal fun ChoiceSheet(
    case: CaseDef, state: MissionState, guessed: Boolean,
    onSubmit: (String) -> Unit, onClose: () -> Unit,
) {
    val need = case.requiredClues.size
    val missing = Engine.missingRequired(case, state).size
    val have = need - missing
    val locked = missing > 0
    SolarSheet(onDismiss = onClose) {
        SheetTitle("Choose diagnosis", case.question)
        FeedbackPanel(
            if (locked) "Locked: find $missing more independent clue${if (missing == 1) "" else "s"}" else "Evidence complete",
            tone = if (locked) Tone.Caution else Tone.Success,
            icon = if (locked) IconKind.Lock else IconKind.Check,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) { SegmentBar(have, need, if (locked) Palette.Caution else Palette.Good) }
                Text("$have/$need", color = Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (!locked) EvidenceRecap(case, state)
        if (guessed && !locked && state.feedback.isNotBlank()) {
            var hidden by remember(state.feedback, state.wrongGuesses.size) { mutableStateOf(false) }
            if (!hidden) FeedbackPanel(
                "Not quite. Try another.", Modifier.padding(top = 10.dp), tone = Tone.Error, body = Words.plain(state.feedback),
                onDismiss = { hidden = true },
            )
        }
        Spacer(Modifier.height(10.dp))
        case.hypotheses.forEach { h ->
            val ruledOut = h.id in state.wrongGuesses
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp).heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(Radius.Medium))
                    .background(if (locked) Palette.Sheet else Palette.Card, RoundedCornerShape(Radius.Medium))
                    .border(1.dp, if (ruledOut) Palette.Coral.copy(alpha = 0.6f) else if (locked) Palette.LineSoft else Palette.Line, RoundedCornerShape(Radius.Medium))
                    .clickable(enabled = !locked, role = Role.Button, onClickLabel = "Submit this diagnosis") { onSubmit(h.id) }
                    .semantics { if (locked) disabled(); contentDescription = h.label + if (ruledOut) ", ruled out" else if (locked) ", locked" else "" }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val art = drawableId(hypothesisArt(h.id))
                if (art != 0) androidx.compose.foundation.Image(
                    androidx.compose.ui.res.painterResource(art), null,
                    Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(HomePalette.Cream),
                    alpha = if (locked || ruledOut) 0.45f else 1f,
                )
                Text(
                    h.label, Modifier.weight(1f).padding(vertical = 8.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    color = if (locked) Palette.Muted else if (ruledOut) Palette.Muted else Palette.Text,
                )
                if (ruledOut) Pill("RULED OUT", Palette.Coral) else if (locked) SolarIcon(IconKind.Lock, Palette.Muted, 18.dp) else SolarIcon(IconKind.Chevron, Palette.Steel, 18.dp)
            }
        }
        Spacer(Modifier.height(8.dp))
        GhostButton(if (locked) "Back to inspecting" else "Keep inspecting", Modifier.fillMaxWidth(), onClick = onClose)
    }
}

/** What the player actually observed for each key clue, so the choice rests on their own readings. */
@Composable
private fun EvidenceRecap(case: CaseDef, state: MissionState) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp).panel(Radius.Medium).padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Headlines always show; the full readings fold away so the diagnosis choices stay in view.
        var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(Radius.Small))
                .clickable(role = Role.Button, onClickLabel = if (open) "Hide readings" else "Show readings") { open = !open },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val toggle: @Composable () -> Unit = {
                Text(if (open) "Hide readings" else "Show readings", color = Palette.Gold, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(4.dp))
                SolarIcon(IconKind.Chevron, Palette.Gold, 14.dp, Modifier.graphicsLayer { rotationZ = if (open) -90f else 90f })
            }
            // Large text: label above the toggle so "YOUR EVIDENCE" stays on one line.
            if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f) Column(Modifier.weight(1f)) {
                Text("YOUR EVIDENCE", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                Row(verticalAlignment = Alignment.CenterVertically) { toggle() }
            } else {
                Text("YOUR EVIDENCE", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
                toggle()
            }
        }
        case.requiredClues.forEach { clue ->
            val obs = state.observations.firstNotNullOfOrNull { id -> case.observations.firstOrNull { it.id == id && Engine.clueOf(case, state, it) == clue } }
            if (obs == null && clue in state.fieldClues && state.fieldRecord.isNotBlank()) {
                Column {
                    Text(case.clues.firstOrNull { it.id == clue }?.label ?: clue, color = Palette.Violet, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
                    if (open) Text(state.fieldRecord, color = Palette.Text, fontSize = 13.5.sp, lineHeight = 18.sp)
                }
            } else if (obs != null) {
                Column {
                    Text(case.clues.firstOrNull { it.id == clue }?.label ?: clue, color = Palette.Violet, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
                    if (open) Text(Words.plain(Engine.render(case, obs.text)), color = Palette.Text, fontSize = 13.5.sp, lineHeight = 18.sp)
                }
            }
        }
    }
}

/** Symbolic repair menu. Picking an option that does not match the actual fault is rejected by the engine and explained. */
@Composable
internal fun RepairSheet(
    case: CaseDef, state: MissionState, tried: Boolean,
    onPick: (String) -> Unit, onClose: () -> Unit,
) {
    SolarSheet(onDismiss = onClose) {
        SheetTitle("Choose virtual repair", "Symbolic only. Pick the action that fixes the cause you diagnosed. A wrong pick has no effect and costs nothing but score.") {
            Pill("SAFE STATE ON", Palette.Good)
        }
        if (tried && state.feedback.isNotBlank()) {
            var hidden by remember(state.feedback, state.wrongRepairs.size) { mutableStateOf(false) }
            if (!hidden) FeedbackPanel(
                "No effect. Try the other repair.", Modifier.padding(bottom = 10.dp), tone = Tone.Error, body = Words.plain(state.feedback),
                onDismiss = { hidden = true },
            )
        }
        case.repairs.forEach { r ->
            val ruledOut = r.id in state.wrongRepairs
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp).heightIn(min = 64.dp)
                    .clip(RoundedCornerShape(Radius.Medium))
                    .background(Palette.Card, RoundedCornerShape(Radius.Medium))
                    .border(1.dp, if (ruledOut) Palette.Coral.copy(alpha = 0.6f) else Palette.Line, RoundedCornerShape(Radius.Medium))
                    .clickable(role = Role.Button, onClickLabel = "Apply this virtual repair") { onPick(r.id) }
                    .semantics { contentDescription = r.label + ". " + r.detail + if (ruledOut) " Tried, no effect." else "" }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(r.label, color = if (ruledOut) Palette.Muted else Palette.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(r.detail, color = Palette.Muted, fontSize = 12.5.sp, lineHeight = 16.sp)
                }
                if (ruledOut) Pill("NO EFFECT", Palette.Coral) else SolarIcon(IconKind.Chevron, Palette.Steel, 18.dp)
            }
        }
        Spacer(Modifier.height(8.dp))
        GhostButton("Back", Modifier.fillMaxWidth(), onClick = onClose)
    }
}

/**
 * Player-selected verification. Ticks persist in the mission state. The virtual sample window runs once;
 * extra checks re-read it without advancing time.
 */
@Composable
internal fun VerifySheet(
    case: CaseDef, state: MissionState,
    onToggle: (String) -> Unit, onRun: () -> Unit, onClose: () -> Unit,
) {
    val windowRan = state.sampleMinutes > 0
    val picked = state.selectedChecks.size
    SolarSheet(onDismiss = onClose) {
        // Pill sits above the title so title and hint use the full sheet width.
        Pill(if (windowRan) "WINDOW RUN" else "BEFORE / AFTER", if (windowRan) Palette.Good else Palette.Steel)
        Spacer(Modifier.height(8.dp))
        SheetTitle(
            if (case.isService) "Verify the repair" else "Compare with a virtual sample",
            if (windowRan) "Window recorded: ${state.sampleMinutes} virtual min. More checks re-read it; time does not advance."
            else (if (case.verifyHint.isNotBlank()) case.verifyHint else "Prove it worked: pick checks that show power entering the battery and the charge level rising.") +
                " One ${case.sim.sampleMinutes}-minute virtual window will run.",
        )
        if (state.feedback.isNotBlank() && windowRan) {
            var hidden by remember(state.feedback, state.selectedChecks.size) { mutableStateOf(false) }
            if (!hidden) FeedbackPanel(
                "Not finished yet", Modifier.padding(bottom = 10.dp), tone = Tone.Caution, body = state.feedback,
                onDismiss = { hidden = true },
            )
        }
        state.verification?.takeIf { it.readings.isNotEmpty() }?.let { MeasuredPanel(it.readings) }
        Column(Modifier.selectableGroup()) {
            case.checks.forEach { c ->
                val on = c.id in state.selectedChecks
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp).heightIn(min = 64.dp)
                        .clip(RoundedCornerShape(Radius.Medium))
                        .background(if (on) Palette.CardHi else Palette.Card, RoundedCornerShape(Radius.Medium))
                        .border(if (on) 2.dp else 1.dp, if (on) Palette.Accent else Palette.Line, RoundedCornerShape(Radius.Medium))
                        .toggleable(value = on, role = Role.Checkbox, onValueChange = { onToggle(c.id) })
                        .semantics { contentDescription = "${c.label}. ${c.detail}. ${if (on) "Selected" else "Not selected"}" }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier.size(26.dp).background(if (on) Palette.Accent else Color.Transparent, RoundedCornerShape(Radius.Small))
                            .border(2.dp, if (on) Palette.Accent else Palette.Muted, RoundedCornerShape(Radius.Small)),
                        contentAlignment = Alignment.Center,
                    ) { if (on) SolarIcon(IconKind.Check, Palette.OnAccent, 16.dp) }
                    val art = drawableId(checkArt(c.id))
                    if (art != 0) androidx.compose.foundation.Image(
                        androidx.compose.ui.res.painterResource(art), null,
                        Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(HomePalette.Cream),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(c.label, color = Palette.Text, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
                        Text(c.detail, color = Palette.Muted, fontSize = 14.sp, lineHeight = 19.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        ActionRow(
            secondary = { m -> GhostButton("Back", m, minHeight = MissionCtaHeight, onClick = onClose) },
            primary = { m ->
                val meaning = if (windowRan) "the recorded window" else "a virtual sample"
                val n = "$picked check${if (picked == 1) "" else "s"}"
                CtaButton(
                    if (picked == 0) "Pick a check" else if (windowRan) "Review $n" else "Run $n", m,
                    status = if (picked == 0) "Pick at least one check to run $meaning" else "$n selected for $meaning",
                    locked = picked == 0, minHeight = MissionCtaHeight, onClick = onRun,
                )
            },
        )
    }
}

/** Readings actually measured by the last run. Ticking another check adds nothing here until it is run. */
@Composable
private fun MeasuredPanel(readings: List<com.solarfaultdetective.game.core.engine.Reading>) {
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).panel(Radius.Medium).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text("MEASURED · BEFORE → AFTER", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
        readings.forEachIndexed { i, r ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.LineSoft))
            val verdict = if (r.role == "WEAK") "unchanged, not proof" else if (r.ok) "improved" else "not improved"
            Column(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 6.dp)
                    .semantics(mergeDescendants = true) { contentDescription = "${r.label}: before ${Words.status(r.before)}, after ${Words.status(r.after)}, $verdict" },
                verticalArrangement = Arrangement.Center,
            ) {
                Text(r.label, color = Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(Words.status(r.before), color = Palette.Muted, fontSize = 13.sp, lineHeight = 16.sp, modifier = Modifier.weight(1f))
                    Text("→", color = Palette.Muted, fontSize = 13.sp)
                    Text(Words.status(r.after), color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 16.sp, modifier = Modifier.weight(1.2f))
                }
            }
        }
    }
}

@Composable
internal fun SystemInfoSheet(t: Telemetry, showBms: Boolean, showHold: Boolean = false, onClose: () -> Unit) {
    val statusColor = when (t.inverterStatus) { "WARNING", "GRID WAIT", "GRID FAULT", "WAITING" -> Palette.Caution; "LOCKOUT" -> Palette.Coral; else -> Palette.Good }
    SolarSheet(onDismiss = onClose) {
        SheetTitle("System info", "Synthetic readings from the simulated house") {
            Pill(Words.status(t.inverterStatus), statusColor, filled = true)
        }
        Column(Modifier.fillMaxWidth().panel(Radius.Large).padding(horizontal = 14.dp, vertical = 4.dp)) {
            InfoRow("PV array", "${t.pvVoltageV} V · ${"%.1f".format(Locale.US, t.pvPowerW / 1000.0)} kW")
            InfoRow("House load", "${t.loadW} W")
            InfoRow("Battery charge", "${"%.1f".format(Locale.US, t.socPercent).removeSuffix(".0")}%")
            InfoRow("Charge flow", "${t.batteryChargeW} W", if (t.batteryChargeW == 0) Palette.Caution else Palette.Good)
            InfoRow("Inverter", Words.status(t.inverterStatus), statusColor)
            InfoRow("Grid", if (t.gridConnected) "Connected" else "Not available", if (t.gridConnected) Palette.Text else Palette.Caution)
            InfoRow("Grid export", "${t.exportW} W")
            if (t.feedAgeText.isNotBlank()) {
                val fresh = t.feedAgeText.startsWith("under")
                InfoRow("Gateway sample age", t.feedAgeText, if (fresh) Palette.Good else Palette.Caution)
                InfoRow("Gateway shows load", "${t.gatewayLoadW} W", if (t.gatewayLoadW == t.loadW) Palette.Good else Palette.Caution)
            }
            if (t.profileText.isNotBlank()) InfoRow("Control profile", t.profileText)
            // The permission reading is hidden until the player has read it, so the HUD never leaks the cause.
            if (showBms && showHold && t.holdNote.isNotBlank()) InfoRow("Charge permission", t.holdNote, Palette.Caution, last = true)
            else if (showBms) InfoRow("Battery permission", if (t.bmsAllowsCharging) "Permits charging" else "Withholds charging", last = true)
            else InfoRow("Battery permission", "Not read yet", Palette.Muted, last = true)
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, color: Color = Palette.Text, last: Boolean = false) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Palette.Muted, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(value, color = color, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
    }
    if (!last) Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.LineSoft))
}

@Composable
internal fun PauseDialog(
    onResume: () -> Unit, onSaveExit: () -> Unit, exitLabel: String,
    caseTitle: String = "", stepLine: String = "", goal: String = "",
) {
    Dialog(onDismissRequest = onResume) {
        DarkSystemBars()
        // Scrollable so 200% text in landscape never clips the buttons.
        Column(
            Modifier.fillMaxWidth().heightIn(max = 560.dp).clip(RoundedCornerShape(Radius.Large)).background(Palette.Sheet, RoundedCornerShape(Radius.Large))
                .border(1.dp, Palette.Line, RoundedCornerShape(Radius.Large)).verticalScroll(rememberScrollState()).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Large text: drop the icon, the panel label and the repeated case name (the HUD shows it), and put the
            // save note after the buttons, so Resume stays on screen without scrolling.
            val large = LocalDensity.current.fontScale >= 1.3f
            if (!large) Box(Modifier.size(52.dp).background(Palette.CardHi, CircleShape).border(1.dp, Palette.Line, CircleShape), contentAlignment = Alignment.Center) {
                SolarIcon(IconKind.Pause, Palette.Steel, 24.dp)
            }
            Text("Mission paused", color = Palette.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            // Where you left off: the same case, step and goal the HUD shows, so Resume and Exit are informed choices.
            if (caseTitle.isNotBlank()) Column(
                Modifier.fillMaxWidth().background(Palette.CardHi, RoundedCornerShape(Radius.Medium))
                    .border(1.dp, Palette.LineSoft, RoundedCornerShape(Radius.Medium)).padding(horizontal = 14.dp, vertical = 12.dp)
                    .semantics(mergeDescendants = true) {},
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (!large) Text("WHERE YOU LEFT OFF", color = Palette.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp)
                if (!large) Text(caseTitle, color = Palette.Text, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
                if (stepLine.isNotBlank()) Text(stepLine, color = Palette.Steel, fontSize = 14.sp, lineHeight = 19.sp)
                if (goal.isNotBlank()) Text(goal, color = Palette.Gold, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium)
            }
            if (!large) Text("Progress is saved after every action. You can resume this callout later.", color = Palette.Muted, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
            // Same height, radius and type as every other pair; stacked here by design.
            CtaButton("Resume mission", Modifier.fillMaxWidth(), onClick = onResume)
            GhostButton(exitLabel, Modifier.fillMaxWidth(), onClick = onSaveExit)
            if (large) Text("Progress is saved after every action.", color = Palette.Muted, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
        }
    }
}

/** Existing kit artwork for a diagnosis choice, picked from the hypothesis id's subject. Blank when nothing fits. */
internal fun hypothesisArt(id: String): String {
    val k = id.uppercase(Locale.US)
    fun has(vararg w: String) = w.any { it in k }
    return when {
        has("NIGHT", "EVENING") -> "diag_night"
        has("CLOUD", "LOW_SUN") -> "diag_cloud"
        has("SHADE") -> "diag_shade"
        has("COLD") -> "diag_cold"
        has("BMS", "HOLD", "INHIBIT") -> "diag_battery_hold"
        has("FULL", "TAPER") -> "diag_battery_full"
        has("STALE", "FEED", "SENSOR", "BIAS", "SIGN", "SOURCE") -> "diag_data_feed"
        has("LOAD") -> "diag_house_load"
        has("INVERTER", "CLIPPING", "THERMAL") -> "kit_inverter"
        has("GRID", "UTILITY", "EXPORT_LIMIT") -> "kit_grid"
        has("PV", "PANEL", "STRING", "PRODUCTION", "SUN") -> "kit_pv_array"
        has("BATTERY") -> "kit_battery"
        has("METER", "IMPORT", "EXPORT") -> "kit_meter"
        has("GATEWAY", "PROFILE", "FIRMWARE") -> "kit_gateway"
        has("PATH", "LINK") -> "kit_disconnect"
        has("BATT", "CONTROLLER") -> "kit_battery"
        else -> ""
    }
}

/** Artwork for a verification check, by the subject in its id. Blank when nothing fits. */
internal fun checkArt(id: String): String {
    val k = id.uppercase(Locale.US)
    fun has(vararg w: String) = w.any { it in k }
    return when {
        has("TEMP") -> "diag_cold"
        has("LIGHT") -> "diag_cloud"
        has("PV", "CLIP", "TRACE") -> "kit_pv_array"
        has("INVERTER") -> "kit_inverter"
        has("GRID", "EXPORT", "FLOW") -> "kit_grid"
        has("EVENT", "STATUS", "MODE", "PERMISSION", "PROFILE") -> "tool_log"
        has("FEED", "SOURCE", "DASH", "LEVELS") -> "diag_data_feed"
        has("LOAD", "ENERGY") -> "diag_house_load"
        has("ISOLATED") -> "kit_disconnect"
        has("LOCAL") -> "kit_meter"
        has("CHARGE", "SOC", "TAPER") -> "kit_battery"
        else -> ""
    }
}

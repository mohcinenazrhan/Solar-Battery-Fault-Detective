package com.solarfaultdetective.game.feature.mission

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.Engine
import com.solarfaultdetective.game.core.engine.Guide
import com.solarfaultdetective.game.core.engine.GuideStep
import com.solarfaultdetective.game.core.engine.Intent
import com.solarfaultdetective.game.core.engine.MissionState
import com.solarfaultdetective.game.core.engine.Phase
import com.solarfaultdetective.game.core.engine.ToolDef
import com.solarfaultdetective.game.designsystem.*

/** Five tool tiles in one equal-width row; scrolls horizontally at 320dp / large fonts. */
@Composable
internal fun ToolTray(
    case: CaseDef, selectedId: String, onShowGuide: () -> Unit,
    /** Docked above the main action: shorter, always one scrollable row so it never starves the actions. */
    dock: Boolean = false,
    onSelect: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(if (dock) "TOOL · tap a marker to use it" else "TOOLS", color = Palette.Muted, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
            GuideToggle("Show guide", onShowGuide)
        }
        if (!dock) Text("Choose a tool, then tap a component.", color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.fillMaxWidth())
        BoxWithConstraints(Modifier.fillMaxWidth().selectableGroupSemantics()) {
            val compact = maxWidth < 340.dp || LocalDensity.current.fontScale > 1.15f
            if (compact) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    case.tools.forEach { ToolTile(it, it.id == selectedId, Modifier.width(if (dock) 84.dp else 88.dp).fillMaxHeight()) { onSelect(it.id) } }
                }
            } else {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    case.tools.forEach { ToolTile(it, it.id == selectedId, Modifier.weight(1f).fillMaxHeight()) { onSelect(it.id) } }
                }
            }
        }
    }
}

/**
 * Low-emphasis utility action for the guide: small clipboard art + steel label, no outline or fill.
 * The 48dp minimum height is the real touch target; width wraps the content so it never dominates the heading row.
 */
@Composable
private fun GuideToggle(label: String, onClick: () -> Unit) {
    val art = drawableId("ui_callout_guided")
    Row(
        Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(Radius.Small))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (art != 0) Image(painterResource(art), null, Modifier.size(24.dp), contentScale = ContentScale.Fit)
        else SolarIcon(IconKind.Info, Palette.Steel, 20.dp)
        Text(label, color = Palette.Steel, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun Modifier.selectableGroupSemantics(): Modifier = this.selectableGroup().semantics { contentDescription = "Tools" }

@Composable
private fun ToolTile(tool: ToolDef, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Radius.Large)
    val art = drawableId(tool.drawable)
    val base = if (selected) {
        Modifier.background(Palette.Selected, shape).border(2.dp, Palette.Accent, shape)
    } else {
        Modifier.background(Palette.Card, shape).border(1.dp, Palette.Line, shape)
    }
    Column(
        modifier.heightIn(min = 80.dp).then(base).clip(shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = tool.label + if (selected) ", selected tool" else "" }
            .padding(horizontal = 3.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (art != 0) Image(painterResource(art), null, Modifier.size(44.dp), contentScale = ContentScale.Fit)
        else Box(Modifier.size(44.dp))
        Text(
            tool.label, color = if (selected) Palette.Accent else Palette.Text, fontSize = 11.sp, lineHeight = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            textAlign = TextAlign.Center, minLines = 2, maxLines = 2, modifier = Modifier.padding(top = 3.dp),
        )
    }
}

/**
 * Guided-mode panel: the next question, the exact tool and component, and how to run it.
 * The step is derived from collected evidence (see [Guide.next]); there is no separate counter.
 */
@Composable
internal fun GuidePanel(case: CaseDef, state: MissionState, step: GuideStep?, onHide: () -> Unit) {
    val total = case.requiredClues.size
    val have = total - Engine.missingRequired(case, state).size
    Column(Modifier.fillMaxWidth().panel(Radius.Large).padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(if (step != null) "CLUE ${have + 1} OF $total" else "ALL $total CLUES", Palette.Gold, filled = true)
            Spacer(Modifier.weight(1f))
            GuideToggle("Hide guide", onHide)
        }
        if (step != null) {
            Text(step.question, color = Palette.Text, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
            Text(
                Guide.instruction(case, step) + " Tap the highlighted marker or the button below.",
                color = Palette.Muted, fontSize = 13.5.sp, lineHeight = 19.sp,
            )
        } else {
            Text("You have all the clues.", color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(
                if (case.isService) "Review your readings, then choose what is stopping the battery from charging."
                else "Review your readings, then answer: ${case.question}", color = Palette.Muted, fontSize = 13.5.sp, lineHeight = 19.sp)
        }
    }
}

/** Replaces the tool tray after inspection closes: stage label, a plain-language why and next action, and engine feedback. */
@Composable
internal fun StagePanel(case: CaseDef, state: MissionState) {
    val service = case.isService
    val total = stepsFor(case).size
    val (step, title) = when (state.phase) {
        Phase.DIAGNOSED -> 3 to "Diagnosis confirmed"
        Phase.SAFE -> 4 to "Virtual safe state set"
        Phase.REPAIRED -> if (service) 5 to (if (state.sampleMinutes > 0) "Sample window recorded" else "Virtual repair applied")
        else 4 to (if (state.sampleMinutes > 0) "Sample recorded" else "Finding confirmed")
        else -> 0 to ""
    }
    val why = when (state.phase) {
        Phase.DIAGNOSED ->
            if (service) "Why: before any repair, the simulation is made safe so nothing changes while you work. Next: tap Set safe state."
            else "Why: nothing is broken, so there is nothing to repair. Next: confirm the finding, then compare with a virtual sample."
        Phase.SAFE -> "Why: the repair should match the cause your evidence showed. Next: tap Choose repair and pick one."
        Phase.REPAIRED ->
            if (service) "Why: a repair only counts once it is proven. Next: " +
                (if (case.verifyHint.isNotBlank()) case.verifyHint else "pick checks that show power entering the battery and the charge level rising.")
            else "Why: a finding only counts once a virtual sample agrees. Next: pick checks that compare the sample with what you saw."
        else -> ""
    }
    Column(Modifier.fillMaxWidth().panel(Radius.Large).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // The stepper above already shows the step number; only the virtual-only reminder stays here.
        val picked = /* Cases author exactly one correct hypothesis; MissionState does not record which one was accepted. */ case.hypotheses.firstOrNull { it.correct }?.takeIf { state.phase == Phase.DIAGNOSED }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            val art = picked?.let { drawableId(hypothesisArt(it.id)) } ?: 0
            if (art != 0) androidx.compose.foundation.Image(
                androidx.compose.ui.res.painterResource(art), null,
                Modifier.size(56.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).background(HomePalette.Cream)
                    .border(2.dp, Palette.Good, androidx.compose.foundation.shape.RoundedCornerShape(10.dp)),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Pill("VIRTUAL ONLY", Palette.Muted)
                Spacer(Modifier.height(4.dp))
                Text(title, color = Palette.Text, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold)
                picked?.let { Text(it.label, color = Palette.Good, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
        if (why.isNotBlank()) Text(why, color = Palette.Muted, fontSize = 14.sp, lineHeight = 20.sp)
        if (state.feedback.isNotBlank()) {
            // A recorded sample window while still in REPAIRED means the verification attempt was incomplete or failed.
            val incomplete = state.phase == Phase.REPAIRED && state.sampleMinutes > 0
            // Short heading + regular body instead of a bold paragraph; drop a repeated "Diagnosis confirmed:" prefix.
            val body = state.feedback.removePrefix("Diagnosis confirmed: ").replaceFirstChar { it.uppercase() }
            FeedbackPanel(
                if (incomplete) "Not proven yet" else if (state.phase == Phase.DIAGNOSED) "Your evidence agrees" else "Result",
                tone = if (incomplete) Tone.Caution else Tone.Success, body = body,
                icon = if (incomplete) IconKind.Info else IconKind.Check,
            )
        }
    }
}

/** Bottom anchored actions: Components (secondary) and one stable primary CTA per stage. */
@Composable
internal fun MissionBottomBar(
    case: CaseDef, state: MissionState, onComponents: () -> Unit, onDiagnose: () -> Unit,
    onRepair: () -> Unit, onVerify: () -> Unit, dispatch: (Intent) -> Unit,
    guideStep: GuideStep? = null, onGuided: (GuideStep) -> Unit = {},
    modifier: Modifier = Modifier.background(Palette.Navy).padding(horizontal = 12.dp).padding(top = 10.dp, bottom = 8.dp),
) {
    val h = MissionCtaHeight
    ActionRow(
        modifier,
        secondary = { m -> GhostButton("Components", m, icon = IconKind.List, art = "ui_toolbox", minHeight = h, onClick = onComponents) },
        primary = { cta ->
            when (state.phase) {
                Phase.INSPECT -> if (guideStep != null) {
                    CtaButton(guideStep.cta, cta, status = Guide.shortTarget(case, guideStep), minHeight = h, onClick = { onGuided(guideStep) })
                } else {
                    val need = case.requiredClues.size
                    val have = need - Engine.missingRequired(case, state).size
                    val locked = have < need
                    CtaButton("Diagnose", cta, status = if (locked) "Locked. $have of $need key clues found" else "Evidence ready", locked = locked, minHeight = h, onClick = onDiagnose)
                }
                // Observation cases show only their own confirmation action: there is no safe state or repair to offer.
                Phase.DIAGNOSED -> case.confirm?.takeIf { !case.isService }?.let { c ->
                    CtaButton(c.label, cta, "Step 3, virtual only", minHeight = h, onClick = { dispatch(Intent.ConfirmResolution) })
                } ?: CtaButton("Set safe state", cta, "Step 3, virtual safe state, symbolic only", minHeight = h, onClick = { dispatch(Intent.EnterSafeState) })
                Phase.SAFE -> if (case.isService) CtaButton("Choose repair", cta, "Step 4, simulated repair", minHeight = h, onClick = onRepair) else Spacer(cta)
                Phase.REPAIRED -> CtaButton(
                    if (state.sampleMinutes > 0) "Review checks" else "Verify",
                    cta, (if (case.isService) "Step 5" else "Step 4") + ", " +
                        (if (state.sampleMinutes > 0) "review verification checks" else if (case.isService) "choose verification checks" else "choose comparison checks") +
                        ", before and after", minHeight = h, onClick = onVerify,
                )
                else -> Spacer(cta)
            }
        },
    )
}

internal val SECTION_GAP: Dp = 10.dp

/** Single-line mission CTAs: 48dp touch minimum; text still wraps and the row grows at large font scales. */
internal val MissionCtaHeight: Dp = 48.dp

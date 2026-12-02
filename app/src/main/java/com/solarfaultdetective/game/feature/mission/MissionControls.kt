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
internal fun ToolTray(case: CaseDef, selectedId: String, onShowGuide: () -> Unit, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("TOOLS", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
            GuideToggle("Show guide", onShowGuide)
        }
        Text("Choose a tool, then tap a component.", color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.fillMaxWidth())
        BoxWithConstraints(Modifier.fillMaxWidth().selectableGroupSemantics()) {
            val compact = maxWidth < 340.dp || LocalDensity.current.fontScale > 1.15f
            if (compact) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    case.tools.forEach { ToolTile(it, it.id == selectedId, Modifier.width(88.dp).fillMaxHeight()) { onSelect(it.id) } }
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
            Text("Review your readings, then choose what is stopping the battery from charging.", color = Palette.Muted, fontSize = 13.5.sp, lineHeight = 19.sp)
        }
    }
}

/** Replaces the tool tray after inspection closes: stage label, a plain-language why and next action, and engine feedback. */
@Composable
internal fun StagePanel(state: MissionState) {
    val (step, title) = when (state.phase) {
        Phase.DIAGNOSED -> 3 to "Diagnosis confirmed"
        Phase.SAFE -> 4 to "Virtual safe state set"
        Phase.REPAIRED -> 5 to (if (state.sampleMinutes > 0) "Sample window recorded" else "Virtual repair applied")
        else -> 0 to ""
    }
    val why = when (state.phase) {
        Phase.DIAGNOSED -> "Why: before any repair, the simulation is made safe so nothing changes while you work. Next: tap Set virtual safe state."
        Phase.SAFE -> "Why: the repair should match the cause your evidence showed. Next: tap Choose virtual repair and pick one."
        Phase.REPAIRED ->
            "Why: a repair only counts once it is proven. Next: pick checks that show power entering the battery and the charge level rising."
        else -> ""
    }
    Column(Modifier.fillMaxWidth().panel(Radius.Large).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Pill("STEP $step OF 5", Palette.Gold)
            Pill("VIRTUAL ONLY", Palette.Muted)
        }
        Text(title, color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        if (why.isNotBlank()) Text(why, color = Palette.Muted, fontSize = 13.5.sp, lineHeight = 19.sp)
        if (state.feedback.isNotBlank()) {
            // A recorded sample window while still in REPAIRED means the verification attempt was incomplete or failed.
            val incomplete = state.phase == Phase.REPAIRED && state.sampleMinutes > 0
            FeedbackPanel(state.feedback, tone = if (incomplete) Tone.Caution else Tone.Success, icon = if (incomplete) IconKind.Info else IconKind.Check)
        }
    }
}

/** Bottom anchored actions: Components (secondary) and one stable primary CTA per stage. */
@Composable
internal fun MissionBottomBar(
    case: CaseDef, state: MissionState, onComponents: () -> Unit, onDiagnose: () -> Unit,
    onRepair: () -> Unit, onVerify: () -> Unit, dispatch: (Intent) -> Unit,
    guideStep: GuideStep? = null, onGuided: (GuideStep) -> Unit = {},
) {
    ActionRow(
        Modifier.background(Palette.Navy).padding(horizontal = 12.dp).padding(top = 10.dp, bottom = 8.dp),
        secondary = { m -> GhostButton("Components", m, icon = IconKind.List, art = "ui_toolbox", onClick = onComponents) },
        primary = { cta ->
            when (state.phase) {
                Phase.INSPECT -> if (guideStep != null) {
                    CtaButton(guideStep.cta, cta, subtitle = Guide.shortTarget(case, guideStep), onClick = { onGuided(guideStep) })
                } else {
                    val need = case.requiredClues.size
                    val have = need - Engine.missingRequired(case, state).size
                    val locked = have < need
                    CtaButton("Choose diagnosis", cta, subtitle = if (locked) "Locked · $have/$need key clues" else "Evidence ready", locked = locked, onClick = onDiagnose)
                }
                Phase.DIAGNOSED -> CtaButton("Set virtual safe state", cta, "Step 3 · symbolic", onClick = { dispatch(Intent.EnterSafeState) })
                Phase.SAFE -> CtaButton("Choose virtual repair", cta, "Step 4 · simulated", onClick = onRepair)
                Phase.REPAIRED -> CtaButton(
                    if (state.sampleMinutes > 0) "Review verification checks" else "Choose verification checks", cta,
                    "Step 5 · before and after", onClick = onVerify,
                )
                else -> Spacer(cta)
            }
        },
    )
}

internal val SECTION_GAP: Dp = 10.dp

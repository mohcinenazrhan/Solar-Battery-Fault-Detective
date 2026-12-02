package com.solarfaultdetective.game.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.ToolDef
import com.solarfaultdetective.game.designsystem.CtaButton
import com.solarfaultdetective.game.designsystem.HomePalette
import com.solarfaultdetective.game.designsystem.IconKind
import com.solarfaultdetective.game.designsystem.NumberBadge
import com.solarfaultdetective.game.designsystem.Palette
import com.solarfaultdetective.game.designsystem.Pill
import com.solarfaultdetective.game.designsystem.Radius
import com.solarfaultdetective.game.designsystem.SheetTitle
import com.solarfaultdetective.game.designsystem.SimulationNote
import com.solarfaultdetective.game.designsystem.SolarIcon
import com.solarfaultdetective.game.designsystem.SolarSheet
import com.solarfaultdetective.game.designsystem.panel
import java.util.Locale

/** 48dp close target for a sheet header. Tapping outside or going back closes the sheet too. */
@Composable
private fun SheetClose(description: String, onClose: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = description, onClick = onClose)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { SolarIcon(IconKind.Close, Palette.Muted, 18.dp) }
}

private fun caseLabel(number: Int) = "CASE %02d".format(Locale.US, number)

/**
 * Read-only roadmap of all twelve prepared cases in five chapters. Playable cases offer one real action,
 * [onChooseCallout], which closes the sheet and returns to the dispatch where either callout can be chosen.
 * Every other case is plain information: no button, no lock, nothing to tap.
 */
@Composable
internal fun CasebookSheet(chapters: List<RoadmapChapter>, onClose: () -> Unit, onChooseCallout: () -> Unit) {
    val total = chapters.sumOf { it.cases.size }
    val live = chapters.sumOf { it.playableCount() }
    SolarSheet(onDismiss = onClose) {
        SheetTitle("Casebook", "$live playable now · ${total - live} in development") {
            SheetClose("Close casebook", onClose)
        }
        chapters.forEachIndexed { i, ch ->
            if (i > 0) Spacer(Modifier.height(20.dp))
            ChapterHeader(ch)
            ch.cases.forEach { c ->
                Spacer(Modifier.height(8.dp))
                CaseRow(c, onChooseCallout)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ChapterHeader(ch: RoadmapChapter) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) { heading() },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ArtImage(ch.art, Modifier.size(48.dp))
        Column(Modifier.weight(1f)) {
            Text("CHAPTER ${ch.number}", color = Palette.Muted, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp)
            Text(ch.title, color = Palette.Text, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
        }
        val live = ch.playableCount()
        if (live > 0) Pill("$live PLAYABLE", Palette.Gold, filled = true) else Pill("IN DEVELOPMENT", Palette.Muted)
    }
}

@Composable
private fun CaseRow(c: RoadmapCase, onChooseCallout: () -> Unit) {
    val shape = RoundedCornerShape(Radius.Medium)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Palette.Card, shape)
            .border(if (c.playable) 1.5.dp else 1.dp, if (c.playable) HomePalette.BrassMid else Palette.Line, shape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val thumbShape = RoundedCornerShape(10.dp)
            ArtImage(c.thumb, Modifier.size(60.dp).clip(thumbShape),ContentScale.Crop)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(caseLabel(c.number), color = Palette.Muted, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                Text(c.title, color = Palette.Text, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (c.playable) "Playable now" else "In development",
                    color = if (c.playable) HomePalette.BrassLight else Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp,
                    fontWeight = if (c.playable) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
        if (c.playable) CtaButton("Choose a callout", Modifier.fillMaxWidth(), subtitle = "Back to the current dispatch", onClick = onChooseCallout)
    }
}

/** What each of the case's tools does in the simulation, using the case's own tool list and artwork. */
@Composable
internal fun ToolsSheet(tools: List<ToolDef>, disclaimer: String, onClose: () -> Unit) {
    SolarSheet(onDismiss = onClose) {
        SheetTitle("Field tools", "${tools.size} virtual tools for the simulated house") { SheetClose("Close field tools", onClose) }
        tools.forEach { t ->
            val shape = RoundedCornerShape(Radius.Medium)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(shape).background(Palette.Card, shape).border(1.dp, Palette.Line, shape)
                    .padding(10.dp).semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val well = RoundedCornerShape(10.dp)
                Box(
                    Modifier.size(64.dp).clip(well).background(HomePalette.Paper, well),
                    contentAlignment = Alignment.Center,
                ) { ArtImage(t.drawable, Modifier.size(56.dp)) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(t.label, color = Palette.Text, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text(toolPurpose(t.id), color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("In a callout, pick a tool, then tap a numbered marker on the house.", color = Palette.Text, fontSize = 14.sp, lineHeight = 20.sp)
        Spacer(Modifier.height(8.dp))
        SimulationNote(disclaimer, Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
    }
}

/** Concrete C03 steps and the Guided vs Practice difference, taken from the bundled callouts. */
@Composable
internal fun GuideSheet(case: CaseDef, cases: List<CaseDef>, onClose: () -> Unit) {
    val steps = howToPlaySteps(case)
    SolarSheet(onDismiss = onClose) {
        SheetTitle("How to play", "Case ${"%02d".format(Locale.US, caseNumber(case.id) ?: 0)} · ${case.shortTitle}") { SheetClose("Close how to play", onClose) }
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            steps.forEachIndexed { i, s ->
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    NumberBadge(i + 1)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(s.title, color = Palette.Text, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                        Text(s.body, color = Palette.Muted, fontSize = 13.5.sp, lineHeight = 19.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Column(Modifier.fillMaxWidth().panel(Radius.Large).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("GUIDED VS PRACTICE", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.semantics { heading() })
            cases.filter { it.guidedDefault }.take(1).forEach { c ->
                ModeRow("ui_callout_guided", "Guided · ${c.callout}", "Step-by-step prompts point to the next reading. You can hide them any time.")
            }
            cases.filter { !it.guidedDefault }.take(1).forEach { c ->
                ModeRow("ui_callout_practice", "Practice · ${c.callout}", "The guide starts off so you work it out yourself. Show it whenever you want a hint.")
            }
        }
        Spacer(Modifier.height(12.dp))
        SimulationNote(case.disclaimer, Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ModeRow(art: String, title: String, body: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        ArtImage(art, Modifier.size(40.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = Palette.Text, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
            Text(body, color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}

package com.solarfaultdetective.game.feature.home

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.R
import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.MissionState
import com.solarfaultdetective.game.designsystem.CtaButton
import com.solarfaultdetective.game.designsystem.GhostButton
import com.solarfaultdetective.game.designsystem.HomePalette
import com.solarfaultdetective.game.designsystem.Palette
import com.solarfaultdetective.game.designsystem.Pill
import com.solarfaultdetective.game.designsystem.Radius
import com.solarfaultdetective.game.designsystem.SolarScreen
import com.solarfaultdetective.game.designsystem.panel
import java.util.Locale

private fun caseLabel(number: Int) = "CASE %02d".format(Locale.US, number)

private fun CaseDef.modeLabel() = if (guidedDefault) "Guided" else "Practice"

/**
 * Full-screen casebook: the current dispatch with its status, then every chapter and case. Playable cases list each
 * bundled callout as its own entry with its own save and status; previews are visibly not playable and have nothing to tap.
 * [onOpenCase] receives a callout id, makes it the active dispatch and returns to Home, so new cases only need to be bundled.
 */
@Composable
fun CasebookScreen(
    cases: List<CaseDef>, states: Map<String, MissionState>, activeId: String,
    scroll: ScrollState, onOpenCase: (String) -> Unit, onBack: () -> Unit,
) {
    val chapters = remember(cases) { roadmap(cases) }
    val total = chapters.totalCases()
    val live = chapters.playableCases()
    val active = cases.firstOrNull { it.id == activeId }
    SolarScreen(stringResource(R.string.casebook_title), onBack, scroll = scroll) {
        val summary = if (total - live == 0) stringResource(R.string.casebook_summary_all, live)
            else stringResource(R.string.casebook_summary, live, total - live)
        Text(summary, color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp)
        if (active != null) {
            val state = states.getValue(active.id)
            Column(
                Modifier.fillMaxWidth().panel(Radius.Large, HomePalette.BrassMid, HomePalette.Card).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.casebook_active_label).uppercase(Locale.US), color = HomePalette.BrassLight, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                Column(
                    Modifier.semantics(mergeDescendants = true) {},
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        caseLabel(caseNumber(active.id) ?: 0) + if (active.callout.isBlank()) "" else " · ${active.callout}", color = Palette.Muted,
                        fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold,
                    )
                    Text(active.shortTitle, color = Palette.Text, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold)
                    Text("${active.modeLabel()} · ${statusLabel(active, state)}", color = Palette.Text, fontSize = 14.sp, lineHeight = 19.sp)
                }
                CtaButton(stringResource(R.string.casebook_active_action), Modifier.fillMaxWidth(), onClick = { onOpenCase(active.id) })
            }
        }
        Text(stringResource(R.string.casebook_variants_note), color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp)
        chapters.forEach { ch ->
            ChapterHeader(ch)
            ch.cases.forEach { c ->
                if (c.playable) PlayableCase(c, states, activeId, onOpenCase) else PreviewCase(c)
            }
        }
    }
}

@Composable
private fun ChapterHeader(ch: RoadmapChapter) {
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp).semantics(mergeDescendants = true) { heading() },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ArtImage(ch.art, Modifier.size(48.dp).clearAndSetSemantics { })
        Column(Modifier.weight(1f)) {
            Text("CHAPTER ${ch.number}", color = Palette.Muted, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp)
            Text(ch.title, color = Palette.Text, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun PlayableCase(c: RoadmapCase, states: Map<String, MissionState>, activeId: String, onOpenCase: (String) -> Unit) {
    Column(
        Modifier.fillMaxWidth().panel(Radius.Medium, HomePalette.BrassMid, Palette.Card).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ArtImage(c.thumb, Modifier.size(60.dp).clip(RoundedCornerShape(10.dp)), ContentScale.Crop)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(caseLabel(c.number), color = Palette.Muted, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                Text(c.title, color = Palette.Text, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
                Text("Playable now", color = HomePalette.BrassLight, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        // Each callout is its own entry: no inner bordered boxes, just spacing and a button per callout.
        c.variants.forEach { v ->
            val on = v.id == activeId
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (v.callout.isBlank()) v.modeLabel() else "${v.callout} · ${v.modeLabel()}",
                            color = Palette.Text, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
                        )
                        Text("Own save · ${statusLabel(v, states.getValue(v.id))}", color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp)
                    }
                    if (on) Pill(stringResource(R.string.casebook_status_active), Palette.Gold, filled = true)
                }
                if (on) CtaButton(stringResource(R.string.casebook_go_home), Modifier.fillMaxWidth(), onClick = { onOpenCase(v.id) })
                else GhostButton(stringResource(R.string.casebook_make_active), Modifier.fillMaxWidth(), onClick = { onOpenCase(v.id) })
            }
        }
    }
}

/** Visibly nonplayable: muted, dashed-free flat row with a PREVIEW tag and no click target. */
@Composable
private fun PreviewCase(c: RoadmapCase) {
    val note = stringResource(R.string.casebook_preview_note)
    val shape = RoundedCornerShape(Radius.Medium)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Palette.Card.copy(alpha = 0.45f), shape)
            .border(1.dp, Palette.LineSoft, shape).padding(10.dp)
            .clearAndSetSemantics { contentDescription = "${caseLabel(c.number)}, ${c.title}. Preview. $note" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ArtImage(c.thumb, Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).alpha(0.5f), ContentScale.Crop)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(caseLabel(c.number), color = Palette.Muted, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
            Text(c.title, color = Palette.Muted, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
            Text(note, color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp)
        }
        // Plain label, not a bordered chip: a passive readout inside a card needs no box.
        Text(stringResource(R.string.casebook_preview), color = Palette.Muted, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
    }
}

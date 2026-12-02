package com.solarfaultdetective.game.feature.home

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
import com.solarfaultdetective.game.designsystem.SegmentBar
import com.solarfaultdetective.game.designsystem.SolarScreen
import com.solarfaultdetective.game.designsystem.panel
import java.util.Locale

private fun caseLabel(number: Int) = "CASE %02d".format(Locale.US, number)

private fun CaseDef.modeLabel() = if (guidedDefault) "Guided" else "Practice"

private fun RoadmapCase.solved(states: Map<String, MissionState>) = variants.any { states[it.id]?.let(::isSolved) == true }

private fun RoadmapChapter.solvedCount(states: Map<String, MissionState>) = cases.count { it.playable && it.solved(states) }

/**
 * Full-screen casebook: a Solar field atlas header with real overall progress, five chapter selectors, and the selected
 * chapter as a vertical power route with one stop per case. Playable cases list each bundled callout as its own entry with
 * its own save and status; previews are visibly not playable and have nothing to tap.
 * [onOpenCase] receives a callout id, makes it the active dispatch and returns to Home, so new cases only need to be bundled.
 */
@Composable
fun CasebookScreen(
    cases: List<CaseDef>, states: Map<String, MissionState>, activeId: String,
    scroll: ScrollState, onOpenCase: (String) -> Unit, onBack: () -> Unit,
) {
    val chapters = remember(cases) { roadmap(cases) }
    val live = chapters.playableCases()
    val solvedTotal = chapters.sumOf { it.solvedCount(states) }
    var selected by rememberSaveable {
        mutableIntStateOf(chapters.indexOfFirst { ch -> ch.cases.any { c -> c.variants.any { it.id == activeId } } }.coerceAtLeast(0))
    }
    val chapter = chapters[selected.coerceIn(0, chapters.lastIndex)]
    SolarScreen(stringResource(R.string.casebook_title), onBack, scroll = scroll) {
        AtlasHeader(solvedTotal, live, chapters.totalCases() - live)
        ChapterSelector(chapters, states, chapter.number) { selected = it }
        ChapterHeader(chapter, chapter.solvedCount(states))
        chapter.cases.forEachIndexed { i, c ->
            RouteStop(first = i == 0, last = i == chapter.cases.lastIndex, solved = c.solved(states), live = c.playable) {
                if (c.playable) PlayableCase(c, states, activeId, onOpenCase) else PreviewCase(c)
            }
        }
    }
}

/** Atlas art under a heavy scrim so the native text and progress stay readable. */
@Composable
private fun AtlasHeader(solved: Int, live: Int, previews: Int) {
    val shape = RoundedCornerShape(Radius.Large)
    val summary = if (previews == 0) stringResource(R.string.casebook_summary_all, live)
        else stringResource(R.string.casebook_summary, live, previews)
    Box(Modifier.fillMaxWidth().clip(shape).border(1.dp, HomePalette.BrassMid, shape)) {
        ArtImage("casebook_atlas", Modifier.matchParentSize().clearAndSetSemantics { }, ContentScale.Crop)
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(listOf(Palette.NavyDeep.copy(alpha = 0.62f), Palette.NavyDeep.copy(alpha = 0.9f))),
            ),
        )
        Column(
            Modifier.fillMaxWidth().padding(14.dp).semantics(mergeDescendants = true) {
                contentDescription = "Field atlas. $solved of $live cases solved. $summary"
            },
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("FIELD ATLAS", color = HomePalette.BrassLight, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp)
            Text("$solved of $live cases solved", color = Palette.Text, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold)
            SegmentBar(solved, live, color = HomePalette.BrassLight)
            Text(summary, color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}

/** Five chapter crests; scrolls sideways when the screen is narrow or text is large. Selection never leaves this screen. */
@Composable
private fun ChapterSelector(chapters: List<RoadmapChapter>, states: Map<String, MissionState>, selectedNumber: Int, onSelect: (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Equal-weight tabs when all five fit at 56dp or more; otherwise scroll sideways at 64dp minimum width.
        val fitsAll = maxWidth >= 312.dp && LocalDensity.current.fontScale <= 1.3f
        val rowModifier = if (fitsAll) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
        Row(rowModifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            chapters.forEachIndexed { i, ch ->
                val on = ch.number == selectedNumber
                val shape = RoundedCornerShape(Radius.Medium)
                val playable = ch.cases.count { it.playable }
                val label = "Chapter ${ch.number}, ${ch.title}. ${ch.solvedCount(states)} of $playable playable solved"
                Column(
                    (if (fitsAll) Modifier.weight(1f) else Modifier.widthIn(min = 64.dp)).heightIn(min = 64.dp).clip(shape)
                        .background(if (on) HomePalette.PanelBlue else Palette.Card, shape)
                        .border(if (on) 2.dp else 1.dp, if (on) Palette.Gold else Palette.Line, shape)
                        .selectable(selected = on, role = Role.Tab, onClick = { onSelect(i) })
                        .padding(horizontal = if (fitsAll) 2.dp else 10.dp, vertical = 6.dp)
                        .semantics { contentDescription = label },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    ArtImage(ch.art, Modifier.size(40.dp))
                    Text("Ch ${ch.number}", color = if (on) Palette.Gold else Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun ChapterHeader(ch: RoadmapChapter, solved: Int) {
    val playable = ch.playableCount()
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { heading() }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("CHAPTER ${ch.number}", color = Palette.Muted, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp)
        Text(ch.title, color = Palette.Text, fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold)
        if (playable > 0) {
            Text("$solved of $playable playable solved", color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp)
            SegmentBar(solved, playable, color = HomePalette.BrassLight)
        }
    }
}

/** A cable rail in its own gutter beside the card, with a terminal dot at the stop. Nothing is drawn behind the card. */
@Composable
private fun RouteStop(first: Boolean, last: Boolean, solved: Boolean, live: Boolean, content: @Composable () -> Unit) {
    val energized = if (solved) Palette.Gold else Palette.Line
    val cableWidth = 3.dp
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier.width(24.dp).fillMaxHeight().clearAndSetSemantics { }.drawBehind {
                val x = size.width / 2
                val dotY = 30.dp.toPx()
                val w = cableWidth.toPx()
                if (!first) drawLine(Palette.Line, Offset(x, 0f), Offset(x, dotY), w, StrokeCap.Butt)
                if (!last) drawLine(energized, Offset(x, dotY), Offset(x, size.height + 12.dp.toPx()), w, StrokeCap.Butt)
                drawCircle(Palette.NavyDeep, 9.dp.toPx(), Offset(x, dotY))
                drawCircle(energized, 9.dp.toPx(), Offset(x, dotY), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                if (solved) drawCircle(Palette.Gold, 4.dp.toPx(), Offset(x, dotY))
                else if (live) drawCircle(Palette.Steel, 3.dp.toPx(), Offset(x, dotY))
            },
        )
        Box(Modifier.weight(1f)) { content() }
    }
}

@Composable
private fun PlayableCase(c: RoadmapCase, states: Map<String, MissionState>, activeId: String, onOpenCase: (String) -> Unit) {
    val active = c.variants.any { it.id == activeId }
    Column(
        Modifier.fillMaxWidth().panel(Radius.Medium, if (active) Palette.Gold else HomePalette.BrassMid, Palette.Card).padding(12.dp),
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
                val (status, tint) = when {
                    c.solved(states) -> "Solved" to Palette.Good
                    active -> "Active" to Palette.Gold
                    else -> "Ready" to HomePalette.BrassLight
                }
                Text(status, color = tint, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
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
                        if (c.variants.size > 1 || v.callout.isNotBlank()) Text(
                            if (v.callout.isBlank()) v.modeLabel() else "${v.callout} · ${v.modeLabel()}",
                            color = Palette.Text, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            (if (c.variants.size > 1) "Own save · " else "${v.modeLabel()} · ") + statusLabel(v, states.getValue(v.id)),
                            color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp,
                        )
                    }
                    if (on) Pill(stringResource(R.string.casebook_status_active), Palette.Gold, filled = true)
                }
                val target = v.callout.ifBlank { c.title }
                val goDesc = stringResource(R.string.casebook_go_desc, target)
                val selectDesc = if (c.variants.size > 1) stringResource(R.string.casebook_select_callout_desc, target)
                    else stringResource(R.string.casebook_select_desc, target)
                if (on) CtaButton(
                    stringResource(R.string.casebook_go_home), Modifier.fillMaxWidth(), minHeight = 48.dp,
                    status = goDesc, onClick = { onOpenCase(v.id) },
                )
                else GhostButton(
                    stringResource(if (c.variants.size > 1) R.string.casebook_select_callout else R.string.casebook_make_active),
                    Modifier.fillMaxWidth().semantics { contentDescription = selectDesc },
                    minHeight = 48.dp, onClick = { onOpenCase(v.id) },
                )
            }
        }
    }
}

/** Visibly nonplayable: muted, flat row with a PREVIEW tag and no click target. */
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
        Text(stringResource(R.string.casebook_preview), color = Palette.Muted, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
    }
}

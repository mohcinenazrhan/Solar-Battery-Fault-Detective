package com.solarfaultdetective.game.feature.home

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import com.solarfaultdetective.game.designsystem.SolarFonts
import com.solarfaultdetective.game.designsystem.HomePalette
import com.solarfaultdetective.game.designsystem.IconKind
import com.solarfaultdetective.game.designsystem.SolarIcon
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
        // Stops carry their own gap so the cable is continuous; the column's 12dp spacing applies only around the route.
        Column(Modifier.fillMaxWidth()) {
        chapter.cases.forEachIndexed { i, c ->
            RouteStop(
                first = i == 0, last = i == chapter.cases.lastIndex,
                prevSolved = i > 0 && chapter.cases[i - 1].solved(states), solved = c.solved(states), live = c.playable,
            ) {
                if (c.playable) PlayableCase(c, states, activeId, onOpenCase) else PreviewCase(c)
            }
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

/** One crest per chapter; scrolls sideways when the screen is narrow or text is large. Selection never leaves this screen. */
@Composable
private fun ChapterSelector(chapters: List<RoadmapChapter>, states: Map<String, MissionState>, selectedNumber: Int, onSelect: (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Equal-weight tabs when every chapter fits at 48dp or more (8dp gaps); otherwise scroll sideways at 64dp minimum width.
        val fitsAll = maxWidth >= 48.dp * chapters.size + 8.dp * (chapters.size - 1) && LocalDensity.current.fontScale < 1.3f
        val rowModifier = if (fitsAll) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
        Row(rowModifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            chapters.forEachIndexed { i, ch ->
                val on = ch.number == selectedNumber
                val shape = RoundedCornerShape(Radius.Medium)
                val playable = ch.cases.count { it.playable }
                val label = "Chapter ${ch.number}, ${ch.title}. ${ch.solvedCount(states)} of $playable playable solved"
                // A scrolling strip opens at its start: bring the selected chapter's tab into view.
                val bring = remember { BringIntoViewRequester() }
                if (on && !fitsAll) LaunchedEffect(selectedNumber) { bring.bringIntoView() }
                Column(
                    (if (fitsAll) Modifier.weight(1f) else Modifier.widthIn(min = 64.dp)).bringIntoViewRequester(bring).heightIn(min = 64.dp).clip(shape)
                        .background(if (on) HomePalette.PanelBlue else Palette.Card, shape)
                        .border(if (on) 2.dp else 1.dp, if (on) Palette.Gold else Palette.Line, shape)
                        .selectable(selected = on, role = Role.Tab, onClick = { onSelect(i) })
                        .padding(horizontal = if (fitsAll) 2.dp else 10.dp, vertical = 6.dp)
                        .semantics { contentDescription = label },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    // Crop fills the crest box for wide chapter covers; square transparent crests render as before.
                    ArtImage(ch.art, Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)), ContentScale.Crop)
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
        Text(ch.title, color = Palette.Text, fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold, fontFamily = SolarFonts.Display)
        if (playable > 0) {
            Text("$solved of $playable playable solved", color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp)
            SegmentBar(solved, playable, color = HomePalette.BrassLight)
        }
    }
}

/** Gap between route stops. It lives inside each stop (as bottom padding) so the cable is drawn through it without overrun. */
private val STOP_GAP = 12.dp
/** Level with the chips row at the top of each full-art card. */
private val DOT_Y = 24.dp

/**
 * A cable rail in its own gutter beside the card. The segment into a stop is energised when the previous stop is solved and
 * the segment out of it when this stop is solved, so the route lights up continuously from the first case.
 */
@Composable
private fun RouteStop(first: Boolean, last: Boolean, prevSolved: Boolean, solved: Boolean, live: Boolean, content: @Composable () -> Unit) {
    val cableWidth = 3.dp
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(bottom = if (last) 0.dp else STOP_GAP),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.width(24.dp).fillMaxHeight().clearAndSetSemantics { }.drawBehind {
                val x = size.width / 2
                val dotY = DOT_Y.toPx()
                val w = cableWidth.toPx()
                // fillMaxHeight includes the bottom gap, so this segment meets the next stop's incoming segment exactly.
                val bottom = size.height + if (last) 0f else STOP_GAP.toPx()
                if (!first) drawLine(if (prevSolved) Palette.Gold else Palette.Line, Offset(x, 0f), Offset(x, dotY), w, StrokeCap.Butt)
                if (!last) drawLine(if (solved) Palette.Gold else Palette.Line, Offset(x, dotY), Offset(x, bottom), w, StrokeCap.Butt)
                val ring = if (solved) Palette.Gold else if (live) Palette.Steel else Palette.Line
                drawCircle(Palette.NavyDeep, 9.dp.toPx(), Offset(x, dotY))
                drawCircle(ring, 9.dp.toPx(), Offset(x, dotY), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                if (solved) drawCircle(Palette.Gold, 4.dp.toPx(), Offset(x, dotY))
                else if (live) drawCircle(Palette.Steel, 3.dp.toPx(), Offset(x, dotY))
            },
        )
        Box(Modifier.weight(1f)) { content() }
    }
}

/** One full-art card per callout (C03 A and B each keep their own card and save), stacked at the same route stop. */
@Composable
private fun PlayableCase(c: RoadmapCase, states: Map<String, MissionState>, activeId: String, onOpenCase: (String) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        c.variants.forEach { v -> CaseArtCard(v, states.getValue(v.id), c.thumb, v.id == activeId) { onOpenCase(v.id) } }
        // Below the cards so the route dot stays level with the first card's chips.
        if (c.variants.size > 1) Text(CALLOUT_NOTE, color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp)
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
            Text(c.title, color = Palette.Muted, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, fontFamily = SolarFonts.Display)
            Text(note, color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Text(stringResource(R.string.casebook_preview), color = Palette.Muted, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
    }
}

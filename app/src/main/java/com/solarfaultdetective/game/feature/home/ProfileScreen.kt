@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.solarfaultdetective.game.feature.home

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.Drill
import com.solarfaultdetective.game.core.engine.DrillRecord
import com.solarfaultdetective.game.core.engine.MissionState
import com.solarfaultdetective.game.core.engine.Progression
import com.solarfaultdetective.game.core.engine.RunBadge
import com.solarfaultdetective.game.designsystem.*

@Composable
fun ProfileScreen(cases: List<CaseDef>, states: Map<String, MissionState>, drill: DrillRecord, today: Long, scroll: ScrollState, onBack: () -> Unit) {
    val solved = cases.filter { states[it.id]?.let(::isSolved) == true }
    val k = career(cases, states, drill)

    SolarScreen("Profile", onBack, scroll = scroll) {
        // The Field Record is the Profile header: persona avatar, level, rank, XP, reputation and solved callouts.
        FieldRecordCard(cases, states, drill, avatar = "profile_field_detective")
        // Career keeps only what the header does not already show; the statistics art moves here from the record.
        ProfileHeading("Career", art = "home_field_record")
        Column(Modifier.fillMaxWidth().panel(Radius.Large).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            StatRow("Chapters complete", "${k.chaptersDone} of ${roadmap(cases).size}")
            StatRow("Daily job streak", "${days(Drill.currentStreak(drill, today))} · best ${days(drill.bestStreak)}")
            StatRow("Days played", days(drill.daysPlayed))
            StatRow("Career medals", "${medalsEarned(cases, states).size} of ${CareerMedal.entries.size} earned")
            Box(Modifier.fillMaxWidth().height(1.dp).background(HomePalette.Line))
            Text("HOW YOU EARN XP", color = HomePalette.BrassLight, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
                modifier = Modifier.semantics { heading() })
            XpRule("Best score", "per callout")
            XpRule("+${Progression.FIRST_SOLVE_XP}", "first solve of a callout")
            XpRule("+${Progression.BADGE_XP}", "each badge")
            XpRule("+${Progression.CHAPTER_XP}", "each chapter complete")
            XpRule("Bonus", "daily job")
            Text(
                "Reputation is your average best score" + (if (k.reputation == null) ". Solve a callout to start it." else "."),
                color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp,
            )
        }
        ProfileHeading("Badges")
        BadgeGrid(badgeCounts(cases, states))
        ProfileHeading("Medals")
        val medals = medalsEarned(cases, states)
        Column(Modifier.fillMaxWidth().panel(Radius.Large).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CareerMedal.entries.forEach { m -> ProfileMilestone(m.art, m.title, m.requirement, m in medals) }
        }
        ProfileHeading("Chapter progress")
        Column(Modifier.fillMaxWidth().panel(Radius.Large).padding(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            roadmap(cases).forEach { chapter ->
                val playable = chapter.cases.filter { it.playable }
                val completed = playable.count { entry -> entry.variants.any { it in solved } }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    ArtImage(chapter.art, Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)), ContentScale.Crop)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(chapter.title, color = Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.CenterVertically))
                            if (playable.isNotEmpty() && completed == playable.size) Box(Modifier.align(Alignment.CenterVertically)) { DoneChip("Complete") }
                        }
                        Text("$completed of ${playable.size} cases solved", color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp)
                        if (playable.isNotEmpty()) SegmentBar(completed, playable.size)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    // Large text: label over value, so neither column is squeezed to one word per line.
    if (LocalDensity.current.fontScale >= 1.3f) Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(label, color = Palette.Muted, fontSize = 14.sp, lineHeight = 19.sp)
        Text(value, color = Palette.Text, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
    } else Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, color = Palette.Muted, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.weight(0.42f))
        Text(value, color = Palette.Text, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(0.58f))
    }
}

/** Run badges as a 3-column grid of medallions; the count is how many callouts hold it. Unearned ones are dimmed. */
@Composable
private fun BadgeGrid(counts: Map<RunBadge, Int>) {
    val cols = if (LocalDensity.current.fontScale >= 1.3f) 2 else 3
    // Every badge card gets the tallest card's height, across all rows.
    Layout(content = {
        RunBadge.entries.forEach { b ->
            val n = counts[b] ?: 0
            val shape = RoundedCornerShape(16.dp)
            Column(
                Modifier.background(HomePalette.Card, shape).border(1.dp, if (n > 0) HomePalette.BrassMid else Palette.Line, shape)
                    .padding(10.dp).clearAndSetSemantics { contentDescription = "${b.title}. ${b.detail}. " + if (n > 0) "Earned on $n callouts" else "Not earned yet" },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                BadgeArt(b, earned = n > 0, size = 64.dp)
                Text(b.title, color = if (n > 0) Palette.Text else Palette.Muted, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Text(b.detail, color = HomePalette.Body, fontSize = 12.sp, lineHeight = 15.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.weight(1f))
                Text(if (n > 0) "Earned ×$n" else "Locked", color = if (n > 0) HomePalette.BrassLight else Palette.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }) { measurables, constraints ->
        val gap = 10.dp.roundToPx()
        val w = (constraints.maxWidth - gap * (cols - 1)) / cols
        val h = measurables.maxOf { it.maxIntrinsicHeight(w) }
        val placeables = measurables.map { it.measure(Constraints.fixed(w, h)) }
        val rows = (placeables.size + cols - 1) / cols
        layout(constraints.maxWidth, rows * h + (rows - 1) * gap) {
            placeables.forEachIndexed { i, p -> p.place((i % cols) * (w + gap), (i / cols) * (h + gap)) }
        }
    }
}
/** Native monogram fallback if a badge's art (resource badge_<name>) is ever missing. */
internal fun badgeGlyph(b: RunBadge): String = when (b) {
    RunBadge.SHARP_EYE -> "E"
    RunBadge.DETECTIVE -> "D"
    RunBadge.RIGHT_FIX -> "F"
    RunBadge.BY_THE_BOOK -> "B"
    RunBadge.STEADY_HANDS -> "S"
    RunBadge.FLAWLESS -> "★"
}

@Composable
private fun ProfileHeading(text: String, art: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        // Decorative; the heading text carries the meaning.
        if (art != null) ArtImage(art, Modifier.size(36.dp).clearAndSetSemantics { })
        Text(text, color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
    }
}

@Composable
private fun ProfileMilestone(art: String, title: String, requirement: String, earned: Boolean) {
    Row(Modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        ArtImage(art, Modifier.size(48.dp).alpha(if (earned) 1f else 0.35f))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            // FlowRow: at large text the chip drops under the title instead of squeezing it.
            FlowRow(verticalArrangement = Arrangement.Center, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, color = Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.CenterVertically))
                if (earned) Box(Modifier.align(Alignment.CenterVertically)) { DoneChip("Earned") }
            }
            // The requirement stays visible once earned, so the player remembers what the medal was for.
            Text(requirement, color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}

private fun days(n: Int) = if (n == 1) "1 day" else "$n days"

@Composable
private fun XpRule(amount: String, what: String) {
    // Large text: label over value, so neither column is squeezed to one word per line.
    if (LocalDensity.current.fontScale >= 1.3f) Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(amount, color = Palette.Gold, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold)
        Text(what, color = Palette.Text, fontSize = 14.sp, lineHeight = 19.sp)
    } else Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(amount, color = Palette.Gold, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(0.42f))
        Text(what, color = Palette.Text, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.weight(0.58f))
    }
}

/** Small green check + word, so "done" is never shown by colour alone. */
@Composable
private fun DoneChip(label: String) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Palette.Good.copy(alpha = 0.14f)).padding(start = 6.dp, end = 10.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Canvas(Modifier.size(12.dp)) {
            val w = size.width
            drawCircle(Palette.Good)
            drawPath(Path().apply { moveTo(w * 0.28f, w * 0.52f); lineTo(w * 0.44f, w * 0.68f); lineTo(w * 0.74f, w * 0.36f) },
                HomePalette.Card, style = Stroke(w * 0.14f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        Text(label, color = Palette.Good, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

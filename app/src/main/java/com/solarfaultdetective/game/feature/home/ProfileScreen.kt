package com.solarfaultdetective.game.feature.home

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
        FieldRecordCard(cases, states, drill)
        ProfileHeading("Career")
        Column(Modifier.fillMaxWidth().panel(Radius.Large).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            StatRow("Rank", "${k.rank} · level ${k.level}")
            StatRow("Experience", "${k.xp} XP · ${k.toNext} to level ${k.level + 1}")
            StatRow("Reputation", k.reputation?.let { "$it · ${Progression.reputationLabel(it)}" } ?: "Solve a callout to start")
            StatRow("Chapters complete", "${k.chaptersDone} of ${roadmap(cases).size}")
            StatRow("Daily job", "Run ${Drill.currentStreak(drill, today)} · best ${drill.bestStreak} · ${drill.daysPlayed} days")
            Text(
                "XP: best score per callout, +${Progression.FIRST_SOLVE_XP} first solve, +${Progression.BADGE_XP} per badge, " +
                    "+${Progression.CHAPTER_XP} per chapter, plus daily job XP. Reputation is your average best score.",
                color = Palette.Muted, fontSize = 12.sp, lineHeight = 17.sp,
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
                    ArtImage(chapter.art, Modifier.size(36.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(chapter.title, color = Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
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
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.weight(0.42f))
        Text(value, color = Palette.Text, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(0.58f))
    }
}

/** Run badges as a 3-column grid of medallions; the count is how many callouts hold it. Unearned ones are dimmed. */
@Composable
private fun BadgeGrid(counts: Map<RunBadge, Int>) {
    val cols = if (LocalDensity.current.fontScale > 1.3f) 2 else 3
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
                val art = "badge_${b.name.lowercase()}"
                if (drawableId(art) != 0) ArtImage(art, Modifier.size(56.dp).alpha(if (n > 0) 1f else 0.35f))
                else Box(
                    Modifier.size(48.dp).alpha(if (n > 0) 1f else 0.35f).background(if (n > 0) Palette.Gold else Palette.Line, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Text(badgeGlyph(b), color = Palette.NavyDeep, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
                Text(b.title, color = Palette.Text, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Text(b.detail, color = Palette.Muted, fontSize = 10.5.sp, lineHeight = 13.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.weight(1f))
                Text(if (n > 0) "×$n" else "Not yet", color = if (n > 0) HomePalette.BrassLight else Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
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
/** Native monogram until dedicated badge art arrives (resource names badge_<name>). */
internal fun badgeGlyph(b: RunBadge): String = when (b) {
    RunBadge.SHARP_EYE -> "E"
    RunBadge.DETECTIVE -> "D"
    RunBadge.RIGHT_FIX -> "F"
    RunBadge.BY_THE_BOOK -> "B"
    RunBadge.STEADY_HANDS -> "S"
    RunBadge.FLAWLESS -> "★"
}

@Composable
private fun ProfileHeading(text: String) {
    Text(text, color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
}

@Composable
private fun ProfileMilestone(art: String, title: String, requirement: String, earned: Boolean) {
    Row(Modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        ArtImage(art, Modifier.size(48.dp).alpha(if (earned) 1f else 0.35f))
        Column(Modifier.weight(1f)) {
            Text(title, color = Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(if (earned) "Earned" else requirement, color = if (earned) Palette.Good else Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}

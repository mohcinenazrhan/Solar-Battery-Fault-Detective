package com.solarfaultdetective.game.feature.home

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.MissionState
import com.solarfaultdetective.game.designsystem.*

@Composable
fun ProfileScreen(cases: List<CaseDef>, states: Map<String, MissionState>, scroll: ScrollState, onBack: () -> Unit) {
    val solved = cases.filter { states[it.id]?.let(::isSolved) == true }
    val callouts = cases.filter { caseNumber(it.id) == 3 }
    val best = cases.maxOfOrNull { states[it.id]?.bestScore ?: 0 } ?: 0

    SolarScreen("Profile", onBack, scroll = scroll) {
        FieldRecordCard(cases, states)
        ProfileHeading("Chapter progress")
        Column(Modifier.fillMaxWidth().panel(Radius.Large).padding(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            roadmap(cases).forEach { chapter ->
                val playable = chapter.cases.filter { it.playable }
                val completed = playable.count { entry -> entry.variants.any { it in solved } }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    ArtImage(chapter.art, Modifier.size(36.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(chapter.title, color = Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        val previews = chapter.cases.size - playable.size
                        val status = when {
                            playable.isEmpty() -> "$previews previews"
                            previews > 0 -> "$completed of ${playable.size} playable solved · $previews previews"
                            else -> "$completed of ${playable.size} cases solved"
                        }
                        Text(status, color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp)
                        if (playable.isNotEmpty()) SegmentBar(completed, playable.size)
                    }
                }
            }
        }
        ProfileHeading("Milestones")
        Column(Modifier.fillMaxWidth().panel(Radius.Large).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ProfileMilestone("home_field_record", "First case", "Solve any case", solved.isNotEmpty())
            ProfileMilestone("ui_callout_guided", "Battery investigator", "Solve both battery callouts", callouts.size > 1 && solved.containsAll(callouts))
            ProfileMilestone("ui_best_score", "Perfect score", "Score 100 on a callout", best == 100)
        }
    }
}

@Composable
private fun ProfileHeading(text: String) {
    Text(text, color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
}

@Composable
private fun ProfileMilestone(art: String, title: String, requirement: String, earned: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        ArtImage(art, Modifier.size(36.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(if (earned) "Earned" else requirement, color = if (earned) Palette.Good else Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}

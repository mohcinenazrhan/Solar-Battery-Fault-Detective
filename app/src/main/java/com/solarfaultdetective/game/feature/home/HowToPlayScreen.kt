package com.solarfaultdetective.game.feature.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.R
import com.solarfaultdetective.game.designsystem.CtaButton
import com.solarfaultdetective.game.designsystem.NumberBadge
import com.solarfaultdetective.game.designsystem.Palette
import com.solarfaultdetective.game.designsystem.Radius
import com.solarfaultdetective.game.designsystem.SimulationNote
import com.solarfaultdetective.game.designsystem.SolarScreen
import com.solarfaultdetective.game.designsystem.panel

/**
 * Short, case-independent guide. [firstRun] shows the first-launch variant: a Skip action in the header and a CTA that
 * both report deliberate completion through [onFinish] (which travels to Home). Back is never trapped: [onBack] leaves
 * without recording completion. Reopened from Home or Settings, the single action is Done and returns where it came from.
 */
@Composable
fun HowToPlayScreen(firstRun: Boolean, scroll: ScrollState, onBack: () -> Unit, onFinish: () -> Unit) {
    val steps = listOf(
        R.string.guide_step1_title to R.string.guide_step1_body,
        R.string.guide_step2_title to R.string.guide_step2_body,
        R.string.guide_step3_title to R.string.guide_step3_body,
        R.string.guide_step4_title to R.string.guide_step4_body,
    )
    val skipLabel = stringResource(R.string.guide_skip)
    val skipDescription = stringResource(R.string.guide_skip_description)
    SolarScreen(
        stringResource(R.string.guide_title), onBack, scroll = scroll,
        trailing = {
            // First run only: a text action, 48dp tall, always visible so the guide never has to be scrolled to leave.
            if (firstRun) Text(
                skipLabel, color = Palette.Gold, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp)
                    .clickable(role = Role.Button, onClickLabel = skipDescription, onClick = onFinish)
                    .semantics { contentDescription = skipDescription }
                    .padding(horizontal = 12.dp, vertical = 14.dp),
            )
        },
    ) {
        val thumbnailWidth = if (LocalDensity.current.fontScale >= 1.3f) 72.dp else 104.dp
        steps.forEachIndexed { i, (title, body) ->
            val thumbnail = when (i) {
                0 -> R.drawable.guide_inspect
                1 -> R.drawable.guide_evidence
                2 -> 0
                else -> R.drawable.guide_verify
            }
            Row(
                Modifier.fillMaxWidth().panel(Radius.Large).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val thumbModifier = Modifier.size(width = thumbnailWidth, height = 72.dp)
                    .clip(RoundedCornerShape(Radius.Small)).background(Palette.AppBackground)
                // Diagnose shows the same cause pictures as the Choose diagnosis sheet, instead of repeating the notebook
                // that already stands for "Record" in the example below.
                if (thumbnail == 0) DiagnoseThumbnail(thumbModifier)
                else Image(painterResource(thumbnail), null, thumbModifier)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        NumberBadge(i + 1)
                        Text(stringResource(title), color = Palette.Text, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).semantics { heading() })
                    }
                    Text(stringResource(body), color = Palette.Muted, fontSize = 14.sp, lineHeight = 20.sp)
                }
            }
        }
        Column(
            Modifier.fillMaxWidth().panel(Radius.Large, Palette.Gold.copy(alpha = 0.55f)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(stringResource(R.string.guide_example_title), color = Palette.Gold, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
            val example = listOf(
                R.drawable.tool_multimeter to R.string.guide_example_read,
                R.drawable.ui_notebook to R.string.guide_example_record,
                R.drawable.guide_verify to R.string.guide_example_compare,
            )
            if (LocalDensity.current.fontScale >= 1.3f) {
                // Large text: one step per line (picture, then word), so no label has to break mid-word in a third of the width.
                example.forEachIndexed { i, (art, label) ->
                    if (i > 0) Text("↓", color = Palette.Gold, modifier = Modifier.padding(start = 26.dp).clearAndSetSemantics {})
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Image(painterResource(art), null, Modifier.size(width = 70.dp, height = 48.dp))
                        Text(stringResource(label), color = Palette.Text, fontSize = 12.sp)
                    }
                }
            } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                example.forEachIndexed { i, (art, label) ->
                    if (i > 0) Text("→", color = Palette.Gold, modifier = Modifier.clearAndSetSemantics {})
                    GuideExampleTile(art, label, Modifier.weight(1f))
                }
            }
        }
        SimulationNote(stringResource(R.string.guide_simulation_note), Modifier.fillMaxWidth().padding(horizontal = 4.dp))
        CtaButton(
            stringResource(if (firstRun) R.string.guide_cta_first_run else R.string.guide_cta_done),
            Modifier.fillMaxWidth().padding(top = 4.dp), onClick = onFinish,
        )
    }
}

@Composable
private fun GuideExampleTile(art: Int, label: Int, modifier: Modifier) {
    Column(modifier.padding(horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Image(painterResource(art), null, Modifier.size(width = 70.dp, height = 48.dp))
        Text(stringResource(label), color = Palette.Text, fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}

/** Four cause tiles in a 2x2 grid, echoing the Choose diagnosis sheet; one is outlined as the pick. Decorative. */
@Composable
private fun DiagnoseThumbnail(modifier: Modifier) {
    val arts = listOf(R.drawable.diag_night, R.drawable.diag_shade, R.drawable.diag_battery_hold, R.drawable.kit_inverter)
    Column(modifier.padding(5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        arts.chunked(2).forEachIndexed { r, pair ->
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                pair.forEachIndexed { c, art ->
                    val picked = r == 0 && c == 0
                    Box(
                        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(6.dp))
                            .background(com.solarfaultdetective.game.designsystem.HomePalette.Cream)
                            .then(if (picked) Modifier.border(2.dp, Palette.Gold, RoundedCornerShape(6.dp)) else Modifier),
                        contentAlignment = Alignment.Center,
                    ) { Image(painterResource(art), null, Modifier.fillMaxSize().padding(2.dp)) }
                }
            }
        }
    }
}

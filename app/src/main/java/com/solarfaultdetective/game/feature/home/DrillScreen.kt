package com.solarfaultdetective.game.feature.home

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.Drill
import com.solarfaultdetective.game.core.engine.DrillRecord
import com.solarfaultdetective.game.core.engine.ToolDef
import com.solarfaultdetective.game.designsystem.*

/**
 * Daily Tool Drill: five questions, each answered by choosing a component and a tool. A wrong pick gets feedback and
 * another try; only first-try answers earn the per-question XP. Finishing records the day once and updates the streak.
 * Progress inside today's drill survives rotation; leaving mid-drill simply restarts it next time (nothing is saved).
 */
@Composable
fun DrillScreen(
    cases: List<CaseDef>, record: DrillRecord, today: Long, scroll: ScrollState,
    onFinish: (firstTryCorrect: Int) -> Unit, onBack: () -> Unit,
) {
    val questions = remember(cases, today) { Drill.forDay(today, cases) }
    val tools = cases.first().tools
    var index by rememberSaveable { mutableIntStateOf(0) }
    var firstTry by rememberSaveable { mutableIntStateOf(0) }
    var missedThis by rememberSaveable { mutableStateOf(false) }
    var solvedThis by rememberSaveable { mutableStateOf(false) }
    var part by rememberSaveable { mutableStateOf<String?>(null) }
    var tool by rememberSaveable { mutableStateOf<String?>(null) }
    var feedback by rememberSaveable { mutableStateOf("") }
    // Whether today's XP was already counted when the drill was opened (finishing now must not flip this).
    val already by rememberSaveable { mutableStateOf(Drill.doneToday(record, today)) }

    SolarScreen("Daily Tool Drill", onBack, scroll = scroll) {
        if (index >= questions.size || questions.isEmpty()) {
            DrillSummary(record, today, firstTry, questions.size, already, onBack)
            return@SolarScreen
        }
        val q = questions[index]
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("QUESTION ${index + 1} OF ${questions.size}", color = HomePalette.BrassLight, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            SegmentBar(index + if (solvedThis) 1 else 0, questions.size, color = HomePalette.BrassLight)
        }
        Column(
            Modifier.fillMaxWidth().panel(Radius.Large, HomePalette.Line, HomePalette.Card).padding(14.dp).semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("From ${q.caseId} · ${q.caseTitle}", color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp)
            Text(q.prompt, color = Palette.Text, fontSize = 19.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold)
        }
        Text("Which part?", color = Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        ChoiceWrap(q.hotspots.map { it.first to it.second }, part, enabled = !solvedThis) { part = it; feedback = "" }
        Text("Which tool?", color = Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        ToolChoices(tools, tool, enabled = !solvedThis) { tool = it; feedback = "" }
        if (feedback.isNotBlank()) FeedbackPanel(
            if (solvedThis) "Correct" else "Not quite", tone = if (solvedThis) Tone.Success else Tone.Caution, body = feedback,
        )
        val p = part
        val t = tool
        if (!solvedThis) CtaButton(
            "Check answer", Modifier.fillMaxWidth(), locked = p == null || t == null,
            status = if (p == null || t == null) "Pick a part and a tool" else null,
            onClick = {
                if (p == null || t == null) return@CtaButton
                if (Drill.isCorrect(q, p, t)) {
                    solvedThis = true
                    if (!missedThis) firstTry += 1
                    val toolNames = tools.filter { it.id in q.tools }.joinToString(" or ") { it.label }
                    feedback = "The ${q.hotspotLabel} answers it: $toolNames." + if (missedThis) " No first-try XP this time." else " +${Drill.XP_PER_FIRST_TRY} XP."
                } else {
                    missedThis = true
                    feedback = if (p != q.hotspot) "That part cannot answer this question. Think about where the answer lives." else "Right part, but that tool will not show it. Try another tool."
                }
            },
        ) else CtaButton(
            if (index == questions.lastIndex) "Finish drill" else "Next question", Modifier.fillMaxWidth(),
            onClick = {
                val last = index == questions.lastIndex
                index += 1; part = null; tool = null; feedback = ""; missedThis = false; solvedThis = false
                if (last) onFinish(firstTry)
            },
        )
        SimulationNote("Practice only. Every reading in this game is simulated; no real equipment is involved.", Modifier.fillMaxWidth())
    }
}

@Composable
private fun DrillSummary(record: DrillRecord, today: Long, firstTry: Int, total: Int, alreadyBefore: Boolean, onBack: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().panel(Radius.Large, HomePalette.BrassMid, HomePalette.Card).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ArtImage("ui_drill", Modifier.size(84.dp))
        Text("Drill complete", color = Palette.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text("$firstTry of $total right first time", color = HomePalette.Body, fontSize = 14.sp)
        Text(
            if (alreadyBefore) "Today's XP was already counted. Come back tomorrow for a new drill." else "+${Drill.xpFor(firstTry)} XP",
            color = HomePalette.BrassLight, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
        )
        val streak = Drill.currentStreak(record, today)
        if (streak > 0) Text("Streak $streak · best ${record.bestStreak}", color = Palette.Muted, fontSize = 13.sp)
    }
    CtaButton("Back", Modifier.fillMaxWidth(), onClick = onBack)
}

/** Wrapping chips, one per component, each a 48dp target. */
@Composable
private fun ChoiceWrap(options: List<Pair<String, String>>, selected: String?, enabled: Boolean, onPick: (String) -> Unit) {
    val cols = if (LocalDensity.current.fontScale > 1.3f) 1 else 2
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.chunked(cols).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (id, label) ->
                    val on = id == selected
                    val shape = RoundedCornerShape(12.dp)
                    Box(
                        Modifier.weight(1f).heightIn(min = 48.dp).clip(shape)
                            .background(if (on) HomePalette.PanelBlue else Palette.Card, shape)
                            .border(if (on) 2.dp else 1.dp, if (on) Palette.Gold else Palette.Line, shape)
                            .clickable(enabled = enabled, role = Role.RadioButton) { onPick(id) }
                            .semantics { this.selected = on }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) { Text(label, color = if (on) Palette.Gold else Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                }
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Tool tiles with the real artwork in white wells. */
@Composable
private fun ToolChoices(tools: List<ToolDef>, selected: String?, enabled: Boolean, onPick: (String) -> Unit) {
    val cols = if (LocalDensity.current.fontScale > 1.3f) 2 else 3
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tools.chunked(cols).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { t ->
                    val on = t.id == selected
                    val shape = RoundedCornerShape(14.dp)
                    Column(
                        Modifier.weight(1f).clip(shape).background(HomePalette.Paper, shape)
                            .border(3.dp, if (on) Palette.Gold else Color.Transparent, shape)
                            .clickable(enabled = enabled, role = Role.RadioButton) { onPick(t.id) }
                            .clearAndSetSemantics { contentDescription = t.label; this.selected = on }
                            .padding(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        ArtImage(t.drawable, Modifier.size(48.dp))
                        Text(t.label, color = Palette.NavyDeep, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2)
                    }
                }
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

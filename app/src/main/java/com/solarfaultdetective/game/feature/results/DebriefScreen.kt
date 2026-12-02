package com.solarfaultdetective.game.feature.results

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.Engine
import com.solarfaultdetective.game.core.engine.MissionState
import com.solarfaultdetective.game.core.engine.Reading
import com.solarfaultdetective.game.designsystem.*

@Composable
fun DebriefScreen(case: CaseDef, state: MissionState, onReplay: () -> Unit, onHome: () -> Unit) {
    val sc = Engine.scoreBreakdown(case, state)
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Hero(case, sc.total, state.bestScore)
            // The lesson comes first: measured verification, then the explanation, then the detailed scoring.
            Verification(state.verification?.readings.orEmpty(), state.verification?.minutes ?: 0)
            Column(Modifier.fillMaxWidth().panel(Radius.Large).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (case.isService) "WHY IT WORKED" else "WHAT IT MEANT", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                Text(Engine.render(case, case.debrief), color = Palette.Text, fontSize = 14.5.sp, lineHeight = 21.sp)
            }
            Breakdown(
                sc,
                // Observation cases have no safe state; the same 20 points reward the explicit confirmation step.
                safetyLabel = if (case.isService) "Safety gate" else "Confirmation",
                wrong = state.wrongGuesses.size + state.wrongRepairs.size,
                repeats = state.duplicateTaps,
                incomplete = state.incompleteAttempts.size,
            )
            SimulationNote(case.disclaimer, Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
        }
        ActionRow(
            Modifier.background(Palette.Navy).padding(horizontal = 12.dp).padding(top = 10.dp, bottom = 8.dp),
            secondary = { m -> GhostButton("Return home", m, onClick = onHome) },
            primary = { m -> CtaButton("Replay case", m, onClick = onReplay) },
        )
    }
}

@Composable
private fun Hero(case: CaseDef, total: Int, best: Int) {
    var go by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { go = true }
    // Reduced motion (in-app switch or system remove-animations) fills the score ring at once.
    val progress by animateFloatAsState(if (go) total / 100f else 0f, tween(if (LocalReduceMotion.current) 0 else 1100), label = "score")
    Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(48.dp).background(Palette.Good.copy(alpha = 0.16f), CircleShape).border(2.dp, Palette.Good, CircleShape), contentAlignment = Alignment.Center) {
                SolarIcon(IconKind.Check, Palette.Good, 26.dp)
            }
            Spacer(Modifier.height(10.dp))
            Text(case.outcomeLabel.ifBlank { "CASE SOLVED" }, color = Palette.Good, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp, textAlign = TextAlign.Center)
            Text(case.label, color = Palette.Muted, fontSize = 13.sp)
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier.size(168.dp).semantics { contentDescription = "Score $total out of 100" },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val sw = 12.dp.toPx()
                    val inset = sw / 2
                    val arcSize = Size(size.width - sw, size.height - sw)
                    drawArc(Palette.LineSoft, 135f, 270f, false, Offset(inset, inset), arcSize, style = Stroke(sw, cap = StrokeCap.Round))
                    drawArc(Palette.Gold, 135f, 270f * progress, false, Offset(inset, inset), arcSize, style = Stroke(sw, cap = StrokeCap.Round))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$total", color = Palette.Text, fontSize = 56.sp, fontWeight = FontWeight.SemiBold, lineHeight = 60.sp)
                    Text("OUT OF 100", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.4.sp)
                }
            }
            if (best > 0) { Spacer(Modifier.height(8.dp)); Pill("BEST SCORE $best", Palette.Muted) }
        }
    }
}

@Composable
private fun Breakdown(sc: Engine.Score, safetyLabel: String, wrong: Int, repeats: Int, incomplete: Int) {
    Column(Modifier.fillMaxWidth().panel(Radius.Large).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("SCORE BREAKDOWN", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
        ScoreRow("Diagnosis", sc.diagnosis, 35)
        ScoreRow("Evidence", sc.evidence, 25)
        ScoreRow(safetyLabel, sc.safety, 20)
        ScoreRow("Verification", sc.verification, 15)
        ScoreRow("Efficiency", sc.efficiency, 5)
        Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.LineSoft))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat("Wrong picks", wrong, Modifier.weight(1f))
            Stat("Repeated inspections", repeats, Modifier.weight(1f))
        }
        Stat("Incomplete verifications", incomplete, Modifier.fillMaxWidth())
    }
}

@Composable
private fun ScoreRow(label: String, value: Int, max: Int) {
    val full = value >= max
    Row(
        Modifier.fillMaxWidth().heightIn(min = 24.dp).semantics { contentDescription = "$label $value of $max" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Palette.Text, fontSize = 14.sp, modifier = Modifier.weight(0.9f))
        Box(Modifier.weight(1f).height(8.dp).background(Palette.LineSoft, RoundedCornerShape(50))) {
            Box(
                Modifier.fillMaxHeight().fillMaxWidth(if (max == 0) 0f else (value.toFloat() / max).coerceIn(0f, 1f))
                    .background(if (full) Palette.Good else Palette.Gold, RoundedCornerShape(50)),
            )
        }
        Text("$value/$max", color = Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End, modifier = Modifier.width(52.dp))
    }
}

@Composable
private fun Stat(label: String, value: Int, modifier: Modifier) {
    Row(
        modifier.background(Palette.NavyDeep.copy(alpha = 0.6f), RoundedCornerShape(Radius.Medium)).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Palette.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f), lineHeight = 15.sp)
        Text("$value", color = Palette.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Verification(readings: List<Reading>, minutes: Int) {
    Column(Modifier.fillMaxWidth().panel(Radius.Large).padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text("VIRTUAL VERIFICATION", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
        if (minutes > 0) Text(
            "Your chosen checks, read from one $minutes-minute virtual window.",
            color = Palette.Muted, fontSize = 12.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 2.dp),
        )
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            Spacer(Modifier.weight(1f))
            Text("BEFORE", color = Palette.Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
            Text("AFTER", color = Palette.Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.weight(1.25f))
        }
        readings.forEachIndexed { i, r ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.LineSoft))
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 6.dp)
                    .semantics(mergeDescendants = true) {
                        contentDescription = "${r.label}: before ${r.before}, after ${r.after}, " +
                            (if (r.role == "WEAK") "unchanged, not proof" else if (r.ok) "passed" else "failed")
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    // A weak check (e.g. PV output) is neutral: it neither proves nor disproves charging.
                    val tint = if (r.role == "WEAK") Palette.Muted else if (r.ok) Palette.Good else Palette.Coral
                    Box(
                        Modifier.size(20.dp).background(tint.copy(alpha = 0.2f), CircleShape).border(1.dp, tint, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { if (r.role != "WEAK") SolarIcon(if (r.ok) IconKind.Check else IconKind.Close, tint, 12.dp) }
                    Spacer(Modifier.width(8.dp))
                    Text(r.label, color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 16.sp)
                }
                Text(r.before, color = Palette.Muted, fontSize = 13.sp, lineHeight = 16.sp, modifier = Modifier.weight(1f).padding(end = 6.dp))
                Text(r.after, color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 16.sp, modifier = Modifier.weight(1.25f))
            }
        }
    }
}

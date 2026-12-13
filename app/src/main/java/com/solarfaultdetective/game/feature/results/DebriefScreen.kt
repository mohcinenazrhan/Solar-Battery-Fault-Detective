package com.solarfaultdetective.game.feature.results

import com.solarfaultdetective.game.designsystem.Words
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import com.solarfaultdetective.game.core.engine.RealWorld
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import com.solarfaultdetective.game.feature.home.ArtImage
import com.solarfaultdetective.game.feature.home.BadgeArt
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.Engine
import com.solarfaultdetective.game.core.engine.MissionState
import com.solarfaultdetective.game.core.engine.Progression
import com.solarfaultdetective.game.core.engine.RunBadge
import com.solarfaultdetective.game.core.engine.Reading
import com.solarfaultdetective.game.designsystem.*

@Composable
fun DebriefScreen(case: CaseDef, state: MissionState, onReplay: () -> Unit, onReturn: () -> Unit, returnLabel: String) {
    val sc = Engine.scoreBreakdown(case, state)
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Hero(case, sc.total, state.bestScore)
            RunRewards(case, state)
            // The lesson comes first: measured verification, then the explanation, then the detailed scoring.
            Verification(state.verification?.readings.orEmpty(), state.verification?.minutes ?: 0)
            Column(Modifier.fillMaxWidth().sheenPanel().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (case.isService) "WHY IT WORKED" else "WHAT IT MEANT", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                Text(Engine.render(case, case.debrief), color = Palette.Text, fontSize = 14.5.sp, lineHeight = 21.sp)
            }
            case.realWorld?.let { RealWorldCard(it) }
            Breakdown(
                sc,
                // Observation cases have no safe state; the same 20 points reward the explicit confirmation step.
                safetyLabel = if (case.isService) "Safety gate" else "Confirmation",
                wrong = state.wrongGuesses.size + state.wrongRepairs.size,
                repeats = state.duplicateTaps,
                incomplete = state.incompleteAttempts.size,
                hints = state.hintsUsed,
            )
            SimulationNote(case.disclaimer, Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
        }
        ActionRow(
            Modifier.background(Palette.Navy).padding(horizontal = 12.dp).padding(top = 10.dp, bottom = 8.dp),
            // Finishing a case usually means moving on, so returning is the primary action; replay stays one tap away.
            secondary = { m -> GhostButton("Replay case", m, onClick = onReplay) },
            primary = { m -> CtaButton(returnLabel, m, onClick = onReturn) },
        )
    }
}

/** The real-life pattern behind the case: a field photograph, what happens at real homes, its tell-tale signs and who deals with it. */
@Composable
private fun RealWorldCard(rw: RealWorld) {
    val art = drawableId(rw.art)
    val shape = RoundedCornerShape(Radius.Large)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Palette.Card, shape)
            .border(if (Contrast.enabled) 2.dp else 1.dp, HomePalette.BrassMid.copy(alpha = 0.6f), shape),
    ) {
        if (art != 0) Image(
            painterResource(art), null, Modifier.fillMaxWidth().aspectRatio(2.2f),
            contentScale = ContentScale.Crop,
        )
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("IN THE REAL WORLD", color = HomePalette.BrassLight, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text(rw.headline, color = Palette.Text, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
            Text(rw.text, color = Palette.Text, fontSize = 14.5.sp, lineHeight = 21.sp)
            if (rw.signs.isNotEmpty()) {
                Text("TELL-TALE SIGNS", color = Palette.Muted, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.padding(top = 4.dp))
                rw.signs.forEach { sign ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SolarIcon(IconKind.Check, HomePalette.BrassLight, 14.dp, Modifier.padding(top = 3.dp))
                        Text(sign, Modifier.weight(1f), color = Palette.Text, fontSize = 14.sp, lineHeight = 20.sp)
                    }
                }
            }
            if (rw.handledBy.isNotBlank()) {
                Text("WHO HANDLES IT", color = Palette.Muted, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.padding(top = 4.dp))
                Text(rw.handledBy, color = Palette.Text, fontSize = 14.sp, lineHeight = 20.sp)
            }
        }
    }
}

/** Badges this run earned and the callout's XP (best score, first-solve bonus and every badge earned there). */
@Composable
private fun RunRewards(case: CaseDef, state: MissionState) {
    val run = Progression.runBadges(case, state)
    Column(
        Modifier.fillMaxWidth().panel(Radius.Large, HomePalette.BrassMid, HomePalette.Card).padding(14.dp)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ArtImage("ui_xp", Modifier.size(36.dp))
            Column(Modifier.weight(1f)) {
                Text("CALLOUT XP", color = HomePalette.BrassLight, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                Text("${Progression.caseXp(state)} XP", color = Palette.Text, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold)
            }
            Text("${Progression.badges(state).size}/${RunBadge.entries.size} badges", color = Palette.Muted, fontSize = 12.sp)
        }
        if (run.isEmpty()) Text("No badges this run. Replay without slips to earn them.", color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp)
        else run.forEach { b ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BadgeArt(b, earned = true, size = 44.dp)
                Column(Modifier.weight(1f)) {
                    Text(b.title, color = Palette.Text, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(b.detail, color = Palette.Muted, fontSize = 12.5.sp, lineHeight = 17.sp)
                }
            }
        }
    }
}

@Composable
private fun Hero(case: CaseDef, total: Int, best: Int) {
    var go by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { go = true }
    // Reduced motion (in-app switch or system remove-animations) fills the score ring at once.
    val progress by animateFloatAsState(if (go) total / 100f else 0f, tween(if (LocalReduceMotion.current) 0 else 1100), label = "score")
    val shape = RoundedCornerShape(Radius.Large)
    val stack = LocalDensity.current.fontScale >= 1.3f
    Box(
        Modifier.fillMaxWidth().padding(top = 4.dp).clip(shape)
            .background(Brush.verticalGradient(listOf(HomePalette.EnamelHigh, HomePalette.PanelBlue, HomePalette.EnamelDeep, Palette.NavyDeep)), shape)
            .background(Brush.radialGradient(listOf(HomePalette.BrassMid.copy(alpha = 0.22f), Color.Transparent), center = Offset(150f, 60f), radius = 520f), shape)
            .border(1.dp, Brush.verticalGradient(listOf(HomePalette.BrassLight.copy(alpha = 0.7f), Palette.Line)), shape),
    ) {
        val arc: @Composable (Boolean) -> Unit = { showUnit ->
            Box(Modifier.size(132.dp).semantics { contentDescription = "Score $total out of 100" }, contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val sw = 11.dp.toPx()
                    val inset = sw / 2
                    val arcSize = Size(size.width - sw, size.height - sw)
                    drawArc(Palette.Steel.copy(alpha = 0.26f), 135f, 270f, false, Offset(inset, inset), arcSize, style = Stroke(sw, cap = StrokeCap.Round))
                    drawArc(
                        Brush.linearGradient(listOf(Palette.PrimaryStart, HomePalette.BrassLight, HomePalette.BrassMid), Offset(0f, 0f), Offset(size.width, size.height)),
                        135f, 270f * progress, false, Offset(inset, inset), arcSize, style = Stroke(sw, cap = StrokeCap.Round),
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$total", color = Palette.Text, fontSize = 44.sp, fontWeight = FontWeight.SemiBold, lineHeight = 48.sp)
                    if (showUnit) Text("OUT OF 100", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp)
                }
            }
        }
        val info: @Composable (Alignment.Horizontal) -> Unit = { h ->
            Column(horizontalAlignment = h, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SolarIcon(IconKind.Check, Palette.Good, 16.dp)
                    Text(sentenceCase(case.outcomeLabel.ifBlank { "Case solved" }), color = Palette.Good, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
                }
                Text(
                    if (case.shortTitle.isBlank()) case.label else "${case.label} · ${case.shortTitle}",
                    color = Palette.Text, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold,
                )
                if (best > 0) {
                    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ArtImage("ui_best_score", Modifier.size(24.dp))
                        Text("BEST SCORE $best", color = HomePalette.BrassText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                    }
                }
            }
        }
        if (stack) {
            Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                arc(false)
                Text("OUT OF 100", Modifier.clearAndSetSemantics { }, color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp)
                info(Alignment.CenterHorizontally)
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                arc(true)
                Box(Modifier.weight(1f)) { info(Alignment.Start) }
            }
        }
    }
}

/** Panel with a gradual enamel-to-ink sheen instead of a flat fill. */
private fun Modifier.sheenPanel(): Modifier {
    val shape = RoundedCornerShape(Radius.Large)
    return clip(shape)
        .background(Brush.verticalGradient(listOf(Palette.CardHi, Palette.Card, Color(0xFF122133))), shape)
        .border(if (Contrast.enabled) 2.dp else 1.dp, Palette.Line, shape)
}

@Composable
private fun Breakdown(sc: Engine.Score, safetyLabel: String, wrong: Int, repeats: Int, incomplete: Int, hints: Int) {
    Column(Modifier.fillMaxWidth().sheenPanel().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("SCORE BREAKDOWN", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
        ScoreRow("Diagnosis", sc.diagnosis, 35)
        ScoreRow("Evidence", sc.evidence, 25)
        ScoreRow(safetyLabel, sc.safety, 20)
        ScoreRow("Verification", sc.verification, 15)
        ScoreRow("Efficiency", sc.efficiency, 5)
        Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.LineSoft))
        Stat("Wrong picks", wrong, Modifier.fillMaxWidth())
        Stat("Repeated inspections", repeats, Modifier.fillMaxWidth())
        Stat("Incomplete verifications", incomplete, Modifier.fillMaxWidth())
        Stat("Hints used", hints, Modifier.fillMaxWidth())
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
                    .progressFill(if (full) Palette.Good else Palette.Gold),
            )
        }
        Text("$value/$max", color = Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End, modifier = Modifier.width(52.dp))
    }
}

@Composable
private fun Stat(label: String, value: Int, modifier: Modifier) {
    Row(
        modifier.heightIn(min = 28.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Palette.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f), lineHeight = 15.sp)
        Text("$value", color = Palette.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Verification(readings: List<Reading>, minutes: Int) {
    Column(Modifier.fillMaxWidth().sheenPanel().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text("VIRTUAL VERIFICATION", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
        if (minutes > 0) Text(
            "Your chosen checks, read from one $minutes-minute virtual window.",
            color = Palette.Muted, fontSize = 12.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 2.dp),
        )
        Spacer(Modifier.height(4.dp))
        val stack = LocalDensity.current.fontScale >= 1.3f
        readings.forEachIndexed { i, r ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Brush.horizontalGradient(listOf(Palette.LineSoft, Palette.Line, Palette.LineSoft))))
            Column(
                Modifier.fillMaxWidth().padding(vertical = 10.dp)
                    .semantics(mergeDescendants = true) {
                        contentDescription = "${r.label}: before ${r.before}, after ${r.after}, " +
                            (if (r.role == "WEAK") "unchanged, not proof" else if (r.ok) "passed" else "failed")
                    },
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    // A weak check (e.g. PV output) is neutral: it neither proves nor disproves charging.
                    val tint = if (r.role == "WEAK") Palette.Muted else if (r.ok) Palette.Good else Palette.Coral
                    Box(
                        Modifier.size(20.dp).background(tint.copy(alpha = 0.2f), CircleShape).border(1.dp, tint, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { if (r.role != "WEAK") SolarIcon(if (r.ok) IconKind.Check else IconKind.Close, tint, 12.dp) }
                    Spacer(Modifier.width(8.dp))
                    Text(r.label, color = Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 18.sp, modifier = Modifier.weight(1f))
                }
                val before: @Composable (Modifier) -> Unit = { m ->
                    Column(m) {
                        Text("BEFORE", color = Palette.Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        Text(readable(r.before), color = Palette.Muted, fontSize = 14.sp, lineHeight = 19.sp)
                    }
                }
                val after: @Composable (Modifier) -> Unit = { m ->
                    Column(m) {
                        Text("AFTER", color = HomePalette.BrassText, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        Text(readable(r.after), color = Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 19.sp)
                    }
                }
                if (stack) {
                    Column(Modifier.padding(start = 28.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        before(Modifier.fillMaxWidth()); after(Modifier.fillMaxWidth())
                    }
                } else {
                    Row(Modifier.fillMaxWidth().padding(start = 28.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        before(Modifier.weight(1f)); after(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** "EXPECTED · NO REPAIR NEEDED" -> "Expected · no repair needed"; mixed-case text is left as authored. */
private fun sentenceCase(t: String): String =
    if (t.any { it.isLowerCase() }) t else t.lowercase(java.util.Locale.US).replaceFirstChar { it.uppercase() }

/** Same spelling as the notebook and the verify sheet: codes and all-caps statuses read as plain words. */
private fun readable(v: String): String = Words.status(v)

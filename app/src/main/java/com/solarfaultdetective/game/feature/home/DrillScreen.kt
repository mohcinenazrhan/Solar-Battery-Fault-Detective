package com.solarfaultdetective.game.feature.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.DailyJob
import com.solarfaultdetective.game.core.engine.DailyOption
import com.solarfaultdetective.game.core.engine.DailyQuestion
import com.solarfaultdetective.game.core.engine.Drill
import com.solarfaultdetective.game.core.engine.DrillRecord
import com.solarfaultdetective.game.designsystem.*
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** The three rounds of a daily job: One Job, One Tool, One Principle. */
internal enum class DailyStage(val title: String, val icon: IconKind) {
    JOB("Job", IconKind.Help), TOOL("Tool", IconKind.Bolt), PRINCIPLE("Principle", IconKind.Info),
}

/**
 * Daily job: diagnose a callout, pick the tool that shows it, then pick the clue that proves it. A wrong pick explains
 * itself and stays marked; only first-try answers earn the per-round XP. Finishing records the day once; replays the
 * same day are practice only. Progress inside the job survives rotation.
 */
@Composable
fun DrillScreen(
    cases: List<CaseDef>, record: DrillRecord, today: Long, scroll: ScrollState,
    onFinish: (firstTryCorrect: Int) -> Unit, onBack: () -> Unit,
) {
    val daily = remember(cases, today) { Drill.forDay(today, cases) }
    val practiceOnly by rememberSaveable { mutableStateOf(Drill.doneToday(record, today)) }
    var stageIndex by rememberSaveable { mutableIntStateOf(0) }
    var tried by rememberSaveable { mutableStateOf(listOf<String>()) }
    var solved by rememberSaveable { mutableStateOf(false) }
    var last by rememberSaveable { mutableStateOf<String?>(null) }
    var firstTry by rememberSaveable { mutableIntStateOf(0) }
    var finished by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(stageIndex, finished) { if (stageIndex > 0 || finished) scroll.animateScrollTo(0) }

    SolarScreen("Daily job", onBack, scroll = scroll) {
        if (daily == null) { Text("No daily job today.", color = Palette.Muted); return@SolarScreen }
        val stage = DailyStage.entries[stageIndex]
        DailyHeader(daily, practiceOnly, stage, solved, finished)
        if (finished) {
            DailySummary(record, today, firstTry, practiceOnly, onBack)
            return@SolarScreen
        }
        val question = when (stage) { DailyStage.JOB -> daily.job; DailyStage.TOOL -> daily.tool; DailyStage.PRINCIPLE -> daily.principle }
        val lastPick = question.options.firstOrNull { it.id == last }
        val brief = remember(daily) { cases.firstOrNull { it.id == daily.caseId }?.let(::symptomLine) ?: daily.title }
        DailyBubble(stage, brief, solved, tried.isNotEmpty(), lastPick)
        val pick: (DailyOption) -> Unit = { o ->
            if (!solved && o.id !in tried) {
                last = o.id
                if (o.correct) { solved = true; if (tried.isEmpty()) firstTry += 1 } else tried = tried + o.id
            }
        }
        when (stage) {
            DailyStage.JOB -> QuestionCard("ONE JOB · WHAT'S GOING ON?", question, tried, solved, pick)
            DailyStage.TOOL -> ToolRoundCard(question, tried, solved, pick)
            DailyStage.PRINCIPLE -> QuestionCard("ONE PRINCIPLE · WHY?", question, tried, solved, pick)
        }
        AnimatedVisibility(solved, enter = fadeIn(), exit = fadeOut()) {
            CtaButton(
                if (stage == DailyStage.PRINCIPLE) "Finish today's job" else "Next: ${DailyStage.entries[stageIndex + 1].title}",
                Modifier.fillMaxWidth(),
                onClick = {
                    if (!solved) return@CtaButton
                    if (stage == DailyStage.PRINCIPLE) { finished = true; if (!practiceOnly) onFinish(firstTry) }
                    else { stageIndex += 1; tried = emptyList(); solved = false; last = null }
                },
            )
        }
        SimulationNote("Practice only. Every reading in this game is simulated; no real equipment is involved.", Modifier.fillMaxWidth())
    }
}

@Composable
private fun DailyHeader(daily: DailyJob, practiceOnly: Boolean, stage: DailyStage, solved: Boolean, finished: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                if (practiceOnly) "DAILY JOB · PRACTICE REPLAY" else "DAILY JOB · ${daily.location.uppercase(Locale.US)}",
                color = Palette.Gold, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp,
            )
            Text(daily.title, color = Color.White, fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.Black)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DailyStage.entries.forEach { s ->
                val complete = finished || s.ordinal < stage.ordinal || (s == stage && solved)
                val current = !finished && s == stage
                val fill by animateColorAsState(if (complete) Palette.Good else if (current) Palette.Gold else Color.White.copy(alpha = 0.08f), label = "fill")
                val ink = if (complete || current) Palette.NavyDeep else Palette.Muted
                Row(
                    Modifier.weight(1f).background(fill, RoundedCornerShape(50)).padding(vertical = 7.dp)
                        .clearAndSetSemantics { contentDescription = "${s.title}: " + if (complete) "done" else if (current) "current" else "to come" },
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    SolarIcon(if (complete) IconKind.Check else s.icon, ink, 13.dp)
                    Spacer(Modifier.width(4.dp))
                    Text(s.title, color = ink, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}

/** A speaker for each round: the customer, the field bot, the mentor. */
@Composable
private fun DailyBubble(stage: DailyStage, brief: String, solved: Boolean, missed: Boolean, lastPick: DailyOption?) {
    val (speaker, icon, accent, text) = when (stage) {
        DailyStage.JOB -> Quad(
            "Customer", IconKind.Sun, Palette.SolarBlue,
            if (lastPick != null && (solved || missed)) lastPick.reason else "$brief What's going on?",
        )
        DailyStage.TOOL -> Quad(
            "Volt · field bot", IconKind.Bolt, Palette.Gold,
            lastPick?.reason ?: "Right diagnosis. Now pick the kit for the next reading.",
        )
        DailyStage.PRINCIPLE -> Quad(
            "Sam · mentor", IconKind.Check, Palette.Good,
            when {
                solved && !missed -> "Spot on, first time. That's how a diagnosis holds up."
                solved -> "That's it. Worth remembering why the others didn't fit."
                lastPick != null -> lastPick.reason
                else -> "Last one. What proves it?"
            },
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top, modifier = Modifier.semantics(mergeDescendants = true) {}) {
        Box(Modifier.size(42.dp).background(accent.copy(alpha = 0.18f), CircleShape).border(1.5.dp, accent, CircleShape), contentAlignment = Alignment.Center) {
            SolarIcon(icon, accent, 20.dp)
        }
        Column(
            Modifier.weight(1f).background(HomePalette.Card, RoundedCornerShape(4.dp, 18.dp, 18.dp, 18.dp))
                .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(4.dp, 18.dp, 18.dp, 18.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(speaker.uppercase(Locale.US), color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text(text, color = Palette.Text, fontSize = 14.sp, lineHeight = 19.sp)
        }
    }
}

private data class Quad(val a: String, val b: IconKind, val c: Color, val d: String)

@Composable
private fun QuestionCard(eyebrow: String, q: DailyQuestion, tried: List<String>, solved: Boolean, onPick: (DailyOption) -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(HomePalette.Card, RoundedCornerShape(22.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(eyebrow, color = Palette.SolarBlue, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
        Text(q.prompt, color = Color.White, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold)
        q.options.forEach { o ->
            val wrong = o.id in tried
            val right = solved && o.correct
            val tint = if (right) Palette.Good else if (wrong) Palette.Coral else Palette.Line
            val shape = RoundedCornerShape(14.dp)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(shape)
                    .background(if (right) Palette.Good.copy(alpha = 0.14f) else if (wrong) Palette.Coral.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.05f), shape)
                    .border(if (right || wrong) 2.dp else 1.dp, tint, shape)
                    .clickable(enabled = !solved && !wrong, role = Role.Button) { onPick(o) }
                    .semantics { contentDescription = o.label + if (right) ", correct" else if (wrong) ", not right" else "" }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(o.label, color = if (wrong) Palette.Muted else Palette.Text, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (right || wrong) SolarIcon(if (right) IconKind.Check else IconKind.Close, tint, 20.dp)
            }
        }
    }
}

@Composable
private fun ToolRoundCard(q: DailyQuestion, tried: List<String>, solved: Boolean, onPick: (DailyOption) -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(HomePalette.Card, RoundedCornerShape(22.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("ONE TOOL · PICK FROM THE VAN", color = Palette.SolarBlue, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
        Text(q.prompt, color = Color.White, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold)
        q.options.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { o ->
                    val wrong = o.id in tried
                    val right = solved && o.correct
                    val tint = if (right) Palette.Good else if (wrong) Palette.Coral else Color.Transparent
                    val shape = RoundedCornerShape(18.dp)
                    Box(
                        Modifier.weight(1f).fillMaxHeight().clip(shape).background(HomePalette.Paper, shape).border(3.5.dp, tint, shape)
                            .clickable(enabled = !solved && !wrong, role = Role.Button) { onPick(o) }
                            .clearAndSetSemantics { contentDescription = o.label + if (right) ", correct" else if (wrong) ", not right" else "" },
                    ) {
                        Column(Modifier.fillMaxWidth().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            o.art?.let { ArtImage(it, Modifier.fillMaxWidth().height(74.dp).alpha(if (wrong) 0.45f else 1f)) }
                            Text(o.label, color = Palette.NavyDeep, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2)
                        }
                        if (right || wrong) Box(
                            Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).background(tint, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { SolarIcon(if (right) IconKind.Check else IconKind.Close, Color.White, 14.dp) }
                    }
                }
                repeat(2 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun DailySummary(record: DrillRecord, today: Long, firstTry: Int, practiceOnly: Boolean, onBack: () -> Unit) {
    val streak = Drill.currentStreak(record, today)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (!practiceOnly) {
            StreakBadge(streak, lit = true, big = true)
            Text(if (streak > 1) "$streak-day run" else "Day one of your run", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
        } else {
            SolarIcon(IconKind.Check, Palette.Good, 54.dp)
            Text("Practice complete", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
        }
        Text(
            "$firstTry of ${Drill.ROUNDS} right first time." + if (practiceOnly) " Today's XP is already in the bag." else "",
            color = Palette.Muted, fontSize = 14.sp, textAlign = TextAlign.Center,
        )
        WeekStrip(record, today, Modifier.background(HomePalette.Card, RoundedCornerShape(16.dp)).padding(12.dp))
        if (!practiceOnly) Row(
            Modifier.background(Palette.Gold.copy(alpha = 0.14f), RoundedCornerShape(50)).border(1.dp, Palette.Gold.copy(alpha = 0.5f), RoundedCornerShape(50))
                .padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ArtImage("ui_xp", Modifier.size(20.dp))
            Text("+${Drill.xpFor(firstTry)} XP", color = Palette.Gold, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        Text("No pressure: one rest day never breaks your run.", color = Palette.Muted, fontSize = 12.sp, textAlign = TextAlign.Center)
        CtaButton("Back to Home", Modifier.fillMaxWidth(), onClick = onBack)
    }
}

/** Run length with a sun that lights up once today's job is done. */
@Composable
internal fun StreakBadge(streak: Int, lit: Boolean, big: Boolean = false) {
    val scale = if (big) 1.6f else 1f
    Column(
        Modifier.width(54.dp * scale).clearAndSetSemantics { contentDescription = "Daily run: $streak day${if (streak == 1) "" else "s"}" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SolarIcon(IconKind.Sun, if (streak > 0 && lit) Palette.Gold else Palette.Muted, 24.dp * scale)
        Text("$streak", color = Color.White, fontSize = 16.sp * scale, fontWeight = FontWeight.Black)
        Text(if (streak == 1) "DAY" else "DAYS", color = Palette.Muted, fontSize = 8.sp * scale, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
    }
}

/** The last seven days, ending today. */
@Composable
internal fun WeekStrip(record: DrillRecord, today: Long, modifier: Modifier = Modifier) {
    val played = (0 until 7).count { Drill.playedOn(record, today - it) }
    Row(
        modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "Practised on $played of the last 7 days" },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (back in 6 downTo 0) {
            val day = today - back
            val on = Drill.playedOn(record, day)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    Modifier.size(22.dp).background(if (on) Palette.Gold else Color.White.copy(alpha = if (back == 0) 0.18f else 0.08f), CircleShape)
                        .border(1.5.dp, if (back == 0) Palette.Gold else Color.Transparent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { if (on) SolarIcon(IconKind.Check, Palette.NavyDeep, 11.dp) }
                Text(
                    LocalDate.ofEpochDay(day).dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                    color = if (back == 0) Color.White else Palette.Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

/** Home card inviting today's optional daily job. */
@Composable
internal fun DailyJobCard(cases: List<CaseDef>, drill: DrillRecord, today: Long, onOpen: () -> Unit) {
    val daily = remember(cases, today) { Drill.forDay(today, cases) } ?: return
    val done = Drill.doneToday(drill, today)
    val accent = if (done) Palette.Good else Palette.Gold
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier.fillMaxWidth().background(HomePalette.Card.copy(alpha = 0.92f), shape).border(1.4.dp, accent.copy(alpha = 0.55f), shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (done) "DAILY JOB · DONE" else "DAILY JOB · ABOUT 2 MIN", color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                Text(daily.title, color = Color.White, fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.Black)
                Text(daily.location, color = Palette.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            StreakBadge(Drill.currentStreak(drill, today), lit = done)
        }
        val wide = LocalDensity.current.fontScale < 1.3f
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DailyStage.entries.forEach { s ->
                Row(
                    Modifier.background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(50)).padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    if (wide) SolarIcon(s.icon, if (done) Palette.Good else Color.White, 12.dp)
                    Text(s.title, color = if (done) Palette.Good else Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
        WeekStrip(drill, today)
        if (done) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SolarIcon(IconKind.Check, Palette.Good, 17.dp)
            Text("That's today sorted. A new job lands tomorrow.", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(
                "Replay", color = Palette.SolarBlue, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClickLabel = "Practise again without rewards", onClick = onOpen)
                    .heightIn(min = 48.dp).wrapContentHeight().padding(horizontal = 8.dp),
            )
        } else CtaButton("Start today's job", Modifier.fillMaxWidth(), onClick = onOpen)
        Text(
            "Optional. Up to ${Drill.xpFor(Drill.ROUNDS)} XP a day. One rest day never breaks your run.",
            color = Palette.Muted, fontSize = 11.sp, lineHeight = 15.sp,
        )
    }
}

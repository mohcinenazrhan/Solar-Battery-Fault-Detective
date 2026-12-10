package com.solarfaultdetective.game.feature.home

import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import com.solarfaultdetective.game.core.engine.DailyChallenge
import com.solarfaultdetective.game.core.engine.DailyTimer
import com.solarfaultdetective.game.core.engine.DailyVisuals
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.serialization.json.Json
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.DailyJob
import com.solarfaultdetective.game.core.engine.DailyOption
import com.solarfaultdetective.game.core.engine.DailyQuestion
import com.solarfaultdetective.game.core.engine.DailyProgress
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
 * [today] is the day this screen was opened on, pinned by the caller so the job never changes under the player at
 * midnight. [onFinish] receives the finished first attempt and the clock it was played against (0 = untimed).
 */
@Composable
fun DrillScreen(
    cases: List<CaseDef>, record: DrillRecord, today: Long, scroll: ScrollState,
    onProgress: (DailyProgress) -> Boolean, onFinish: (DailyProgress, Int) -> Boolean, onBack: () -> Unit,
) {
    // Built once per visit from the record as it was on entry: finishing (which updates the record) never swaps the job.
    val daily = remember(cases, today) { Drill.jobFor(record, today, cases) }
    if (daily == null) {
        SolarScreen("Daily job", onBack, scroll = scroll) { Text("No daily job today.", color = Palette.Muted) }
        return
    }
    val case = remember(cases, daily.caseId) { cases.first { it.id == daily.caseId } }
    val visual = remember(case, daily) { DailyVisuals.of(case, daily) }
    val slot = remember(cases, today) { Drill.rotationSlot(today, Drill.catalog(cases)) }
    val key = daily.id.ifBlank { daily.caseId }
    val practiceOnly = rememberSaveable(today, key) { Drill.doneToday(record, today) }
    // The clock is offered once the player has completed enough jobs; practice after unlock always offers it.
    val target = DailyChallenge.targetSeconds(maxOf(daily.tier, if (practiceOnly) DailyChallenge.tier(record.daysPlayed) else 0))
    // Practice never touches the saved record, so it survives Activity recreation here instead (guarded by day and job).
    val practiceSaver = Saver<DailyProgress, String>(
        save = { Json.encodeToString(DailyProgress.serializer(), it) },
        restore = { s -> Drill.restorePractice(runCatching { Json.decodeFromString(DailyProgress.serializer(), s) }.getOrNull(), today, daily) },
    )
    var practice by rememberSaveable(today, key, stateSaver = practiceSaver) { mutableStateOf(Drill.fresh(today, daily)) }
    var completedScore by rememberSaveable(today, key) { mutableIntStateOf(-1) }
    var completedMs by rememberSaveable(today, key) { mutableLongStateOf(-1L) }
    var saveFailed by rememberSaveable(today, key) { mutableStateOf(false) }
    val progress = if (practiceOnly) practice else Drill.resume(record, today, daily)
    val stage = DailyStage.entries[progress.round]
    val finished = completedScore >= 0
    val question = daily.question(progress.round)
    var selected by rememberSaveable(today, key, progress.round) { mutableStateOf<String?>(null) }
    val selectedOption = question.options.firstOrNull { it.id == selected && it.id !in progress.tried }
    val lastPick = question.options.firstOrNull { it.id == progress.last }
    val scope = rememberCoroutineScope()
    LaunchedEffect(progress.round, finished) { scroll.scrollTo(0) }

    // Live clock: counts only while this screen is resumed and the job is open; stored with every answer and on pause.
    val timed = progress.timed && target > 0
    var liveMs by remember(today, key) { mutableLongStateOf(progress.elapsedMs) }
    if (liveMs < progress.elapsedMs) liveMs = progress.elapsedMs
    val running = timed && !progress.finished && !finished
    var resumed by remember { mutableStateOf(true) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latest by rememberUpdatedState(Triple(progress, liveMs, running))
    fun persistClock() {
        val (p, ms, run) = latest
        if (!run) return
        val next = DailyTimer.tick(p, ms - p.elapsedMs)
        if (next == p) return
        if (practiceOnly) practice = next else onProgress(next)
    }
    DisposableEffect(lifecycle) {
        resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> resumed = true
                Lifecycle.Event.ON_PAUSE -> { resumed = false; persistClock() }
                else -> Unit
            }
        }
        lifecycle.addObserver(obs)
        // Leaving the screen (Back or Home) pauses the clock where it stands.
        onDispose { lifecycle.removeObserver(obs); persistClock() }
    }
    LaunchedEffect(running, resumed) {
        if (!running || !resumed) return@LaunchedEffect
        var last = SystemClock.elapsedRealtime()
        while (true) {
            delay(250)
            val now = SystemClock.elapsedRealtime()
            liveMs += now - last
            last = now
        }
    }

    fun update(next: DailyProgress) {
        if (next == progress) return
        if (practiceOnly) practice = next else saveFailed = !onProgress(next)
    }

    fun pick(option: DailyOption) {
        update(Drill.answer(progress, daily, option.id, liveMs))
        scope.launch { scroll.animateScrollTo(0) }
    }

    SolarScreen("Daily Job", onBack, scroll = scroll, bottomBar = {
        if (saveFailed) Text("Progress could not be saved. Try again.", color = Palette.Caution, fontSize = 13.sp)
        if (timed && !finished) TimerBar(if (progress.finished) progress.elapsedMs else liveMs, target, progress.finished)
        when {
            finished -> CtaButton("Back to Home", Modifier.fillMaxWidth(), onClick = onBack)
            progress.solved -> CtaButton(
                if (progress.finished) if (practiceOnly) "Finish practice" else "Finish job"
                else "Next: " + DailyStage.entries[progress.round + 1].title,
                Modifier.fillMaxWidth(),
            ) {
                if (!progress.finished) update(Drill.advance(progress).copy(elapsedMs = if (timed) maxOf(liveMs, progress.elapsedMs) else progress.elapsedMs))
                else if (practiceOnly || onFinish(progress, if (timed) target else 0)) {
                    completedMs = if (timed) progress.elapsedMs else -1L
                    completedScore = progress.firstTry
                } else saveFailed = true
            }
            stage == DailyStage.TOOL -> CtaButton("Apply tool", Modifier.fillMaxWidth(), locked = selectedOption == null) {
                selectedOption?.let(::pick)
            }
        }
    }) {
        if (finished) {
            DailySummary(record, today, completedScore, practiceOnly, completedMs, target)
            EvidenceChartCard(visual.chart)
        } else {
            DailyHeader(daily, practiceOnly, stage, progress.solved, slot)
            if (!progress.started) ModeChooser(progress.timed, target, Drill.completedBefore(record, today), practiceOnly) { on ->
                val next = Drill.setTimed(progress, on)
                if (next == progress) return@ModeChooser
                liveMs = 0
                update(next)
            }
            if (lastPick != null) {
                FeedbackPanel(
                    if (stage == DailyStage.TOOL) lastPick.findingTitle else if (lastPick.correct) "Correct" else "Try again",
                    tone = if (lastPick.correct) Tone.Success else Tone.Caution,
                    body = listOf(lastPick.finding, lastPick.reason).filter(String::isNotBlank).joinToString(" "),
                )
            }
            val evidenceIn = stage == DailyStage.PRINCIPLE || (stage == DailyStage.TOOL && progress.solved)
            when (stage) {
                DailyStage.JOB -> {
                    WorkOrder(daily)
                    // Evidence first, then the question: the player reads the power picture before seeing the answers.
                    PowerFlowCard(visual.flow, revealed = false)
                    QuestionCard("DIAGNOSIS", question, progress.tried, progress.solved, ::pick, showArt = true)
                }
                DailyStage.TOOL -> {
                    DailyScenePreview(visual, daily.part)
                    if (!progress.solved) ToolRoundCard(question, daily.part, progress.tried, selected) { selected = it.id }
                    else EvidenceChartCard(visual.chart)
                }
                DailyStage.PRINCIPLE -> {
                    QuestionCard("WHAT IT SHOWS", question, progress.tried, progress.solved, ::pick)
                    EvidenceChartCard(visual.chart, showTakeaway = progress.solved)
                }
            }
            if (evidenceIn) PowerFlowCard(visual.flow, revealed = true)
        }
    }
}

/** Standard (no clock) stays the default; the timed run is the same job against a transparent target. */
@Composable
private fun ModeChooser(timed: Boolean, target: Int, completed: Int, practice: Boolean, onChange: (Boolean) -> Unit) {
    val xp = if (practice) "0 XP" else "Up to ${Drill.STANDARD_MAX_XP} XP"
    val timedXp = if (practice) "0 XP" else "Up to ${Drill.TIMED_MAX_XP} XP"
    val xpNote = if (practice) "Practice earns 0 XP: today's job is already scored."
    else "${Drill.COMPLETION_XP} XP to finish + ${Drill.XP_PER_FIRST_TRY} per first-try round." +
        if (target > 0) " Timed: +${Drill.TIMED_BONUS_XP} XP if finished within the target." else ""
    if (target <= 0) {
        val left = DailyChallenge.TIMER_UNLOCK - completed
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ModeChip("Standard", "No clock · $xp", true, Modifier.fillMaxWidth()) { onChange(false) }
            Text(xpNote, color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp)
            Text(
                "Timed runs unlock after ${DailyChallenge.TIMER_UNLOCK} completed daily jobs ($left to go). No clock today: take your time.",
                color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp,
            )
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ModeChip("Standard", "No clock · $xp", !timed, Modifier.weight(1f).fillMaxHeight(), enabled = !timed) { onChange(false) }
            ModeChip("Timed", "Target ${DailyTimer.clock(target * 1000L)} · $timedXp", timed, Modifier.weight(1f).fillMaxHeight()) { onChange(true) }
        }
        Text(
            if (timed) "Timed run locked: the clock is running and can't be switched off. It pauses when you leave."
            else "Choosing Timed starts the clock right away and locks it in for this job.",
            color = Palette.Gold, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold,
        )
        Text("$xpNote The clock pauses when you leave and you can still finish after it runs out.",
            color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp)
    }
}

@Composable
private fun ModeChip(title: String, detail: String, on: Boolean, modifier: Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier.heightIn(min = 56.dp).clip(shape)
            .background(if (on) Palette.Gold.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.05f), shape)
            .border(if (on) 2.dp else 1.dp, if (on) Palette.Gold else Palette.Line, shape)
            .selectable(selected = on, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, color = Color.White, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold)
        Text(detail, color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp)
    }
}

/** Pinned clock: remaining time against the target, then a calm "time's up" that never blocks finishing. */
@Composable
private fun TimerBar(elapsedMs: Long, target: Int, stopped: Boolean) {
    val left = DailyTimer.remainingMs(elapsedMs, target)
    val over = left == 0L
    val tint = if (over) Palette.Caution else Palette.Gold
    val text = when {
        stopped -> "Clock stopped at ${DailyTimer.clock(elapsedMs)} of ${DailyTimer.clock(target * 1000L)}"
        over -> "Time's up. Keep going: the job still counts."
        else -> "${DailyTimer.clock(left)} left"
    }
    Column(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
            contentDescription = if (stopped || over) text else "Timed run: ${DailyTimer.spoken(left)} left"
        },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SolarIcon(IconKind.Bolt, tint, 16.dp)
            Text(text, color = tint, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, fontFamily = SolarFonts.Mono,
                modifier = Modifier.semantics { if (over && !stopped) liveRegion = LiveRegionMode.Polite })
        }
        XpBar((left / (target * 1000f)).coerceIn(0f, 1f), color = tint, height = 5.dp)
    }
}

@Composable
private fun WorkOrder(daily: DailyJob) {
    Column(Modifier.fillMaxWidth().panel(Radius.Large).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(daily.symptom, color = Palette.Text, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
        daily.readings.forEach { reading ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(reading.label, color = Palette.Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text(reading.value, color = Palette.Text, fontFamily = SolarFonts.Mono, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun DailyHeader(daily: DailyJob, practiceOnly: Boolean, stage: DailyStage, solved: Boolean, slot: Pair<Int, Int>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                if (practiceOnly) "DAILY JOB · PRACTICE REPLAY" else "DAILY JOB · ${daily.location.uppercase(Locale.US)}",
                color = Palette.Gold, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp,
            )
            Text(daily.title, color = Color.White, fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold, fontFamily = SolarFonts.Display)
            if (daily.objective.isNotBlank()) Text("Objective: ${daily.objective}", color = Palette.Text, fontSize = 14.sp, lineHeight = 19.sp)
            Text(
                (if (daily.legacy) "" else "Job ${slot.first} of ${slot.second} in the rotation · ") + DailyChallenge.NAMES[daily.tier.coerceIn(0, 3)] + " level",
                color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DailyStage.entries.forEach { s ->
                val complete = s.ordinal < stage.ordinal || (s == stage && solved)
                val current = s == stage
                val fill by animateColorAsState(if (complete) Palette.Good else if (current) Palette.Gold else Color.White.copy(alpha = 0.08f), label = "fill")
                val ink = if (complete || current) Palette.NavyDeep else Palette.Muted
                Row(
                    Modifier.weight(1f).background(fill, RoundedCornerShape(50)).padding(vertical = 7.dp)
                        .clearAndSetSemantics { contentDescription = "${s.title}: " + if (complete) "done" else if (current) "current" else "to come" },
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    SolarIcon(if (complete) IconKind.Check else s.icon, ink, 13.dp)
                    Spacer(Modifier.width(4.dp))
                    Text(if (LocalDensity.current.fontScale > 1.35f) (s.ordinal + 1).toString() else s.title, color = ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun QuestionCard(eyebrow: String, q: DailyQuestion, tried: List<String>, solved: Boolean, onPick: (DailyOption) -> Unit, showArt: Boolean = false) {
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
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Same diagnosis art as the mission's Choose diagnosis sheet.
                val art = if (showArt) drawableId(com.solarfaultdetective.game.feature.mission.hypothesisArt(o.id)) else 0
                if (art != 0) androidx.compose.foundation.Image(
                    androidx.compose.ui.res.painterResource(art), null,
                    Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(HomePalette.Cream),
                    alpha = if (wrong) 0.45f else 1f,
                )
                Text(o.label, color = if (wrong) Palette.Muted else Palette.Text, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (right || wrong) SolarIcon(if (right) IconKind.Check else IconKind.Close, tint, 20.dp)
            }
        }
    }
}

@Composable
private fun ToolRoundCard(q: DailyQuestion, part: String, tried: List<String>, selected: String?, onPick: (DailyOption) -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(HomePalette.Card, RoundedCornerShape(22.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("VIRTUAL COMPONENT · " + part.uppercase(Locale.US), color = Palette.SolarBlue, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
        Text(q.prompt, color = Color.White, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold)
        val columns = if (LocalDensity.current.fontScale > 1.35f) 1 else 2
        q.options.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { o ->
                    val wrong = o.id in tried
                    val chosen = !wrong && o.id == selected
                    val tint = if (wrong) Palette.Coral else if (chosen) Palette.Gold else Color.Transparent
                    val shape = RoundedCornerShape(18.dp)
                    Box(
                        Modifier.weight(1f).fillMaxHeight().clip(shape).background(HomePalette.Paper, shape).border(3.5.dp, tint, shape)
                            .clickable(enabled = !wrong, role = Role.Button) { onPick(o) }
                            .semantics(mergeDescendants = true) { contentDescription = o.label + if (wrong) ", try another tool" else if (chosen) ", selected" else "" },
                    ) {
                        Column(Modifier.fillMaxWidth().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            o.art?.let { ArtImage(it, Modifier.fillMaxWidth().height(48.dp).alpha(if (wrong) 0.45f else 1f)) }
                            Text(o.label, color = Palette.NavyDeep, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, minLines = 2)
                        }
                        if (wrong) Box(
                            Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).background(tint, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { SolarIcon(IconKind.Close, Color.White, 14.dp) }
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun DailySummary(record: DrillRecord, today: Long, firstTry: Int, practiceOnly: Boolean, timedMs: Long, target: Int) {
    val streak = Drill.currentStreak(record, today)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ArtImage("daily_job_verified", Modifier.size(88.dp))
        if (!practiceOnly) {
            Text(if (streak > 1) "$streak-day run" else "Day one of your run", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
        } else {
            Text("Practice complete", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
        }
        Text(
            "$firstTry of ${Drill.ROUNDS} right first time." + if (practiceOnly) " Today's XP is already in the bag." else "",
            color = Palette.Muted, fontSize = 14.sp, textAlign = TextAlign.Center,
        )
        if (timedMs >= 0 && target > 0) {
            val beat = DailyTimer.onTarget(timedMs, target)
            FeedbackPanel(
                if (beat) "On target: ${DailyTimer.clock(timedMs)} of ${DailyTimer.clock(target * 1000L)}"
                else "Finished in ${DailyTimer.clock(timedMs)}, target ${DailyTimer.clock(target * 1000L)}",
                tone = if (beat) Tone.Success else Tone.Neutral,
                body = when {
                    practiceOnly -> if (beat) "Fast and correct. Practice earns 0 XP." else "Over the target. Practice earns 0 XP."
                    beat -> "Fast and correct: +${Drill.TIMED_BONUS_XP} XP timed bonus earned."
                    else -> "Over the target, so no timed bonus. The job still counts in full."
                },
            )
        }
        WeekStrip(record, today, Modifier.background(HomePalette.Card, RoundedCornerShape(16.dp)).padding(12.dp))
        if (!practiceOnly) Row(
            Modifier.background(Palette.Gold.copy(alpha = 0.14f), RoundedCornerShape(50)).border(1.dp, Palette.Gold.copy(alpha = 0.5f), RoundedCornerShape(50))
                .padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ArtImage("ui_xp", Modifier.size(20.dp))
            val award = Drill.award(firstTry, timedMs >= 0 && target > 0, timedMs, target)
            Text(
                "+${award.total} XP" + if (award.bonus > 0) " (${award.base} + ${award.bonus} timed bonus)" else "",
                color = Palette.Gold, fontSize = 15.sp, fontWeight = FontWeight.Bold,
            )
        }
        Text("No pressure: one rest day never breaks your run.", color = Palette.Muted, fontSize = 12.sp, textAlign = TextAlign.Center)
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
    val daily = remember(cases, today, drill.lastJobId, drill.lastDay, drill.daysPlayed, drill.progress?.jobId, drill.progress?.day) {
        Drill.jobFor(drill, today, cases)
    } ?: return
    val done = Drill.doneToday(drill, today)
    val resumed = Drill.progressToday(drill, today)?.started == true
    val timerOpen = DailyChallenge.timerUnlocked(maxOf(daily.tier, if (done) DailyChallenge.tier(drill.daysPlayed) else 0))
    val accent = if (done) Palette.Good else Palette.Gold
    val shape = RoundedCornerShape(22.dp)
    Box(Modifier.fillMaxWidth().clip(shape).background(HomePalette.Card).border(1.dp, accent.copy(alpha = 0.55f), shape)) {
        ArtImage("daily_job_dispatch", Modifier.matchParentSize(), ContentScale.Crop)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
            HomePalette.Card.copy(alpha = 0.38f),
            HomePalette.Card.copy(alpha = 0.86f),
            HomePalette.Card,
        ))))
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        if (done) "DAILY JOB · COMPLETE" else if (resumed) "DAILY JOB · IN PROGRESS" else "DAILY JOB · ABOUT 2 MIN",
                        color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    )
                    Text(daily.title, color = Color.White, fontSize = 22.sp, lineHeight = 26.sp,
                        fontWeight = FontWeight.Bold, fontFamily = SolarFonts.Display)
                    Text(daily.location, color = Palette.Text, fontSize = 12.sp)
                    if (daily.objective.isNotBlank()) Text(daily.objective, color = Palette.Text, fontSize = 13.sp, lineHeight = 17.sp)
                }
                StreakBadge(Drill.currentStreak(drill, today), lit = done)
            }
            WeekStrip(drill, today)
            if (done) GhostButton("Practice today's job", Modifier.fillMaxWidth(), onClick = onOpen)
            else GhostButton(if (resumed) "Resume today's job" else "Start today's job", Modifier.fillMaxWidth(), onClick = onOpen)
            Text(
                (if (done) "Practice earns no additional XP." else "Up to ${if (timerOpen) Drill.TIMED_MAX_XP else Drill.STANDARD_MAX_XP} XP. One rest day keeps your run.") +
                    (if (timerOpen && !done) " Optional timed run: +${Drill.TIMED_BONUS_XP} XP if on target." else if (timerOpen) " Optional timed run available." else ""),
                color = Palette.Muted, fontSize = 13.sp, lineHeight = 18.sp,
            )
        }
    }
}

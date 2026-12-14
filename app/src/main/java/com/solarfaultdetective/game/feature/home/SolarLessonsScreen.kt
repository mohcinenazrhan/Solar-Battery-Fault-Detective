@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.solarfaultdetective.game.feature.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.testTagsAsResourceId
import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.FieldKind
import com.solarfaultdetective.game.designsystem.GhostButton
import com.solarfaultdetective.game.core.engine.MissionState
import com.solarfaultdetective.game.core.engine.Phase
import com.solarfaultdetective.game.designsystem.SolarFonts
import com.solarfaultdetective.game.designsystem.HomePalette
import com.solarfaultdetective.game.designsystem.IconKind
import com.solarfaultdetective.game.designsystem.Palette
import com.solarfaultdetective.game.designsystem.Radius
import com.solarfaultdetective.game.designsystem.SolarIcon
import com.solarfaultdetective.game.designsystem.SolarScreen
import com.solarfaultdetective.game.designsystem.panel
import java.util.Locale

/** One-question knowledge check. Display only: nothing here is scored, saved or fed to XP. */
internal data class LessonCheck(val question: String, val options: List<String>, val answer: Int, val right: String, val wrong: String)

/** A short lesson tied to the callouts (by case number) that practise it. */
internal data class SolarLesson(
    val id: String, val title: String, val cases: List<Int>,
    val summary: String, val points: List<String>, val watchFor: String, val check: LessonCheck,
    /** Optional pointer to the unscored Solar Lab Pro sandbox; shown as a link that returns to this lesson. */
    val labPro: String? = null,
) {
    /** Dedicated transparent landscape illustration, resolved by name through ArtImage (for example, lesson_night). */
    val art: String get() = "lesson_$id"
}

/** Width:height of the lesson illustrations; tiles and detail share it so cards stay equal. */
private const val LESSON_ART_RATIO = 3f / 2f

internal val SOLAR_LESSONS: List<SolarLesson> = listOf(
    SolarLesson(
        "night", "Night operation", listOf(1),
        "After dark the panels make nothing. A quiet array at night is normal, not a fault.",
        listOf(
            "Judge solar output against the time of day before suspecting a part.",
            "At night the house is fed by the battery, if it has charge, or by the grid.",
            "A fault is a mismatch with what the conditions should produce.",
        ),
        "Calling zero solar output a fault when the sun is simply down.",
        LessonCheck(
            "It is 10 pm and the panels read 0 W. What does that tell you?",
            listOf("Panels are broken", "Normal for night", "The inverter has failed"), 1,
            "Right. No light means no output. Look for a mismatch with the conditions instead.",
            "Not quite. With no sunlight zero output is expected, so it is not evidence of a fault.",
        ),
    ),
    SolarLesson(
        "shade", "Shade vs changing sunlight", listOf(2, 10),
        "Output can drop because light is blocked or because the weather changed. The pattern tells them apart.",
        listOf(
            "Passing cloud or haze lowers output across the whole array at once, then recovers.",
            "A fixed shadow can fall on one group of panels and repeats at the same hours day after day.",
            "Compare groups and times in the same light. A diffuse change moves every reading.",
        ),
        "Blaming equipment for a dip that repeats at the same time every day.",
        LessonCheck(
            "Output dips at about 3 pm every clear day, then recovers. Most likely?",
            listOf("A repeating shadow", "A passing storm", "A dead battery"), 0,
            "Right. A dip that returns at the same hour on clear days points to a fixed shadow.",
            "Not quite. A repeat at the same hour on clear days is a shadow pattern, not weather or storage.",
        ),
    ),
    SolarLesson(
        "clipping", "Inverter clipping", listOf(16),
        "On a clear day, solar output can flatten when the inverter reaches its power limit.",
        listOf(
            "Compare output at two times when sunlight is different but output is at the same limit.",
            "When light drops enough, output should fall below the limit and follow the light again.",
            "A flat top at the rating with no recorded fault supports normal clipping.",
        ),
        "Confusing a flat ceiling with a sharp dip from passing shade.",
        LessonCheck(
            "Sunlight gets stronger, but output stays at the inverter’s rating. Later, output falls as light fades. What fits?",
            listOf("Normal clipping", "A failing battery", "An overnight shutdown"), 0,
            "Right. The inverter reached its limit, then output tracked the light below it.",
            "Compare the plateau with the inverter rating and the later sample. Those two clues point to clipping.",
        ),
    ),
    SolarLesson(
        "permission", "Charging permission", listOf(3, 15),
        "Sun can be strong and the battery can still refuse charge. The battery system decides what it will accept.",
        listOf(
            "Good solar output does not guarantee the battery is charging.",
            "The battery system reports whether charging is currently allowed.",
            "Read the permission before judging the panels or the battery cells.",
        ),
        "Assuming bright sun always means charging.",
        LessonCheck(
            "Solar output is high but the battery is not charging. What should you check?",
            listOf("Whether charging is allowed", "Only the panels again", "Nothing, it is normal"), 0,
            "Right. The battery system's charge permission is the next clue to read.",
            "Not quite. Strong output rules out the panels, so the permission the battery reports is the next clue.",
        ),
    ),
    SolarLesson(
        "cold", "Battery cold and taper", listOf(7, 8),
        "A battery may accept less charge when cold, or slow its charge near full. Both are normal behaviour.",
        listOf(
            "Cold can reduce the charge a battery will accept.",
            "Near full the charge rate tapers down on purpose.",
            "Slow charging with a cold or nearly full battery is not by itself a fault.",
        ),
        "Treating a tapering charge at 95% as a failure.",
        LessonCheck(
            "A battery at 96% charges very slowly in sunshine. What is the best reading?",
            listOf("A charging fault", "Normal taper near full", "The panels are shaded"), 1,
            "Right. Charge tapers as the battery nears full.",
            "Not quite. Near full, a slow charge rate is designed behaviour, so check the level first.",
        ),
    ),
    SolarLesson(
        "load", "Load vs discharge", listOf(9, 13),
        "Battery drain follows what the house is using. A big drain can mean a big load, not a bad battery.",
        listOf(
            "Load is what the home draws; discharge is what the battery supplies.",
            "A high load drains a healthy battery quickly.",
            "Find where the power goes before questioning the battery.",
        ),
        "Blaming the battery for a drain the house load explains.",
        LessonCheck(
            "The battery empties fast every evening. What do you compare first?",
            listOf("The house load", "The panel angle", "The weather forecast"), 0,
            "Right. A high evening load can explain a fast drain.",
            "Not quite. Evening drain is about demand, so compare it with the house load first.",
        ),
    ),
    SolarLesson(
        "meter", "Local meter vs dashboard", listOf(4, 11, 17),
        "Two readings can disagree. A dashboard can lag or lose its link while the local meter still shows the truth.",
        listOf(
            "A dashboard depends on communication; a local meter reads at the source.",
            "After an outage, compare a fresh local reading with the age of the dashboard’s last sample.",
            "A steady gap at every load is not the same as an old sample. Compare at two loads.",
        ),
        "Trusting one screen when another says something different.",
        LessonCheck(
            "The dashboard shows nothing but the local meter shows power. What is likely?",
            listOf("Power has stopped", "A reporting problem", "Both are wrong"), 1,
            "Right. The system is working; the data path to the dashboard is the suspect.",
            "Not quite. A live local meter says power is flowing, so suspect the reporting path.",
        ),
    ),
    SolarLesson(
        "direction", "Import and export", listOf(18),
        "Import means power comes from the grid. Export means spare power goes to it.",
        listOf(
            "Compare the dashboard with the local meter during one import and one export.",
            "Matching amounts with opposite directions at both points suggest a reversed reading.",
            "Check that both displays respond when the house load changes. An old sample can look misleading too.",
        ),
        "Comparing watts alone and overlooking which way the power flows.",
        LessonCheck(
            "Both displays update, but the dashboard shows equal watts in the opposite direction at both test points. What fits?",
            listOf("A reversed direction reading", "An old sample", "A fixed offset"), 0,
            "Right. The amount matches, but the direction flips at both points.",
            "Look at both directions. A fixed offset would shift the readings by the same amount.",
        ),
    ),
    SolarLesson(
        "inverter", "Reading inverter warnings", listOf(5),
        "A warning is a clue, not a verdict. It points to an area; evidence confirms the cause.",
        listOf(
            "Read the warning together with the readings around it.",
            "The same message can have more than one cause.",
            "Confirm with a second clue before you diagnose.",
        ),
        "Diagnosing from the message text alone.",
        LessonCheck(
            "An inverter shows a warning. What is the strongest next step?",
            listOf("Diagnose from the text", "Gather a supporting clue", "Ignore it"), 1,
            "Right. A warning narrows the search; a second clue confirms it.",
            "Not quite. A warning alone is not proof, so look for supporting evidence.",
        ),
    ),
    SolarLesson(
        "grid", "Grid and backup", listOf(6),
        "Grid available and grid missing are different situations. Whether the home keeps power depends on how the system is set up.",
        listOf(
            "A missing grid is a condition to read, not automatically a fault.",
            "Some systems can supply the home from solar and battery during an outage; others cannot.",
        ),
        "Expecting backup power from a system that was never set up for it.",
        LessonCheck(
            "In this virtual system the grid is down, there is no other supply, and the home reads 0 W. What does that show?",
            listOf("Nothing is supplying the home", "Backup is supplying it", "The meter is faulty"), 0,
            "Right. In this simulation, with no other supply, a 0 W home means nothing is supplying it.",
            "Not quite. This example has no other supply, so only the readings here apply; real systems vary.",
        ),
        labPro = "Optional: try a virtual backup example in Solar Lab Pro. It is unscored practice.",
    ),
    SolarLesson(
        "clues", "Two independent clues", listOf(12, 14),
        "One reading can mislead. Two clues from different sources make a diagnosis you can defend.",
        listOf(
            "Independent clues come from different tools or parts.",
            "Repeating the same reading adds nothing new.",
            "A written claim is a statement; a time-stamped reading is a measurement. Put them in order.",
        ),
        "Re-checking the same part and calling it two clues.",
        LessonCheck(
            "Which pair is the more independent evidence?",
            listOf("The same meter twice", "Meter and the event log", "The same photo twice"), 1,
            "Right. Different sources can confirm one another.",
            "Not quite. Repeating one source adds nothing; pair different sources.",
        ),
    ),
)

private enum class LessonStatus(val label: String) { LEARNED("Learned"), READY("Play to learn"), SOON("Coming soon") }

private fun lessonStatus(l: SolarLesson, cases: List<CaseDef>, states: Map<String, MissionState>): LessonStatus {
    val mine = cases.filter { caseNumber(it.id) in l.cases }
    return when {
        mine.any { states[it.id]?.let(::isSolved) == true } -> LessonStatus.LEARNED
        mine.isEmpty() -> LessonStatus.SOON
        else -> LessonStatus.READY
    }
}

internal fun lessonsLearned(cases: List<CaseDef>, states: Map<String, MissionState>): Int =
    SOLAR_LESSONS.count { lessonStatus(it, cases, states) == LessonStatus.LEARNED }

/** Status as shape + word + colour: a check for learned, a play triangle for ready, a ring for coming soon. */
@Composable
private fun StatusChip(status: LessonStatus) {
    val c = statusColor(status)
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.14f)).padding(start = 6.dp, end = 10.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Canvas(Modifier.size(14.dp)) {
            val w = size.width
            when (status) {
                LessonStatus.LEARNED -> {
                    drawCircle(c)
                    drawPath(Path().apply { moveTo(w * 0.28f, w * 0.52f); lineTo(w * 0.44f, w * 0.68f); lineTo(w * 0.74f, w * 0.36f) },
                        HomePalette.Card, style = Stroke(w * 0.14f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                LessonStatus.READY -> drawPath(Path().apply { moveTo(w * 0.2f, w * 0.1f); lineTo(w * 0.9f, w * 0.5f); lineTo(w * 0.2f, w * 0.9f); close() }, c)
                LessonStatus.SOON -> drawCircle(c, radius = w * 0.4f, style = Stroke(w * 0.12f))
            }
        }
        Text(status.label, color = c, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun statusColor(s: LessonStatus): Color = when (s) {
    LessonStatus.LEARNED -> Palette.Good
    LessonStatus.READY -> Palette.Gold
    LessonStatus.SOON -> Palette.Muted
}

@Composable
fun SolarLessonsScreen(
    cases: List<CaseDef>, states: Map<String, MissionState>, scroll: ScrollState,
    onOpenCase: (String) -> Unit, onOpenLabPro: () -> Unit, onBack: () -> Unit,
) {
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    val open = SOLAR_LESSONS.firstOrNull { it.id == openId }
    // Back closes an open lesson first; from the deck it leaves the screen (the activity's handler).
    BackHandler(enabled = open != null) { openId = null }
    if (open != null) {
        SolarScreen(open.title, onBack = { openId = null }) { LessonDetail(open, cases, states, onOpenCase, onOpenLabPro) }
        return
    }
    val learned = lessonsLearned(cases, states)
    SolarScreen("Solar Lesson Deck", onBack, scroll = scroll) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(
                Modifier.fillMaxWidth().panel(Radius.Large, HomePalette.Line, HomePalette.Card).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    "$learned of ${SOLAR_LESSONS.size} lessons learned", color = Palette.Text, fontSize = 17.sp, lineHeight = 22.sp,
                    fontWeight = FontWeight.Bold, fontFamily = SolarFonts.Display, modifier = Modifier.semantics { heading() },
                )
                Text(
                    "Short ideas behind the callouts. Solve a matching callout to mark a lesson learned. Open any card any time.",
                    color = HomePalette.Body, fontSize = 13.sp, lineHeight = 18.sp,
                )
            }
            // One column at large text so labels never clip; two on a normal phone.
            val cols = if (LocalDensity.current.fontScale > 1.15f) 1 else 2
            val titleLines = if (cols == 1) 3 else 2
            SOLAR_LESSONS.chunked(cols).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { l -> LessonTile(l, lessonStatus(l, cases, states), titleLines) { openId = l.id } }
                    if (row.size < cols) repeat(cols - row.size) { Box(Modifier.weight(1f)) }
                }
            }
            Text(
                "Lessons describe the simulation only. They are not electrical procedures or repair advice.",
                color = Palette.Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(bottom = 8.dp),
            )
        }
    }
}

@Composable
private fun RowScope.LessonTile(l: SolarLesson, status: LessonStatus, titleMaxLines: Int, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Radius.Large)
    val c = statusColor(status)
    Column(
        Modifier.weight(1f).fillMaxHeight().clip(shape).background(HomePalette.Card, shape)
            .border(if (status == LessonStatus.LEARNED) 1.5.dp else 1.dp, if (status == LessonStatus.LEARNED) c else HomePalette.Line, shape)
            .clickable(role = Role.Button, onClickLabel = "Open lesson ${l.title}, ${status.label}", onClick = onClick),
    ) {
        LessonArt(l, Modifier.fillMaxWidth().aspectRatio(LESSON_ART_RATIO))
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // Shared line budget: every title reserves the same lines so tiles match; the full title stays in semantics and the detail.
            Text(
                l.title, color = Palette.Text, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, fontFamily = SolarFonts.Display,
                minLines = 2, maxLines = titleMaxLines, overflow = TextOverflow.Ellipsis,
            )
            StatusChip(status)
        }
    }
}

/**
 * Image well for a lesson's transparent landscape illustration (drawable lesson_<id>): deep enamel navy gradient with a restrained
 * amber glow behind the art. Art is fitted, never cropped, so every topic keeps its aspect ratio. Decorative; text carries the label.
 */
@Composable
private fun LessonArt(l: SolarLesson, modifier: Modifier, pad: androidx.compose.ui.unit.Dp = 4.dp) {
    Box(
        modifier
            .background(Brush.verticalGradient(listOf(Palette.CardHi, Palette.NavyDeep)))
            .background(Brush.radialGradient(listOf(Palette.Gold.copy(alpha = 0.16f), Color.Transparent))),
        contentAlignment = Alignment.Center,
    ) {
        ArtImage(l.art, Modifier.fillMaxSize().padding(pad).clearAndSetSemantics { }, scale = ContentScale.Fit)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun LessonDetail(
    l: SolarLesson, cases: List<CaseDef>, states: Map<String, MissionState>, onOpenCase: (String) -> Unit, onOpenLabPro: () -> Unit,
) {
    val status = lessonStatus(l, cases, states)
    val road = remember(cases) { roadmap(cases).flatMap { it.cases } }
    // Test tags double as resource ids: lesson_start_C03, lesson_start_C03B, lesson_labpro.
    Column(Modifier.fillMaxWidth().semantics { testTagsAsResourceId = true }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LessonArt(l, Modifier.fillMaxWidth().aspectRatio(LESSON_ART_RATIO).heightIn(max = 240.dp).clip(RoundedCornerShape(Radius.Large)), pad = 6.dp)
        StatusChip(status)
        Text(l.summary, color = Palette.Text, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium)
        // Actionable practice sits right after the summary; every bundled callout (C03 A and B included) is its own row.
        Card("PRACTICE CALLOUTS") {
            var shown = 0
            l.cases.forEach { n ->
                val rc = road.firstOrNull { it.number == n }
                if (rc == null || !rc.playable) {
                    Text("Case $n · Coming soon", color = Palette.Muted, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                    shown++
                } else {
                    rc.variants.forEach { v -> PracticeRow(v, states[v.id] ?: MissionState(), first = shown++ == 0) { onOpenCase(v.id) } }
                }
            }
        }
        Card("KEY POINTS") {
            l.points.forEach { p ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("•", color = Palette.Gold, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.clearAndSetSemantics { })
                    Text(p, color = Palette.Text, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.weight(1f))
                }
            }
            // Back from Lab Pro pops to this screen, whose open lesson is saved with it.
            l.labPro?.let { note ->
                Text(note, color = Palette.Text, fontSize = 14.sp, lineHeight = 20.sp)
                GhostButton("Open Solar Lab Pro", Modifier.fillMaxWidth().testTag("lesson_labpro"), onClick = onOpenLabPro)
            }
        }
        Card("COMMON MISTAKE", Palette.Coral) { Text(l.watchFor, color = Palette.Text, fontSize = 14.sp, lineHeight = 20.sp) }
        QuickCheck(l)
    }
}

/** What the player does on a case's authored hands-on bench, in plain words and without naming the answer. */
internal fun handsOnCue(kind: FieldKind?): String = when (kind) {
    FieldKind.DAYLIGHT_DIAL -> "Drag the sun along the day to a dark time and a bright time, and log each."
    FieldKind.SHADE_FRAME -> "Drag the frame over two panel groups in the same light and log each."
    FieldKind.PATH_TRACE -> "Trace the controller signal, a live branch and the battery branch."
    FieldKind.REQUEST_STEPS -> "Step Earlier or Later through the charge requests and pair each refusal with its log line."
    FieldKind.REFERENCE_LOAD -> "Step house demand and compare the live meter and dashboard at both loads."
    FieldKind.PROFILE_MAT -> "Hold and drag, or tap, each record card into its slot, then check export."
    FieldKind.GRID_PROBE -> "Probe the feed and inverter port, then compare with the utility-present reference."
    FieldKind.TEMP_LOG -> "Scrub the morning log and compare charge permission at different samples."
    FieldKind.CHARGE_TRACE -> "Capture two battery levels in slots A and B, then compare charge power."
    FieldKind.LOAD_TOGGLE -> "Log the house with every appliance running, pause one, and log again."
    FieldKind.TIME_SCRUB -> "Drag the time slider on each day and compare the dips in matching light."
    FieldKind.METER_COMPARE -> "Pick two modelled house loads and log the dashboard and local meter at each."
    FieldKind.TRIAL_BENCH -> "Switch one change on at a time and log each trial."
    FieldKind.ENERGY_LEDGER -> "Drag the range handles and compare home energy use with battery drain."
    FieldKind.CHRONOLOGY -> "Move each time-stamped entry onto the board in order."
    FieldKind.CONTROLLER_ANALYZER -> "Turn the selector and log the cold-night, incident and reference records."
    FieldKind.CLIP_CURVE -> "Drag the time slider to two times with clearly different light and log each."
    FieldKind.INPUT_COMPARE -> "Log a weak-light and a strong-light time and compare the two inverter inputs."
    FieldKind.VOLTAGE_TRACE -> "Log a dropout and a running time at matching light, and compare the inverter's voltage."
    FieldKind.START_LOG -> "Log a morning it waited and one it ran at matching light, then compare the readings."
    FieldKind.RECOVERY_TIMELINE -> "Scrub the outage timeline and compare local power with the latest dashboard sample."
    FieldKind.FLOW_COMPARE -> "Pick an export point and an import point, log each, then compare the directions."
    null -> "Inspect the scene and gather two independent clues."
}

/** One bundled callout with its own save: case label, title, hands-on cue, status and a Start/Resume/Results/Replay button. */
@Composable
private fun PracticeRow(case: CaseDef, state: MissionState, first: Boolean, onClick: () -> Unit) {
    val number = caseNumber(case.id) ?: 0
    val callout = if (case.callout.isBlank()) "" else ", ${case.callout}"
    val action = calloutAction(state)
    val info: @Composable (Modifier) -> Unit = { m ->
        Column(m, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                "CASE %02d".format(Locale.US, number) + if (case.callout.isBlank()) "" else " · ${case.callout.uppercase(Locale.US)}",
                color = HomePalette.BrassLight, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp,
            )
            Text(case.shortTitle, color = Palette.Text, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, fontFamily = SolarFonts.Display)
            Text(handsOnCue(case.field?.kind), color = Palette.Text, fontSize = 14.sp, lineHeight = 20.sp)
            if (state.phase != Phase.BRIEFING || isSolved(state)) Text(
                statusLabel(case, state), color = if (isSolved(state)) Palette.Good else Palette.Muted,
                fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold,
            )
        }
    }
    val button: @Composable (Modifier) -> Unit = { m ->
        DispatchButton(
            HeroAction("$action ${case.shortTitle}, case $number$callout", null), state,
            m.widthIn(min = 104.dp).testTag("lesson_start_${case.id}"), shortLabel = action, onClick = onClick,
        )
    }
    // No nested panel: rows sit on the outer card, split by a thin separator.
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!first) Box(Modifier.fillMaxWidth().height(1.dp).background(HomePalette.Line))
        if (LocalDensity.current.fontScale >= 1.3f) {
            info(Modifier.fillMaxWidth()); button(Modifier.align(Alignment.End))
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                info(Modifier.weight(1f)); button(Modifier)
            }
        }
    }
}

@Composable
private fun Card(title: String, accent: Color = Palette.Gold, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().panel(Radius.Large, HomePalette.Line, HomePalette.Card).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, color = accent, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, fontFamily = SolarFonts.Display, modifier = Modifier.semantics { heading() })
        content()
    }
}

/** Optional one-question check. Screen-local state only: retry freely, nothing is stored or scored. */
@Composable
private fun QuickCheck(l: SolarLesson) {
    var picked by rememberSaveable(l.id) { mutableIntStateOf(-1) }
    val c = l.check
    Card("QUICK CHECK (OPTIONAL)") {
        Text(c.question, color = Palette.Text, fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
        c.options.forEachIndexed { i, o ->
            val shape = RoundedCornerShape(Radius.Medium)
            val color = when {
                picked != i -> HomePalette.Line
                i == c.answer -> Palette.Good
                else -> Palette.Caution
            }
            Box(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape)
                    .background(if (picked == i) Palette.CardHi else Palette.NavyDeep.copy(alpha = 0.6f), shape)
                    .border(if (picked == i) 2.dp else 1.dp, color, shape)
                    .clickable(role = Role.Button, onClickLabel = "Answer: $o") { picked = i }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.CenterStart,
            ) { Text(o, color = Palette.Text, fontSize = 15.sp, lineHeight = 20.sp) }
        }
        if (picked >= 0) {
            val ok = picked == c.answer
            Text(
                if (ok) c.right else c.wrong, color = if (ok) Palette.Good else Palette.Caution, fontSize = 14.sp, lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

/** Home entry: progress derived from solved callouts, opens the deck. */
@Composable
internal fun SolarLessonsCard(cases: List<CaseDef>, states: Map<String, MissionState>, onClick: () -> Unit) {
    val learned = lessonsLearned(cases, states)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).panel(Radius.Large, HomePalette.Line, HomePalette.Card)
            .clickable(role = Role.Button, onClickLabel = "Open Solar Lesson Deck, $learned of ${SOLAR_LESSONS.size} learned", onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HomeEntryArt("ui_notebook")
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text("Solar Lesson Deck", color = Palette.Text, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold, fontFamily = SolarFonts.Display)
                HomeChip("$learned/${SOLAR_LESSONS.size}")
            }
            Text("Short ideas behind the callouts, with optional quick checks.", color = HomePalette.Body, fontSize = 14.sp, lineHeight = 19.sp)
        }
        SolarIcon(IconKind.Chevron, HomePalette.BrassLight, 18.dp)
    }
}

package com.solarfaultdetective.game.core.engine

import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.max
import kotlin.random.Random

/**
 * One answer in a daily round. [reason] is the short coaching shown after the pick either way; [art] is a tool drawable
 * for the tool round, where [findingTitle]/[finding] hold the simulated reading that tool gives on the round's part.
 */
data class DailyOption(
    val id: String, val label: String, val correct: Boolean, val reason: String, val art: String? = null,
    val findingTitle: String = "", val finding: String = "",
)

data class DailyQuestion(val prompt: String, val options: List<DailyOption>)

/** A neutral simulated reading on the work order. Never names the fault. */
data class DailyReading(val label: String, val value: String)

/**
 * Today's daily job, built from one authored callout: what's going on (the diagnosis), which tool shows a real clue on a
 * named part, and which clue proves it. Everything is simulated and drawn from the case files.
 */
data class DailyJob(
    val caseId: String, val title: String, val location: String, val brief: String,
    val job: DailyQuestion, val tool: DailyQuestion, val principle: DailyQuestion,
    /** Short neutral symptom for the work order. */
    val symptom: String = "",
    /** Simulated starting readings shown with the work order. */
    val readings: List<DailyReading> = emptyList(),
    /** Hotspot id and beginner-facing name of the part the tool round inspects. */
    val partId: String = "", val part: String = "",
) {
    fun question(round: Int): DailyQuestion = when (round) { 0 -> job; 1 -> tool; else -> principle }
}

/**
 * Today's unfinished job, saved with the daily record so leaving or a relaunch resumes the same round. [results] holds
 * one first-try flag per solved round, so first-try status survives too. Practice replays never store this.
 */
@Serializable
data class DailyProgress(
    val day: Long = -1, val caseId: String = "", val round: Int = 0,
    val tried: List<String> = emptyList(), val solved: Boolean = false, val last: String? = null,
    val results: List<Boolean> = emptyList(),
) {
    val firstTry: Int get() = results.count { it }
    val started: Boolean get() = round > 0 || solved || tried.isNotEmpty()
    val finished: Boolean get() = solved && round >= Drill.ROUNDS - 1
}

/**
 * Daily job state, saved on its own so it never touches callout saves. [days] holds recent play days for the week strip.
 * [progress] is today's unfinished first attempt (absent in older files, which still decode).
 */
@Serializable
data class DrillRecord(
    val lastDay: Long = -1, val streak: Int = 0, val bestStreak: Int = 0,
    val totalXp: Int = 0, val daysPlayed: Int = 0, val lastScore: Int = 0,
    val days: List<Long> = emptyList(),
    val progress: DailyProgress? = null,
)

/** Daily job: three rounds a day, picked deterministically from the epoch day so the same day gives the same job. Pure. */
object Drill {
    const val ROUNDS = 3
    const val XP_PER_FIRST_TRY = 10
    const val COMPLETION_XP = 15
    /** Days between jobs that still keep the run going (one rest day is free). */
    const val MAX_GAP = 2

    /**
     * Tool-round candidates: authored guide steps with a real one-tap observation. A field-bench clue (C09–C11) is earned
     * by playing the bench in the callout, so it is never offered as a single tool press here.
     */
    fun toolSteps(c: CaseDef): List<GuideStep> = Guide.steps(c).filter { s ->
        s.clue != c.field?.clue && c.observations.any { it.hotspot == s.hotspot && it.tool == s.tool && "{" !in Engine.render(c, it.text) }
    }

    private fun eligible(cases: List<CaseDef>) = cases.filter { c ->
        c.hypotheses.size >= 2 && c.hypotheses.count { it.correct } == 1 && toolSteps(c).isNotEmpty() &&
            c.clues.any { it.id in c.requiredClues }
    }

    fun forDay(day: Long, cases: List<CaseDef>): DailyJob? {
        val pool = eligible(cases)
        if (pool.isEmpty()) return null
        val rnd = Random(day)
        val c = pool[rnd.nextInt(pool.size)]
        val right = c.hypotheses.first { it.correct }

        val job = DailyQuestion(c.question, c.hypotheses.map { DailyOption(it.id, it.label, it.correct, Engine.render(c, it.feedback)) }.shuffled(rnd))

        val steps = toolSteps(c)
        val step = steps[rnd.nextInt(steps.size)]
        val part = Guide.guidedName(step.hotspot, c.hotspots.first { it.id == step.hotspot }.label)
        val partLower = part.replaceFirstChar { it.lowercaseChar() }
        val onPart = c.observations.filter { it.hotspot == step.hotspot }
        val good = onPart.filter { it.clue == step.clue }.map { it.tool }.toSet()
        val pick = c.tools.filter { it.id in good }.shuffled(rnd).first()
        // Prefer decoys that show nothing on this part; a tool with a different clue here is a last resort.
        val others = c.tools.filter { it.id !in good }
        val quiet = others.filter { t -> onPart.none { it.tool == t.id && it.clue != null } }
        val decoys = (quiet.shuffled(rnd) + (others - quiet.toSet()).shuffled(rnd)).take(3)
        val meaning = Engine.render(c, step.meaning)
        val tool = DailyQuestion(
            step.question,
            (decoys + pick).shuffled(rnd).map { t ->
                val ok = t.id == pick.id
                val obs = onPart.firstOrNull { it.tool == t.id }
                DailyOption(
                    t.id, t.label, ok,
                    when {
                        ok -> meaning
                        obs?.clue != null -> "A real reading, but it doesn't answer the question. Try another tool."
                        else -> "The ${t.label.lowercase(Locale.US)} can't answer that on the $partLower. Try another tool."
                    },
                    t.drawable,
                    findingTitle = obs?.title ?: "Nothing useful here",
                    finding = obs?.let { Engine.render(c, it.text) } ?: "The ${t.label.lowercase(Locale.US)} shows nothing notable on the $partLower.",
                )
            },
        )

        val proof = proofOf(c)
        val why = Guide.stepForClue(c, proof.id)?.meaning?.let { Engine.render(c, it) }
        // Decoys are other callouts' proofs, never from a related callout where they could also be true here.
        val decoyClues = cases.filter { o -> o.id != c.id && !related(c, o) }.map { proofOf(it).label }
            .distinct().filter { it != proof.label }.shuffled(rnd).take(2)
        val principle = DailyQuestion(
            "Which clue proves it: ${right.label.replaceFirstChar { it.lowercase() }}?",
            (decoyClues.mapIndexed { i, l -> DailyOption("decoy$i", l, false, "That clue belongs to a different callout. It wasn't seen on this system.") } +
                DailyOption(proof.id, proof.label, true, why ?: "That's the proof. It points straight at the diagnosis.")).shuffled(rnd),
        )
        return DailyJob(
            c.id, c.shortTitle, c.label, Engine.render(c, c.briefing), job, tool, principle,
            symptom = symptom(c), readings = readings(c), partId = step.hotspot, part = part,
        )
    }

    /** The case's neutral symptom line, as on its Home card. */
    fun symptom(c: CaseDef): String {
        if (c.symptom.isNotBlank()) return c.symptom
        val soc = "%.1f".format(Locale.US, c.sim.socPercent).removeSuffix(".0")
        return "Battery stuck at $soc% in bright sun."
    }

    /** Starting readings any visitor would see on the dashboard. Permission, status and charge flow stay hidden. */
    fun readings(c: CaseDef): List<DailyReading> {
        val t = Sim.faulted(c).telemetry()
        return buildList {
            if (c.sim.timeLabel.isNotBlank()) add(DailyReading("Time", c.sim.timeLabel))
            add(DailyReading("Solar", "%.1f kW".format(Locale.US, t.pvPowerW / 1000.0)))
            add(DailyReading("House load", "${t.loadW} W"))
            add(DailyReading("Battery", "%.0f%%".format(Locale.US, t.socPercent)))
        }
    }

    fun proofOf(c: CaseDef): ClueDef =
        c.clues.firstOrNull { it.id == c.proofClue } ?: c.clues.first { it.id in c.requiredClues }

    /** Same fault, a shared non-generic clue, or both expected behaviour: a proof from one could fit the other. */
    fun related(a: CaseDef, b: CaseDef): Boolean {
        if (a.sim.fault != FaultKind.NONE && a.sim.fault == b.sim.fault) return true
        if (a.resolution == Resolution.EXPECTED && b.resolution == Resolution.EXPECTED) return true
        val shared = a.clues.map { it.id }.toSet() intersect b.clues.map { it.id }.toSet()
        return (shared - GENERIC_CLUES).isNotEmpty() || b.clues.any { o -> a.clues.any { it.label == o.label } && o.id == b.proofClue }
    }

    private val GENERIC_CLUES = setOf("PV_AVAILABLE")

    /** Capped at [ROUNDS] first-try rounds: never more than 45 XP a day. */
    fun xpFor(firstTryCorrect: Int): Int = firstTryCorrect.coerceIn(0, ROUNDS) * XP_PER_FIRST_TRY + COMPLETION_XP

    /** True once today's reward is collected. A clock set back to an earlier day counts as done too, so it pays nothing. */
    fun doneToday(r: DrillRecord, day: Long): Boolean = r.lastDay >= 0 && day <= r.lastDay

    fun playedOn(r: DrillRecord, day: Long): Boolean = day in r.days || r.lastDay == day

    /** Run as it stands today (broken if the last job is too long ago). */
    fun currentStreak(r: DrillRecord, day: Long): Int = if (r.lastDay >= 0 && day - r.lastDay <= MAX_GAP) r.streak else 0

    /** Records a finished job once per day; a second finish the same (or an earlier) day changes nothing. */
    fun complete(r: DrillRecord, day: Long, firstTryCorrect: Int): DrillRecord {
        if (doneToday(r, day)) return r
        val score = firstTryCorrect.coerceIn(0, ROUNDS)
        val streak = if (r.lastDay >= 0 && day - r.lastDay <= MAX_GAP) r.streak + 1 else 1
        return r.copy(
            lastDay = day, streak = streak, bestStreak = max(r.bestStreak, streak),
            totalXp = r.totalXp + xpFor(score), daysPlayed = r.daysPlayed + 1, lastScore = score,
            days = (r.days + day).filter { day - it < 14 }.distinct(),
            progress = null,
        )
    }

    // ---- In-job progress (pure) ----

    /** Today's saved first attempt, if any and still open. */
    fun progressToday(r: DrillRecord, day: Long): DailyProgress? =
        r.progress?.takeIf { it.day == day && !doneToday(r, day) }

    /** Where today's first attempt resumes: the saved round if it still matches today's job, else a fresh start. */
    fun resume(r: DrillRecord, day: Long, job: DailyJob): DailyProgress =
        progressToday(r, day)?.takeIf { it.caseId == job.caseId && valid(it, job) } ?: DailyProgress(day, job.caseId)

    private fun valid(p: DailyProgress, job: DailyJob): Boolean {
        if (p.round !in 0 until ROUNDS || p.results.size != p.round + (if (p.solved) 1 else 0)) return false
        val ids = job.question(p.round).options.map { it.id }.toSet()
        return (p.tried + listOfNotNull(p.last)).all { it in ids } && p.tried.none { id -> job.question(p.round).options.first { it.id == id }.correct }
    }

    /**
     * Applies one answer. A wrong pick stays marked and costs this round's first-try credit; a repeated or post-solve pick
     * changes nothing. Browsing (selecting a tool card without applying it) never reaches here.
     */
    fun answer(p: DailyProgress, job: DailyJob, optionId: String): DailyProgress {
        if (p.solved || optionId in p.tried) return p
        val o = job.question(p.round).options.firstOrNull { it.id == optionId } ?: return p
        return if (o.correct) p.copy(solved = true, last = o.id, results = p.results + p.tried.isEmpty())
        else p.copy(tried = p.tried + o.id, last = o.id)
    }

    /** Moves to the next round once this one is solved; the last round stays put (finish instead). */
    fun advance(p: DailyProgress): DailyProgress =
        if (!p.solved || p.round >= ROUNDS - 1) p else p.copy(round = p.round + 1, tried = emptyList(), solved = false, last = null)

    /** Stores the first attempt with the record; ignored once today is already rewarded. */
    fun keep(r: DrillRecord, p: DailyProgress): DrillRecord = if (doneToday(r, p.day)) r else r.copy(progress = p)
}

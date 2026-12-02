package com.solarfaultdetective.game.core.engine

import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.random.Random

/** Badges a single verified run can earn. Kept per callout in [MissionState.badges] and never lost on replay. */
enum class RunBadge(val title: String, val detail: String) {
    SHARP_EYE("Sharp Eye", "Solved without a hint"),
    DETECTIVE("Detective", "Right diagnosis first time"),
    RIGHT_FIX("Right Fix", "Right virtual repair first time"),
    BY_THE_BOOK("By the Book", "Proved it on the first verification"),
    STEADY_HANDS("Steady Hands", "No repeated readings"),
    FLAWLESS("Flawless", "Scored 100"),
    ;

    companion object {
        fun fromId(id: String): RunBadge? = entries.firstOrNull { it.name == id }
    }
}

/**
 * Career progression, derived from saved callouts so older saves earn their XP at once and nothing can be counted twice.
 * There are no coins, stamina or purchases (spec): XP only measures learning, reputation only measures quality.
 */
object Progression {
    const val FIRST_SOLVE_XP = 50
    const val BADGE_XP = 15
    const val CHAPTER_XP = 75

    /** Badges this run earned. Empty unless the run has passed verification. RIGHT_FIX exists only where there is a repair. */
    fun runBadges(case: CaseDef, s: MissionState): List<RunBadge> {
        if (s.verification?.passed != true) return emptyList()
        return buildList {
            if (s.hintsUsed == 0) add(RunBadge.SHARP_EYE)
            if (s.wrongGuesses.isEmpty()) add(RunBadge.DETECTIVE)
            if (case.isService && s.wrongRepairs.isEmpty()) add(RunBadge.RIGHT_FIX)
            if (s.incompleteAttempts.isEmpty()) add(RunBadge.BY_THE_BOOK)
            if (s.duplicateTaps == 0) add(RunBadge.STEADY_HANDS)
            if (Engine.score(case, s) == 100) add(RunBadge.FLAWLESS)
        }
    }

    fun badges(s: MissionState): List<RunBadge> = s.badges.mapNotNull(RunBadge::fromId)

    /** A callout's XP: its best score, a first-solve bonus and a bonus per distinct badge ever earned there. */
    fun caseXp(s: MissionState): Int =
        if (s.bestScore <= 0) 0 else s.bestScore + FIRST_SOLVE_XP + badges(s).size * BADGE_XP

    fun totalXp(cases: List<CaseDef>, states: Map<String, MissionState>, completedChapters: Int, drillXp: Int): Int =
        cases.sumOf { caseXp(states[it.id] ?: MissionState()) } + completedChapters * CHAPTER_XP + drillXp

    /** Level L to L+1 costs 100 + 40·(L-1) XP: early levels come fast and the climb lasts the whole campaign. */
    fun xpToReach(level: Int): Int {
        val n = max(level - 1, 0)
        return 100 * n + 20 * n * max(n - 1, 0)
    }

    fun level(xp: Int): Int {
        var level = 1
        while (xpToReach(level + 1) <= xp) level += 1
        return level
    }

    /** 0..1 progress through the current level. */
    fun levelProgress(xp: Int): Float {
        val l = level(xp)
        val from = xpToReach(l)
        return ((xp - from).toFloat() / (xpToReach(l + 1) - from)).coerceIn(0f, 1f)
    }

    fun rankTitle(level: Int): String = when {
        level <= 2 -> "Trainee"
        level <= 4 -> "Field Assistant"
        level <= 7 -> "Junior Technician"
        level <= 10 -> "Technician"
        level <= 13 -> "Senior Technician"
        else -> "Lead Diagnostician"
    }

    /** Customer trust: the average best score over solved callouts. Null until one is solved. */
    fun reputation(cases: List<CaseDef>, states: Map<String, MissionState>): Int? {
        val scores = cases.mapNotNull { c -> states[c.id]?.bestScore?.takeIf { it > 0 } }
        return if (scores.isEmpty()) null else (scores.sum().toFloat() / scores.size).let { Math.round(it) }
    }

    fun reputationLabel(rep: Int): String = when {
        rep >= 95 -> "Top rated"
        rep >= 85 -> "Trusted"
        rep >= 70 -> "Reliable"
        else -> "Building trust"
    }
}

/** One answer in a daily round. [reason] explains the pick either way; [art] is a tool drawable for the tool round. */
data class DailyOption(val id: String, val label: String, val correct: Boolean, val reason: String, val art: String? = null)

data class DailyQuestion(val prompt: String, val options: List<DailyOption>)

/**
 * Today's daily job, built from one authored callout: what's going on (the diagnosis), which tool shows it,
 * and which clue proves it. Everything is simulated and drawn from the case files.
 */
data class DailyJob(
    val caseId: String, val title: String, val location: String, val brief: String,
    val job: DailyQuestion, val tool: DailyQuestion, val principle: DailyQuestion,
)

/** Daily job state, saved on its own so it never touches callout saves. [days] holds recent play days for the week strip. */
@Serializable
data class DrillRecord(
    val lastDay: Long = -1, val streak: Int = 0, val bestStreak: Int = 0,
    val totalXp: Int = 0, val daysPlayed: Int = 0, val lastScore: Int = 0,
    val days: List<Long> = emptyList(),
)

/** Daily job: three rounds a day, picked deterministically from the epoch day so the same day gives the same job. Pure. */
object Drill {
    const val ROUNDS = 3
    const val XP_PER_FIRST_TRY = 10
    const val COMPLETION_XP = 15
    /** Days between jobs that still keep the run going (one rest day is free). */
    const val MAX_GAP = 2

    private fun eligible(cases: List<CaseDef>) = cases.filter { c ->
        c.hypotheses.size >= 2 && c.hypotheses.count { it.correct } == 1 && Guide.steps(c).isNotEmpty() &&
            c.clues.any { it.id in c.requiredClues }
    }

    fun forDay(day: Long, cases: List<CaseDef>): DailyJob? {
        val pool = eligible(cases)
        if (pool.isEmpty()) return null
        val rnd = Random(day)
        val c = pool[rnd.nextInt(pool.size)]
        val right = c.hypotheses.first { it.correct }

        val job = DailyQuestion(c.question, c.hypotheses.map { DailyOption(it.id, it.label, it.correct, Sim.faulted(c).fill(it.feedback)) }.shuffled(rnd))

        val steps = Guide.steps(c)
        val step = steps[rnd.nextInt(steps.size)]
        val spot = c.hotspots.first { it.id == step.hotspot }.label
        val good = c.observations.filter { it.hotspot == step.hotspot && it.clue == step.clue }.map { it.tool }.toSet()
        val pick = c.tools.filter { it.id in good }.shuffled(rnd).first()
        val picks = (c.tools.filter { it.id !in good }.shuffled(rnd).take(3) + pick).sortedBy { c.tools.indexOf(it) }
        val tool = DailyQuestion(
            "${step.question} Pick the tool for the ${spot.lowercase()}.",
            picks.map { t ->
                val ok = t.id == pick.id
                DailyOption(
                    t.id, t.label, ok,
                    if (ok) "The ${t.label.lowercase()} on the ${spot.lowercase()} shows exactly that."
                    else "The ${t.label.lowercase()} won't answer that on the ${spot.lowercase()}. Try another.",
                    t.drawable,
                )
            },
        )

        val proof = proofOf(c)
        // Decoys are other callouts' proofs, never from a related callout where they could also be true here.
        val decoys = cases.filter { o -> o.id != c.id && !related(c, o) }.map { proofOf(it).label }
            .distinct().shuffled(rnd).take(2)
        val principle = DailyQuestion(
            "Which clue proves it: ${right.label.replaceFirstChar { it.lowercase() }}?",
            (decoys.mapIndexed { i, l -> DailyOption("decoy$i", l, false, "That clue belongs to a different callout. Think about what this system showed.") } +
                DailyOption(proof.id, proof.label, true, "That's the proof. It points straight at the diagnosis.")).shuffled(rnd),
        )
        return DailyJob(c.id, c.shortTitle, "Case %02d".format(c.id.drop(1).toIntOrNull() ?: 0), Sim.faulted(c).fill(c.briefing), job, tool, principle)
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

    fun xpFor(firstTryCorrect: Int): Int = firstTryCorrect * XP_PER_FIRST_TRY + COMPLETION_XP

    fun doneToday(r: DrillRecord, day: Long): Boolean = r.lastDay == day

    fun playedOn(r: DrillRecord, day: Long): Boolean = day in r.days || r.lastDay == day

    /** Run as it stands today (broken if the last job is too long ago). */
    fun currentStreak(r: DrillRecord, day: Long): Int = if (r.lastDay >= 0 && day - r.lastDay <= MAX_GAP) r.streak else 0

    /** Records a finished job once per day; a second finish the same day changes nothing. */
    fun complete(r: DrillRecord, day: Long, firstTryCorrect: Int): DrillRecord {
        if (doneToday(r, day)) return r
        val streak = if (r.lastDay >= 0 && day - r.lastDay <= MAX_GAP) r.streak + 1 else 1
        return r.copy(
            lastDay = day, streak = streak, bestStreak = max(r.bestStreak, streak),
            totalXp = r.totalXp + xpFor(firstTryCorrect), daysPlayed = r.daysPlayed + 1, lastScore = firstTryCorrect,
            days = (r.days + day).filter { day - it < 14 }.distinct(),
        )
    }
}

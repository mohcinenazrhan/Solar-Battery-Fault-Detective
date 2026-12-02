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

/** One daily drill question: the plain-language question from a case's guide, and the component it is about. */
data class DrillQuestion(
    val caseId: String, val caseTitle: String, val prompt: String,
    val hotspot: String, val hotspotLabel: String,
    /** Every tool that answers the question on that component (equivalent readings count). */
    val tools: Set<String>,
    /** The components and tools offered as choices (from that case). */
    val hotspots: List<Pair<String, String>>,
)

/** Daily tool drill state, saved on its own so it never touches callout saves. */
@Serializable
data class DrillRecord(
    val lastDay: Long = -1, val streak: Int = 0, val bestStreak: Int = 0,
    val totalXp: Int = 0, val daysPlayed: Int = 0, val lastScore: Int = 0,
)

/**
 * Daily Tool Drill: five "which part, which tool?" questions a day, drawn deterministically from the authored guide steps,
 * so the same day gives the same drill. Pure; the date is passed in as an epoch day.
 */
object Drill {
    const val QUESTIONS = 5
    const val XP_PER_FIRST_TRY = 10
    const val COMPLETION_XP = 15
    /** Days between drills that still keep the streak (one rest day is free). */
    const val MAX_GAP = 2

    fun pool(cases: List<CaseDef>): List<DrillQuestion> = cases.flatMap { c ->
        Guide.steps(c).map { step ->
            val tools = c.observations.filter { it.hotspot == step.hotspot && it.clue == step.clue }.map { it.tool }.toSet()
            DrillQuestion(
                c.id, c.shortTitle, step.question, step.hotspot,
                c.hotspots.first { it.id == step.hotspot }.label, tools, c.hotspots.map { it.id to it.label },
            )
        }
    }.distinctBy { Triple(it.prompt, it.hotspot, it.tools) }

    fun forDay(day: Long, cases: List<CaseDef>): List<DrillQuestion> = pool(cases).shuffled(Random(day)).take(QUESTIONS)

    fun isCorrect(q: DrillQuestion, hotspot: String, tool: String): Boolean = hotspot == q.hotspot && tool in q.tools

    fun xpFor(firstTryCorrect: Int): Int = firstTryCorrect * XP_PER_FIRST_TRY + COMPLETION_XP

    fun doneToday(r: DrillRecord, day: Long): Boolean = r.lastDay == day

    /** Streak as it stands today (broken if the last drill is too long ago). */
    fun currentStreak(r: DrillRecord, day: Long): Int = if (r.lastDay >= 0 && day - r.lastDay <= MAX_GAP) r.streak else 0

    /** Records a finished drill once per day; a second finish the same day changes nothing. */
    fun complete(r: DrillRecord, day: Long, firstTryCorrect: Int): DrillRecord {
        if (doneToday(r, day)) return r
        val streak = if (r.lastDay >= 0 && day - r.lastDay <= MAX_GAP) r.streak + 1 else 1
        return r.copy(
            lastDay = day, streak = streak, bestStreak = max(r.bestStreak, streak),
            totalXp = r.totalXp + xpFor(firstTryCorrect), daysPlayed = r.daysPlayed + 1, lastScore = firstTryCorrect,
        )
    }
}

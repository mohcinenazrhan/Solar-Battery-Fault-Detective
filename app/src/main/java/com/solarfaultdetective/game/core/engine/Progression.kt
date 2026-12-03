package com.solarfaultdetective.game.core.engine

import kotlin.math.max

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

package com.solarfaultdetective.game.feature.home

import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.DrillRecord
import com.solarfaultdetective.game.core.engine.MissionState
import com.solarfaultdetective.game.core.engine.Progression
import com.solarfaultdetective.game.core.engine.RunBadge

/** Everything the career UI shows, derived from saved callouts and the drill record. */
internal data class Career(
    val xp: Int, val level: Int, val rank: String, val progress: Float, val toNext: Int,
    val reputation: Int?, val solved: Int, val total: Int, val chaptersDone: Int,
)

internal fun career(cases: List<CaseDef>, states: Map<String, MissionState>, drill: DrillRecord): Career {
    val solvedIds = cases.filter { states[it.id]?.let(::isSolved) == true }.map { it.id }.toSet()
    val chaptersDone = roadmap(cases).count { ch ->
        val playable = ch.cases.filter { it.playable }
        playable.isNotEmpty() && playable.all { c -> c.variants.any { it.id in solvedIds } }
    }
    val xp = Progression.totalXp(cases, states, chaptersDone, drill.totalXp)
    val level = Progression.level(xp)
    return Career(
        xp, level, Progression.rankTitle(level), Progression.levelProgress(xp), Progression.xpToReach(level + 1) - xp,
        Progression.reputation(cases, states), solvedIds.size, cases.size, chaptersDone,
    )
}

/** How many callouts hold each run badge. */
internal fun badgeCounts(cases: List<CaseDef>, states: Map<String, MissionState>): Map<RunBadge, Int> =
    RunBadge.entries.associateWith { b -> cases.count { states[it.id]?.badges?.contains(b.name) == true } }

/** Career medals with the pack's medal art. Each is earned from real saved progress. */
internal enum class CareerMedal(val title: String, val requirement: String, val art: String) {
    FIRST_DIAGNOSIS("First Diagnosis", "Solve any callout", "medal_first_diagnosis"),
    BATTERY_INVESTIGATOR("Battery Investigator", "Solve every Battery Mysteries case and both C03 callouts", "medal_battery_investigator"),
    SAFE_OPERATOR("Safe Operator", "Solve every case that needs a virtual repair", "medal_safe_operator"),
    EVIDENCE_HUNTER("Evidence Hunter", "Use all six tools and every kind of equipment", "medal_evidence_hunter"),
    CLEAN_SWEEP("Clean Sweep", "Score 100 on any callout", "medal_clean_sweep"),
}

internal fun medalsEarned(cases: List<CaseDef>, states: Map<String, MissionState>): Set<CareerMedal> {
    val solved = cases.filter { states[it.id]?.let(::isSolved) == true }
    val used = usedKitIds(cases, states)
    val kitTargets = FIELD_KIT.filter { it.matches.isNotEmpty() }
    return buildSet {
        if (solved.isNotEmpty()) add(CareerMedal.FIRST_DIAGNOSIS)
        val battery = cases.filter { caseNumber(it.id) in setOf(3, 7, 8, 9) }
        if (battery.isNotEmpty() && solved.containsAll(battery)) add(CareerMedal.BATTERY_INVESTIGATOR)
        val service = cases.filter { it.isService }
        if (service.isNotEmpty() && solved.containsAll(service)) add(CareerMedal.SAFE_OPERATOR)
        if (kitTargets.all { e -> e.matches.any { it in used } }) add(CareerMedal.EVIDENCE_HUNTER)
        if (cases.any { (states[it.id]?.bestScore ?: 0) >= 100 }) add(CareerMedal.CLEAN_SWEEP)
    }
}

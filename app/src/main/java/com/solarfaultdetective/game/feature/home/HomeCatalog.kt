package com.solarfaultdetective.game.feature.home

import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.Engine
import com.solarfaultdetective.game.core.engine.MissionState
import com.solarfaultdetective.game.core.engine.Phase
import java.util.Locale

/** Display-only data for Home. Nothing here feeds the engine, the saves or scoring. */

/**
 * A case in the casebook roadmap. [title] is authored for previews; a playable case takes its title from its [CaseDef].
 * [variants] are the bundled callouts for this case number (empty for a preview), each with its own save.
 */
internal data class RoadmapCase(val number: Int, val title: String, val thumb: String, val variants: List<CaseDef>) {
    val playable: Boolean get() = variants.isNotEmpty()
}

internal data class RoadmapChapter(val number: Int, val title: String, val art: String, val cases: List<RoadmapCase>)

private data class PreviewCase(val number: Int, val title: String)

private data class PreviewChapter(val number: Int, val title: String, val art: String, val cases: List<PreviewCase>)

/**
 * Six authored chapters covering twenty-one cases (three or four each), ordered so difficulty rises along the route and every case
 * that combines earlier ideas comes after them (C02→C10→C12, C03→C14, C07→C15, C04→C11→C18, C04 and C06→C17, C10→C19).
 * Case ids, saves and [ScenarioLoader.FILES] order are untouched; only map position changes. [art] names the chapter crest.
 * Preview titles are working names and promise no mechanics.
 */
private val PREVIEW = listOf(
    PreviewChapter(1, "First Signals", "home_chapter_01", listOf(
        PreviewCase(1, "No Sun, No Solar?"), PreviewCase(2, "The Shaded Roof"), PreviewCase(3, "Battery Not Charging"),
    )),
    PreviewChapter(2, "Battery Behaviour", "home_chapter_03", listOf(
        PreviewCase(9, "Unexpected House Load"), PreviewCase(8, "Battery Nearly Full"), PreviewCase(7, "Cold Battery Morning"),
    )),
    PreviewChapter(3, "Inverter and Grid", "home_chapter_02", listOf(
        PreviewCase(4, "Sensor Gone Silent"), PreviewCase(6, "Grid Not Available"), PreviewCase(5, "The Inverter Warning"), PreviewCase(21, "Damp Mornings"),
    )),
    PreviewChapter(4, "Power Over Time", "home_chapter_04", listOf(
        PreviewCase(16, "Flat at Noon"), PreviewCase(13, "The Evening Drain"), PreviewCase(10, "The Hidden Shade"), PreviewCase(19, "Half the Roof"),
    )),
    PreviewChapter(5, "When Readings Disagree", "home_chapter_05", listOf(
        PreviewCase(17, "Back Online, Still Dark"), PreviewCase(11, "Conflicting Readings"), PreviewCase(18, "The Reversed Reading"), PreviewCase(20, "Noon Dropouts"),
    )),
    PreviewChapter(6, "Final Diagnosis", "home_chapter_06", listOf(
        PreviewCase(14, "After the Service Visit"), PreviewCase(12, "The Double Clue"), PreviewCase(15, "The Hold That Stayed"),
    )),
)

internal fun caseNumber(id: String): Int? = id.removePrefix("C").takeWhile { it.isDigit() }.toIntOrNull()

/**
 * The roadmap with every bundled callout attached to its case number (C03 and C03B both belong to case 3).
 * A future case becomes playable by bundling its [CaseDef]; nothing here or in the engine needs to change.
 */
internal fun roadmap(cases: List<CaseDef>): List<RoadmapChapter> {
    val byNumber = cases.mapNotNull { c -> caseNumber(c.id)?.let { it to c } }.groupBy({ it.first }, { it.second })
    return PREVIEW.map { ch ->
        RoadmapChapter(
            ch.number, ch.title, ch.art,
            ch.cases.map { pc ->
                val live = byNumber[pc.number].orEmpty()
                RoadmapCase(pc.number, live.firstOrNull()?.shortTitle ?: pc.title, "home_case_%02d".format(Locale.US, pc.number), live)
            },
        )
    }
}

internal fun RoadmapChapter.playableCount() = cases.count { it.playable }

internal fun List<RoadmapChapter>.totalCases() = sumOf { it.cases.size }
internal fun List<RoadmapChapter>.playableCases() = sumOf { it.playableCount() }

/** What each tool does in the simulation. Unknown tool ids fall back to a neutral line. */
internal fun toolPurpose(toolId: String): String = when (toolId) {
    "multimeter" -> "Reads simulated voltage, battery level and status for the part you tap."
    "thermal" -> "Shows relative warmth so you can compare unusual temperatures with other clues."
    "clamp" -> "Shows simulated power flow: solar output, house load, battery charge and grid export."
    "diagram" -> "Shows how the simulated parts connect and what each branch is doing."
    "log" -> "Lists recent simulated system events and the state of each path."
    "visual" -> "A quick look at the part: status lights, labels, frost, shade or anything out of place."
    else -> "Takes a simulated reading from the part you tap."
}

/** Solved means the callout has a best score or sits at its debrief. */
internal fun isSolved(s: MissionState) = s.bestScore > 0 || s.phase == Phase.DEBRIEF

/** The one-word action a callout's own save offers: Start, Resume, Results, or Replay once solved and reset to briefing. */
internal fun calloutAction(s: MissionState): String = when {
    s.phase == Phase.DEBRIEF -> "Results"
    s.phase != Phase.BRIEFING -> "Resume"
    isSolved(s) -> "Replay"
    else -> "Start"
}

/** Neutral state text: observation cases never say "repaired". */
internal fun statusLabel(case: CaseDef, s: MissionState): String = when (s.phase) {
    Phase.BRIEFING -> if (s.bestScore > 0) "Solved · best ${s.bestScore}" else "Not started"
    Phase.INSPECT -> "Inspecting"
    Phase.DIAGNOSED -> "Diagnosed"
    Phase.SAFE -> "Safe state set"
    Phase.REPAIRED -> if (case.isService) "Repaired · verify" else "Confirmed · compare"
    Phase.DEBRIEF -> "Solved · best ${s.bestScore}"
}

/** The hero's primary action and its subtitle, per mission phase. */
internal data class HeroAction(val label: String, val subtitle: String?)

internal fun heroAction(case: CaseDef, s: MissionState): HeroAction = when (s.phase) {
    Phase.BRIEFING -> HeroAction(
        "Start ${if (case.guidedDefault) "guided" else "practice"} ${if (case.callout.isBlank()) "case" else "callout"}",
        if (s.bestScore > 0) "Best score ${s.bestScore}" else null,
    )
    Phase.INSPECT -> HeroAction("Resume callout", "Key clues ${Engine.cluesFound(case, s).count { it in case.requiredClues }}/${case.requiredClues.size}")
    Phase.DIAGNOSED, Phase.SAFE, Phase.REPAIRED -> HeroAction("Resume callout", "Saved progress")
    Phase.DEBRIEF -> HeroAction("View results", "Replay from the results screen")
}

/** The symptom line, built from the case's own simulation data. */
internal fun symptomLine(case: CaseDef): String {
    if (case.symptom.isNotBlank()) return case.symptom
    val soc = "%.1f".format(Locale.US, case.sim.socPercent).removeSuffix(".0")
    return "Battery stuck at $soc% in bright sun."
}

package com.solarfaultdetective.game.feature.home

import com.solarfaultdetective.game.core.engine.CaseDef
import com.solarfaultdetective.game.core.engine.Engine
import com.solarfaultdetective.game.core.engine.MissionState
import com.solarfaultdetective.game.core.engine.Phase
import java.util.Locale

/** Display-only data for Home. Nothing here feeds the engine, the saves or scoring. */

/** A case in the casebook roadmap. [title] is authored for previews; a playable case takes its title from its [CaseDef]. */
internal data class RoadmapCase(val number: Int, val title: String, val thumb: String, val playable: Boolean)

internal data class RoadmapChapter(val number: Int, val title: String, val art: String, val cases: List<RoadmapCase>)

private data class PreviewCase(val number: Int, val title: String)

private data class PreviewChapter(val number: Int, val title: String, val cases: List<PreviewCase>)

/** Five authored chapters covering twelve cases. Preview titles are working names and promise no mechanics. */
private val PREVIEW = listOf(
    PreviewChapter(1, "First Signals", listOf(
        PreviewCase(1, "No Sun, No Solar?"), PreviewCase(2, "The Shaded Roof"), PreviewCase(3, "Battery Not Charging"),
    )),
    PreviewChapter(2, "The Inverter Files", listOf(
        PreviewCase(4, "Sensor Gone Silent"), PreviewCase(5, "The Inverter Warning"), PreviewCase(6, "Grid Not Available"),
    )),
    PreviewChapter(3, "Battery Mysteries", listOf(
        PreviewCase(7, "Cold Battery Morning"), PreviewCase(8, "Battery Nearly Full"), PreviewCase(9, "Unexpected House Load"),
    )),
    PreviewChapter(4, "Lost Production", listOf(
        PreviewCase(10, "The Hidden Shade"), PreviewCase(11, "Conflicting Readings"),
    )),
    PreviewChapter(5, "Final Diagnosis", listOf(
        PreviewCase(12, "The Double Clue"),
    )),
)

internal fun caseNumber(id: String): Int? = id.removePrefix("C").takeWhile { it.isDigit() }.toIntOrNull()

/** The roadmap with every bundled callout's case number marked playable (C03 and C03B both map to case 3). */
internal fun roadmap(cases: List<CaseDef>): List<RoadmapChapter> {
    val playable = cases.mapNotNull { c -> caseNumber(c.id)?.let { it to c } }.toMap()
    return PREVIEW.map { ch ->
        RoadmapChapter(
            ch.number, ch.title, "home_chapter_%02d".format(Locale.US, ch.number),
            ch.cases.map { pc ->
                val live = playable[pc.number]
                RoadmapCase(pc.number, live?.shortTitle ?: pc.title, "home_case_%02d".format(Locale.US, pc.number), live != null)
            },
        )
    }
}

internal fun RoadmapChapter.playableCount() = cases.count { it.playable }

/** What each tool does in the simulation. Unknown tool ids fall back to a neutral line. */
internal fun toolPurpose(toolId: String): String = when (toolId) {
    "multimeter" -> "Reads simulated voltage, battery level and status for the part you tap."
    "thermal" -> "Shows relative warmth so you can compare unusual temperatures with other clues."
    "clamp" -> "Shows simulated power flow: solar output, house load, battery charge and grid export."
    "diagram" -> "Shows how the simulated parts connect and what each branch is doing."
    "log" -> "Lists recent simulated system events and the state of each path."
    else -> "Takes a simulated reading from the part you tap."
}

/** One concrete step of the C03 walk-through. */
internal data class GuideStepCopy(val title: String, val body: String)

internal fun howToPlaySteps(case: CaseDef): List<GuideStepCopy> {
    val parts = case.hotspots.joinToString(", ") { it.label }
    val clues = case.requiredClues.size
    return listOf(
        GuideStepCopy("Pick a callout", "Callout A and B are separate cases with separate saves. Switch any time and each keeps its own progress."),
        GuideStepCopy("Inspect the house", "Choose a tool, then tap a numbered marker ($parts) or use the Components list. Every reading goes into your notebook."),
        GuideStepCopy("Find $clues independent clues", "Each key clue must come from a different fact. Repeating a reading adds nothing."),
        GuideStepCopy("Choose a diagnosis", "It unlocks once all $clues key clues are in. A wrong pick explains why, and you can try again."),
        GuideStepCopy("Set safe state, then repair", "Repairs stay locked until the virtual safe state is set. Both are symbolic and exist only in the simulation."),
        GuideStepCopy("Verify and review", "Pick checks that compare before and after readings. Then see your score out of 100, replay, or return home."),
    )
}

/** Solved means the callout has a best score or sits at its debrief. */
internal fun isSolved(s: MissionState) = s.bestScore > 0 || s.phase == Phase.DEBRIEF

internal fun statusLabel(s: MissionState): String = when (s.phase) {
    Phase.BRIEFING -> if (s.bestScore > 0) "Solved · best ${s.bestScore}" else "Not started"
    Phase.INSPECT -> "Inspecting"
    Phase.DIAGNOSED -> "Diagnosed"
    Phase.SAFE -> "Safe state set"
    Phase.REPAIRED -> "Repaired · verify"
    Phase.DEBRIEF -> "Solved · best ${s.bestScore}"
}

/** The hero's primary action and its subtitle, per mission phase. */
internal data class HeroAction(val label: String, val subtitle: String?)

internal fun heroAction(case: CaseDef, s: MissionState): HeroAction = when (s.phase) {
    Phase.BRIEFING -> HeroAction(
        if (case.guidedDefault) "Start guided callout" else "Start practice callout",
        if (s.bestScore > 0) "Best score ${s.bestScore}" else null,
    )
    Phase.INSPECT -> HeroAction("Resume callout", "Key clues ${Engine.cluesFound(case, s).count { it in case.requiredClues }}/${case.requiredClues.size}")
    Phase.DIAGNOSED, Phase.SAFE, Phase.REPAIRED -> HeroAction("Resume callout", "Saved progress")
    Phase.DEBRIEF -> HeroAction("View results", "Replay from the results screen")
}

/** The symptom line, built from the case's own simulation data. */
internal fun symptomLine(case: CaseDef): String {
    val soc = "%.1f".format(Locale.US, case.sim.socPercent).removeSuffix(".0")
    return "Battery stuck at $soc% in bright sun."
}

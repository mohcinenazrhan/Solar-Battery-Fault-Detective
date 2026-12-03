package com.solarfaultdetective.game.core.engine

/** One recommended inspection: a real (hotspot, tool) pair that yields a required clue. */
data class GuideStep(
    val clue: String,
    val hotspot: String,
    val tool: String,
    /** The plain-language question this clue answers. */
    val question: String,
    /** Pinned primary button text. */
    val cta: String,
    /** Label for the "continue" button after this step's finding is read from the *previous* step. */
    val nextLabel: String,
    /** What the reading tells the player; may hold simulation tokens, resolve with [Engine.render]. */
    val meaning: String,
    /** True when this clue must be earned on the case's field bench (fresh gated runs): the CTA opens the bench. */
    val field: Boolean = false,
)

/**
 * Pure, evidence-derived guidance. The "next step" is never stored: it is the first guide step whose clue the
 * player does not yet hold, so saved games, equivalent tools and out-of-order discoveries all resolve correctly.
 */
object Guide {
    private data class Plan(
        val hotspot: String, val tool: String, val question: String, val cta: String, val nextLabel: String, val meaning: String,
    )

    private val plan = listOf(
        Plan(
            "pv", "multimeter", "Is there spare solar power?", "Check solar output", "Next: check solar output",
            "The array is producing {pvKw} kW against a {loadW} W house load, so there is solar power to spare.",
        ),
        Plan(
            "battery", "multimeter", "Is the battery allowed to charge?", "Check battery permission", "Next: check battery",
            "The battery controller {bms} charging. That tells you whether the battery may accept the spare power.",
        ),
        Plan(
            "inverter", "log", "What did the system report?", "Read inverter log", "Next: read inverter log",
            "The log records what the system last did with the charge request. Compare it with your other two readings.",
        ),
    )

    /** Steps in teaching order. Each is kept only if the case really has that observation and it gives a required clue. */
    fun steps(case: CaseDef): List<GuideStep> = (if (case.guide.isEmpty()) plan else case.guide.map {
        Plan(it.hotspot, it.tool, it.question, it.cta, it.nextLabel, it.meaning)
    }).mapNotNull { p ->
        val clue = case.observations.firstOrNull { it.hotspot == p.hotspot && it.tool == p.tool }?.clue
        if (clue == null || clue !in case.requiredClues) null
        else GuideStep(clue, p.hotspot, p.tool, p.question, p.cta, p.nextLabel, p.meaning)
    }

    /**
     * First step whose clue is not yet held; null when all are held or inspection is not open. On a gated run the bench
     * clue's step points at the field bench instead of a one-tap reading.
     */
    fun next(case: CaseDef, s: MissionState): GuideStep? {
        if (s.phase != Phase.INSPECT) return null
        val found = Engine.cluesFound(case, s)
        val step = steps(case).firstOrNull { it.clue !in found } ?: return null
        val f = case.field
        return if (f != null && Field.gated(case, s) && step.clue == f.clue) step.copy(cta = f.cta, field = true) else step
    }

    /** The step an observation's clue belongs to, if any. */
    fun stepForClue(case: CaseDef, clue: String?): GuideStep? = clue?.let { c -> steps(case).firstOrNull { it.clue == c } }

    /**
     * Beginner-facing name for a recommended hotspot. Shared by the guide copy and the scene markers so they agree.
     * Only the recommended-step name changes; the hotspot id and the manual Components label stay as authored.
     */
    fun guidedName(hotspotId: String, label: String): String = if (hotspotId == "pv") "Solar panels" else label

    /** e.g. "Use the Multimeter on the solar panels." */
    fun instruction(case: CaseDef, step: GuideStep): String {
        if (step.field) case.field?.let { return it.instruction }
        val tool = case.tools.firstOrNull { it.id == step.tool }?.label ?: step.tool
        val part = guidedName(step.hotspot, case.hotspots.firstOrNull { it.id == step.hotspot }?.label ?: step.hotspot)
        return "Use the $tool on the ${part.replaceFirstChar { it.lowercaseChar() }}."
    }

    /** Short form for button subtitles: "Multimeter · Solar panels". */
    fun shortTarget(case: CaseDef, step: GuideStep): String {
        if (step.field) case.field?.let { return "${it.title} · virtual model" }
        val tool = case.tools.firstOrNull { it.id == step.tool }?.label ?: step.tool
        val part = guidedName(step.hotspot, case.hotspots.firstOrNull { it.id == step.hotspot }?.label ?: step.hotspot)
        return "$tool · $part"
    }
}

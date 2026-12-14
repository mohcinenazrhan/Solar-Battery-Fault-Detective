package com.solarfaultdetective.game.core.engine

object Engine {
    /**
     * The clue an observation counts for in this run. On a gated fresh run the field bench's clue is never credited
     * by a one-tap observation; older saves (not gated) keep crediting it so their evidence carries over.
     */
    fun clueOf(case: CaseDef, s: MissionState, obs: Observation): String? =
        obs.clue?.takeUnless { Field.gated(case, s) && it == case.field?.clue }

    fun cluesFound(case: CaseDef, s: MissionState): Set<String> =
        (s.observations.mapNotNull { id -> case.observations.firstOrNull { it.id == id }?.let { clueOf(case, s, it) } } + s.fieldClues).toSet()

    fun missingRequired(case: CaseDef, s: MissionState): List<String> =
        case.requiredClues.filterNot { it in cluesFound(case, s) }

    /** The battery-permission status is hidden from the HUD until the player has read it (or diagnosed). */
    fun bmsRevealed(case: CaseDef, s: MissionState): Boolean =
        s.phase >= Phase.DIAGNOSED || case.permissionClue in cluesFound(case, s)

    /**
     * Whether the HUD may name what holds charge (a site or stale limit, see [SimParams.holdSource]). That is the answer to
     * C03B and C15, so it stays hidden until the proof clue is found or the case is diagnosed.
     */
    fun holdRevealed(case: CaseDef, s: MissionState): Boolean =
        s.phase >= Phase.DIAGNOSED || (case.proofClue.isNotBlank() && case.proofClue in cluesFound(case, s))

    /**
     * Whether a shade bench may draw where the shadow falls. In C10 the shadow on the lower string is a clue the player
     * finds on the roof (LOCAL_SHADE); until then the day timeline shows the string readings only.
     */
    fun shadeRevealed(case: CaseDef, s: MissionState): Boolean =
        s.phase >= Phase.DIAGNOSED || "LOCAL_SHADE" !in case.clues.map { it.id } || "LOCAL_SHADE" in cluesFound(case, s)

    /** Authored text with simulation tokens resolved against the inspected (fault present) system. */
    fun render(case: CaseDef, text: String): String = Sim.faulted(case).fill(text)

    /** The verification hint with its {tokens} filled, or blank when the case has none. */
    fun verifyHint(case: CaseDef): String = render(case, case.verifyHint)

    data class Score(val diagnosis: Int, val evidence: Int, val safety: Int, val verification: Int, val efficiency: Int) {
        val total get() = (diagnosis + evidence + safety + verification + efficiency).coerceIn(0, 100)
    }

    /** 100-point rubric: 35 diagnosis, 25 evidence, 20 safety gate, 15 verification, 5 efficiency. */
    fun scoreBreakdown(case: CaseDef, s: MissionState): Score {
        val found = case.requiredClues.count { it in cluesFound(case, s) }
        val passed = s.verification?.passed == true
        val slips = s.wrongGuesses.size + s.duplicateTaps + s.wrongRepairs.size + s.incompleteAttempts.size + s.hintsUsed + s.fieldWrong.size
        return Score(
            diagnosis = if (s.phase >= Phase.DIAGNOSED) 35 else 0,
            evidence = when {
                case.requiredClues.isEmpty() || s.evidenceCredit -> 25
                else -> 25 * found / case.requiredClues.size
            },
            safety = if (s.phase >= Phase.SAFE) 20 else 0,
            verification = if (passed) 15 else 0,
            efficiency = if (passed) (5 - slips).coerceIn(0, 5) else 0,
        )
    }

    fun score(case: CaseDef, s: MissionState): Int = scoreBreakdown(case, s).total

    /** Telemetry as the player currently sees it, derived from the shared simulation. */
    fun telemetry(case: CaseDef, s: MissionState): Telemetry = Sim.at(case, s).telemetry()

    private fun key(checks: List<String>) = checks.sorted().joinToString(",")

    const val DIAGNOSE_HINT = "DIAGNOSE"

    /** Nudge, directional hint, explanation. Evidence hints follow the authored guide; once evidence is complete they cover the diagnosis. */
    private fun hintText(case: CaseDef, s: MissionState, step: GuideStep?, level: Int): String {
        if (step != null) return when (level) {
            1 -> "Ask yourself: ${step.question}"
            2 -> Guide.instruction(case, step)
            else -> "${Guide.instruction(case, step)} ${render(case, step.meaning)}"
        }
        val decoy = case.hypotheses.firstOrNull { !it.correct && it.id !in s.wrongGuesses }
        val right = case.hypotheses.first { it.correct }
        return when (level) {
            1 -> "You have the key clues. Which cause explains every reading in your notebook, not just one?"
            2 -> if (decoy != null) "Rule one out: ${render(case, decoy.feedback)}" else "Only one cause is left that fits all your readings."
            else -> "Your readings point to: ${right.label}."
        }
    }

    fun reduce(case: CaseDef, s: MissionState, intent: Intent): Step {
        fun reject(r: Reject, msg: String) = Step(s.copy(feedback = msg), Outcome.Rejected(r))
        fun ok(n: MissionState) = Step(n, Outcome.Accepted)
        val view = Sim.faulted(case)
        return when (intent) {
            Intent.Start ->
                if (s.phase != Phase.BRIEFING) reject(Reject.WRONG_PHASE, "Case already started.")
                else ok(MissionState(Phase.INSPECT, bestScore = s.bestScore, badges = s.badges, feedback = "Pick a component and a tool, then inspect.", fieldGated = case.field != null))

            is Intent.Inspect -> {
                if (s.phase != Phase.INSPECT) return reject(Reject.WRONG_PHASE, "Inspection is closed in this phase.")
                if (case.hotspots.none { it.id == intent.hotspot } || case.tools.none { it.id == intent.tool })
                    return reject(Reject.UNKNOWN_ID, "Unknown component or tool.")
                val obs = case.observations.firstOrNull { it.hotspot == intent.hotspot && it.tool == intent.tool }
                    ?: return ok(s.copy(feedback = case.fallbackObservation))
                val text = "${obs.title}: ${view.fill(obs.text)}"
                if (obs.id in s.observations) ok(s.copy(duplicateTaps = s.duplicateTaps + 1, feedback = "Already in your notebook — $text"))
                else ok(s.copy(observations = s.observations + obs.id, feedback = text, hintText = if (clueOf(case, s, obs) == s.hintTarget) "" else s.hintText))
            }

            is Intent.FieldAdjust, is Intent.FieldPlace, Intent.FieldLog, Intent.FieldRecord, Intent.FieldClear, is Intent.FieldInterpret -> Field.reduce(case, s, intent)

            is Intent.SubmitHypothesis -> {
                if (s.phase != Phase.INSPECT) return reject(Reject.WRONG_PHASE, "Diagnosis is already made or not yet open.")
                val h = case.hypotheses.firstOrNull { it.id == intent.id } ?: return reject(Reject.UNKNOWN_ID, "Unknown hypothesis.")
                val missing = missingRequired(case, s)
                if (missing.isNotEmpty())
                    return reject(Reject.EVIDENCE_REQUIRED, "Not enough evidence yet. Find ${missing.size} more independent clue(s) before diagnosing.")
                val text = view.fill(h.feedback)
                when {
                    h.correct -> ok(s.copy(phase = Phase.DIAGNOSED, feedback = text))
                    h.id in s.wrongGuesses -> ok(s.copy(feedback = "Already ruled out. $text"))
                    else -> ok(s.copy(wrongGuesses = s.wrongGuesses + h.id, feedback = "$text Try another hypothesis."))
                }
            }

            Intent.RequestHint -> {
                if (s.phase != Phase.INSPECT) return reject(Reject.WRONG_PHASE, "Hints are available while inspecting.")
                val step = Guide.next(case, s)
                val target = step?.clue ?: DIAGNOSE_HINT
                val level = if (target == s.hintTarget) (s.hintLevel + 1).coerceAtMost(3) else 1
                val text = hintText(case, s, step, level)
                val used = if (target == s.hintTarget && level == s.hintLevel) s.hintsUsed else s.hintsUsed + 1
                ok(s.copy(hintTarget = target, hintLevel = level, hintText = text, hintsUsed = used))
            }

            Intent.EnterSafeState ->
                if (!case.isService) reject(Reject.NOT_APPLICABLE, "This case needs no safe state.")
                else if (s.phase != Phase.DIAGNOSED) reject(Reject.WRONG_PHASE, "Safe state needs a confirmed diagnosis first.")
                else ok(s.copy(phase = Phase.SAFE, feedback = case.safeStateText))

            Intent.ConfirmResolution -> {
                val action = case.confirm
                if (case.isService || action == null) return reject(Reject.NOT_APPLICABLE, "This case has no confirmation step.")
                if (s.phase != Phase.DIAGNOSED) return reject(Reject.WRONG_PHASE, "Confirm only after the correct diagnosis.")
                // Skips safe state and repair: verification opens directly.
                ok(s.copy(phase = Phase.REPAIRED, feedback = view.fill(action.resultText)))
            }

            is Intent.Repair -> {
                if (!case.isService) return reject(Reject.NOT_APPLICABLE, "No repair is needed in this case.")
                if (s.phase != Phase.SAFE) return reject(Reject.SAFETY_GATE, "Blocked: set the virtual safe state before any virtual repair.")
                val opt = case.repairs.firstOrNull { it.id == intent.optionId } ?: return reject(Reject.UNKNOWN_ID, "Unknown repair option.")
                if (opt.fixes != case.sim.fault) {
                    val tried = if (opt.id in s.wrongRepairs) s.wrongRepairs else s.wrongRepairs + opt.id
                    Step(s.copy(wrongRepairs = tried, feedback = view.fill(opt.wrongText)), Outcome.Rejected(Reject.REPAIR_MISMATCH))
                } else ok(s.copy(phase = Phase.REPAIRED, feedback = view.fill(opt.appliedText)))
            }

            is Intent.ToggleCheck -> {
                if (s.phase != Phase.REPAIRED) return reject(Reject.WRONG_PHASE, "Verification checks open after the virtual repair.")
                if (case.checks.none { it.id == intent.checkId }) return reject(Reject.UNKNOWN_ID, "Unknown check.")
                val next = if (intent.checkId in s.selectedChecks) s.selectedChecks - intent.checkId else s.selectedChecks + intent.checkId
                ok(s.copy(selectedChecks = next))
            }

            Intent.RunVerification -> {
                if (s.phase != Phase.REPAIRED) return reject(Reject.WRONG_PHASE, "Nothing to verify yet.")
                val chosen = case.checks.filter { it.id in s.selectedChecks }
                if (chosen.isEmpty()) return reject(Reject.VERIFICATION_INCOMPLETE, "Choose at least one check first. Nothing has been run.")
                // The sample window runs once. Later attempts re-read it and never advance time.
                val base = if (s.sampleMinutes == 0) s.copy(sampleMinutes = case.sim.sampleMinutes) else s
                // Actual measurements of the checks run, kept even when the attempt is insufficient or fails.
                val readings = chosen.map { Sim.reading(case, it) }
                fun measured(passed: Boolean) = Verification(readings, passed, chosen.map { it.id }, base.sampleMinutes)
                val windowed = base.copy(verification = measured(false))
                val missing = case.checks.filter { it.role == CheckRole.REQUIRED && it.id !in s.selectedChecks }
                if (missing.isNotEmpty()) {
                    val k = key(chosen.map { it.id })
                    val attempts = if (k in s.incompleteAttempts) s.incompleteAttempts else s.incompleteAttempts + k
                    val weak = chosen.filter { it.role == CheckRole.WEAK && it.why.isNotBlank() }.joinToString(" ") { it.why }
                    val msg = "Not enough proof to finish. Still needed: ${missing.joinToString { it.label }}. " +
                        (if (weak.isNotBlank()) "$weak " else "") +
                        "The ${case.sim.sampleMinutes}-minute virtual window has already run once; adding checks re-reads it and does not advance time."
                    return Step(windowed.copy(incompleteAttempts = attempts, feedback = msg), Outcome.Rejected(Reject.VERIFICATION_INCOMPLETE))
                }
                val failed = chosen.indices.filter { chosen[it].role == CheckRole.REQUIRED && !readings[it].ok }
                if (failed.isNotEmpty()) return Step(
                    windowed.copy(feedback = "Verification failed: " + failed.joinToString { readings[it].label } + " did not improve. Check the system state."),
                    Outcome.Rejected(Reject.VERIFICATION_FAILED),
                )
                val done = windowed.copy(phase = Phase.DEBRIEF, verification = measured(true), feedback = "Verification complete.")
                val earned = Progression.runBadges(case, done).map { it.name }
                ok(done.copy(bestScore = maxOf(s.bestScore, score(case, done)), badges = (s.badges + earned).distinct()))
            }

            Intent.Replay ->
                if (s.phase != Phase.DEBRIEF) reject(Reject.WRONG_PHASE, "Finish the case first.")
                else ok(MissionState(Phase.INSPECT, bestScore = s.bestScore, badges = s.badges, feedback = "Replaying the case.", fieldGated = case.field != null))

            Intent.ReturnHome ->
                if (s.phase != Phase.DEBRIEF) reject(Reject.WRONG_PHASE, "Finish the case first.")
                else ok(MissionState(Phase.BRIEFING, bestScore = s.bestScore, badges = s.badges))
        }
    }
}

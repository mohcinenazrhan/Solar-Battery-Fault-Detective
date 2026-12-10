package com.solarfaultdetective.game.core.engine

/**
 * Brings measurements saved under an older energy model up to the current one, so a resumed debrief never mixes old
 * numbers with text the current model renders (save v3: conversion losses, battery ratings, gradual taper, outage gating).
 *
 * Only measurements are refreshed; what the player did (choices, phase, scores, best score, clues, mistakes) is kept.
 * Verification readings are re-measured for the checks the player ran; a v1 save that stored no check ids is matched by label.
 * A logged field record is re-rendered from the same logged samples when they still pass; otherwise it is left as it was.
 */
object ModelRefresh {
    fun refresh(case: CaseDef, s: MissionState): MissionState {
        var out = s
        s.verification?.let { v ->
            val checks = if (v.checks.isNotEmpty()) case.checks.filter { it.id in v.checks }
            else v.readings.mapNotNull { r -> case.checks.firstOrNull { Sim.reading(case, it).label == r.label } }
            if (checks.isNotEmpty() && (v.checks.isNotEmpty() || checks.size == v.readings.size)) {
                val roles = v.readings.map { it.role }
                val fresh = checks.mapIndexed { i, c ->
                    val r = Sim.reading(case, c)
                    // v1 readings carried no role; keep whatever the save showed so old debriefs read the same way.
                    if (v.checks.isEmpty()) r.copy(role = roles.getOrElse(i) { r.role }) else r
                }
                out = out.copy(verification = v.copy(readings = fresh))
            }
        }
        if (s.fieldRecord.isNotBlank() && case.field != null) {
            val verdict = runCatching { Field.verdict(case, s) }.getOrNull()
            if (verdict != null && verdict.ok) out = out.copy(fieldRecord = verdict.text)
        }
        return out
    }
}

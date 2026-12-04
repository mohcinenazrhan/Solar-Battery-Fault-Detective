package com.solarfaultdetective.game.core.engine

import com.solarfaultdetective.game.core.data.SnapshotCodec
import com.solarfaultdetective.game.core.data.SavedProgress
import org.junit.Assert.*
import org.junit.Test

/** Hint ladder (spec 10.1 item 7): nudge, direction, explanation; scored; saved; available in every bundled case. */
class HintLadderTest {
    private val files = listOf(
        "c01_no_sun_no_solar.json", "c02_the_shaded_roof.json", "c03_battery_not_charging.json", "c03b_battery_not_charging.json",
        "c04_sensor_gone_silent.json", "c05_the_inverter_warning.json", "c06_grid_not_available.json", "c07_cold_battery_morning.json",
        "c08_battery_nearly_full.json", "c09_unexpected_house_load.json", "c10_the_hidden_shade.json",
        "c11_conflicting_readings.json", "c12_the_double_clue.json",
        "c13_the_evening_drain.json", "c14_after_the_service_visit.json", "c15_the_hold_that_stayed.json",
    )
    private val c06 = loadCase("c06_grid_not_available.json")
    private fun run(c: CaseDef, s: MissionState, vararg i: Intent) = i.fold(s) { st, intent -> Engine.reduce(c, st, intent).state }
    private fun started(c: CaseDef) = run(c, MissionState(), Intent.Start)

    @Test fun ladderEscalatesThenHoldsWithoutExtraCost() {
        val s1 = run(c06, started(c06), Intent.RequestHint)
        assertEquals(1, s1.hintLevel); assertEquals(1, s1.hintsUsed)
        assertTrue(s1.hintText.startsWith("Ask yourself"))
        val s3 = run(c06, s1, Intent.RequestHint, Intent.RequestHint)
        assertEquals(3, s3.hintLevel); assertEquals(3, s3.hintsUsed)
        assertTrue(s3.hintText.contains("Multimeter"))
        val s4 = run(c06, s3, Intent.RequestHint)
        assertEquals(3, s4.hintsUsed) // re-reading the explanation is free
    }

    @Test fun findingTheHintedClueClearsItAndNextHintRestarts() {
        val hinted = run(c06, started(c06), Intent.RequestHint, Intent.RequestHint)
        val step = Guide.next(c06, hinted)!!
        val found = run(c06, hinted, Intent.Inspect(step.hotspot, step.tool))
        assertEquals("", found.hintText)
        val next = run(c06, found, Intent.RequestHint)
        assertEquals(1, next.hintLevel)
        assertNotEquals(step.clue, next.hintTarget)
    }

    @Test fun everyCaseHasEvidenceAndDiagnosisHints() {
        for (f in files) {
            val c = loadCase(f)
            var s = started(c)
            assertNotNull("$f needs a guide step", Guide.next(c, s))
            while (true) {
                val step = Guide.next(c, s) ?: break
                s = run(c, s, *guideIntents(c, step).toTypedArray())
            }
            assertTrue("$f guide must reach the evidence gate", Engine.missingRequired(c, s).isEmpty())
            val d = run(c, s, Intent.RequestHint, Intent.RequestHint, Intent.RequestHint)
            assertEquals(Engine.DIAGNOSE_HINT, d.hintTarget)
            assertTrue(f, d.hintText.contains(c.hypotheses.first { it.correct }.label))
        }
    }

    @Test fun hintsOnlyWhileInspectingAndCostEfficiency() {
        assertEquals(Outcome.Rejected(Reject.WRONG_PHASE), Engine.reduce(c06, MissionState(), Intent.RequestHint).outcome)
        // C06's grid clue now comes from the field bench, so a fresh run does it between the PV and inverter observations.
        val facts = arrayOf(Intent.Inspect("pv", "multimeter"), *Field.demo(c06).toTypedArray(), Intent.Inspect("inverter", "log"))
        val req = c06.checks.filter { it.role == CheckRole.REQUIRED }.map { Intent.ToggleCheck(it.id) }.toTypedArray()
        val correct = Intent.SubmitHypothesis(c06.hypotheses.first { it.correct }.id)
        val clean = run(c06, started(c06), *facts, correct, Intent.ConfirmResolution, *req, Intent.RunVerification)
        val hinted = run(c06, started(c06), Intent.RequestHint, Intent.RequestHint, *facts, correct, Intent.ConfirmResolution, *req, Intent.RunVerification)
        assertEquals(5, Engine.scoreBreakdown(c06, clean).efficiency)
        assertEquals(3, Engine.scoreBreakdown(c06, hinted).efficiency)
        assertEquals(Outcome.Rejected(Reject.WRONG_PHASE), Engine.reduce(c06, hinted, Intent.RequestHint).outcome)
    }

    @Test fun hintStateSurvivesSnapshot() {
        val s = run(c06, started(c06), Intent.RequestHint)
        val back = SnapshotCodec.decode(SnapshotCodec.encode(SavedProgress("C06", mapOf("C06" to s))))
        assertEquals(s, back?.states?.get("C06"))
    }
}

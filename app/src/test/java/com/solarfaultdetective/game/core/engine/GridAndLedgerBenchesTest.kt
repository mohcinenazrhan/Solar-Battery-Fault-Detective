package com.solarfaultdetective.game.core.engine

import com.solarfaultdetective.game.core.data.SavedProgress
import com.solarfaultdetective.game.core.data.ScenarioLoader
import com.solarfaultdetective.game.core.data.SnapshotCodec
import org.junit.Assert.*
import org.junit.Test

class GridAndLedgerBenchesTest {
    private val grid = loadCase("c06_grid_not_available.json")
    private val evening = loadCase("c13_the_evening_drain.json")

    private fun apply(case: CaseDef, state: MissionState, vararg intents: Intent): MissionState =
        intents.fold(state) { current, intent -> Engine.reduce(case, current, intent).state }

    private fun start(case: CaseDef) = apply(case, MissionState(), Intent.Start)

    @Test fun gridRequiresEachPortInBothConditionsAndLeavesTheSiteAsFound() {
        val initial = apply(grid, start(grid), Intent.Inspect("grid", "multimeter"))
        assertFalse(Engine.cluesFound(grid, initial).contains("GRID_UNAVAILABLE"))
        val interrupted = apply(grid, initial, Intent.FieldLog, Intent.FieldAdjust(Field.PORT_INVERTER), Intent.FieldLog)
        val fixedLightReference = apply(grid, interrupted, Intent.FieldAdjust(Field.COND_REFERENCE), Intent.FieldLog)
        assertFalse(Field.verdict(grid, fixedLightReference).ok)
        val reference = Field.current(grid, fixedLightReference)!!
        assertEquals(780, reference.lightWm2)
        assertEquals(700, reference.houseW)
        assertEquals(2900, reference.pvW)
        assertEquals(2200, reference.exportW)
        assertFalse(Engine.telemetry(grid, fixedLightReference).gridConnected)
        val ready = apply(grid, fixedLightReference, Intent.FieldAdjust(Field.PORT_FEED), Intent.FieldLog, Intent.FieldRecord)
        assertTrue(ready.fieldAsk)
        val solvedEvidence = apply(grid, ready, Intent.FieldInterpret("UTILITY_MISSING"))
        assertTrue(Engine.cluesFound(grid, solvedEvidence).contains("GRID_UNAVAILABLE"))
    }

    @Test fun ledgerRejectsPartialRangesAndAccountsForTheWholeDischarge() {
        val initial = start(evening)
        val field = evening.field!!
        val marks = Field.ticks(field)
        val partial = apply(
            evening, initial, Intent.FieldAdjust(Field.START + marks.first().id),
            Intent.FieldAdjust(Field.END + marks.first { it.time == "19:45" }.id), Intent.FieldLog,
        )
        assertEquals(1500, Field.current(evening, partial)!!.energyWh)
        assertFalse(Field.verdict(evening, partial).ok)
        val full = apply(evening, partial, Intent.FieldAdjust(Field.END + marks.last().id), Intent.FieldLog, Intent.FieldRecord)
        val reading = Field.current(evening, full)!!
        assertEquals(listOf(1500, 2700, 1400), reading.parts.map { it.wh })
        assertEquals(5600, reading.energyWh) // the house; the battery gave about 5900 Wh with conversion losses
        assertEquals(5895, Field.drawnWh(reading.energyWh))
        assertEquals(100.0, reading.startPct, 0.1)
        assertEquals(41.0, reading.endPct, 0.001)
        val rejected = Engine.reduce(evening, full, Intent.FieldAdjust(Field.START + marks.last().id))
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), rejected.outcome)
        val saved = SnapshotCodec.decode(SnapshotCodec.encode(SavedProgress(evening.id, mapOf(evening.id to full))))!!
        val recovered = saved.states.getValue(evening.id)
        assertEquals(full.fieldSetting, recovered.fieldSetting)
        assertEquals(full.fieldSamples, recovered.fieldSamples)
        val evidence = apply(evening, recovered, Intent.FieldInterpret("FALL_MATCHES_USE"))
        assertTrue(Engine.cluesFound(evening, evidence).contains("DISCHARGE_MATCHES_LOAD"))
    }

    @Test fun partialOrWrongEvidenceIsRejectedAndRecovers() {
        for (case in listOf(grid, evening)) {
            val f = case.field!!
            val full = Field.demo(case)
            assertTrue(full.last() is Intent.FieldInterpret)
            // Nothing is recorded, and no interpretation accepted, before a valid comparison is logged.
            assertEquals(case.id, Outcome.Rejected(Reject.INCONCLUSIVE), Engine.reduce(case, start(case), Intent.FieldRecord).outcome)
            assertEquals(case.id, Outcome.Rejected(Reject.INCONCLUSIVE), Engine.reduce(case, start(case), Intent.FieldInterpret(f.interpretations.first { it.correct }.id)).outcome)
            val ready = apply(case, start(case), *full.dropLast(1).toTypedArray())
            assertTrue(case.id, ready.fieldAsk)
            for (wrong in f.interpretations.filter { !it.correct }) {
                val step = Engine.reduce(case, ready, Intent.FieldInterpret(wrong.id))
                assertEquals(wrong.id, Outcome.Rejected(Reject.MISREAD), step.outcome)
                assertTrue(step.state.fieldClues.isEmpty())
                assertFalse(f.clue in Engine.cluesFound(case, step.state))
                assertTrue(step.state.fieldAsk)
                assertFalse(wrong.id, step.state.feedback.contains('{'))
            }
            val recovered = apply(case, ready, Intent.FieldInterpret(f.interpretations.first { !it.correct }.id), Intent.FieldInterpret(f.interpretations.first { it.correct }.id))
            assertTrue(case.id, f.clue in Engine.cluesFound(case, recovered))
        }
        // C06: one port in one condition is not a comparison.
        val oneReading = apply(grid, start(grid), Intent.FieldLog)
        assertFalse(Field.verdict(grid, oneReading).ok)
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), Engine.reduce(grid, oneReading, Intent.FieldRecord).outcome)
        // C13: a window that is only the last step cannot reconcile the whole fall.
        val marks = Field.ticks(evening.field!!)
        val lastStep = apply(
            evening, start(evening), Intent.FieldAdjust(Field.END + marks.last().id),
            Intent.FieldAdjust(Field.START + marks.first { it.time == "21:15" }.id), Intent.FieldLog,
        )
        assertEquals(1400, Field.current(evening, lastStep)!!.energyWh)
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), Engine.reduce(evening, lastStep, Intent.FieldRecord).outcome)
    }

    @Test fun oldSnapshotsKeepTheOneTapEvidencePath() {
        for (case in listOf(grid, evening)) {
            val seen = Guide.steps(case).joinToString(",") { "\"${it.hotspot}_${it.tool}\"" }
            val saved = SnapshotCodec.decode("""{"version":2,"activeCaseId":"${case.id}","cases":{"${case.id}":{"phase":"INSPECT","observations":[$seen]}}}""")!!
            val old = saved.states.getValue(case.id)
            assertFalse(case.id, old.fieldGated)
            assertTrue(case.id, Engine.missingRequired(case, old).isEmpty())
            val checks = case.checks.filter { it.role == CheckRole.REQUIRED }.map { Intent.ToggleCheck(it.id) }
            val done = apply(
                case, old, Intent.SubmitHypothesis(case.hypotheses.first { it.correct }.id),
                Intent.ConfirmResolution, *checks.toTypedArray(), Intent.RunVerification,
            )
            assertEquals(case.id, Phase.DEBRIEF, done.phase)
            assertTrue(done.verification!!.passed)
            // A save that finished before the benches keeps its score, and a replay of it is gated again.
            val finished = SnapshotCodec.decode("""{"version":2,"activeCaseId":"${case.id}","cases":{"${case.id}":{"phase":"DEBRIEF","bestScore":100}}}""")!!.states.getValue(case.id)
            assertEquals(100, finished.bestScore)
            assertTrue(apply(case, finished, Intent.Replay).fieldGated)
        }
    }

    @Test fun guideRoutesFreshRunsThroughTheBenchAndBothCasesVerifyAndReplay() {
        for (case in listOf(grid, evening)) {
            val steps = Guide.steps(case)
            val proof = steps.first { it.clue == case.field!!.clue }
            val old = apply(case, MissionState(Phase.INSPECT), Intent.Inspect(proof.hotspot, proof.tool))
            assertTrue(case.id, proof.clue in Engine.cluesFound(case, old))
            val fresh = start(case)
            val shortcut = apply(case, fresh, Intent.Inspect(proof.hotspot, proof.tool))
            assertFalse(case.id, proof.clue in Engine.cluesFound(case, shortcut))
            val facts = steps.fold(fresh) { state, step ->
                apply(case, state, *(if (step.clue == proof.clue) Field.demo(case) else listOf(Intent.Inspect(step.hotspot, step.tool))).toTypedArray())
            }
            assertTrue(case.id, Engine.missingRequired(case, facts).isEmpty())
            val checks = case.checks.filter { it.role == CheckRole.REQUIRED }.map { Intent.ToggleCheck(it.id) }
            val done = apply(
                case, facts, Intent.SubmitHypothesis(case.hypotheses.first { it.correct }.id),
                Intent.ConfirmResolution, *checks.toTypedArray(), Intent.RunVerification,
            )
            assertEquals(case.id, Phase.DEBRIEF, done.phase)
            assertTrue(done.verification!!.readings.all { it.ok })
            val replay = apply(case, done, Intent.Replay)
            assertTrue(replay.fieldGated)
            assertTrue(replay.fieldSamples.isEmpty())
            assertEquals(done.bestScore, replay.bestScore)
        }
    }

    @Test fun dailyRotationKeepsTheSameTargetsAndOptions() {
        val after = ScenarioLoader.FILES.map { loadCase(it.substringAfterLast('/')) }
        val before = after.map { if (it.id == grid.id || it.id == evening.id) it.copy(field = null) else it }
        assertTrue(Drill.BENCH_AFTER_DAILY.containsAll(setOf("C06", "C13")))
        // DailyEntry equality includes the whole CaseDef, so compare entries with the bench definitions removed.
        fun bare(entries: List<DailyEntry>) = entries.map { it.copy(case = it.case.copy(field = null)) }
        assertEquals(bare(Drill.catalog(before)), bare(Drill.catalog(after)))
        assertEquals(Drill.catalog(before).map { it.id }, Drill.catalog(after).map { it.id })
        assertTrue(Drill.catalog(after).any { it.case.id == "C06" } && Drill.catalog(after).any { it.case.id == "C13" })
        assertEquals(Drill.rotation(Drill.catalog(before)).map { it.id }, Drill.rotation(Drill.catalog(after)).map { it.id })
        for (case in listOf(grid, evening)) {
            assertEquals(case.id, Drill.toolSteps(case.copy(field = null)), Drill.toolSteps(case))
            assertTrue(case.id, Drill.toolSteps(case).any { it.clue == case.field!!.clue })
        }
        for (day in 19_000L until 19_090L) {
            for (tier in 0..3) assertEquals("day $day tier $tier", Drill.forDay(day, before, tier), Drill.forDay(day, after, tier))
            assertEquals("legacy $day", Drill.legacyForDay(day, before), Drill.legacyForDay(day, after))
        }
    }
}

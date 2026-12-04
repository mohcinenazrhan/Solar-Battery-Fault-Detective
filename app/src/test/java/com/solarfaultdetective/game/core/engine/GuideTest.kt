package com.solarfaultdetective.game.core.engine

import org.junit.Assert.*
import org.junit.Test

class GuideTest {
    private val cases = listOf(loadLegacyCase("c03_battery_not_charging.json"), loadLegacyCase("c03b_battery_not_charging.json"))

    private fun started(c: CaseDef) = Engine.reduce(c, MissionState(), Intent.Start).state
    private fun after(c: CaseDef, s: MissionState, vararg i: Intent) = i.fold(s) { st, x -> Engine.reduce(c, st, x).state }
    private fun nextId(c: CaseDef, s: MissionState) = Guide.next(c, s)?.let { it.hotspot + "/" + it.tool }

    @Test fun orderIsSolarThenPermissionThenLog() {
        for (c in cases) {
            assertEquals(listOf("pv/multimeter", "battery/multimeter", "inverter/log"), Guide.steps(c).map { it.hotspot + "/" + it.tool })
            assertEquals(c.requiredClues.toSet(), Guide.steps(c).map { it.clue }.toSet())
            assertEquals("pv/multimeter", nextId(c, started(c)))
        }
    }

    @Test fun nextAdvancesAsEvidenceArrivesAndEndsWhenComplete() {
        for (c in cases) {
            var s = started(c)
            s = after(c, s, Intent.Inspect("pv", "multimeter")); assertEquals("battery/multimeter", nextId(c, s))
            s = after(c, s, Intent.Inspect("battery", "multimeter")); assertEquals("inverter/log", nextId(c, s))
            s = after(c, s, Intent.Inspect("inverter", "log")); assertNull(Guide.next(c, s))
        }
    }

    @Test fun equivalentToolSkipsThatStep() {
        for (c in cases) {
            // Clamp meter on the PV array and the diagram at the battery give the same clues as the guided tools.
            val s = after(c, started(c), Intent.Inspect("pv", "clamp"), Intent.Inspect("battery", "diagram"))
            assertEquals("inverter/log", nextId(c, s))
            // Battery event log gives the log clue too.
            val t = after(c, started(c), Intent.Inspect("battery", "log"))
            assertEquals("pv/multimeter", nextId(c, t))
            assertEquals("battery/multimeter", nextId(c, after(c, t, Intent.Inspect("pv", "clamp"))))
        }
    }

    @Test fun outOfOrderEvidenceIsSkipped() {
        for (c in cases) {
            val s = after(c, started(c), Intent.Inspect("inverter", "log"))
            assertEquals("pv/multimeter", nextId(c, s))
            val t = after(c, s, Intent.Inspect("pv", "multimeter"))
            assertEquals("battery/multimeter", nextId(c, t))
        }
    }

    @Test fun savedProgressResumesAtFirstMissingClue() {
        for (c in cases) {
            val saved = MissionState(Phase.INSPECT, observations = listOf("pv_multimeter", "inverter_log"))
            assertEquals("battery/multimeter", nextId(c, saved))
        }
    }

    @Test fun nonClueReadingsAndDuplicatesDoNotAdvance() {
        for (c in cases) {
            val s = after(c, started(c), Intent.Inspect("pv", "thermal"), Intent.Inspect("grid", "log"), Intent.Inspect("pv", "multimeter"), Intent.Inspect("pv", "multimeter"))
            assertEquals("battery/multimeter", nextId(c, s))
        }
    }

    @Test fun allCompleteAndOtherPhasesHaveNoNext() {
        for (c in cases) {
            val all = after(c, started(c), Intent.Inspect("pv", "multimeter"), Intent.Inspect("battery", "multimeter"), Intent.Inspect("inverter", "log"))
            assertNull(Guide.next(c, all))
            assertNull(Guide.next(c, MissionState()))
            val fresh = after(c, all, Intent.SubmitHypothesis(c.hypotheses.first { it.correct }.id), Intent.EnterSafeState)
            assertNull(Guide.next(c, fresh))
        }
    }

    @Test fun replayStartsClean() {
        val c = cases[0]
        var s = after(c, started(c), Intent.Inspect("pv", "multimeter"), Intent.Inspect("battery", "multimeter"), Intent.Inspect("inverter", "log"))
        s = after(c, s, Intent.SubmitHypothesis(c.hypotheses.first { it.correct }.id), Intent.EnterSafeState,
            Intent.Repair(c.repairs.first { it.fixes == c.sim.fault }.id),
            Intent.ToggleCheck(Sim.CHARGE_POWER), Intent.ToggleCheck(Sim.SOC_TREND), Intent.RunVerification, Intent.Replay)
        assertEquals(Phase.INSPECT, s.phase)
        assertEquals("pv/multimeter", nextId(c, s))
    }

    @Test fun guidedActionIsTheRealInspectAndGivesItsClue() {
        for (c in cases) {
            var s = started(c)
            while (true) {
                val step = Guide.next(c, s) ?: break
                val r = Engine.reduce(c, s, Intent.Inspect(step.hotspot, step.tool))
                assertEquals(Outcome.Accepted, r.outcome)
                assertTrue(step.clue in Engine.cluesFound(c, r.state))
                s = r.state
            }
            assertTrue(Engine.missingRequired(c, s).isEmpty())
        }
    }

    @Test fun guideTextNamesToolAndComponentAndIsolatesDefaults() {
        val (a, b) = cases
        assertTrue(a.guidedDefault); assertFalse(b.guidedDefault)
        val first = Guide.steps(a).first()
        assertEquals("Use the Multimeter on the solar panels.", Guide.instruction(a, first))
        assertEquals("Check solar output", first.cta)
        assertEquals(listOf("Is there spare solar power?", "Is the battery allowed to charge?", "What did the system report?"), Guide.steps(a).map { it.question })
        // Interpretation never names a cause before evidence.
        for (st in Guide.steps(a)) for (word in listOf("OPEN", "hold", "interrupted", "diagnos")) assertFalse(st.meaning.contains(word, ignoreCase = true))
    }
}

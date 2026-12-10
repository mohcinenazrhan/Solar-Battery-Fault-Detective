package com.solarfaultdetective.game.core.engine

import com.solarfaultdetective.game.core.data.SavedProgress
import com.solarfaultdetective.game.core.data.ScenarioLoader
import com.solarfaultdetective.game.core.data.SnapshotCodec
import org.junit.Assert.*
import org.junit.Test

/** C14 chronology board and C15 controller analyzer, driven through the real bundled JSON and the real reducer. */
class ServiceAndHoldBenchesTest {
    private val visit = loadCase("c14_after_the_service_visit.json")
    private val hold = loadCase("c15_the_hold_that_stayed.json")
    private val both = listOf(visit, hold)

    private fun apply(case: CaseDef, state: MissionState, vararg intents: Intent): MissionState =
        intents.fold(state) { current, intent -> Engine.reduce(case, current, intent).state }

    private fun start(case: CaseDef) = apply(case, MissionState(), Intent.Start)

    private val right = arrayOf("visit_open", "link_isolated", "self_test", "path_open", "export_up")

    /** Places [ids] in slot order (blank = leave empty). */
    private fun board(s: MissionState, vararg ids: String): MissionState =
        ids.withIndex().fold(s) { st, (i, id) -> if (id.isBlank()) st else apply(visit, st, Intent.FieldPlace(id, visit.field!!.beats[i].id)) }

    private fun verdictOf(case: CaseDef, s: MissionState) = Field.verdict(case, s)

    // ---- C14 · chronology ----

    @Test fun chronologyEntriesUseAuthoredTimesAndModelReadings() {
        val f = visit.field!!
        assertEquals(CHRONO_TIMES, f.events.filter { it.beat.isNotBlank() }.map { it.time })
        assertEquals(listOf("before1", "during1", "during2", "after1", "after2"), f.beats.map { it.id })
        // One timeline entry per slot, in slot order, and claims never name a slot.
        assertEquals(f.beats.map { it.id }, f.events.filter { it.beat.isNotBlank() }.map { it.beat })
        assertTrue(f.events.filter { it.beat.isBlank() }.all { it.reject.isNotBlank() })
        assertEquals("path_open", f.events.first { it.link.isNotBlank() }.link)
        val rendered = f.events.associate { it.id to Engine.render(visit, it.text) }
        for ((id, text) in rendered) assertFalse("$id: $text", text.contains('{'))
        val v = Sim.faulted(visit)
        assertEquals(2500, v.surplusW)
        // The 10:05 event is a historical reading of its own, not the 13:20 snapshot.
        assertTrue(rendered.getValue("export_up").contains("1.8 kW"))
        assertTrue(rendered.getValue("path_open").contains("OPEN"))
        assertTrue(f.events.first { it.id == "link_isolated" }.text.contains("09:41"))
        assertTrue(f.events.first { it.id == "self_test" }.text.contains("passed"))
        assertTrue(f.events.first { it.claim }.text.contains("restored"))
        // The board's readings are the model's, not typed in.
        val sample = Field.sampleAt(visit, "tl:,,,,")!!
        assertEquals(listOf(v.surplusW, v.exportW, v.chargeW), listOf(sample.surplusW, sample.exportW, sample.batteryW))
        assertFalse(sample.pathClosed)
        assertTrue(sample.permitted)
    }

    @Test fun chronologyRefusesClaimsEmptyBoardsAndBadMoves() {
        val s0 = start(visit)
        for (claim in listOf("closeout", "homeowner")) {
            val step = Engine.reduce(visit, s0, Intent.FieldPlace(claim, "before1"))
            assertEquals(claim, Outcome.Rejected(Reject.MISREAD), step.outcome)
            assertEquals(Field.setting(visit, s0), Field.setting(visit, step.state))
            assertTrue(step.state.feedback.isNotBlank() && !step.state.feedback.contains('{'))
        }
        assertEquals(Outcome.Rejected(Reject.UNKNOWN_ID), Engine.reduce(visit, s0, Intent.FieldPlace("nope", "before1")).outcome)
        assertEquals(Outcome.Rejected(Reject.UNKNOWN_ID), Engine.reduce(visit, s0, Intent.FieldPlace("self_test", "nowhere")).outcome)
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), Engine.reduce(visit, s0, Intent.FieldLog).outcome)
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), Engine.reduce(visit, s0, Intent.FieldRecord).outcome)
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), Engine.reduce(visit, s0, Intent.FieldAdjust(Field.EARLIER + "self_test")).outcome)
        assertEquals(Outcome.Rejected(Reject.UNKNOWN_ID), Engine.reduce(visit, s0, Intent.FieldAdjust(Field.LATER + "closeout")).outcome)
        assertEquals(Outcome.Rejected(Reject.UNKNOWN_ID), Engine.reduce(visit, s0, Intent.FieldAdjust("sideways:self_test")).outcome)
        val full = board(s0, *right)
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), Engine.reduce(visit, full, Intent.FieldAdjust(Field.EARLIER + "visit_open")).outcome)
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), Engine.reduce(visit, full, Intent.FieldAdjust(Field.LATER + "export_up")).outcome)
    }

    @Test fun chronologyReorderSwapAndTrayKeepEveryEntryOnceOnly() {
        val s = board(start(visit), *right)
        // Earlier / Later swaps with the neighbour.
        val moved = apply(visit, s, Intent.FieldAdjust(Field.EARLIER + "path_open"))
        assertEquals(listOf("visit_open", "link_isolated", "path_open", "self_test", "export_up"), Field.setting(visit, moved))
        assertEquals(Field.setting(visit, s), Field.setting(visit, apply(visit, moved, Intent.FieldAdjust(Field.LATER + "path_open"))))
        // Dropping a placed entry on another slot swaps; dropping a tray entry on an occupied slot returns the occupant to the tray.
        val swapped = apply(visit, s, Intent.FieldPlace("visit_open", "after2"))
        assertEquals(listOf("export_up", "link_isolated", "self_test", "path_open", "visit_open"), Field.setting(visit, swapped))
        val partial = board(start(visit), "visit_open")
        val replaced = apply(visit, partial, Intent.FieldPlace("self_test", "before1"))
        assertEquals(listOf("self_test", "", "", "", ""), Field.setting(visit, replaced))
        val tray = apply(visit, replaced, Intent.FieldPlace("self_test", Field.TRAY))
        assertEquals(listOf("", "", "", "", ""), Field.setting(visit, tray))
        for (st in listOf(moved, swapped, replaced)) {
            val ids = Field.setting(visit, st).filter { it.isNotBlank() }
            assertEquals(ids.size, ids.toSet().size)
        }
        // A saved board that duplicates an entry or holds a claim falls back to something valid.
        val corrupt = start(visit).copy(fieldSetting = listOf("path_open", "path_open", "closeout", "", "zzz"))
        assertEquals(listOf("path_open", "", "", "", ""), Field.setting(visit, corrupt))
    }

    @Test fun chronologyGateRejectsPartialWrongPhaseSwappedResponseAndOutOfOrderBoards() {
        fun logged(vararg ids: String) = apply(visit, board(start(visit), *ids), Intent.FieldLog)
        // Not every slot filled.
        val partial = logged("visit_open", "link_isolated", "self_test", "", "")
        assertFalse(verdictOf(visit, partial).ok)
        assertTrue(verdictOf(visit, partial).text.contains("3 of 5"))
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), Engine.reduce(visit, partial, Intent.FieldRecord).outcome)
        // The failed-path report and its export response in the wrong order.
        val responseFirst = logged("visit_open", "link_isolated", "self_test", "export_up", "path_open")
        assertFalse(verdictOf(visit, responseFirst).ok)
        assertTrue(verdictOf(visit, responseFirst).text.contains("response"))
        // An entry under the wrong phase.
        val wrongPhase = logged("path_open", "link_isolated", "self_test", "visit_open", "export_up")
        assertFalse(verdictOf(visit, wrongPhase).ok)
        assertTrue(verdictOf(visit, wrongPhase).text.contains("doesn't belong"))
        // Two entries out of order inside one phase.
        val swappedDuring = logged("visit_open", "self_test", "link_isolated", "path_open", "export_up")
        assertFalse(verdictOf(visit, swappedDuring).ok)
        assertTrue(verdictOf(visit, swappedDuring).text.contains("out of order"))
        for (bad in listOf(partial, responseFirst, wrongPhase, swappedDuring)) {
            val step = Engine.reduce(visit, bad, Intent.FieldRecord)
            assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), step.outcome)
            assertFalse(step.state.fieldAsk)
            assertFalse("PATH_OPEN_LOG" in Engine.cluesFound(visit, step.state))
            assertFalse(Engine.reduce(visit, bad, Intent.FieldInterpret("LINK_OPEN_AFTER_WORK")).outcome == Outcome.Accepted)
        }
        // A correct board that was only set but not logged proves nothing.
        assertFalse(verdictOf(visit, board(start(visit), *right)).ok)
    }

    @Test fun chronologyNeedsTheInterpretationThenRecordsOnlyForTheReadingTheEvidenceSupports() {
        val ready = apply(visit, board(start(visit), *right), Intent.FieldLog, Intent.FieldRecord)
        assertTrue(verdictOf(visit, ready).ok)
        assertTrue(ready.fieldAsk)
        assertFalse("PATH_OPEN_LOG" in Engine.cluesFound(visit, ready))
        val f = visit.field!!
        for (wrong in f.interpretations.filter { !it.correct }) {
            val step = Engine.reduce(visit, ready, Intent.FieldInterpret(wrong.id))
            assertEquals(wrong.id, Outcome.Rejected(Reject.MISREAD), step.outcome)
            assertTrue(step.state.fieldAsk)
            assertTrue(step.state.fieldClues.isEmpty())
            assertFalse(step.state.feedback.contains('{'))
            assertTrue(wrong.id in step.state.fieldWrong)
        }
        val done = apply(visit, ready, Intent.FieldInterpret("TRUST_CLOSEOUT"), Intent.FieldInterpret("LINK_OPEN_AFTER_WORK"))
        assertTrue("PATH_OPEN_LOG" in Engine.cluesFound(visit, done))
        assertEquals(listOf("TRUST_CLOSEOUT"), done.fieldWrong)
        val text = done.fieldRecord
        for (t in listOf("09:30", "09:41", "10:02", "10:04", "10:05", "2500 W", "closeout", "self-test")) assertTrue(t, text.contains(t))
        // Changing the board after the question was asked asks it again from scratch.
        val changed = apply(visit, ready, Intent.FieldAdjust(Field.EARLIER + "path_open"), Intent.FieldLog)
        assertFalse(changed.fieldAsk)
    }

    @Test fun chronologyBoardSurvivesSaveAndProcessDeath() {
        val partial = apply(visit, board(start(visit), "visit_open", "link_isolated", "", "path_open"), Intent.FieldLog)
        val saved = SnapshotCodec.decode(SnapshotCodec.encode(SavedProgress(visit.id, mapOf(visit.id to partial))))!!.states.getValue(visit.id)
        assertEquals(partial.fieldSetting, saved.fieldSetting)
        assertEquals(partial.fieldSamples, saved.fieldSamples)
        assertTrue(saved.fieldGated)
        val finished = apply(visit, saved, Intent.FieldPlace("self_test", "during2"), Intent.FieldPlace("export_up", "after2"), Intent.FieldLog, Intent.FieldRecord, Intent.FieldInterpret("LINK_OPEN_AFTER_WORK"))
        assertTrue("PATH_OPEN_LOG" in Engine.cluesFound(visit, finished))
        val again = SnapshotCodec.decode(SnapshotCodec.encode(SavedProgress(visit.id, mapOf(visit.id to finished))))!!.states.getValue(visit.id)
        assertEquals(finished.fieldClues, again.fieldClues)
        assertEquals(finished.fieldRecord, again.fieldRecord)
        assertTrue("PATH_OPEN_LOG" in Engine.cluesFound(visit, again))
    }

    // ---- C15 · analyzer ----

    @Test fun analyzerStatesAreStoredHistoryAndMatchedWarmModelStates() {
        val f = hold.field!!
        assertEquals(listOf("cold", "clear", "found", "reference"), f.modes.map { it.id })
        val cold = Field.sampleAt(hold, "mode:cold")!!
        val clear = Field.sampleAt(hold, "mode:clear")!!
        val found = Field.sampleAt(hold, "mode:found")!!
        val ref = Field.sampleAt(hold, "mode:reference")!!
        // History: only what the log stored. No overnight charge, solar or path figure is invented.
        for (h in listOf(cold, clear)) {
            assertFalse(h.recorded); assertEquals(Field.MODE_HISTORY, h.source)
            assertFalse(h.permitted)
            assertEquals(-1, h.surplusW); assertEquals(-1, h.pvW); assertEquals(-1, h.houseW); assertEquals(0, h.batteryW)
        }
        assertEquals("02:40", cold.time); assertEquals(1, cold.battC); assertEquals("CHG_INHIBIT_COLD", cold.event)
        assertEquals("07:10", clear.time); assertEquals(6, clear.battC)
        // Incident: the inspected state. Reference: same temperature, same spare solar, same closed path, permission active, full charge.
        assertEquals(listOf(21, 2300, 0), listOf(found.battC, found.surplusW, found.batteryW))
        assertTrue(found.pathClosed); assertFalse(found.permitted); assertEquals("CHG_HOLD_ACTIVE", found.event)
        assertEquals(listOf(21, 2300, 2300), listOf(ref.battC, ref.surplusW, ref.batteryW))
        assertTrue(ref.pathClosed); assertTrue(ref.permitted); assertEquals("NO_ACTIVE_EVENT", ref.event)
        assertEquals(found.pvW, ref.pvW); assertEquals(found.houseW, ref.houseW)
        // The model, not the bench, says these things.
        val v = Sim.faulted(hold)
        assertEquals(listOf(v.batteryTempC, v.surplusW, v.chargeW, v.bmsPermits, v.eventCode), listOf(found.battC, found.surplusW, found.batteryW, found.permitted, found.event))
        assertTrue(found.reason.contains("hold", ignoreCase = true) && !found.reason.contains("below"))
        assertTrue(cold.reason.contains("below")); assertTrue(ref.reason.startsWith("No restriction"))
    }

    @Test fun analyzerSelectorTurnsOneDetentAtATimeAndNeverChangesTheHouse() {
        val s0 = start(hold)
        assertEquals(listOf("found"), Field.setting(hold, s0))
        val telemetry = Engine.telemetry(hold, s0)
        val next = apply(hold, s0, Intent.FieldAdjust(Field.NEXT))
        assertEquals(listOf("reference"), Field.setting(hold, next))
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), Engine.reduce(hold, next, Intent.FieldAdjust(Field.NEXT)).outcome)
        assertEquals(listOf("found"), Field.setting(hold, apply(hold, next, Intent.FieldAdjust(Field.PREV))))
        val first = apply(hold, s0, Intent.FieldAdjust(Field.PREV), Intent.FieldAdjust(Field.PREV))
        assertEquals(listOf("cold"), Field.setting(hold, first))
        assertEquals(Outcome.Rejected(Reject.INCONCLUSIVE), Engine.reduce(hold, first, Intent.FieldAdjust(Field.PREV)).outcome)
        assertEquals(Outcome.Rejected(Reject.UNKNOWN_ID), Engine.reduce(hold, s0, Intent.FieldAdjust("sideways")).outcome)
        assertEquals(listOf("clear"), Field.setting(hold, apply(hold, s0, Intent.FieldAdjust("clear"))))
        // Visiting and logging every position leaves the as-found house untouched: same phase, readings and telemetry.
        val all = apply(hold, s0, *listOf("cold", "clear", "found", "reference").flatMap { listOf(Intent.FieldAdjust(it), Intent.FieldLog) }.toTypedArray())
        assertEquals(4, all.fieldSamples.size)
        assertEquals(Phase.INSPECT, all.phase)
        assertEquals(telemetry, Engine.telemetry(hold, all))
        assertEquals(Sim.faulted(hold).chargeW, Sim.at(hold, all).chargeW)
        assertTrue(Sim.at(hold, all).faultActive)
        // A saved selector position that no longer exists falls back to the incident.
        assertEquals(listOf("found"), Field.setting(hold, s0.copy(fieldSetting = listOf("gone"))))
    }

    @Test fun analyzerGateNeedsColdHistoryAndBothMatchedWarmStates() {
        fun logged(vararg modes: String) = apply(hold, start(hold), *modes.flatMap { listOf(Intent.FieldAdjust(it), Intent.FieldLog) }.toTypedArray())
        val cases = mapOf(
            "nothing" to logged(),
            "only found" to logged("found"),
            "no cold history" to logged("found", "reference"),
            "no reference" to logged("cold", "found"),
            "no incident" to logged("cold", "reference"),
            "only history" to logged("cold", "clear"),
            "clear without cold" to logged("clear", "found", "reference"),
        )
        for ((name, st) in cases) {
            assertFalse(name, verdictOf(hold, st).ok)
            val step = Engine.reduce(hold, st, Intent.FieldRecord)
            assertEquals(name, Outcome.Rejected(Reject.INCONCLUSIVE), step.outcome)
            assertFalse(name, step.state.fieldAsk)
            assertFalse(name, "HOLD_OUTLASTED_COLD" in Engine.cluesFound(hold, step.state))
            assertEquals(name, Outcome.Rejected(Reject.INCONCLUSIVE), Engine.reduce(hold, st, Intent.FieldInterpret("HOLD_OUTLASTED_COLD")).outcome)
        }
        // The reference is the evidence that cold, sun and path do not explain the idle battery.
        assertTrue(verdictOf(hold, cases.getValue("no reference")).text.contains("reference"))
        assertTrue(verdictOf(hold, cases.getValue("no cold history")).text.contains("cold"))
        // The 07:10 note is context: the gate does not need it.
        assertTrue(verdictOf(hold, logged("cold", "found", "reference")).ok)
        assertTrue(verdictOf(hold, logged("cold", "clear", "found", "reference")).ok)
    }

    @Test fun analyzerNeedsTheInterpretationAndWrongReadingsRecover() {
        val ready = apply(hold, start(hold), *Field.demo(hold).dropLast(1).toTypedArray())
        assertTrue(ready.fieldAsk)
        assertFalse("HOLD_OUTLASTED_COLD" in Engine.cluesFound(hold, ready))
        for (wrong in hold.field!!.interpretations.filter { !it.correct }) {
            val step = Engine.reduce(hold, ready, Intent.FieldInterpret(wrong.id))
            assertEquals(wrong.id, Outcome.Rejected(Reject.MISREAD), step.outcome)
            assertTrue(step.state.fieldClues.isEmpty() && step.state.fieldAsk)
            assertFalse(step.state.feedback.contains('{'))
        }
        val done = apply(hold, ready, Intent.FieldInterpret("STILL_COLD"), Intent.FieldInterpret("HOLD_OUTLASTED_COLD"))
        assertTrue("HOLD_OUTLASTED_COLD" in Engine.cluesFound(hold, done))
        assertEquals(listOf("STILL_COLD"), done.fieldWrong)
        for (t in listOf("02:40", "1 °C", "07:10", "6 °C", "21 °C", "2300 W", "CHG_HOLD_ACTIVE")) assertTrue(t, done.fieldRecord.contains(t))
        val saved = SnapshotCodec.decode(SnapshotCodec.encode(SavedProgress(hold.id, mapOf(hold.id to done))))!!.states.getValue(hold.id)
        assertEquals(done.fieldSamples, saved.fieldSamples)
        assertEquals(done.fieldRecord, saved.fieldRecord)
        assertTrue("HOLD_OUTLASTED_COLD" in Engine.cluesFound(hold, saved))
    }

    @Test fun analyzerSelectionAndLoggedReadingsSurviveProcessDeathMidBench() {
        val mid = apply(hold, start(hold), Intent.FieldAdjust("cold"), Intent.FieldLog, Intent.FieldAdjust("found"), Intent.FieldLog, Intent.FieldAdjust(Field.NEXT))
        val saved = SnapshotCodec.decode(SnapshotCodec.encode(SavedProgress(hold.id, mapOf(hold.id to mid))))!!.states.getValue(hold.id)
        assertEquals(listOf("reference"), Field.setting(hold, saved))
        assertEquals(listOf("mode:cold", "mode:found"), saved.fieldSamples)
        val finished = apply(hold, saved, Intent.FieldLog, Intent.FieldRecord, Intent.FieldInterpret("HOLD_OUTLASTED_COLD"))
        assertTrue("HOLD_OUTLASTED_COLD" in Engine.cluesFound(hold, finished))
        // Logging the same position twice is deduplicated.
        assertEquals(3, finished.fieldSamples.size)
        assertEquals(3, apply(hold, finished, Intent.FieldLog).fieldSamples.size)
    }

    // ---- Both: real flow, gating, legacy, Daily ----

    @Test fun freshRunsCannotBypassTheBenchWithOneTapReadings() {
        for (case in both) {
            val clue = case.field!!.clue
            val proof = Guide.steps(case).first { it.clue == clue }
            val fresh = start(case)
            assertTrue(case.id, fresh.fieldGated)
            assertFalse(case.id, clue in Engine.cluesFound(case, apply(case, fresh, Intent.Inspect(proof.hotspot, proof.tool))))
            // The guide sends a fresh run to the bench for that step and to ordinary tools for the others.
            val steps = Guide.steps(case)
            assertTrue(case.id, steps.size >= 3)
            var s = fresh
            val seen = mutableListOf<Boolean>()
            while (true) { val step = Guide.next(case, s) ?: break; seen += step.field; s = apply(case, s, *guideIntents(case, step).toTypedArray()) }
            assertEquals(case.id, steps.map { it.clue == clue }, seen)
            assertTrue(case.id, Engine.missingRequired(case, s).isEmpty())
            // The other two clues stay independent one-tap evidence.
            for (other in case.requiredClues.filter { it != clue }) assertTrue("${case.id} $other", other in Engine.cluesFound(case, s))
        }
    }

    @Test fun realCompleteFlowDiagnosesRepairsAndVerifiesWithBeforeAndAfterReadings() {
        val fix = mapOf("C14" to "RESTORE_LINK", "C15" to "CLEAR_HOLD")
        for (case in both) {
            var s = start(case)
            while (true) { val step = Guide.next(case, s) ?: break; s = apply(case, s, *guideIntents(case, step).toTypedArray()) }
            // A wrong guess gets feedback and recovers; the safety gate and wrong repairs hold.
            val wrong = case.hypotheses.first { !it.correct }.id
            val guessed = apply(case, s, Intent.SubmitHypothesis(wrong))
            assertEquals(Phase.INSPECT, guessed.phase); assertEquals(listOf(wrong), guessed.wrongGuesses)
            val d = apply(case, guessed, Intent.SubmitHypothesis(case.hypotheses.first { it.correct }.id))
            assertEquals(Phase.DIAGNOSED, d.phase)
            assertEquals(Outcome.Rejected(Reject.SAFETY_GATE), Engine.reduce(case, d, Intent.Repair(fix.getValue(case.id))).outcome)
            val safe = apply(case, d, Intent.EnterSafeState)
            for (r in case.repairs.filter { it.id != fix.getValue(case.id) }) assertEquals(Outcome.Rejected(Reject.REPAIR_MISMATCH), Engine.reduce(case, safe, Intent.Repair(r.id)).outcome)
            val required = case.checks.filter { it.role == CheckRole.REQUIRED }.map { Intent.ToggleCheck(it.id) }.toTypedArray()
            val done = apply(case, safe, Intent.Repair(fix.getValue(case.id)), *required, Intent.RunVerification)
            assertEquals(case.id, Phase.DEBRIEF, done.phase)
            val charge = done.verification!!.readings.first { it.label == "Charge power" }
            assertEquals("0 W", charge.before); assertNotEquals("0 W", charge.after)
            assertTrue(done.verification!!.readings.all { it.ok || it.role == CheckRole.WEAK.name })
            // Replaying starts gated again with a fresh bench; the best score stays.
            val replay = apply(case, done, Intent.Replay)
            assertTrue(replay.fieldGated); assertTrue(replay.fieldSamples.isEmpty()); assertTrue(replay.fieldClues.isEmpty())
            assertEquals(done.bestScore, replay.bestScore)
            assertFalse(case.field!!.clue in Engine.cluesFound(case, replay))
        }
    }

    @Test fun oldSavesKeepTheirEvidenceAndOneTapPathAndFinishedSavesReplayGated() {
        for (case in both) {
            val seen = Guide.steps(case).joinToString(",") { "\"${it.hotspot}_${it.tool}\"" }
            val old = SnapshotCodec.decode("""{"version":2,"activeCaseId":"${case.id}","cases":{"${case.id}":{"phase":"INSPECT","observations":[$seen]}}}""")!!.states.getValue(case.id)
            assertFalse(case.id, old.fieldGated)
            assertTrue(case.id, case.field!!.clue in Engine.cluesFound(case, old))
            assertTrue(case.id, Engine.missingRequired(case, old).isEmpty())
            val checks = case.checks.filter { it.role == CheckRole.REQUIRED }.map { Intent.ToggleCheck(it.id) }
            val fix = case.repairs.first { it.fixes == case.sim.fault }.id
            val done = apply(
                case, old, Intent.SubmitHypothesis(case.hypotheses.first { it.correct }.id), Intent.EnterSafeState, Intent.Repair(fix), *checks.toTypedArray(), Intent.RunVerification,
            )
            assertEquals(case.id, Phase.DEBRIEF, done.phase)
            // Evidence that was earned before the bench existed stays usable; the bench is still available but not required.
            assertTrue(case.id, benchlessScoreMatches(case, done))
            val finished = SnapshotCodec.decode("""{"version":2,"activeCaseId":"${case.id}","cases":{"${case.id}":{"phase":"DEBRIEF","bestScore":100}}}""")!!.states.getValue(case.id)
            assertEquals(100, finished.bestScore)
            assertTrue(apply(case, finished, Intent.Replay).fieldGated)
        }
    }

    /** An old save scores the same through the bench-less content as through the bench content. */
    private fun benchlessScoreMatches(case: CaseDef, done: MissionState): Boolean {
        val legacy = case.copy(field = null)
        return Engine.score(case, done) == Engine.score(legacy, done)
    }

    @Test fun dailyCatalogRotationAndOptionsAreExactlyTheSame() {
        val after = ScenarioLoader.FILES.map { loadCase(it.substringAfterLast('/')) }
        val before = after.map { if (it.id == visit.id || it.id == hold.id) it.copy(field = null) else it }
        assertTrue(Drill.BENCH_AFTER_DAILY.containsAll(setOf("C14", "C15")))
        fun bare(entries: List<DailyEntry>) = entries.map { it.copy(case = it.case.copy(field = null)) }
        assertEquals(bare(Drill.catalog(before)), bare(Drill.catalog(after)))
        assertEquals(Drill.catalog(before).map { it.id }, Drill.catalog(after).map { it.id })
        assertTrue(Drill.catalog(after).any { it.case.id == "C14" } && Drill.catalog(after).any { it.case.id == "C15" })
        assertEquals(Drill.rotation(Drill.catalog(before)).map { it.id }, Drill.rotation(Drill.catalog(after)).map { it.id })
        for (case in both) {
            assertEquals(case.id, Drill.toolSteps(case.copy(field = null)), Drill.toolSteps(case))
            // The bench clue keeps its original one-tap Daily target, so every saved job id and pick is unchanged.
            assertTrue(case.id, Drill.toolSteps(case).any { it.clue == case.field!!.clue })
        }
        for (day in 19_000L until 19_120L) {
            for (tier in 0..3) assertEquals("day $day tier $tier", Drill.forDay(day, before, tier), Drill.forDay(day, after, tier))
            assertEquals("legacy $day", Drill.legacyForDay(day, before), Drill.legacyForDay(day, after))
        }
    }

    @Test fun everyBenchAuthoredIsCompletableAndKindsAreRegisteredOnce() {
        assertEquals(FieldKind.CHRONOLOGY, visit.field!!.kind)
        assertEquals(FieldKind.CONTROLLER_ANALYZER, hold.field!!.kind)
        for (case in both) {
            val done = apply(case, start(case), *Field.demo(case).toTypedArray())
            assertTrue(case.id, case.field!!.clue in Engine.cluesFound(case, done))
            assertFalse(case.id, done.fieldRecord.contains('{'))
            assertTrue(case.id, done.fieldRecord.isNotBlank())
        }
    }

    private companion object {
        val CHRONO_TIMES = listOf("09:30", "09:41", "10:02", "10:04", "10:05")
    }
}

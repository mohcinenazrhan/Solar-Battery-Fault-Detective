package com.solarfaultdetective.game.core.engine

import com.solarfaultdetective.game.core.data.SavedProgress
import com.solarfaultdetective.game.core.data.ScenarioLoader
import com.solarfaultdetective.game.core.data.SnapshotCodec
import org.junit.Assert.*
import org.junit.Test

/**
 * C04 reference load bench and C05 profile comparison mat: valid and invalid evidence, full gated paths and verification,
 * replay, saves (new and legacy), model parity with the HUD, and Daily continuity.
 */
class HandsOnMissionsTest {
    private val c04 = loadCase("c04_sensor_gone_silent.json")
    private val c05 = loadCase("c05_the_inverter_warning.json")
    private val all = listOf(c04, c05)
    private val cases = ScenarioLoader.FILES.map { loadCase(it.removePrefix("content/")) }

    private fun run(c: CaseDef, s: MissionState, vararg i: Intent) = i.fold(s) { st, intent -> Engine.reduce(c, st, intent).state }
    private fun started(c: CaseDef) = run(c, MissionState(), Intent.Start)
    private fun logs(c: CaseDef, s: MissionState, vararg ids: String) = run(c, s, *ids.flatMap { listOf(Intent.FieldAdjust(it), Intent.FieldLog) }.toTypedArray())
    private fun record(c: CaseDef, s: MissionState) = Engine.reduce(c, s, Intent.FieldRecord)
    private fun correct(c: CaseDef) = Intent.SubmitHypothesis(c.hypotheses.first { it.correct }.id)
    private fun required(c: CaseDef) = c.checks.filter { it.role == CheckRole.REQUIRED }.map { Intent.ToggleCheck(it.id) }.toTypedArray()
    private val rejected = Outcome.Rejected(Reject.INCONCLUSIVE)
    private val misread = Outcome.Rejected(Reject.MISREAD)

    private fun place(c: CaseDef, s: MissionState, card: String, slot: String) = Engine.reduce(c, s, Intent.FieldPlace(card, slot))
    /** Both right cards placed, export observed, reading logged. */
    private fun matLogged(s: MissionState = started(c05)) = run(
        c05, s, Intent.FieldPlace("record", Field.SLOT_COMMISSIONED), Intent.FieldPlace("report", Field.SLOT_LOADED),
        Intent.FieldAdjust(Field.EXPORT), Intent.FieldLog,
    )
    private val c04Facts = arrayOf(Intent.Inspect("gateway", "log"), Intent.Inspect("meter", "multimeter"))
    private val c05Facts = arrayOf(Intent.Inspect("inverter", "log"), Intent.Inspect("meter", "clamp"))

    // ---- content ----

    @Test fun authoredBenchesAreWellFormed() {
        assertEquals(listOf(FieldKind.REFERENCE_LOAD, FieldKind.PROFILE_MAT), all.map { it.field!!.kind })
        assertEquals(listOf("SNAPSHOT_AGE", "PROFILE_DIFF"), all.map { it.field!!.clue })
        for (c in all) {
            val f = c.field!!
            assertTrue(c.id, f.clue in c.requiredClues)
            assertTrue(c.id, f.title.isNotBlank() && f.intro.isNotBlank() && f.cta.isNotBlank() && f.instruction.isNotBlank())
            assertEquals(c.id, 1, f.interpretations.count { it.correct }); assertTrue(f.interpretations.size >= 3)
            assertFalse(c.id, Engine.render(c, f.question).contains('{') || f.question.isBlank())
            for (ch in f.interpretations) assertFalse("${c.id} ${ch.id}", Engine.render(c, ch.feedback).contains('{'))
            val done = run(c, started(c), *Field.demo(c).toTypedArray())
            assertEquals(c.id, listOf(f.clue), done.fieldClues)
            assertTrue(c.id, done.fieldRecord.isNotBlank() && !done.fieldRecord.contains('{'))
            // The bench clue is still earned by a one-tap observation in older saves, so the authored readings stay.
            assertTrue(c.id, c.observations.any { it.clue == f.clue })
        }
        // C04: three reference levels, one of them the inspected house load, each at least 0.5 kW from the next.
        val levels = c04.field!!.levels
        assertEquals(listOf(900, 1800, 2700), levels.map { it.loadW }); assertEquals(levels.map { it.id }.toSet().size, levels.size)
        assertEquals(c04.sim.loadW, Field.defaultLevel(c04).loadW)
        assertTrue(levels.zipWithNext().all { (a, b) -> b.loadW - a.loadW >= 500 })
        // C05: exactly one card states each profile; the rest are context cards that carry their own rejection.
        val cards = c05.field!!.cards
        assertEquals(cards.map { it.id }.toSet().size, cards.size)
        assertEquals(1, cards.count { it.role == FieldCardRole.COMMISSIONED }); assertEquals(1, cards.count { it.role == FieldCardRole.LOADED })
        val others = cards.filter { it.role == FieldCardRole.OTHER }
        assertTrue(others.size >= 3 && others.all { it.reject.isNotBlank() })
        for (c in cards) for (t in listOf(c.source, c.title, c.text, c.reject)) assertFalse("${c.id}: $t", Engine.render(c05, t).contains('{'))
        assertNotEquals(c05.sim.profileLoaded, c05.sim.profileCommissioned)
        // The mat shows the case's own profile text, not a string taken from card prose.
        assertEquals(c05.sim.profileCommissioned, Field.cardProfile(c05, cards.first { it.role == FieldCardRole.COMMISSIONED }))
        assertEquals(c05.sim.profileLoaded, Field.cardProfile(c05, cards.first { it.role == FieldCardRole.LOADED }))
        assertTrue(others.all { Field.cardProfile(c05, it).isEmpty() })
    }

    // ---- C04 ----

    @Test fun referenceReadingsComeFromTheModelAndMatchTheHud() {
        val s = started(c04)
        assertEquals(listOf("ref1800"), Field.setting(c04, s))
        val typical = Field.current(c04, s)!!
        val hud = Engine.telemetry(c04, s)
        assertEquals(hud.loadW, typical.houseW); assertEquals(hud.gatewayLoadW, typical.dashboardW); assertEquals(450, typical.dashboardW)
        assertEquals(hud.feedAgeText, SimView.age(typical.feedAgeMin)); assertEquals(195, typical.feedAgeMin)
        // The stamp is the original sample time: model time minus the authored age, and it never moves with demand.
        assertEquals("14:20", typical.time); assertEquals("11:05", typical.feedTime)
        assertEquals(c04.sim.staleAgeMin, Field.minutes(typical.time) - Field.minutes(typical.feedTime))
        for (id in listOf("ref900", "ref1800", "ref2700")) {
            val x = Field.sampleAt(c04, id)!!
            assertEquals(id, c04.field!!.levels.first { it.id == id }.loadW, x.houseW)
            assertEquals(id, 450, x.dashboardW); assertEquals(id, "11:05", x.feedTime); assertEquals(id, 195, x.feedAgeMin)
        }
        assertNull(Field.sampleAt(c04, "ref9999"))
        assertEquals("11:05", Field.clock(Field.minutes("14:20") - 195)); assertEquals("23:50", Field.clock(-10))
    }

    @Test fun referenceNeedsTwoDistinctDemandsWithTheSameDashboardSample() {
        fun rec(vararg ids: String) = record(c04, logs(c04, started(c04), *ids))
        assertEquals(rejected, record(c04, started(c04)).outcome)                         // nothing logged
        assertEquals(rejected, rec("ref1800").outcome)                                    // one reading
        // The same level logged twice is deduplicated and still counts once.
        val twice = logs(c04, started(c04), "ref900", "ref900")
        assertEquals(listOf("ref900"), twice.fieldSamples); assertEquals(rejected, record(c04, twice).outcome)
        assertTrue(rec("ref900").state.feedback.contains("one demand"))
        val ok = rec("ref900", "ref1800")
        assertEquals(Outcome.Accepted, ok.outcome); assertTrue(ok.state.fieldAsk); assertTrue(ok.state.fieldClues.isEmpty())
        assertEquals(Outcome.Accepted, rec("ref1800", "ref2700").outcome)
        // Demands that are too close, a dashboard that follows the house, and a dashboard that agrees are all refused.
        val close = c04.copy(field = c04.field!!.copy(levels = listOf(FieldLevel("a", "A", 1800), FieldLevel("b", "B", 2000))))
        val closeRun = record(close, logs(close, started(close), "a", "b"))
        assertEquals(rejected, closeRun.outcome); assertTrue(closeRun.state.feedback.contains("too close"))
        val live = c04.copy(sim = c04.sim.copy(fault = FaultKind.NONE))
        val liveRun = record(live, logs(live, started(live), "ref900", "ref2700"))
        assertEquals(rejected, liveRun.outcome); assertTrue(liveRun.state.feedback.contains("fresh"))
        assertEquals(Outcome.Rejected(Reject.UNKNOWN_ID), Engine.reduce(c04, started(c04), Intent.FieldAdjust("nope")).outcome)
    }

    @Test fun referenceInterpretationsRecoverAndOnlyTheRightOneRecords() {
        val ready = record(c04, logs(c04, started(c04), "ref900", "ref2700")).state
        // Reading before a valid comparison is refused, and the clue never arrives early.
        assertEquals(rejected, Engine.reduce(c04, started(c04), Intent.FieldInterpret("FROZEN_FEED")).outcome)
        assertEquals(rejected, Engine.reduce(c04, logs(c04, started(c04), "ref900"), Intent.FieldInterpret("FROZEN_FEED")).outcome)
        assertTrue(ready.fieldClues.isEmpty() && "SNAPSHOT_AGE" !in Engine.cluesFound(c04, ready))
        for (id in listOf("FIXED_ERROR", "LOAD_FELL", "METER_WRONG")) {
            val r = Engine.reduce(c04, ready, Intent.FieldInterpret(id))
            assertEquals(id, misread, r.outcome); assertTrue(r.state.fieldClues.isEmpty()); assertTrue(r.state.fieldAsk)
            assertFalse(id, r.state.feedback.contains('{'))
        }
        assertTrue(Engine.reduce(c04, ready, Intent.FieldInterpret("FIXED_ERROR")).state.feedback.contains("450 W"))
        val done = run(c04, ready, Intent.FieldInterpret("FIXED_ERROR"), Intent.FieldInterpret("FROZEN_FEED"))
        assertEquals(listOf("SNAPSHOT_AGE"), done.fieldClues); assertEquals(listOf("FIXED_ERROR"), done.fieldWrong)
        assertTrue(done.fieldRecord.contains("11:05") && done.fieldRecord.contains("450 W") && done.fieldRecord.contains("14:20") && done.fieldRecord.contains("3 h 15 min"))
        assertTrue(done.fieldRecord.contains("900 W then 2700 W"))
    }

    @Test fun c04FreshRunCannotShortcutTheBenchAndEveryEntryPointOpensIt() {
        val s = run(c04, started(c04), Intent.Inspect("gateway", "multimeter"), *c04Facts)
        assertTrue(s.fieldGated); assertEquals(listOf("SNAPSHOT_AGE"), Engine.missingRequired(c04, s))
        assertEquals(Outcome.Rejected(Reject.EVIDENCE_REQUIRED), Engine.reduce(c04, s, correct(c04)).outcome)
        // The one-tap tool reading is still readable, but it points at the bench instead of recording.
        val obs = c04.observations.first { it.id == "gateway_multimeter" }
        assertNull(Engine.clueOf(c04, s, obs)); assertTrue(s.observations.contains("gateway_multimeter"))
        // Guide: the first uncovered step is the bench.
        val g = Guide.next(c04, started(c04))!!
        assertTrue(g.field); assertEquals("Open reference load bench", g.cta); assertEquals(c04.field!!.instruction, Guide.instruction(c04, g))
        assertEquals("Reference load bench · virtual model", Guide.shortTarget(c04, g))
        // Guide hidden: the bench card and Field.progress work from state alone, and the bench stays playable.
        assertEquals("0 readings logged", Field.progress(c04, started(c04)))
        val played = run(c04, started(c04), *Field.demo(c04).toTypedArray())
        assertTrue(Field.progress(c04, played).startsWith("Recorded"))
        assertEquals(listOf("SNAPSHOT_AGE"), Engine.cluesFound(c04, played).toList())
    }

    @Test fun c04FullMissionScoresReplaysAndRegates() {
        val s = run(c04, started(c04), *c04Facts, *Field.demo(c04).toTypedArray(), correct(c04), Intent.ConfirmResolution, *required(c04), Intent.RunVerification)
        assertEquals(Phase.DEBRIEF, s.phase); assertTrue(s.verification!!.passed); assertEquals(100, Engine.score(c04, s)); assertEquals(100, s.bestScore)
        // The authored before/after readings are untouched by the bench.
        val match = s.verification!!.readings.first { it.label == "Gateway vs local load" }
        assertEquals("gateway 450 W · local 1800 W", match.before); assertEquals("gateway 1650 W · local 1650 W", match.after)
        val age = s.verification!!.readings.first { it.label == "Gateway sample age" }
        assertEquals("3 h 15 min", age.before); assertEquals("under 1 min", age.after)
        // A wrong reading on the bench costs one efficiency point, consistently with wrong diagnoses.
        val slip = run(c04, started(c04), *c04Facts, *Field.demo(c04).dropLast(1).toTypedArray(), Intent.FieldRecord, Intent.FieldInterpret("LOAD_FELL"), Intent.FieldInterpret("FROZEN_FEED"))
        val s2 = run(c04, slip, correct(c04), Intent.ConfirmResolution, *required(c04), Intent.RunVerification)
        assertEquals(99, Engine.score(c04, s2))
        val replay = run(c04, s, Intent.Replay)
        assertTrue(replay.fieldGated && replay.fieldClues.isEmpty() && replay.fieldSamples.isEmpty() && replay.fieldRecord.isBlank() && replay.fieldSetting.isEmpty())
        assertEquals(100, replay.bestScore)
        assertEquals(listOf("SNAPSHOT_AGE"), Engine.missingRequired(c04, run(c04, replay, *c04Facts)))
        assertEquals(Phase.BRIEFING, run(c04, s, Intent.ReturnHome).phase)
    }

    // ---- C05 ----

    @Test fun matReadingsComeFromTheModelAndMatchTheHud() {
        val x = Field.sampleAt(c05, "mat:record:report:1")!!
        assertTrue(x.cardsOk && x.exportObserved)
        assertEquals(c05.sim.profileCommissioned, x.commissionedProfile); assertEquals(c05.sim.profileLoaded, x.loadedProfile)
        val hud = Engine.telemetry(c05, started(c05))
        assertEquals(hud.profileText, x.loadedProfile); assertEquals(hud.exportW, x.exportW); assertEquals(hud.loadW, x.houseW); assertEquals(hud.pvPowerW, x.pvW)
        // Fixed modelled conditions: 3.4 kW solar and 0.9 kW house leave 2.5 kW of surplus, all held, export 0 W.
        assertEquals(2500, x.surplusW); assertEquals(0, x.exportW); assertEquals(2500, x.heldW)
        assertEquals(Sim.faulted(c05).curtailedW, x.heldW)
        // The same readings for every pair: only the cards change.
        assertEquals(x.pvW, Field.sampleAt(c05, "mat:::0")!!.pvW); assertFalse(Field.sampleAt(c05, "mat:::0")!!.exportObserved)
        assertFalse(Field.sampleAt(c05, "mat:report:record:1")!!.cardsOk)
        assertNull(Field.sampleAt(c05, "mat:ghost:report:1")); assertNull(Field.sampleAt(c05, "junk")); assertNull(Field.sampleAt(c05, "mat:record:report"))
        assertEquals(listOf("", "", ""), Field.setting(c05, started(c05)))
    }

    @Test fun placementRefusesSwappedDuplicateAndUnrelatedCards() {
        val base = started(c05)
        // Swapped: each right card in the wrong slot.
        for ((card, slot) in listOf("report" to Field.SLOT_COMMISSIONED, "record" to Field.SLOT_LOADED)) {
            val r = place(c05, base, card, slot)
            assertEquals(card, misread, r.outcome); assertTrue(r.state.feedback.startsWith("Swapped"))
            assertEquals(listOf("", "", ""), Field.setting(c05, r.state))
        }
        // Unrelated: every context card is refused in both slots with its own authored reason.
        for (card in c05.field!!.cards.filter { it.role == FieldCardRole.OTHER }) for (slot in listOf(Field.SLOT_COMMISSIONED, Field.SLOT_LOADED)) {
            val r = place(c05, base, card.id, slot)
            assertEquals(card.id, misread, r.outcome); assertEquals(Engine.render(c05, card.reject), r.state.feedback)
            assertEquals(listOf("", "", ""), Field.setting(c05, r.state))
        }
        // Duplicate: the card already in one slot cannot also go in the other.
        val one = place(c05, base, "record", Field.SLOT_COMMISSIONED).state
        val dup = place(c05, one, "record", Field.SLOT_LOADED)
        assertEquals(misread, dup.outcome); assertTrue(dup.state.feedback.startsWith("Duplicate"))
        assertEquals(listOf("record", "", ""), Field.setting(c05, dup.state))
        // Unknown ids and slots; placing is for the inspection phase only.
        assertEquals(Outcome.Rejected(Reject.UNKNOWN_ID), place(c05, base, "ghost", Field.SLOT_LOADED).outcome)
        assertEquals(Outcome.Rejected(Reject.UNKNOWN_ID), place(c05, base, "record", "nowhere").outcome)
        assertEquals(Outcome.Rejected(Reject.WRONG_PHASE), place(c05, MissionState(), "record", Field.SLOT_COMMISSIONED).outcome)
        assertEquals(Outcome.Rejected(Reject.NOT_APPLICABLE), place(c04, started(c04), "record", Field.SLOT_COMMISSIONED).outcome)
        // The right placement works, is idempotent, and the card can go back to the tray.
        val both = place(c05, one, "report", Field.SLOT_LOADED).state
        assertEquals(listOf("record", "report", ""), Field.setting(c05, both))
        assertEquals(both.fieldSetting, place(c05, both, "report", Field.SLOT_LOADED).state.fieldSetting)
        val back = place(c05, both, "report", Field.TRAY).state
        assertEquals(listOf("record", "", ""), Field.setting(c05, back))
    }

    @Test fun exportIsObservedForThePlacedPairAndResetsWhenTheCardsChange() {
        val base = started(c05)
        // Needs both slots first.
        assertEquals(rejected, Engine.reduce(c05, base, Intent.FieldAdjust(Field.EXPORT)).outcome)
        val half = place(c05, base, "record", Field.SLOT_COMMISSIONED).state
        assertEquals(rejected, Engine.reduce(c05, half, Intent.FieldAdjust(Field.EXPORT)).outcome)
        assertEquals(rejected, Engine.reduce(c05, half, Intent.FieldLog).outcome)
        assertEquals(Outcome.Rejected(Reject.UNKNOWN_ID), Engine.reduce(c05, base, Intent.FieldAdjust("other")).outcome)
        val both = place(c05, half, "report", Field.SLOT_LOADED).state
        val seen = Engine.reduce(c05, both, Intent.FieldAdjust(Field.EXPORT))
        assertEquals(Outcome.Accepted, seen.outcome); assertEquals(listOf("record", "report", Field.EXPORT), Field.setting(c05, seen.state))
        assertTrue(seen.state.feedback.contains("0 W") && seen.state.feedback.contains("2500 W"))
        // Taking a card out (or putting one in) drops the export observation: the next pair needs its own check.
        val out = place(c05, seen.state, "report", Field.TRAY).state
        assertEquals(listOf("record", "", ""), Field.setting(c05, out))
        assertEquals(listOf("record", "report", ""), Field.setting(c05, place(c05, out, "report", Field.SLOT_LOADED).state))
    }

    @Test fun matComparisonNeedsTheRightPairAndAnExportObservation() {
        fun rec(s: MissionState) = record(c05, s)
        assertEquals(rejected, rec(started(c05)).outcome)                                                        // nothing logged
        // Right cards, but export was never observed for this pair.
        val noExport = run(c05, started(c05), Intent.FieldPlace("record", Field.SLOT_COMMISSIONED), Intent.FieldPlace("report", Field.SLOT_LOADED), Intent.FieldLog)
        assertEquals(rejected, rec(noExport).outcome); assertTrue(rec(noExport).state.feedback.contains("export"))
        // Logged readings that do not make the comparison (only reachable from a tampered or changed save).
        fun with(vararg keys: String) = started(c05).copy(fieldSamples = keys.toList())
        assertEquals(rejected, rec(with("mat:report:record:1")).outcome)                                         // swapped
        assertTrue(rec(with("mat:report:record:1")).state.feedback.contains("do not make the comparison"))
        assertEquals(rejected, rec(with("mat:event:grid:1")).outcome)                                            // unrelated
        assertEquals(rejected, rec(with("mat:record::1")).outcome)                                               // empty slot
        assertEquals(rejected, rec(with("mat:record:record:1")).outcome)                                         // duplicate
        // One valid, export-checked reading is enough, even next to the invalid ones.
        val ok = rec(matLogged())
        assertEquals(Outcome.Accepted, ok.outcome); assertTrue(ok.state.fieldAsk); assertTrue(ok.state.fieldClues.isEmpty())
        assertEquals(Outcome.Accepted, rec(with("mat:report:record:1", "mat:record:report:1")).outcome)
        // The same pair logged again is deduplicated.
        assertEquals(1, matLogged(matLogged()).fieldSamples.size)
    }

    @Test fun matInterpretationsRecoverAndPROFILE_DIFFNeedsTheValidMat() {
        val ready = record(c05, matLogged()).state
        // The clue is never recorded by a placement, a log, or a wrong answer.
        assertTrue(ready.fieldClues.isEmpty() && "PROFILE_DIFF" !in Engine.cluesFound(c05, ready))
        assertEquals(rejected, Engine.reduce(c05, started(c05), Intent.FieldInterpret("PROFILE_DIFFERS")).outcome)
        for (id in listOf("BATTERY_FULL", "PROFILES_MATCH", "RECORD_STALE")) {
            val r = Engine.reduce(c05, ready, Intent.FieldInterpret(id))
            assertEquals(id, misread, r.outcome); assertTrue(r.state.fieldClues.isEmpty()); assertTrue(r.state.fieldAsk)
            assertFalse(id, r.state.feedback.contains('{'))
        }
        assertTrue(Engine.reduce(c05, ready, Intent.FieldInterpret("PROFILES_MATCH")).state.feedback.let { it.contains("Profile B · approved export limit") && it.contains("Profile A · export limit 0 W") })
        val done = run(c05, ready, Intent.FieldInterpret("BATTERY_FULL"), Intent.FieldInterpret("PROFILE_DIFFERS"))
        assertEquals(listOf("PROFILE_DIFF"), done.fieldClues); assertEquals(listOf("BATTERY_FULL"), done.fieldWrong)
        assertTrue(done.fieldRecord.contains("Profile B · approved export limit") && done.fieldRecord.contains("Profile A · export limit 0 W"))
        assertTrue(done.fieldRecord.contains("2500 W") && done.fieldRecord.contains("export read 0 W"))
        // The separate meter clue is not awarded by the mat.
        assertEquals(setOf("PROFILE_DIFF"), Engine.cluesFound(c05, done))
        val withMeter = run(c05, done, *c05Facts)
        assertEquals(setOf("PROFILE_DIFF", "PROFILE_EVENT", "EXPORT_HELD"), Engine.cluesFound(c05, withMeter))
    }

    @Test fun c05FreshRunCannotShortcutTheMatAndEveryEntryPointOpensIt() {
        val s = run(c05, started(c05), *c05Facts, Intent.Inspect("gateway", "log"), Intent.Inspect("inverter", "diagram"))
        assertTrue(s.fieldGated); assertEquals(listOf("PROFILE_DIFF"), Engine.missingRequired(c05, s))
        assertEquals(Outcome.Rejected(Reject.EVIDENCE_REQUIRED), Engine.reduce(c05, s, correct(c05)).outcome)
        assertNull(Engine.clueOf(c05, s, c05.observations.first { it.id == "gateway_log" }))
        // Guide: after the inverter event the next step is the comparison mat.
        val afterEvent = run(c05, started(c05), Intent.Inspect("inverter", "log"))
        val g = Guide.next(c05, afterEvent)!!
        assertTrue(g.field); assertEquals("Open comparison mat", g.cta); assertEquals(c05.field!!.instruction, Guide.instruction(c05, g))
        assertEquals("Profile comparison mat · virtual model", Guide.shortTarget(c05, g))
        // Guide hidden: the same bench state is readable and playable without any guide step.
        assertEquals("0 readings logged", Field.progress(c05, started(c05)))
        assertTrue(Field.progress(c05, run(c05, started(c05), *Field.demo(c05).toTypedArray())).startsWith("Recorded"))
        // Hints on a gated run point at the bench step.
        val hinted = run(c05, afterEvent, Intent.RequestHint, Intent.RequestHint)
        assertEquals("PROFILE_DIFF", hinted.hintTarget); assertEquals(c05.field!!.instruction, hinted.hintText)
    }

    @Test fun c05FullMissionKeepsTheSafetyGatesAndScoresConsistently() {
        val d = run(c05, started(c05), *c05Facts, *Field.demo(c05).toTypedArray(), correct(c05))
        assertEquals(Phase.DIAGNOSED, d.phase)
        // The pure engine still demands the virtual safe state before any repair, and the matching symbolic repair.
        assertEquals(Outcome.Rejected(Reject.SAFETY_GATE), Engine.reduce(c05, d, Intent.Repair("RESTORE_PROFILE")).outcome)
        val safe = run(c05, d, Intent.EnterSafeState)
        assertEquals(Outcome.Rejected(Reject.REPAIR_MISMATCH), Engine.reduce(c05, safe, Intent.Repair("SWAP_INVERTER")).outcome)
        val s = run(c05, safe, Intent.Repair("RESTORE_PROFILE"), *required(c05), Intent.RunVerification)
        assertEquals(Phase.DEBRIEF, s.phase); assertTrue(s.verification!!.passed); assertEquals(100, Engine.score(c05, s)); assertEquals(100, s.bestScore)
        val exp = s.verification!!.readings.first { it.label == "Grid export" }
        assertEquals("0 W", exp.before); assertEquals("2500 W", exp.after)
        val st = s.verification!!.readings.first { it.label == "Inverter status" }
        assertEquals("WARNING", st.before); assertEquals("NORMAL", st.after)
        // Placing the right cards the long way round (refusals first) costs nothing; a wrong reading costs one point.
        val noisy = run(c05, started(c05), *c05Facts, Intent.FieldPlace("report", Field.SLOT_COMMISSIONED), Intent.FieldPlace("grid", Field.SLOT_LOADED), *Field.demo(c05).toTypedArray())
        assertEquals(0, noisy.fieldWrong.size)
        val slip = run(c05, started(c05), *c05Facts, *Field.demo(c05).dropLast(1).toTypedArray(), Intent.FieldRecord, Intent.FieldInterpret("RECORD_STALE"), Intent.FieldInterpret("PROFILE_DIFFERS"))
        val s2 = run(c05, slip, correct(c05), Intent.EnterSafeState, Intent.Repair("RESTORE_PROFILE"), *required(c05), Intent.RunVerification)
        assertEquals(99, Engine.score(c05, s2))
        val replay = run(c05, s, Intent.Replay)
        assertTrue(replay.fieldGated && replay.fieldClues.isEmpty() && replay.fieldSamples.isEmpty() && replay.fieldRecord.isBlank() && replay.fieldSetting.isEmpty())
        assertEquals(listOf("PROFILE_DIFF"), Engine.missingRequired(c05, run(c05, replay, *c05Facts)))
        assertEquals(Phase.BRIEFING, run(c05, s, Intent.ReturnHome).phase)
    }

    @Test fun clearKeepsRecordedCluesAndDropsReadings() {
        for (c in all) {
            val done = run(c, started(c), *Field.demo(c).toTypedArray())
            val cleared = run(c, done, Intent.FieldClear)
            assertTrue(c.id, cleared.fieldSamples.isEmpty()); assertEquals(c.id, done.fieldClues, cleared.fieldClues)
            assertEquals(c.id, done.fieldRecord, cleared.fieldRecord)
        }
        // On the mat, clearing readings also leaves the cards where they are.
        val mid = run(c05, matLogged(), Intent.FieldClear)
        assertTrue(mid.fieldSamples.isEmpty()); assertEquals(listOf("record", "report", Field.EXPORT), Field.setting(c05, mid))
    }

    // ---- saves ----

    @Test fun settingAndReadingsSurviveRelaunch() {
        val mid4 = run(c04, started(c04), Intent.FieldAdjust("ref900"), Intent.FieldLog, Intent.FieldAdjust("ref2700"))
        val back4 = SnapshotCodec.decode(SnapshotCodec.encode(SavedProgress("C04", mapOf("C04" to mid4))))!!.states.getValue("C04")
        assertEquals(mid4, back4); assertEquals(listOf("ref2700"), Field.setting(c04, back4)); assertEquals(listOf("ref900"), back4.fieldSamples)
        val mid5 = matLogged()
        val back5 = SnapshotCodec.decode(SnapshotCodec.encode(SavedProgress("C05", mapOf("C05" to mid5))))!!.states.getValue("C05")
        assertEquals(mid5, back5); assertEquals(listOf("record", "report", Field.EXPORT), Field.setting(c05, back5))
        assertEquals(listOf("mat:record:report:1"), back5.fieldSamples)
        assertEquals(listOf("PROFILE_DIFF"), run(c05, back5, Intent.FieldRecord, Intent.FieldInterpret("PROFILE_DIFFERS")).fieldClues)
        // Stale keys and ids from changed content are dropped rather than crashing.
        assertEquals(1, Field.samples(c04, mid4.copy(fieldSamples = listOf("junk", "ref900", "ref12"))).size)
        assertEquals(1, Field.samples(c05, mid5.copy(fieldSamples = listOf("mat:ghost:report:1", "junk", "mat:record:report:1"))).size)
        assertEquals(listOf("", "report", Field.EXPORT), Field.setting(c05, mid5.copy(fieldSetting = listOf("ghost", "report", "export"))))
        assertEquals(listOf("ref1800"), Field.setting(c04, mid4.copy(fieldSetting = listOf("ref12"))))
    }

    @Test fun oldSavesKeepEvidenceAndOneTapObservations() {
        fun load(id: String, body: String) = SnapshotCodec.decode("""{"version":2,"activeCaseId":"$id","cases":{"$id":$body}}""")!!.states.getValue(id)
        val o4 = load("C04", """{"phase":"INSPECT","observations":["gateway_multimeter","gateway_log","meter_multimeter"]}""")
        assertFalse(o4.fieldGated); assertTrue(Engine.missingRequired(c04, o4).isEmpty()); assertTrue(benchRecordedByObservation(c04, o4))
        val fin4 = run(c04, o4, correct(c04), Intent.ConfirmResolution, *required(c04), Intent.RunVerification)
        assertEquals(Phase.DEBRIEF, fin4.phase); assertEquals(100, fin4.bestScore)
        val o5 = load("C05", """{"phase":"INSPECT","observations":["inverter_log","gateway_log","meter_clamp"]}""")
        assertFalse(o5.fieldGated); assertTrue(Engine.missingRequired(c05, o5).isEmpty()); assertTrue(benchRecordedByObservation(c05, o5))
        val fin5 = run(c05, o5, correct(c05), Intent.EnterSafeState, Intent.Repair("RESTORE_PROFILE"), *required(c05), Intent.RunVerification)
        assertEquals(Phase.DEBRIEF, fin5.phase); assertEquals(100, fin5.bestScore)
        // The other one-tap observation that carried the clue also still counts in an old save.
        val diag = load("C05", """{"phase":"INSPECT","observations":["inverter_log","inverter_diagram","meter_clamp"]}""")
        assertTrue(Engine.missingRequired(c05, diag).isEmpty())
        // A save made mid-bench with the new fields, before the comparison: carries on.
        val mid4 = load("C04", """{"phase":"INSPECT","fieldGated":true,"fieldSamples":["ref900","ref2700"],"fieldSetting":["ref2700"]}""")
        assertEquals(listOf("SNAPSHOT_AGE"), run(c04, mid4, Intent.FieldRecord, Intent.FieldInterpret("FROZEN_FEED")).fieldClues)
        val mid5 = load("C05", """{"phase":"INSPECT","fieldGated":true,"fieldSamples":["mat:record:report:1"],"fieldSetting":["record","report","export"]}""")
        assertEquals(listOf("PROFILE_DIFF"), run(c05, mid5, Intent.FieldRecord, Intent.FieldInterpret("PROFILE_DIFFERS")).fieldClues)
        // Solved progress and unrelated cases stay exactly as saved.
        val saved = SnapshotCodec.decode("""{"version":2,"activeCaseId":"C04","cases":{"C04":{"phase":"DEBRIEF","bestScore":100},"C05":{"phase":"INSPECT"}}}""")!!
        assertEquals(100, saved.states.getValue("C04").bestScore); assertEquals(Phase.INSPECT, saved.states.getValue("C05").phase)
        // A fresh run on a case that finished before the benches existed is gated again.
        assertTrue(run(c04, saved.states.getValue("C04"), Intent.Replay).fieldGated)
    }

    private fun benchRecordedByObservation(c: CaseDef, s: MissionState) = c.field!!.clue in Engine.cluesFound(c, s) && s.fieldClues.isEmpty()

    // ---- Daily ----

    @Test fun dailyCatalogRotationAndOptionsAreUnchanged() {
        val before = cases.map { if (it.id in all.map { c -> c.id }) it.copy(field = null) else it }
        assertTrue(Drill.BENCH_AFTER_DAILY.containsAll(setOf("C04", "C05")))
        assertEquals(setOf("C01", "C02", "C03", "C03B", "C04", "C05", "C06", "C07", "C08", "C12", "C13", "C14", "C15"), Drill.BENCH_AFTER_DAILY)
        assertEquals(setOf("C16", "C17", "C18", "C19", "C20", "C21"), Drill.NOT_IN_DAILY)
        for (c in all) {
            val old = before.first { it.id == c.id }
            assertEquals(c.id, Drill.toolSteps(old), Drill.toolSteps(c))
            assertEquals(c.id, Guide.steps(c).map { it.clue }, Drill.toolSteps(c).map { it.clue })
            // The bench clue's one-tap Daily target survives, so every saved job id and pick is the same.
            assertTrue(c.id, Drill.toolSteps(c).any { it.clue == c.field!!.clue })
        }
        assertEquals(Drill.catalog(before).map { it.id }, Drill.catalog(cases).map { it.id })
        assertEquals(Drill.rotation(Drill.catalog(before)).map { it.id }, Drill.rotation(Drill.catalog(cases)).map { it.id })
        for (day in 19_000L until 19_120L) for (tier in 0..3) assertEquals("day $day tier $tier", Drill.forDay(day, before, tier), Drill.forDay(day, cases, tier))
        for (day in 19_000L until 19_060L) assertEquals("legacy $day", Drill.legacyForDay(day, before), Drill.legacyForDay(day, cases))
        for (c in all) for (st in Guide.steps(c)) assertTrue(c.observations.any { it.hotspot == st.hotspot && it.tool == st.tool && it.clue == st.clue })
    }

    @Test fun otherBenchesAreUntouched() {
        // The new kinds are additive: every earlier bench keeps its kind, clue and Daily status.
        val expected = mapOf(
            "C01" to FieldKind.DAYLIGHT_DIAL, "C02" to FieldKind.SHADE_FRAME, "C03" to FieldKind.PATH_TRACE, "C03B" to FieldKind.REQUEST_STEPS,
            "C09" to FieldKind.LOAD_TOGGLE, "C10" to FieldKind.TIME_SCRUB, "C11" to FieldKind.METER_COMPARE, "C12" to FieldKind.TRIAL_BENCH,
            "C16" to FieldKind.CLIP_CURVE, "C17" to FieldKind.RECOVERY_TIMELINE, "C18" to FieldKind.FLOW_COMPARE,
            "C04" to FieldKind.REFERENCE_LOAD, "C05" to FieldKind.PROFILE_MAT,
            "C07" to FieldKind.TEMP_LOG, "C08" to FieldKind.CHARGE_TRACE,
            "C06" to FieldKind.GRID_PROBE, "C13" to FieldKind.ENERGY_LEDGER,
            "C14" to FieldKind.CHRONOLOGY, "C15" to FieldKind.CONTROLLER_ANALYZER,
            "C19" to FieldKind.INPUT_COMPARE, "C20" to FieldKind.VOLTAGE_TRACE, "C21" to FieldKind.START_LOG,
        )
        assertEquals(expected, cases.filter { it.field != null }.associate { it.id to it.field!!.kind })
    }
}

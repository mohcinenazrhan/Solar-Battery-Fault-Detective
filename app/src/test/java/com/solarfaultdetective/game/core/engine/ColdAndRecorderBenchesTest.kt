package com.solarfaultdetective.game.core.engine

import com.solarfaultdetective.game.core.data.SavedProgress
import com.solarfaultdetective.game.core.data.ScenarioLoader
import com.solarfaultdetective.game.core.data.SnapshotCodec
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/**
 * C07 cold-morning log and C08 charge recorder: authored content, model parity with the HUD and verification, valid and invalid
 * evidence, interpretation, gated full missions, replay, saves (new and legacy) and Daily continuity.
 */
class ColdAndRecorderBenchesTest {
    private val c07 = loadCase("c07_cold_battery_morning.json")
    private val c08 = loadCase("c08_battery_nearly_full.json")
    private val all = listOf(c07, c08)
    private val cases = ScenarioLoader.FILES.map { loadCase(it.removePrefix("content/")) }

    private fun run(c: CaseDef, s: MissionState, vararg i: Intent) = i.fold(s) { st, intent -> Engine.reduce(c, st, intent).state }
    private fun started(c: CaseDef) = run(c, MissionState(), Intent.Start)
    private fun logs(c: CaseDef, s: MissionState, vararg ids: String) = run(c, s, *ids.flatMap { listOf(Intent.FieldAdjust(it), Intent.FieldLog) }.toTypedArray())
    private fun record(c: CaseDef, s: MissionState) = Engine.reduce(c, s, Intent.FieldRecord)
    private fun correct(c: CaseDef) = Intent.SubmitHypothesis(c.hypotheses.first { it.correct }.id)
    private fun required(c: CaseDef) = c.checks.filter { it.role == CheckRole.REQUIRED }.map { Intent.ToggleCheck(it.id) }.toTypedArray()
    private val rejected = Outcome.Rejected(Reject.INCONCLUSIVE)
    private val misread = Outcome.Rejected(Reject.MISREAD)

    /** C08: capture two levels into slots A and B, then log the pair. */
    private fun pair(s: MissionState, a: String, b: String) = run(
        c08, s, Intent.FieldAdjust(a), Intent.FieldPlace(a, Field.SLOT_A), Intent.FieldAdjust(b), Intent.FieldPlace(b, Field.SLOT_B), Intent.FieldLog,
    )

    private val c07Facts = arrayOf(Intent.Inspect("battery", "thermal"), Intent.Inspect("gateway", "log"), Intent.Inspect("inverter", "clamp"))
    private val c08Facts = arrayOf(Intent.Inspect("battery", "log"), Intent.Inspect("inverter", "clamp"))

    // ---- content ----

    @Test fun authoredBenchesAreWellFormed() {
        assertEquals(listOf(FieldKind.TEMP_LOG, FieldKind.CHARGE_TRACE), all.map { it.field!!.kind })
        assertEquals(listOf("PERMISSION_COLD", "SOC_HIGH"), all.map { it.field!!.clue })
        for (c in all) {
            val f = c.field!!
            assertTrue(c.id, f.clue in c.requiredClues)
            assertTrue(c.id, f.title.isNotBlank() && f.intro.isNotBlank() && f.cta.isNotBlank() && f.instruction.isNotBlank())
            assertEquals(c.id, 1, f.interpretations.count { it.correct }); assertTrue(f.interpretations.size >= 4)
            assertFalse(c.id, Engine.render(c, f.question).contains('{') || f.question.isBlank())
            for (ch in f.interpretations) assertFalse("${c.id} ${ch.id}", Engine.render(c, ch.feedback).contains('{'))
            val done = run(c, started(c), *Field.demo(c).toTypedArray())
            assertEquals(c.id, listOf(f.clue), done.fieldClues)
            assertTrue(c.id, done.fieldRecord.isNotBlank() && !done.fieldRecord.contains('{'))
            // The bench clue is still earned by a one-tap observation in older saves, so the authored readings stay.
            assertTrue(c.id, c.observations.any { it.clue == f.clue })
            assertTrue(c.id, Engine.render(c, f.instruction).none { it == '{' })
        }
        // C07: seven samples at a steady 15 minutes from the authored 07:40 to 09:10, on both sides of the limit and exactly on it.
        val t = c07.field!!.temps
        assertEquals(t.map { it.id }.toSet().size, t.size)
        assertEquals("07:40", t.first().time); assertEquals(c07.sim.timeLabel, t.first().time)
        assertEquals("09:10", t.last().time); assertEquals(c07.sim.afterTimeLabel, t.last().time)
        assertEquals(setOf(15), t.zipWithNext { a, b -> Field.minutes(b.time) - Field.minutes(a.time) }.toSet())
        assertEquals(2 to 0, t.first().batteryC to t.first().ambientC); assertEquals(11 to 6, t.last().batteryC to t.last().ambientC)
        assertEquals(c07.sim.batteryTempC, t.first().batteryC); assertEquals(c07.sim.ambientC, t.first().ambientC)
        assertEquals(c07.sim.afterBatteryTempC, t.last().batteryC); assertEquals(c07.sim.afterAmbientC, t.last().ambientC)
        val limit = c07.sim.chargeMinTempC!!
        assertEquals(5, limit)
        assertTrue(t.count { it.batteryC < limit } >= 2); assertTrue(t.count { it.batteryC > limit } >= 2); assertEquals(1, t.count { it.batteryC == limit })
        assertTrue(t.zipWithNext().all { (a, b) -> b.batteryC >= a.batteryC })
        // Battery and outdoor air are different readings, and the air is below the limit when the battery first reaches it.
        assertTrue(t.all { it.batteryC != it.ambientC })
        assertTrue(t.first { it.batteryC == limit }.ambientC < limit)
        // C08: levels from half full to full, including the lower reference (62%), the taper start (90%), the inspected 97% and 100%.
        val p = c08.field!!.points
        assertEquals(p.map { it.id }.toSet().size, p.size)
        assertEquals(p.map { it.socPercent }, p.map { it.socPercent }.sorted())
        for (soc in listOf(c08.sim.afterSocPercent, c08.sim.taperStartPercent, c08.sim.socPercent, 100.0)) assertTrue(soc.toString(), p.any { it.socPercent == soc })
        assertTrue(p.count { it.socPercent < c08.sim.taperStartPercent } >= 3)
        assertEquals(c07.disclaimer.contains("fictional"), true); assertEquals(c08.disclaimer.contains("fictional"), true)
    }

    @Test fun bothBenchPhotosAreBundledFullResolution() {
        for (name in listOf("bench_cold_battery.webp", "bench_charge_recorder.webp")) {
            val f = listOf("src/main/res/drawable-nodpi/$name", "app/src/main/res/drawable-nodpi/$name").map(::File).firstOrNull { it.exists() }
            assertNotNull(name, f); assertTrue(name, f!!.length() > 50_000)
        }
    }

    // ---- C07 ----

    @Test fun coldSamplesComeFromTheModelAndMatchTheHud() {
        val f = c07.field!!
        val hud = Engine.telemetry(c07, started(c07))
        val first = Field.sampleAt(c07, f.temps.first().id)!!
        assertEquals(hud.batteryTempC, first.battC); assertEquals(hud.ambientC, first.ambC); assertEquals(hud.batteryChargeW, first.batteryW)
        assertEquals(hud.bmsAllowsCharging, first.permitted); assertEquals(hud.chargeStage, first.stage)
        val after = Sim.afterWindow(c07)
        val last = Field.sampleAt(c07, f.temps.last().id)!!
        assertEquals(after.batteryTempC, last.battC); assertEquals(after.ambientC, last.ambC); assertEquals(after.chargeW, last.batteryW)
        assertEquals(after.bmsPermits, last.permitted)
        assertEquals(listOf(f.temps.first().id), Field.setting(c07, started(c07)))
        for (t in f.temps) {
            val x = Field.sampleAt(c07, t.id)!!
            // Fixed demonstrative conditions: 1800 W solar and a 600 W house leave 1200 W spare in every sample; only temperature differs.
            assertEquals(t.id, 1800, x.pvW); assertEquals(t.id, 600, x.houseW); assertEquals(t.id, 1200, x.surplusW); assertTrue(x.pathClosed)
            assertEquals(t.id, t.batteryC >= 5, x.permitted)
            assertEquals(t.id, if (x.permitted) 1200 else 0, x.batteryW)
            assertEquals(t.id, if (x.permitted) "Bulk" else "Held · cold", x.stage)
            assertEquals(t.id, if (x.permitted) "NO_ACTIVE_EVENT" else "CHG_INHIBIT_COLD", x.event)
            assertEquals(t.id, 5, x.limitC)
        }
        // Exactly on the limit the model permits charging.
        assertTrue(Field.sampleAt(c07, "t0825")!!.let { it.battC == 5 && it.permitted && it.batteryW == 1200 })
        assertNull(Field.sampleAt(c07, "t9999"))
    }

    @Test fun coldComparisonNeedsBothSidesOfTheLimitAndASeparateOutdoorReading() {
        fun rec(vararg ids: String) = record(c07, logs(c07, started(c07), *ids))
        assertEquals(rejected, record(c07, started(c07)).outcome)                                   // nothing logged
        assertEquals(rejected, rec("t0740").outcome)                                                // one sample
        assertTrue(rec("t0740").state.feedback.contains("blocked sample and a charging sample"))
        // Same side: two blocked samples, or two charging ones.
        val blocked = rec("t0740", "t0810")
        assertEquals(rejected, blocked.outcome); assertTrue(blocked.state.feedback.contains("blocked"))
        val charging = rec("t0840", "t0910")
        assertEquals(rejected, charging.outcome); assertTrue(charging.state.feedback.contains("withheld"))
        // Ambient-only inference: both the outdoor air and the battery crossed the limit by these charging samples.
        for (late in listOf(arrayOf("t0740", "t0855"), arrayOf("t0740", "t0910"), arrayOf("t0810", "t0855", "t0910"))) {
            val r = rec(*late)
            assertEquals(late.joinToString(), rejected, r.outcome); assertTrue(r.state.feedback.contains("outdoor air"))
        }
        // A charging sample taken while the outdoor air is still below the limit separates the two readings, including exactly on the limit.
        for (ok in listOf(arrayOf("t0740", "t0825"), arrayOf("t0810", "t0825"), arrayOf("t0740", "t0840"), arrayOf("t0755", "t0840", "t0910"))) {
            val r = rec(*ok)
            assertEquals(ok.joinToString(), Outcome.Accepted, r.outcome); assertTrue(r.state.fieldAsk); assertTrue(r.state.fieldClues.isEmpty())
        }
        // The same sample logged twice is deduplicated and counts once.
        val twice = logs(c07, started(c07), "t0740", "t0740")
        assertEquals(listOf("t0740"), twice.fieldSamples); assertEquals(rejected, record(c07, twice).outcome)
        // Invalid samples: ids that are not in the log are refused, and stale keys in a save are dropped, never counted.
        assertEquals(Outcome.Rejected(Reject.UNKNOWN_ID), Engine.reduce(c07, started(c07), Intent.FieldAdjust("t0000")).outcome)
        val stale = started(c07).copy(fieldSamples = listOf("junk", "t9999", "t0740", "t0825"))
        assertEquals(2, Field.samples(c07, stale).size); assertEquals(Outcome.Accepted, record(c07, stale).outcome)
        assertEquals(rejected, record(c07, started(c07).copy(fieldSamples = listOf("junk", "t9999", "t0740"))).outcome)
        // A path that does not read closed could explain the difference too, so the comparison is refused.
        val open = c07.copy(sim = c07.sim.copy(fault = FaultKind.PATH_OPEN))
        val openRun = record(open, logs(open, started(open), "t0740", "t0825"))
        assertEquals(rejected, openRun.outcome); assertTrue(openRun.state.feedback.contains("path"))
    }

    @Test fun coldInterpretationsRecoverAndOnlyTheRightOneRecords() {
        val ready = record(c07, logs(c07, started(c07), "t0740", "t0825")).state
        assertEquals(rejected, Engine.reduce(c07, started(c07), Intent.FieldInterpret("BATTERY_TEMP")).outcome)
        assertEquals(rejected, Engine.reduce(c07, logs(c07, started(c07), "t0740"), Intent.FieldInterpret("BATTERY_TEMP")).outcome)
        assertTrue(ready.fieldClues.isEmpty() && "PERMISSION_COLD" !in Engine.cluesFound(c07, ready))
        for (id in listOf("OUTDOOR_AIR", "SPARE_SOLAR", "HOLD_UNTIL_RESET")) {
            val r = Engine.reduce(c07, ready, Intent.FieldInterpret(id))
            assertEquals(id, misread, r.outcome); assertTrue(r.state.fieldClues.isEmpty()); assertTrue(r.state.fieldAsk)
            assertFalse(id, r.state.feedback.contains('{'))
        }
        // The outdoor-air answer is refuted with the log's own numbers (08:25: air 3 °C, battery 5 °C, charging).
        val air = Engine.reduce(c07, ready, Intent.FieldInterpret("OUTDOOR_AIR")).state.feedback
        val s0825 = Field.sampleAt(c07, "t0825")!!
        assertTrue(air.contains("08:25") && air.contains("${s0825.ambC} °C") && air.contains("5 °C")); assertTrue(s0825.ambC < s0825.limitC && s0825.permitted)
        assertTrue(Engine.reduce(c07, ready, Intent.FieldInterpret("SPARE_SOLAR")).state.feedback.contains("1200 W"))
        assertTrue(Engine.reduce(c07, ready, Intent.FieldInterpret("HOLD_UNTIL_RESET")).state.feedback.contains("CHG_INHIBIT_COLD"))
        val done = run(c07, ready, Intent.FieldInterpret("OUTDOOR_AIR"), Intent.FieldInterpret("BATTERY_TEMP"))
        assertEquals(listOf("PERMISSION_COLD"), done.fieldClues); assertEquals(listOf("OUTDOOR_AIR"), done.fieldWrong)
        val r = done.fieldRecord
        assertTrue(r.contains("2 °C at 07:40") && r.contains("withheld") && r.contains("5 °C against the model's 5 °C minimum") && r.contains("only 3 °C") && r.contains("1200 W was charging"))
        // The other three clues stay separate readings.
        assertEquals(setOf("PERMISSION_COLD"), Engine.cluesFound(c07, done))
        assertEquals(setOf("PERMISSION_COLD", "BATT_COLD", "AMBIENT_COLD", "PATH_CLOSED"), Engine.cluesFound(c07, run(c07, done, *c07Facts)))
    }

    @Test fun c07FreshRunCannotShortcutTheLogAndEveryEntryPointOpensIt() {
        val s = run(c07, started(c07), *c07Facts, Intent.Inspect("battery", "log"))
        assertTrue(s.fieldGated); assertEquals(listOf("PERMISSION_COLD"), Engine.missingRequired(c07, s))
        assertEquals(Outcome.Rejected(Reject.EVIDENCE_REQUIRED), Engine.reduce(c07, s, correct(c07)).outcome)
        // The one-tap battery log is readable but points at the bench instead of recording, and the HUD permission row stays hidden.
        val obs = c07.observations.first { it.id == "battery_log" }
        assertNull(Engine.clueOf(c07, s, obs)); assertTrue(s.observations.contains("battery_log")); assertFalse(Engine.bmsRevealed(c07, s))
        // Guide on: after the temperature and the site record the next step is the morning log; the matching battery + log pair opens it.
        val g = Guide.next(c07, run(c07, started(c07), Intent.Inspect("battery", "thermal"), Intent.Inspect("gateway", "log")))!!
        assertTrue(g.field); assertEquals("Open morning log", g.cta); assertEquals(c07.field!!.instruction, Guide.instruction(c07, g))
        assertEquals("battery" to "log", g.hotspot to g.tool); assertEquals("Cold morning log · virtual model", Guide.shortTarget(c07, g))
        // Guide off: the bench card and its tally work from state alone, and the bench stays playable.
        assertEquals("0 readings logged", Field.progress(c07, started(c07)))
        val played = run(c07, started(c07), *Field.demo(c07).toTypedArray())
        assertTrue(Field.progress(c07, played).startsWith("Recorded")); assertTrue(Engine.bmsRevealed(c07, played))
        // Hints on a gated run point at the bench step.
        val hinted = run(c07, run(c07, started(c07), Intent.Inspect("battery", "thermal"), Intent.Inspect("gateway", "log")), Intent.RequestHint, Intent.RequestHint)
        assertEquals("PERMISSION_COLD", hinted.hintTarget); assertEquals(c07.field!!.instruction, hinted.hintText)
    }

    @Test fun c07FullMissionVerifiesScoresAndReplays() {
        val d = run(c07, started(c07), *c07Facts, *Field.demo(c07).toTypedArray(), correct(c07))
        assertEquals(Phase.DIAGNOSED, d.phase)
        // The pure engine still has no safe state or repair for a context case, and verification needs the confirmation first.
        assertEquals(Outcome.Rejected(Reject.NOT_APPLICABLE), Engine.reduce(c07, d, Intent.EnterSafeState).outcome)
        assertEquals(Outcome.Rejected(Reject.WRONG_PHASE), Engine.reduce(c07, d, Intent.RunVerification).outcome)
        val s = run(c07, d, Intent.ConfirmResolution, *required(c07), Intent.RunVerification)
        assertEquals(Phase.DEBRIEF, s.phase); assertTrue(s.verification!!.passed); assertEquals(100, Engine.score(c07, s)); assertEquals(100, s.bestScore)
        // The authored before/after readings are untouched by the bench.
        val perm = s.verification!!.readings.first { it.label == "Charge permission" }
        assertEquals("Withheld (battery below allowed range)", perm.before); assertEquals("Active", perm.after)
        val chg = s.verification!!.readings.first { it.label == "Charge power" }
        assertEquals("0 W", chg.before); assertEquals("1200 W", chg.after)
        // A wrong reading on the bench costs one efficiency point, consistently with wrong diagnoses.
        val slip = run(c07, started(c07), *c07Facts, *Field.demo(c07).dropLast(1).toTypedArray(), Intent.FieldRecord, Intent.FieldInterpret("SPARE_SOLAR"), Intent.FieldInterpret("BATTERY_TEMP"))
        assertEquals(99, Engine.score(c07, run(c07, slip, correct(c07), Intent.ConfirmResolution, *required(c07), Intent.RunVerification)))
        val replay = run(c07, s, Intent.Replay)
        assertTrue(replay.fieldGated && replay.fieldClues.isEmpty() && replay.fieldSamples.isEmpty() && replay.fieldRecord.isBlank() && replay.fieldSetting.isEmpty())
        assertEquals(100, replay.bestScore)
        assertEquals(listOf("PERMISSION_COLD"), Engine.missingRequired(c07, run(c07, replay, *c07Facts)))
        assertEquals(Phase.BRIEFING, run(c07, s, Intent.ReturnHome).phase)
    }

    // ---- C08 ----

    @Test fun recorderReadingsComeFromTheModelAndMatchTheHud() {
        val f = c08.field!!
        // Same solar and house at every level: 3000 W - 700 W = 2300 W available.
        for (p in f.points) {
            val x = Field.sampleAt(c08, "pt:${p.id}")!!
            assertEquals(p.id, 3000, x.pvW); assertEquals(p.id, 700, x.houseW); assertEquals(p.id, 2300, x.surplusW); assertTrue(x.pathClosed)
            assertEquals(p.id, p.socPercent, x.soc, 0.0)
            // Gradual taper: the full rating at 90%, falling with the room left, down to the 150 W tail; nothing at full.
            val limit = mapOf(94.0 to 1800, 97.0 to 450, 99.0 to 150, 100.0 to 0)
            assertEquals(p.id, minOf(2300, limit[p.socPercent] ?: 2300), x.batteryW)
        }
        // The cursor reading at the inspected level is the HUD's; the lower reference is the verification's.
        val hud = Engine.telemetry(c08, started(c08))
        assertEquals(hud.batteryChargeW, Field.sampleAt(c08, "pt:p97")!!.batteryW); assertEquals(450, hud.batteryChargeW)
        assertEquals(Sim.afterWindow(c08).chargeW, Field.sampleAt(c08, "pt:p62")!!.batteryW); assertEquals(2300, Field.sampleAt(c08, "pt:p62")!!.batteryW)
        assertEquals(0, Field.sampleAt(c08, "pt:p100")!!.batteryW)
        assertEquals(listOf("p50", "", ""), Field.setting(c08, started(c08)))
        assertNull(Field.sampleAt(c08, "pt:p12")); assertNull(Field.sampleAt(c08, "junk")); assertNull(Field.sampleAt(c08, "cmp:p85")); assertNull(Field.sampleAt(c08, "cmp:ghost:p97"))
        assertEquals("A 85% · B 97%", Field.sampleAt(c08, "cmp:p85:p97")!!.label)
        assertEquals(2300, Field.sampleAt(c08, "cmp:p85:p97")!!.aW); assertEquals(450, Field.sampleAt(c08, "cmp:p85:p97")!!.bW)
    }

    @Test fun captureMovesTheCursorFillsSlotsAndRefusesSameLevel() {
        val base = started(c08)
        val moved = run(c08, base, Intent.FieldAdjust("p85"))
        assertEquals(listOf("p85", "", ""), Field.setting(c08, moved)); assertTrue(moved.fieldSamples.isEmpty())
        assertEquals(Outcome.Rejected(Reject.UNKNOWN_ID), Engine.reduce(c08, base, Intent.FieldAdjust("p12")).outcome)
        val a = Engine.reduce(c08, moved, Intent.FieldPlace("p85", Field.SLOT_A))
        assertEquals(Outcome.Accepted, a.outcome); assertEquals(listOf("p85", "p85", ""), Field.setting(c08, a.state))
        assertTrue(a.state.feedback.contains("Captured 85% in slot A"))
        // The same level cannot fill both slots.
        val dup = Engine.reduce(c08, a.state, Intent.FieldPlace("p85", Field.SLOT_B))
        assertEquals(misread, dup.outcome); assertTrue(dup.state.feedback.startsWith("Same level")); assertEquals(listOf("p85", "p85", ""), Field.setting(c08, dup.state))
        // Capturing moves the cursor to that level and leaves the other slot alone; capturing again is idempotent.
        val b = run(c08, a.state, Intent.FieldAdjust("p97"), Intent.FieldPlace("p97", Field.SLOT_B))
        assertEquals(listOf("p97", "p85", "p97"), Field.setting(c08, b))
        assertEquals(Field.setting(c08, b), Field.setting(c08, run(c08, b, Intent.FieldPlace("p97", Field.SLOT_B))))
        // Recapturing a slot replaces it; a level can be emptied from the slot that holds it.
        val re = run(c08, b, Intent.FieldPlace("p75", Field.SLOT_A))
        assertEquals(listOf("p75", "p75", "p97"), Field.setting(c08, re))
        val emptied = run(c08, b, Intent.FieldPlace("p85", Field.TRAY))
        assertEquals(listOf("p97", "", "p97"), Field.setting(c08, emptied))
        assertEquals(Field.setting(c08, b), Field.setting(c08, run(c08, b, Intent.FieldPlace("p62", Field.TRAY))))
        // Unknown ids and slots, the wrong phase, and a bench without slots.
        assertEquals(Outcome.Rejected(Reject.UNKNOWN_ID), Engine.reduce(c08, base, Intent.FieldPlace("ghost", Field.SLOT_A)).outcome)
        assertEquals(Outcome.Rejected(Reject.UNKNOWN_ID), Engine.reduce(c08, base, Intent.FieldPlace("p85", "nowhere")).outcome)
        assertEquals(Outcome.Rejected(Reject.WRONG_PHASE), Engine.reduce(c08, MissionState(), Intent.FieldPlace("p85", Field.SLOT_A)).outcome)
        assertEquals(Outcome.Rejected(Reject.NOT_APPLICABLE), Engine.reduce(c07, started(c07), Intent.FieldPlace("t0740", Field.SLOT_A)).outcome)
        // A reading is the captured pair: nothing is logged until both slots are filled.
        assertEquals(rejected, Engine.reduce(c08, base, Intent.FieldLog).outcome)
        assertEquals(rejected, Engine.reduce(c08, a.state, Intent.FieldLog).outcome)
        assertTrue(Engine.reduce(c08, a.state, Intent.FieldLog).state.feedback.contains("both slot"))
        assertEquals(listOf("cmp:p85:p97"), run(c08, b, Intent.FieldLog).fieldSamples)
        // The same pair logged twice is deduplicated; clearing readings leaves the captured slots where they are.
        assertEquals(1, run(c08, b, Intent.FieldLog, Intent.FieldLog).fieldSamples.size)
        assertEquals(listOf("p97", "p85", "p97"), Field.setting(c08, run(c08, b, Intent.FieldLog, Intent.FieldClear)))
    }

    @Test fun recorderComparisonNeedsAFullAcceptingLevelAndAReducedChargingOne() {
        fun rec(a: String, b: String) = record(c08, pair(started(c08), a, b))
        assertEquals(rejected, record(c08, started(c08)).outcome)
        assertTrue(record(c08, started(c08)).state.feedback.contains("both slots") || record(c08, started(c08)).state.feedback.contains("slot A"))
        // Both levels take the whole surplus.
        val low = rec("p50", "p62")
        assertEquals(rejected, low.outcome); assertTrue(low.state.feedback.contains("whole 2300 W"))
        // Both levels are already limited.
        val high = rec("p94", "p97")
        assertEquals(rejected, high.outcome); assertTrue(high.state.feedback.contains("already limited"))
        // The full-battery distractor: zero draw at 100% proves a full battery, not a reduced charge while charging, in either slot.
        for ((a, b) in listOf("p85" to "p100", "p100" to "p50", "p97" to "p100")) {
            val r = rec(a, b)
            assertEquals("$a $b", rejected, r.outcome)
            assertTrue(r.state.feedback.contains("0 W at 100%") && r.state.feedback.contains("full"))
        }
        // The right comparison, in either slot order, including the level exactly where the model starts limiting charge.
        for ((a, b) in listOf("p85" to "p97", "p97" to "p62", "p90" to "p94", "p75" to "p99", "p50" to "p94")) {
            val r = rec(a, b)
            assertEquals("$a $b", Outcome.Accepted, r.outcome); assertTrue(r.state.fieldAsk); assertTrue(r.state.fieldClues.isEmpty())
        }
        // An invalid pair logged earlier does not block a valid one logged later.
        val mixed = pair(pair(started(c08), "p50", "p62"), "p85", "p97")
        assertEquals(2, mixed.fieldSamples.size); assertEquals(Outcome.Accepted, record(c08, mixed).outcome)
        // Stale or non-pair keys in a save are dropped or ignored, never counted as a comparison.
        val stale = started(c08).copy(fieldSamples = listOf("junk", "cmp:ghost:p97", "pt:p85", "cmp::p97"))
        assertEquals(rejected, record(c08, stale).outcome)
        assertEquals(1, Field.samples(c08, started(c08).copy(fieldSamples = listOf("cmp:ghost:p97", "junk", "cmp:p85:p97"))).size)
        assertEquals(listOf("p50", "p85", ""), Field.setting(c08, started(c08).copy(fieldSetting = listOf("ghost", "p85", "nope"))))
    }

    @Test fun recorderInterpretationsRecoverAndRecordOnlySocHigh() {
        val ready = record(c08, pair(started(c08), "p85", "p97")).state
        assertEquals(rejected, Engine.reduce(c08, started(c08), Intent.FieldInterpret("LEVEL_LIMITS")).outcome)
        assertTrue(ready.fieldClues.isEmpty() && "SOC_HIGH" !in Engine.cluesFound(c08, ready))
        for (id in listOf("SURPLUS_FELL", "PATH_PARTIAL", "HOLD_ACTIVE")) {
            val r = Engine.reduce(c08, ready, Intent.FieldInterpret(id))
            assertEquals(id, misread, r.outcome); assertTrue(r.state.fieldClues.isEmpty()); assertTrue(r.state.fieldAsk)
            assertFalse(id, r.state.feedback.contains('{'))
        }
        assertTrue(Engine.reduce(c08, ready, Intent.FieldInterpret("SURPLUS_FELL")).state.feedback.contains("2300 W"))
        val done = run(c08, ready, Intent.FieldInterpret("HOLD_ACTIVE"), Intent.FieldInterpret("LEVEL_LIMITS"))
        assertEquals(listOf("SOC_HIGH"), done.fieldClues); assertEquals(listOf("HOLD_ACTIVE"), done.fieldWrong)
        val r = done.fieldRecord
        assertTrue(r.contains("85%") && r.contains("97%") && r.contains("took 2300 W") && r.contains("only 450 W") && r.contains("same 2300 W"))
        assertFalse(r.contains("taper", ignoreCase = true))
        // The taper stage and the surplus/no-warning readings are separate clues, earned by their own readings.
        assertEquals(setOf("SOC_HIGH"), Engine.cluesFound(c08, done))
        assertEquals(setOf("SOC_HIGH", "TAPER_STAGE", "SURPLUS_NO_WARNING"), Engine.cluesFound(c08, run(c08, done, *c08Facts)))
    }

    @Test fun c08FreshRunCannotShortcutTheRecorderAndEveryEntryPointOpensIt() {
        val s = run(c08, started(c08), Intent.Inspect("battery", "multimeter"), *c08Facts)
        assertTrue(s.fieldGated); assertEquals(listOf("SOC_HIGH"), Engine.missingRequired(c08, s))
        assertEquals(Outcome.Rejected(Reject.EVIDENCE_REQUIRED), Engine.reduce(c08, s, correct(c08)).outcome)
        assertNull(Engine.clueOf(c08, s, c08.observations.first { it.id == "battery_multimeter" }))
        // Guide on: the first uncovered step is the recorder, at the battery with the multimeter.
        val g = Guide.next(c08, started(c08))!!
        assertTrue(g.field); assertEquals("Open charge recorder", g.cta); assertEquals(c08.field!!.instruction, Guide.instruction(c08, g))
        assertEquals("battery" to "multimeter", g.hotspot to g.tool); assertEquals("Charge recorder · virtual model", Guide.shortTarget(c08, g))
        // Guide off: tally and play from state alone.
        assertEquals("0 readings logged", Field.progress(c08, started(c08)))
        assertTrue(Field.progress(c08, run(c08, started(c08), *Field.demo(c08).toTypedArray())).startsWith("Recorded"))
        val hinted = run(c08, started(c08), Intent.RequestHint, Intent.RequestHint)
        assertEquals("SOC_HIGH", hinted.hintTarget); assertEquals(c08.field!!.instruction, hinted.hintText)
    }

    @Test fun c08FullMissionVerifiesScoresAndReplays() {
        val s = run(c08, started(c08), *c08Facts, *Field.demo(c08).toTypedArray(), correct(c08), Intent.ConfirmResolution, *required(c08), Intent.RunVerification)
        assertEquals(Phase.DEBRIEF, s.phase); assertTrue(s.verification!!.passed); assertEquals(100, Engine.score(c08, s)); assertEquals(100, s.bestScore)
        val cmp = s.verification!!.readings.first { it.label == "Charge vs available surplus" }
        assertEquals("450 W of 2300 W at 97%", cmp.before); assertEquals("2300 W of 2300 W at 62%", cmp.after)
        assertTrue(s.verification!!.readings.first { it.label == "Energy balance" }.ok)
        val slip = run(c08, started(c08), *c08Facts, *Field.demo(c08).dropLast(1).toTypedArray(), Intent.FieldRecord, Intent.FieldInterpret("PATH_PARTIAL"), Intent.FieldInterpret("LEVEL_LIMITS"))
        assertEquals(99, Engine.score(c08, run(c08, slip, correct(c08), Intent.ConfirmResolution, *required(c08), Intent.RunVerification)))
        val replay = run(c08, s, Intent.Replay)
        assertTrue(replay.fieldGated && replay.fieldClues.isEmpty() && replay.fieldSamples.isEmpty() && replay.fieldRecord.isBlank() && replay.fieldSetting.isEmpty())
        assertEquals(100, replay.bestScore)
        assertEquals(listOf("SOC_HIGH"), Engine.missingRequired(c08, run(c08, replay, *c08Facts)))
        assertEquals(Phase.BRIEFING, run(c08, s, Intent.ReturnHome).phase)
    }

    @Test fun clearKeepsRecordedCluesAndDropsReadings() {
        for (c in all) {
            val done = run(c, started(c), *Field.demo(c).toTypedArray())
            val cleared = run(c, done, Intent.FieldClear)
            assertTrue(c.id, cleared.fieldSamples.isEmpty()); assertEquals(c.id, done.fieldClues, cleared.fieldClues); assertEquals(c.id, done.fieldRecord, cleared.fieldRecord)
        }
    }

    // ---- saves ----

    @Test fun settingAndReadingsSurviveRelaunch() {
        val mid7 = run(c07, started(c07), Intent.FieldAdjust("t0740"), Intent.FieldLog, Intent.FieldAdjust("t0840"))
        val back7 = SnapshotCodec.decode(SnapshotCodec.encode(SavedProgress("C07", mapOf("C07" to mid7))))!!.states.getValue("C07")
        assertEquals(mid7, back7); assertEquals(listOf("t0840"), Field.setting(c07, back7)); assertEquals(listOf("t0740"), back7.fieldSamples)
        val mid8 = pair(started(c08), "p85", "p97")
        val back8 = SnapshotCodec.decode(SnapshotCodec.encode(SavedProgress("C08", mapOf("C08" to mid8))))!!.states.getValue("C08")
        assertEquals(mid8, back8); assertEquals(listOf("p97", "p85", "p97"), Field.setting(c08, back8)); assertEquals(listOf("cmp:p85:p97"), back8.fieldSamples)
        assertEquals(listOf("SOC_HIGH"), run(c08, back8, Intent.FieldRecord, Intent.FieldInterpret("LEVEL_LIMITS")).fieldClues)
        // A resumed C07 log carries on to the same comparison.
        val resumed = run(c07, back7, Intent.FieldAdjust("t0825"), Intent.FieldLog, Intent.FieldRecord, Intent.FieldInterpret("BATTERY_TEMP"))
        assertEquals(listOf("PERMISSION_COLD"), resumed.fieldClues)
        assertEquals(listOf("t0740", "t0825"), resumed.fieldSamples)
        // Stale keys and ids from changed content are dropped rather than crashing.
        assertEquals(listOf("t0740"), Field.samples(c07, mid7.copy(fieldSamples = listOf("junk", "t0740", "t12"))).map { it.key })
        assertEquals(listOf("t0740"), Field.setting(c07, mid7.copy(fieldSetting = listOf("t12"))))
    }

    @Test fun oldSavesKeepEvidenceAndOneTapObservations() {
        fun load(id: String, body: String) = SnapshotCodec.decode("""{"version":2,"activeCaseId":"$id","cases":{"$id":$body}}""")!!.states.getValue(id)
        val o7 = load("C07", """{"phase":"INSPECT","observations":["battery_thermal","gateway_log","battery_log","inverter_clamp"]}""")
        assertFalse(o7.fieldGated); assertTrue(Engine.missingRequired(c07, o7).isEmpty()); assertTrue(c07.field!!.clue in Engine.cluesFound(c07, o7) && o7.fieldClues.isEmpty())
        assertTrue(Engine.bmsRevealed(c07, o7))
        val fin7 = run(c07, o7, correct(c07), Intent.ConfirmResolution, *required(c07), Intent.RunVerification)
        assertEquals(Phase.DEBRIEF, fin7.phase); assertEquals(100, fin7.bestScore)
        val o8 = load("C08", """{"phase":"INSPECT","observations":["battery_multimeter","battery_log","inverter_clamp"]}""")
        assertFalse(o8.fieldGated); assertTrue(Engine.missingRequired(c08, o8).isEmpty()); assertTrue(c08.field!!.clue in Engine.cluesFound(c08, o8) && o8.fieldClues.isEmpty())
        val fin8 = run(c08, o8, correct(c08), Intent.ConfirmResolution, *required(c08), Intent.RunVerification)
        assertEquals(Phase.DEBRIEF, fin8.phase); assertEquals(100, fin8.bestScore)
        // A save made mid-bench with the new fields, before the comparison: carries on.
        val mid7 = load("C07", """{"phase":"INSPECT","fieldGated":true,"fieldSamples":["t0740","t0825"],"fieldSetting":["t0825"]}""")
        assertEquals(listOf("PERMISSION_COLD"), run(c07, mid7, Intent.FieldRecord, Intent.FieldInterpret("BATTERY_TEMP")).fieldClues)
        val mid8 = load("C08", """{"phase":"INSPECT","fieldGated":true,"fieldSamples":["cmp:p85:p97"],"fieldSetting":["p97","p85","p97"]}""")
        assertEquals(listOf("SOC_HIGH"), run(c08, mid8, Intent.FieldRecord, Intent.FieldInterpret("LEVEL_LIMITS")).fieldClues)
        // Solved progress and unrelated cases stay exactly as saved; a fresh run on a case that finished before the benches is gated again.
        val saved = SnapshotCodec.decode("""{"version":2,"activeCaseId":"C07","cases":{"C07":{"phase":"DEBRIEF","bestScore":100},"C08":{"phase":"INSPECT"}}}""")!!
        assertEquals(100, saved.states.getValue("C07").bestScore); assertEquals(Phase.INSPECT, saved.states.getValue("C08").phase)
        assertTrue(run(c07, saved.states.getValue("C07"), Intent.Replay).fieldGated)
    }

    // ---- Daily ----

    @Test fun dailyCatalogRotationAndOptionsAreUnchanged() {
        val ids = all.map { it.id }
        val before = cases.map { if (it.id in ids) it.copy(field = null) else it }
        assertTrue(Drill.BENCH_AFTER_DAILY.containsAll(setOf("C07", "C08")))
        assertEquals(setOf("C16", "C17", "C18", "C19", "C20", "C21"), Drill.NOT_IN_DAILY)
        assertTrue(ids.all { id -> Drill.pool(cases).any { it.id == id } })
        for (c in all) {
            val old = before.first { it.id == c.id }
            assertEquals(c.id, Drill.toolSteps(old), Drill.toolSteps(c))
            assertEquals(c.id, Guide.steps(c).map { it.clue }, Drill.toolSteps(c).map { it.clue })
            // The bench clue's one-tap Daily target survives, so every saved job id and pick is the same.
            assertTrue(c.id, Drill.toolSteps(c).any { it.clue == c.field!!.clue })
            for (st in Guide.steps(c)) assertTrue(c.observations.any { it.hotspot == st.hotspot && it.tool == st.tool && it.clue == st.clue })
        }
        assertEquals(Drill.catalog(before).map { it.id }, Drill.catalog(cases).map { it.id })
        assertTrue(Drill.catalog(cases).any { it.case.id == "C07" } && Drill.catalog(cases).any { it.case.id == "C08" })
        assertEquals(Drill.rotation(Drill.catalog(before)).map { it.id }, Drill.rotation(Drill.catalog(cases)).map { it.id })
        for (day in 19_000L until 19_120L) for (tier in 0..3) assertEquals("day $day tier $tier", Drill.forDay(day, before, tier), Drill.forDay(day, cases, tier))
        for (day in 19_000L until 19_060L) assertEquals("legacy $day", Drill.legacyForDay(day, before), Drill.legacyForDay(day, cases))
    }

    @Test fun otherBenchesAreUntouched() {
        val expected = mapOf(
            "C01" to FieldKind.DAYLIGHT_DIAL, "C02" to FieldKind.SHADE_FRAME, "C03" to FieldKind.PATH_TRACE, "C03B" to FieldKind.REQUEST_STEPS,
            "C04" to FieldKind.REFERENCE_LOAD, "C05" to FieldKind.PROFILE_MAT, "C07" to FieldKind.TEMP_LOG, "C08" to FieldKind.CHARGE_TRACE,
            "C09" to FieldKind.LOAD_TOGGLE, "C10" to FieldKind.TIME_SCRUB, "C11" to FieldKind.METER_COMPARE, "C12" to FieldKind.TRIAL_BENCH,
            "C16" to FieldKind.CLIP_CURVE, "C17" to FieldKind.RECOVERY_TIMELINE, "C18" to FieldKind.FLOW_COMPARE,
            "C06" to FieldKind.GRID_PROBE, "C13" to FieldKind.ENERGY_LEDGER,
            "C14" to FieldKind.CHRONOLOGY, "C15" to FieldKind.CONTROLLER_ANALYZER,
            "C19" to FieldKind.INPUT_COMPARE, "C20" to FieldKind.VOLTAGE_TRACE, "C21" to FieldKind.START_LOG,
        )
        assertEquals(expected, cases.filter { it.field != null }.associate { it.id to it.field!!.kind })
    }
}

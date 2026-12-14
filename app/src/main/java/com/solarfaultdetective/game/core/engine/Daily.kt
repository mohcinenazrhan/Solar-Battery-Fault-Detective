package com.solarfaultdetective.game.core.engine

import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.max
import kotlin.random.Random

/**
 * One answer in a daily round. [reason] is the short coaching shown after the pick either way; [art] is a tool drawable
 * for the tool round, where [findingTitle]/[finding] hold the simulated reading that tool gives on the round's part.
 */
data class DailyOption(
    val id: String, val label: String, val correct: Boolean, val reason: String, val art: String? = null,
    val findingTitle: String = "", val finding: String = "",
)

data class DailyQuestion(val prompt: String, val options: List<DailyOption>)

/** A neutral simulated reading on the work order. Never names the fault. */
data class DailyReading(val label: String, val value: String)

/**
 * Today's daily job, built from one authored callout and one of its authored evidence targets: what's going on (the
 * diagnosis), which tool shows that evidence on a named part, and what that reading establishes. Everything is simulated
 * and drawn from the case files.
 */
data class DailyJob(
    val caseId: String, val title: String, val location: String, val brief: String,
    val job: DailyQuestion, val tool: DailyQuestion, val principle: DailyQuestion,
    /** Short neutral symptom for the work order. */
    val symptom: String = "",
    /** Simulated starting readings shown with the work order. */
    val readings: List<DailyReading> = emptyList(),
    /** Hotspot id and beginner-facing name of the part the tool round inspects. */
    val partId: String = "", val part: String = "",
    /** Stable catalog id ("C03:BATT_OK_TO_CHARGE"); blank for a job built by the original single-pool builder. */
    val id: String = "",
    /** The evidence this job targets, and the authored question it answers. */
    val clue: String = "", val objective: String = "",
    /** Challenge tier the job was built at (see [DailyChallenge]). */
    val tier: Int = 0,
) {
    val legacy: Boolean get() = id.isBlank()
    fun question(round: Int): DailyQuestion = when (round) { 0 -> job; 1 -> tool; else -> principle }
}

/**
 * Today's unfinished job, saved with the daily record so leaving or a relaunch resumes the same round. [results] holds
 * one first-try flag per solved round, so first-try status survives too. [jobId] is blank for progress saved by the
 * original builder. [timed]/[elapsedMs] hold the optional clock: elapsed time only grows while the job is on screen.
 */
@Serializable
data class DailyProgress(
    val day: Long = -1, val caseId: String = "", val round: Int = 0,
    val tried: List<String> = emptyList(), val solved: Boolean = false, val last: String? = null,
    val results: List<Boolean> = emptyList(),
    val jobId: String = "",
    val timed: Boolean = false,
    val elapsedMs: Long = 0,
) {
    val firstTry: Int get() = results.count { it }
    val started: Boolean get() = round > 0 || solved || tried.isNotEmpty()
    val finished: Boolean get() = solved && round >= Drill.ROUNDS - 1
}

/**
 * Daily job state, saved on its own so it never touches callout saves. [days] holds recent play days for the week strip.
 * [progress] is today's unfinished first attempt (absent in older files, which still decode). [lastJobId] is the job the
 * reward was collected on (blank when it was collected by the original builder). */
@Serializable
data class DrillRecord(
    val lastDay: Long = -1, val streak: Int = 0, val bestStreak: Int = 0,
    val totalXp: Int = 0, val daysPlayed: Int = 0, val lastScore: Int = 0,
    val days: List<Long> = emptyList(),
    val progress: DailyProgress? = null,
    val lastJobId: String = "",
    val timedRuns: Int = 0, val timedOnTarget: Int = 0, val bestTimedMs: Long = 0,
)

/** XP for one scored daily completion: [base] plus the timed [bonus] (0 unless a timed run beat its target). */
data class DailyAward(val base: Int, val bonus: Int) { val total: Int get() = base + bonus }

/** One catalog entry: a callout and one of its authored, one-tap evidence targets. */
data class DailyEntry(val case: CaseDef, val step: GuideStep) {
    val id: String get() = "${case.id}:${step.clue}"
}

/**
 * Challenge grows with completed daily jobs (never with today's): more plausible tool and clue choices, and an optional
 * clock that unlocks after [TIMER_UNLOCK] completed jobs and tightens later. Beating the clock adds a small bonus.
 */
object DailyChallenge {
    const val TIMER_UNLOCK = 3
    private val STEPS = intArrayOf(0, 3, 10, 25)
    private val TOOL_OPTIONS = intArrayOf(3, 4, 5, 5)
    private val CLUE_OPTIONS = intArrayOf(3, 4, 4, 4)
    private val TARGET_SECONDS = intArrayOf(0, 120, 95, 75)
    val NAMES = listOf("Trainee", "Field tech", "Senior tech", "Lead tech")

    fun tier(completed: Int): Int = STEPS.indexOfLast { completed >= it }.coerceAtLeast(0)
    fun toolOptions(tier: Int) = TOOL_OPTIONS[tier.coerceIn(0, 3)]
    fun clueOptions(tier: Int) = CLUE_OPTIONS[tier.coerceIn(0, 3)]
    /** Seconds on the optional clock at this tier; 0 means the clock is still locked. */
    fun targetSeconds(tier: Int) = TARGET_SECONDS[tier.coerceIn(0, 3)]
    fun timerUnlocked(tier: Int) = targetSeconds(tier) > 0
    /** Completed jobs still needed to reach the next tier, or null at the top. */
    fun toNext(completed: Int): Int? = STEPS.firstOrNull { it > completed }?.let { it - completed }
}

/** Pure clock maths for the optional timed run. */
object DailyTimer {
    fun remainingMs(elapsedMs: Long, targetSeconds: Int): Long = (targetSeconds * 1000L - elapsedMs).coerceAtLeast(0)
    fun onTarget(elapsedMs: Long, targetSeconds: Int): Boolean = targetSeconds > 0 && elapsedMs <= targetSeconds * 1000L
    /** Rounded up so the display never shows 0:00 while time is still left. */
    fun clock(ms: Long): String {
        val s = (ms.coerceAtLeast(0) + 999) / 1000
        return "%d:%02d".format(Locale.US, s / 60, s % 60)
    }
    /** Spoken form, e.g. "1 minute 5 seconds". */
    fun spoken(ms: Long): String {
        val s = (ms.coerceAtLeast(0) + 999) / 1000
        val m = s / 60; val r = s % 60
        return listOfNotNull(
            if (m > 0) "$m minute${if (m == 1L) "" else "s"}" else null,
            if (r > 0 || m == 0L) "$r second${if (r == 1L) "" else "s"}" else null,
        ).joinToString(" ")
    }
    /** Adds on-screen time to an open timed run; untimed or finished runs are unchanged. */
    fun tick(p: DailyProgress, deltaMs: Long): DailyProgress =
        if (!p.timed || p.finished || deltaMs <= 0) p else p.copy(elapsedMs = p.elapsedMs + deltaMs)
}

/** Daily job: three rounds a day from a long deterministic rotation of callout × evidence targets. Pure. */
object Drill {
    const val ROUNDS = 3
    const val XP_PER_FIRST_TRY = 10
    const val COMPLETION_XP = 15
    const val TIMED_BONUS_XP = 5
    /** Days between jobs that still keep the run going (one rest day is free). */
    const val MAX_GAP = 2

    /**
     * Tool-round candidates: authored guide steps with a real one-tap observation. A field-bench clue (C09–C11) is earned
     * by playing the bench in the callout, so it is never offered as a single tool press here.
     */
    fun toolSteps(c: CaseDef): List<GuideStep> = Guide.steps(c).filter { s ->
        (c.id in BENCH_AFTER_DAILY || s.clue != c.field?.clue) && c.observations.any { it.hotspot == s.hotspot && it.tool == s.tool && "{" !in Engine.render(c, it.text) }
    }

    /**
     * Callouts added after the Daily rotation was fixed. They stay out of the job catalog, the legacy pool and the clue
     * decoys, so the rotation, every same-day saved job id and the original builder's picks are exactly as before.
     */
    val NOT_IN_DAILY = setOf("C16", "C17", "C18", "C19", "C20", "C21")

    /**
     * Callouts that gained a field bench after the Daily rotation was fixed. The Daily tool round keeps their original
     * one-tap evidence targets (the observations still exist), so the catalog, rotation and every saved pick stay identical.
     */
    val BENCH_AFTER_DAILY = setOf("C01", "C02", "C03", "C03B", "C04", "C05", "C06", "C07", "C08", "C12", "C13", "C14", "C15")

    /** The callouts the Daily job draws on (jobs and decoys alike). */
    fun pool(cases: List<CaseDef>): List<CaseDef> = cases.filterNot { it.id in NOT_IN_DAILY }

    private fun eligible(cases: List<CaseDef>) = pool(cases).filter { c ->
        c.hypotheses.size >= 2 && c.hypotheses.count { it.correct } == 1 && toolSteps(c).isNotEmpty() &&
            c.clues.any { it.id in c.requiredClues }
    }

    // ---- Catalog and rotation ----

    /**
     * Every distinct job: one per eligible callout and authored evidence target, kept only when the tool round has a
     * unique right tool with enough wrong ones and the clue round has enough decoys. Order follows the case files.
     */
    fun catalog(cases: List<CaseDef>): List<DailyEntry> = eligible(cases).flatMap { c ->
        toolSteps(c).distinctBy { it.clue }.map { DailyEntry(c, it) }.filter { e ->
            toolDecoys(e.case, e.step).size >= 2 && clueDecoys(e.case, e.step, cases).size >= 3
        }
    }

    /**
     * The long rotation: callouts interleaved round-robin (never the same callout twice in a row, including the wrap
     * back to the start), each callout's targets and the callout order shuffled once by a fixed seed. Every job appears
     * exactly once, and because the order never changes, any run of catalog-length consecutive days has no repeat.
     */
    fun rotation(entries: List<DailyEntry>): List<DailyEntry> {
        val out = rawRotation(entries).toMutableList()
        if (out.size > 2 && out.last().case.id == out[0].case.id) { val t = out[0]; out[0] = out[1]; out[1] = t }
        return out
    }

    private fun rawRotation(entries: List<DailyEntry>): List<DailyEntry> {
        val rnd = Random(ROTATION_SEED)
        val byCase = entries.groupBy { it.case.id }.mapValues { (_, v) -> v.shuffled(rnd) }
        val order = byCase.keys.toList().shuffled(rnd)
        val out = ArrayList<DailyEntry>(entries.size)
        var pass = 0
        while (out.size < entries.size) {
            for (k in order) byCase.getValue(k).getOrNull(pass)?.let(out::add)
            pass++
        }
        return out
    }

    private const val ROTATION_SEED = 104_729L

    /** The catalog entry scheduled for [day]: the rotation repeats every catalog-length days. */
    fun entryFor(day: Long, entries: List<DailyEntry>): DailyEntry? {
        if (entries.isEmpty()) return null
        return rotation(entries)[Math.floorMod(day, entries.size.toLong()).toInt()]
    }

    /** Position of [day] in its rotation, 1-based, with the rotation length. */
    fun rotationSlot(day: Long, entries: List<DailyEntry>): Pair<Int, Int> =
        (Math.floorMod(day, entries.size.toLong().coerceAtLeast(1)).toInt() + 1) to entries.size

    /** Completed jobs before [day]: today's own completion never changes today's tier, so the job stays stable. */
    fun completedBefore(r: DrillRecord, day: Long): Int = (r.daysPlayed - if (r.lastDay >= 0 && r.lastDay >= day) 1 else 0).coerceAtLeast(0)

    fun tierFor(r: DrillRecord, day: Long): Int = DailyChallenge.tier(completedBefore(r, day))

    /**
     * The job for [day] as this record should see it. A first attempt or reward the original build saved for that same
     * day keeps the original job, so scored work and resumed rounds are never discarded; every other day uses the rotation.
     */
    fun jobFor(r: DrillRecord, day: Long, cases: List<CaseDef>): DailyJob? {
        val legacyProgress = r.progress?.let { it.day == day && it.jobId.isBlank() && !doneToday(r, day) } == true
        val legacyReward = r.lastDay == day && r.lastJobId.isBlank() && r.daysPlayed > 0
        return if (legacyProgress || legacyReward) legacyForDay(day, cases) ?: forDay(day, cases, tierFor(r, day))
        else forDay(day, cases, tierFor(r, day))
    }

    /** The rotation job for [day] at challenge [tier]. */
    fun forDay(day: Long, cases: List<CaseDef>, tier: Int = 0): DailyJob? {
        val entry = entryFor(day, catalog(cases)) ?: return null
        return build(entry, day, cases, tier)
    }

    fun build(entry: DailyEntry, day: Long, cases: List<CaseDef>, tier: Int): DailyJob {
        val c = entry.case
        val step = entry.step
        val rnd = Random(day * 31 + entry.id.hashCode())
        val job = DailyQuestion(c.question, c.hypotheses.map { DailyOption(it.id, it.label, it.correct, Engine.render(c, it.feedback)) }.shuffled(rnd))
        val part = partName(c, step.hotspot)
        val tool = toolQuestion(c, step, rnd, DailyChallenge.toolOptions(tier) - 1)

        val target = c.clues.first { it.id == step.clue }
        val toolLabel = c.tools.first { it.id == tool.options.single { it.correct }.id }.label.lowercase(Locale.US)
        val decoys = clueDecoys(c, step, cases, rnd)
        val same = decoys.filter { it.reason.startsWith(SAME_CASE) }.shuffled(rnd).take(1)
        val other = decoys.filter { !it.reason.startsWith(SAME_CASE) }.shuffled(rnd)
        val picked = (same + other).take(DailyChallenge.clueOptions(tier) - 1)
        val principle = DailyQuestion(
            "What did the $toolLabel reading on the ${part.replaceFirstChar { it.lowercaseChar() }} establish?",
            (picked + DailyOption(target.id, target.label, true, Engine.render(c, step.meaning))).shuffled(rnd),
        )
        return DailyJob(
            c.id, c.shortTitle, c.label, Engine.render(c, c.briefing), job, tool, principle,
            symptom = symptom(c), readings = readings(c), partId = step.hotspot, part = part,
            id = entry.id, clue = step.clue, objective = step.question, tier = tier,
        )
    }

    private const val SAME_CASE = "True on this callout"

    private fun partName(c: CaseDef, hotspot: String) = Guide.guidedName(hotspot, c.hotspots.first { it.id == hotspot }.label)

    /** Tools that give a different (or no) clue on the step's part: wrong answers for the tool round. Quiet ones first. */
    private fun toolDecoys(c: CaseDef, step: GuideStep): List<ToolDef> {
        val onPart = c.observations.filter { it.hotspot == step.hotspot }
        val good = onPart.filter { it.clue == step.clue }.map { it.tool }.toSet()
        return c.tools.filter { it.id !in good }
    }

    private fun toolQuestion(c: CaseDef, step: GuideStep, rnd: Random, decoyCount: Int): DailyQuestion {
        val part = partName(c, step.hotspot)
        val partLower = part.replaceFirstChar { it.lowercaseChar() }
        val onPart = c.observations.filter { it.hotspot == step.hotspot }
        val good = onPart.filter { it.clue == step.clue }.map { it.tool }.toSet()
        val pick = c.tools.firstOrNull { it.id == step.tool && it.id in good } ?: c.tools.filter { it.id in good }.shuffled(rnd).first()
        val others = toolDecoys(c, step)
        // Prefer decoys that show nothing on this part; a tool with a different clue here is a last resort.
        val quiet = others.filter { t -> onPart.none { it.tool == t.id && it.clue != null } }
        val decoys = (quiet.shuffled(rnd) + (others - quiet.toSet()).shuffled(rnd)).take(decoyCount)
        val meaning = Engine.render(c, step.meaning)
        return DailyQuestion(
            step.question,
            (decoys + pick).shuffled(rnd).map { t -> toolOption(c, t, t.id == pick.id, onPart, partLower, meaning) },
        )
    }

    private fun toolOption(c: CaseDef, t: ToolDef, ok: Boolean, onPart: List<Observation>, partLower: String, meaning: String): DailyOption {
        val obs = onPart.firstOrNull { it.tool == t.id }
        return DailyOption(
            t.id, t.label, ok,
            when {
                ok -> meaning
                obs?.clue != null -> "A real reading, but it doesn't answer the question. Try another tool."
                else -> "The ${t.label.lowercase(Locale.US)} can't answer that on the $partLower. Try another tool."
            },
            t.drawable,
            findingTitle = obs?.title ?: "Nothing useful here",
            finding = obs?.let { Engine.render(c, it.text) } ?: "The ${t.label.lowercase(Locale.US)} shows nothing notable on the $partLower.",
        )
    }

    /**
     * Wrong answers for "what did this reading establish": this callout's other clues that no tool shows on the inspected
     * part (true here, but from another reading), then proofs from unrelated callouts that could not also be true here.
     */
    fun clueDecoys(c: CaseDef, step: GuideStep, cases: List<CaseDef>, rnd: Random? = null): List<DailyOption> {
        val target = c.clues.first { it.id == step.clue }
        val onPart = c.observations.filter { it.hotspot == step.hotspot }.mapNotNull { it.clue }.toSet()
        val ownLabels = c.clues.map { it.label }.toSet()
        val same = c.clues.filter { it.id != target.id && it.id !in onPart && it.label != target.label }.mapNotNull { cl ->
            val src = c.observations.firstOrNull { it.clue == cl.id } ?: return@mapNotNull null
            val where = partName(c, src.hotspot).replaceFirstChar { it.lowercaseChar() }
            DailyOption("same_${cl.id}", cl.label, false, "$SAME_CASE, but it comes from a different reading on the $where, not this one.")
        }
        val ownIds = c.clues.map { it.id }.toSet()
        // One decoy per fault family, so two near-identical proofs (e.g. two open-path logs) never sit side by side.
        val unrelated = pool(cases).filter { o -> o.id != c.id && !related(c, o) }
        val other = (if (rnd != null) unrelated.shuffled(rnd) else unrelated)
            .distinctBy { if (it.sim.fault == FaultKind.NONE) it.id else it.sim.fault.name }
            .map { proofOf(it) }.filter { it.id !in ownIds && it.label !in ownLabels }
            .distinctBy { it.label }
            .mapIndexed { i, cl -> DailyOption("decoy_${cl.id}_$i", cl.label, false, "That clue belongs to a different callout. It wasn't seen on this system.") }
        return (same + other).distinctBy { it.label }
    }

    /** The original single-pool builder, kept so a job started or rewarded by the earlier build resumes unchanged. */
    fun legacyForDay(day: Long, cases: List<CaseDef>): DailyJob? {
        val pool = eligible(cases)
        if (pool.isEmpty()) return null
        val rnd = Random(day)
        val c = pool[rnd.nextInt(pool.size)]
        val right = c.hypotheses.first { it.correct }

        val job = DailyQuestion(c.question, c.hypotheses.map { DailyOption(it.id, it.label, it.correct, Engine.render(c, it.feedback)) }.shuffled(rnd))

        val steps = toolSteps(c)
        val step = steps[rnd.nextInt(steps.size)]
        val part = partName(c, step.hotspot)
        val partLower = part.replaceFirstChar { it.lowercaseChar() }
        val onPart = c.observations.filter { it.hotspot == step.hotspot }
        val good = onPart.filter { it.clue == step.clue }.map { it.tool }.toSet()
        val pick = c.tools.filter { it.id in good }.shuffled(rnd).first()
        val others = c.tools.filter { it.id !in good }
        val quiet = others.filter { t -> onPart.none { it.tool == t.id && it.clue != null } }
        val decoys = (quiet.shuffled(rnd) + (others - quiet.toSet()).shuffled(rnd)).take(3)
        val meaning = Engine.render(c, step.meaning)
        val tool = DailyQuestion(step.question, (decoys + pick).shuffled(rnd).map { t -> toolOption(c, t, t.id == pick.id, onPart, partLower, meaning) })

        val proof = proofOf(c)
        val why = Guide.stepForClue(c, proof.id)?.meaning?.let { Engine.render(c, it) }
        val decoyClues = pool(cases).filter { o -> o.id != c.id && !related(c, o) }.map { proofOf(it).label }
            .distinct().filter { it != proof.label }.shuffled(rnd).take(2)
        val principle = DailyQuestion(
            "Which clue proves it: ${right.label.replaceFirstChar { it.lowercase() }}?",
            (decoyClues.mapIndexed { i, l -> DailyOption("decoy$i", l, false, "That clue belongs to a different callout. It wasn't seen on this system.") } +
                DailyOption(proof.id, proof.label, true, why ?: "That's the proof. It points straight at the diagnosis.")).shuffled(rnd),
        )
        return DailyJob(
            c.id, c.shortTitle, c.label, Engine.render(c, c.briefing), job, tool, principle,
            symptom = symptom(c), readings = readings(c), partId = step.hotspot, part = part,
            clue = step.clue, objective = step.question,
        )
    }

    /** The case's neutral symptom line, as on its Home card. */
    fun symptom(c: CaseDef): String {
        if (c.symptom.isNotBlank()) return c.symptom
        val soc = "%.1f".format(Locale.US, c.sim.socPercent).removeSuffix(".0")
        return "Battery stuck at $soc% in bright sun."
    }

    /** Starting readings any visitor would see on the dashboard. Permission, status and charge flow stay hidden. */
    fun readings(c: CaseDef): List<DailyReading> {
        val t = Sim.faulted(c).telemetry()
        return buildList {
            if (c.sim.timeLabel.isNotBlank()) add(DailyReading("Time", c.sim.timeLabel))
            add(DailyReading("Solar", "%.1f kW".format(Locale.US, t.pvPowerW / 1000.0)))
            add(DailyReading("House load", "${t.loadW} W"))
            add(DailyReading("Battery", "%.0f%%".format(Locale.US, t.socPercent)))
        }
    }

    fun proofOf(c: CaseDef): ClueDef =
        c.clues.firstOrNull { it.id == c.proofClue } ?: c.clues.first { it.id in c.requiredClues }

    /** Same fault, a shared non-generic clue, or both expected behaviour: a proof from one could fit the other. */
    fun related(a: CaseDef, b: CaseDef): Boolean {
        if (a.sim.fault != FaultKind.NONE && a.sim.fault == b.sim.fault) return true
        if (a.resolution == Resolution.EXPECTED && b.resolution == Resolution.EXPECTED) return true
        val shared = a.clues.map { it.id }.toSet() intersect b.clues.map { it.id }.toSet()
        return (shared - GENERIC_CLUES).isNotEmpty() || b.clues.any { o -> a.clues.any { it.label == o.label } && o.id == b.proofClue }
    }

    private val GENERIC_CLUES = setOf("PV_AVAILABLE")

    /** Standard XP, capped at [ROUNDS] first-try rounds: never more than [STANDARD_MAX_XP] a day. */
    fun xpFor(firstTryCorrect: Int): Int = firstTryCorrect.coerceIn(0, ROUNDS) * XP_PER_FIRST_TRY + COMPLETION_XP

    val STANDARD_MAX_XP get() = xpFor(ROUNDS)
    val TIMED_MAX_XP get() = STANDARD_MAX_XP + TIMED_BONUS_XP

    /**
     * The one award rule, shared by the stored reward and the result screen. A timed first scored completion at or within
     * [targetSeconds] adds [TIMED_BONUS_XP]; a late or untimed run gets the standard XP only.
     */
    fun award(firstTryCorrect: Int, timed: Boolean, elapsedMs: Long, targetSeconds: Int): DailyAward {
        val bonus = if (timed && DailyTimer.onTarget(elapsedMs, targetSeconds)) TIMED_BONUS_XP else 0
        return DailyAward(xpFor(firstTryCorrect), bonus)
    }

    /** True once today's reward is collected. A clock set back to an earlier day counts as done too, so it pays nothing. */
    fun doneToday(r: DrillRecord, day: Long): Boolean = r.lastDay >= 0 && day <= r.lastDay

    fun playedOn(r: DrillRecord, day: Long): Boolean = day in r.days || r.lastDay == day

    /** Run as it stands today (broken if the last job is too long ago). */
    fun currentStreak(r: DrillRecord, day: Long): Int = if (r.lastDay >= 0 && day - r.lastDay <= MAX_GAP) r.streak else 0

    /** Records a finished job once per day; a second finish the same (or an earlier) day changes nothing. */
    fun complete(r: DrillRecord, day: Long, firstTryCorrect: Int): DrillRecord = complete(r, DailyProgress(day = day), firstTryCorrect)

    /**
     * Records a finished first attempt once per day. A timed run at or within its target also earns the timed bonus (see
     * [award]); a late one earns standard XP. [targetSeconds] is the clock the run was played against.
     */
    fun complete(r: DrillRecord, p: DailyProgress, firstTryCorrect: Int = p.firstTry, targetSeconds: Int = 0): DrillRecord {
        val day = p.day
        if (doneToday(r, day)) return r
        val score = firstTryCorrect.coerceIn(0, ROUNDS)
        val streak = if (r.lastDay >= 0 && day - r.lastDay <= MAX_GAP) r.streak + 1 else 1
        val timed = p.timed && targetSeconds > 0
        val onTarget = timed && DailyTimer.onTarget(p.elapsedMs, targetSeconds)
        return r.copy(
            lastDay = day, streak = streak, bestStreak = max(r.bestStreak, streak),
            totalXp = r.totalXp + award(score, timed, p.elapsedMs, targetSeconds).total, daysPlayed = r.daysPlayed + 1, lastScore = score,
            days = (r.days + day).filter { day - it < 14 }.distinct(),
            progress = null,
            lastJobId = p.jobId,
            timedRuns = r.timedRuns + if (timed) 1 else 0,
            timedOnTarget = r.timedOnTarget + if (onTarget) 1 else 0,
            bestTimedMs = if (timed && (r.bestTimedMs <= 0 || p.elapsedMs < r.bestTimedMs)) p.elapsedMs else r.bestTimedMs,
        )
    }

    // ---- In-job progress (pure) ----

    /** Today's saved first attempt, if any and still open. */
    fun progressToday(r: DrillRecord, day: Long): DailyProgress? =
        r.progress?.takeIf { it.day == day && !doneToday(r, day) }

    /** Where today's first attempt resumes: the saved round if it still matches today's job, else a fresh start. */
    fun resume(r: DrillRecord, day: Long, job: DailyJob): DailyProgress =
        progressToday(r, day)?.takeIf { it.caseId == job.caseId && it.jobId == job.id && valid(it, job) } ?: fresh(day, job)

    fun fresh(day: Long, job: DailyJob, timed: Boolean = false) = DailyProgress(day, job.caseId, jobId = job.id, timed = timed)

    private fun valid(p: DailyProgress, job: DailyJob): Boolean {
        if (p.round !in 0 until ROUNDS || p.results.size != p.round + (if (p.solved) 1 else 0)) return false
        val ids = job.question(p.round).options.map { it.id }.toSet()
        return (p.tried + listOfNotNull(p.last)).all { it in ids } && p.tried.none { id -> job.question(p.round).options.first { it.id == id }.correct }
    }

    /**
     * Chooses the clock for an untouched attempt. Timed commits at once and locks: the clock is already running, so neither
     * an answer nor a switch back to Standard changes the mode or resets elapsed time. Standard stays switchable until then.
     */
    fun setTimed(p: DailyProgress, timed: Boolean): DailyProgress =
        if (p.started || p.timed) p else p.copy(timed = timed, elapsedMs = 0)

    /** Practice progress restored after Activity recreation: only if it is for this day and job and is internally consistent. */
    fun restorePractice(p: DailyProgress?, day: Long, job: DailyJob): DailyProgress =
        p?.takeIf { it.day == day && it.caseId == job.caseId && it.jobId == job.id && valid(it, job) } ?: fresh(day, job)

    /**
     * Applies one answer. A wrong pick stays marked and costs this round's first-try credit; a repeated or post-solve pick
     * changes nothing. Browsing (selecting a tool card without applying it) never reaches here. [elapsedMs] is the
     * on-screen time so far for a timed run; it is stored with the answer and stops counting once the job is finished.
     */
    fun answer(p: DailyProgress, job: DailyJob, optionId: String, elapsedMs: Long = p.elapsedMs): DailyProgress {
        if (p.solved || optionId in p.tried) return p
        val o = job.question(p.round).options.firstOrNull { it.id == optionId } ?: return p
        val time = if (p.timed) max(p.elapsedMs, elapsedMs) else p.elapsedMs
        return if (o.correct) p.copy(solved = true, last = o.id, results = p.results + p.tried.isEmpty(), elapsedMs = time)
        else p.copy(tried = p.tried + o.id, last = o.id, elapsedMs = time)
    }

    /** Moves to the next round once this one is solved; the last round stays put (finish instead). */
    fun advance(p: DailyProgress): DailyProgress =
        if (!p.solved || p.round >= ROUNDS - 1) p else p.copy(round = p.round + 1, tried = emptyList(), solved = false, last = null)

    /** Stores the first attempt with the record; ignored once today is already rewarded. */
    fun keep(r: DrillRecord, p: DailyProgress): DrillRecord = if (doneToday(r, p.day)) r else r.copy(progress = p)
}

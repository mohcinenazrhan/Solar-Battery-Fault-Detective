package com.solarfaultdetective.game.core.engine

import kotlinx.serialization.Serializable
import kotlin.math.abs

/** The kind of learn-by-doing bench a case offers. Every bench is a virtual model; nothing at a real house is switched. */
@Serializable
enum class FieldKind {
    /** Pause one modelled appliance at a time and compare house load and battery flow (C09). */
    LOAD_TOGGLE,
    /** Scrub a day timeline and compare output at matching light across days (C10). */
    TIME_SCRUB,
    /** Compare the dashboard feed with the local meter at different modelled house loads (C11). */
    METER_COMPARE,
}

/** A modelled appliance that can be paused in the model. Loads not listed are the always-on remainder. */
@Serializable data class FieldLoad(val id: String, val label: String, val watts: Int)

/** One logged production sample on the day timeline. */
@Serializable data class FieldSlot(val id: String, val day: String, val time: String, val lightWm2: Int, val pvPowerW: Int)

/** A modelled house-load level for the meter comparison. */
@Serializable data class FieldLevel(val id: String, val label: String, val loadW: Int)

@Serializable
data class FieldDef(
    val kind: FieldKind,
    /** The clue this bench records. On fresh runs no observation can supply it. */
    val clue: String,
    /** Bench name, e.g. "Load bench". */
    val title: String,
    /** One-paragraph explanation of what the bench models. */
    val intro: String,
    /** Primary button that opens the bench (guide CTA too). */
    val cta: String,
    /** Plain how-to sentence used by the guide and the hint ladder. */
    val instruction: String,
    val loads: List<FieldLoad> = emptyList(),
    /** Label of the always-on remainder of the house load. */
    val baseLabel: String = "",
    val slots: List<FieldSlot> = emptyList(),
    val levels: List<FieldLevel> = emptyList(),
)

/**
 * Pure field-bench rules. Every displayed value is computed from the case's [SimParams] through [SimView], so the bench,
 * the HUD and verification cannot disagree. A clue is recorded only when the logged readings make a meaningful comparison.
 */
object Field {
    const val MAX_SAMPLES = 6
    private const val LIGHT_MATCH = 0.10
    private const val MATCH_W = 50
    private const val LEVEL_STEP_W = 500

    /** One reading as the bench shows it. Unused values are -1 / blank for the bench kind. */
    data class Sample(
        val key: String,
        val label: String,
        val houseW: Int = -1,
        val pvW: Int = -1,
        /** Positive = charging, negative = supplying the house. */
        val batteryW: Int = 0,
        val lightWm2: Int = -1,
        val expectedPvW: Int = -1,
        val low: Boolean = false,
        val day: String = "",
        val time: String = "",
        val dashboardW: Int = -1,
        /** Loads paused in the model for this reading (load bench). */
        val paused: List<String> = emptyList(),
    ) {
        val offsetW: Int get() = if (dashboardW >= 0) dashboardW - houseW else 0
        /** 0..1 share of output lost to shade at this light (time bench). */
        val shade: Float get() = if (expectedPvW > 0) (1f - pvW.toFloat() / expectedPvW).coerceIn(0f, 1f) else 0f
    }

    data class Verdict(val ok: Boolean, val text: String)

    /** True when the case has a bench and this run must earn the bench clue on the bench. */
    fun gated(case: CaseDef, s: MissionState): Boolean = case.field != null && s.fieldGated

    /** The setting on screen, with defaults: everything running / the slot "now" / the first load level. */
    fun setting(case: CaseDef, s: MissionState): List<String> {
        val f = case.field ?: return emptyList()
        return when (f.kind) {
            FieldKind.LOAD_TOGGLE -> s.fieldSetting.filter { id -> f.loads.any { it.id == id } }.sorted()
            FieldKind.TIME_SCRUB -> listOf(s.fieldSetting.firstOrNull { id -> f.slots.any { it.id == id } } ?: defaultSlot(case).id)
            FieldKind.METER_COMPARE -> listOf(s.fieldSetting.firstOrNull { id -> f.levels.any { it.id == id } } ?: f.levels.first().id)
        }
    }

    /** The slot matching the inspected sample (last day at the case's time), else the last slot. */
    fun defaultSlot(case: CaseDef): FieldSlot {
        val slots = case.field!!.slots
        val lastDay = slots.last().day
        return slots.firstOrNull { it.day == lastDay && it.time == case.sim.timeLabel } ?: slots.last()
    }

    fun key(case: CaseDef, setting: List<String>): String = when (case.field?.kind) {
        FieldKind.LOAD_TOGGLE -> "off:" + setting.sorted().joinToString(",")
        else -> setting.firstOrNull().orEmpty()
    }

    fun current(case: CaseDef, s: MissionState): Sample? = sampleAt(case, key(case, setting(case, s)))

    fun samples(case: CaseDef, s: MissionState): List<Sample> = s.fieldSamples.mapNotNull { sampleAt(case, it) }

    /** Rebuilds a reading from its key. Unknown keys (e.g. content changed under an old save) are dropped. */
    fun sampleAt(case: CaseDef, key: String): Sample? {
        val f = case.field ?: return null
        val sim = case.sim
        return when (f.kind) {
            FieldKind.LOAD_TOGGLE -> {
                if (!key.startsWith("off:")) return null
                val off = key.removePrefix("off:").split(',').filter { it.isNotBlank() }
                if (off.any { id -> f.loads.none { it.id == id } }) return null
                val house = sim.loadW - f.loads.filter { it.id in off }.sumOf { it.watts }
                val v = SimView(sim.copy(loadW = house), faultActive = true, lockout = false, minutes = 0)
                val label = if (off.isEmpty()) "All running" else "Paused: " + f.loads.filter { it.id in off }.joinToString(", ") { it.label }
                Sample(key, label, houseW = house, pvW = v.pvPowerW, batteryW = v.netBatteryW, paused = off.sorted())
            }
            FieldKind.TIME_SCRUB -> {
                val slot = f.slots.firstOrNull { it.id == key } ?: return null
                val v = Sim.faulted(case)
                Sample(
                    key, "${slot.day} ${slot.time}", pvW = slot.pvPowerW, lightWm2 = slot.lightWm2,
                    expectedPvW = v.expectedPvW(slot.lightWm2), low = v.isLow(slot.lightWm2, slot.pvPowerW), day = slot.day, time = slot.time,
                )
            }
            FieldKind.METER_COMPARE -> {
                val level = f.levels.firstOrNull { it.id == key } ?: return null
                val v = SimView(sim.copy(loadW = level.loadW), faultActive = true, lockout = false, minutes = 0)
                Sample(key, level.label, houseW = v.loadW, pvW = v.pvPowerW, batteryW = v.netBatteryW, dashboardW = v.gatewayLoadW)
            }
        }
    }

    private fun no(text: String) = Verdict(false, text)

    /** Whether the logged readings prove the bench clue, with player-facing feedback either way. */
    fun verdict(case: CaseDef, s: MissionState): Verdict {
        val f = case.field ?: return no("This case has no field bench.")
        val xs = samples(case, s)
        return when (f.kind) {
            FieldKind.LOAD_TOGGLE -> loadVerdict(f, xs)
            FieldKind.TIME_SCRUB -> timeVerdict(xs)
            FieldKind.METER_COMPARE -> meterVerdict(xs)
        }
    }

    private fun <T> pairs(xs: List<T>): List<Pair<T, T>> = xs.indices.flatMap { i -> (i + 1 until xs.size).map { j -> xs[i] to xs[j] } }

    private fun changed(a: Sample, b: Sample): Set<String> = (a.paused.toSet() - b.paused.toSet()) + (b.paused.toSet() - a.paused.toSet())

    private fun loadVerdict(f: FieldDef, xs: List<Sample>): Verdict {
        if (xs.size < 2) return no("Log a reading, pause one appliance in the model, then log another. One reading has nothing to compare with.")
        val single = pairs(xs).filter { (a, b) -> changed(a, b).size == 1 }
        if (single.isEmpty()) return no("More than one appliance changed between your readings, so you can't tell which one made the difference. Change one at a time.")
        val flip = single.firstOrNull { (a, b) -> (a.batteryW < 0 && b.batteryW > 0) || (a.batteryW > 0 && b.batteryW < 0) }
        if (flip == null) {
            val (a, b) = single.maxBy { (a, b) -> abs(a.houseW - b.houseW) }
            val name = f.loads.first { it.id == changed(a, b).first() }.label.lowercase()
            val still = minOf(-a.batteryW, -b.batteryW).coerceAtLeast(0)
            return no(
                "Pausing the $name moved the house load by ${abs(a.houseW - b.houseW)} W, but the battery still supplies $still W. " +
                    "That load is not what drains it. Try another appliance.",
            )
        }
        val running = if (flip.first.batteryW < 0) flip.first else flip.second
        val paused = if (running === flip.first) flip.second else flip.first
        val name = f.loads.first { it.id == changed(running, paused).first() }.label.lowercase()
        return Verdict(
            true,
            "Recorded: with the $name running the house used ${running.houseW} W and the battery supplied ${-running.batteryW} W. " +
                "With only the $name paused in the model, the house used ${paused.houseW} W and the battery charged at ${paused.batteryW} W. " +
                "One appliance makes the difference.",
        )
    }

    private fun matches(a: Sample, b: Sample) = abs(a.lightWm2 - b.lightWm2) <= maxOf(a.lightWm2, b.lightWm2) * LIGHT_MATCH

    private fun timeVerdict(xs: List<Sample>): Verdict {
        if (xs.size < 2) return no("Log at least two times to compare. One sample cannot show a pattern.")
        val lows = xs.filter { it.low }
        val normals = xs.filter { !it.low }
        if (lows.isEmpty()) return no("None of your samples dips: each gives normal output for its light. Scrub the timeline to find when output drops.")
        if (normals.isEmpty()) return no("Every sample you logged dips. Log a normal time at matching light, so you can show the light is not the cause.")
        val matched = lows.flatMap { l -> normals.filter { matches(l, it) }.map { l to it } }
        if (matched.isEmpty()) return no("Your normal sample's light is too different from the dip's light to compare. Pick a normal time with matching light.")
        val recurring = lows.groupBy { it.time }.filterValues { r -> r.map { it.day }.distinct().size >= 2 }
        if (recurring.isEmpty()) return no("The dip shows on one day so far. Log the same time on another day to show it repeats.")
        val (time, hits) = recurring.entries.first()
        val (l, n) = matched.firstOrNull { it.first.time == time } ?: matched.first()
        return Verdict(
            true,
            "Recorded: at matching light the array gave ${n.pvW} W at ${n.time} (${n.lightWm2} W/m²) but only ${l.pvW} W at ${l.time} " +
                "(${l.lightWm2} W/m²), and the $time dip repeats on ${hits.map { it.day }.distinct().joinToString(" and ")}. Same light, less output, same time each day.",
        )
    }

    private fun meterVerdict(xs: List<Sample>): Verdict {
        if (xs.size < 2) return no("One pair of readings can't tell a fixed offset from a gap that grows with load. Log a second pair at a different load.")
        val lo = xs.minBy { it.houseW }
        val hi = xs.maxBy { it.houseW }
        if (hi.houseW - lo.houseW < LEVEL_STEP_W) return no("Those loads are too close together to tell. Log pairs at least 0.5 kW apart.")
        val offsets = xs.map { it.offsetW }
        if (offsets.all { abs(it) <= MATCH_W }) return no("Dashboard and meter agree at these loads. There is no offset to record.")
        if (offsets.max() - offsets.min() > MATCH_W) return no("The gap changes with load (${offsets.joinToString(" W, ")} W), so it is not one fixed offset.")
        val off = lo.offsetW
        return Verdict(
            true,
            "Recorded: the dashboard read ${if (off > 0) "+" else ""}$off W against the local meter at ${lo.houseW} W and at ${hi.houseW} W. " +
                "The same fixed offset at every load points to the feed's source sensor, not to the house.",
        )
    }

    /** A short tally for buttons and accessibility: what is logged and what is still needed. */
    fun progress(case: CaseDef, s: MissionState): String {
        val n = s.fieldSamples.size
        val logged = "$n reading${if (n == 1) "" else "s"} logged"
        return if (case.field?.clue?.let { it in s.fieldClues } == true) "Recorded · $logged" else logged
    }

    fun reduce(case: CaseDef, s: MissionState, intent: Intent): Step {
        fun reject(r: Reject, msg: String) = Step(s.copy(feedback = msg), Outcome.Rejected(r))
        fun ok(n: MissionState) = Step(n, Outcome.Accepted)
        val f = case.field ?: return reject(Reject.NOT_APPLICABLE, "This case has no field bench.")
        if (s.phase != Phase.INSPECT) return reject(Reject.WRONG_PHASE, "The field bench is open while inspecting.")
        return when (intent) {
            is Intent.FieldAdjust -> when (f.kind) {
                FieldKind.LOAD_TOGGLE -> {
                    val load = f.loads.firstOrNull { it.id == intent.id } ?: return reject(Reject.UNKNOWN_ID, "Unknown appliance.")
                    val now = setting(case, s)
                    val next = if (load.id in now) now - load.id else now + load.id
                    val v = sampleAt(case, key(case, next))!!
                    val verb = if (load.id in next) "paused" else "running again"
                    ok(s.copy(fieldSetting = next.sorted(), feedback = "Model: ${load.label.lowercase()} $verb. House ${v.houseW} W, battery ${flow(v.batteryW)}."))
                }
                FieldKind.TIME_SCRUB -> {
                    val slot = f.slots.firstOrNull { it.id == intent.id } ?: return reject(Reject.UNKNOWN_ID, "Unknown time.")
                    ok(s.copy(fieldSetting = listOf(slot.id), feedback = ""))
                }
                FieldKind.METER_COMPARE -> {
                    val level = f.levels.firstOrNull { it.id == intent.id } ?: return reject(Reject.UNKNOWN_ID, "Unknown load level.")
                    ok(s.copy(fieldSetting = listOf(level.id), feedback = ""))
                }
            }
            Intent.FieldLog -> {
                val k = key(case, setting(case, s))
                val v = sampleAt(case, k)!!
                if (k in s.fieldSamples) ok(s.copy(feedback = "Already logged: ${v.label}. Change the setting to log a new reading."))
                else ok(s.copy(fieldSamples = (s.fieldSamples + k).takeLast(MAX_SAMPLES), feedback = "Logged: ${v.label}."))
            }
            Intent.FieldClear -> ok(s.copy(fieldSamples = emptyList(), feedback = "Readings cleared. Recorded clues stay in your notebook."))
            Intent.FieldRecord -> {
                if (f.clue in Engine.cluesFound(case, s)) return ok(s.copy(feedback = "Already in your notebook."))
                val v = verdict(case, s)
                if (!v.ok) return reject(Reject.INCONCLUSIVE, v.text)
                ok(s.copy(fieldClues = s.fieldClues + f.clue, fieldRecord = v.text, feedback = v.text, hintText = if (f.clue == s.hintTarget) "" else s.hintText))
            }
            else -> reject(Reject.NOT_APPLICABLE, "Not a field bench action.")
        }
    }

    fun flow(w: Int): String = when {
        w > 0 -> "charging $w W"
        w < 0 -> "supplying ${-w} W"
        else -> "idle"
    }

    /**
     * One correct sequence of bench actions from a fresh setting. Pure; used by tests and content validation to prove each
     * authored bench can be completed. It is never offered to the player as a shortcut.
     */
    fun demo(case: CaseDef): List<Intent> {
        val f = case.field ?: return emptyList()
        return when (f.kind) {
            FieldKind.LOAD_TOGGLE -> {
                val base = sampleAt(case, "off:")!!
                val culprit = f.loads.first { l -> (sampleAt(case, "off:${l.id}")!!.batteryW > 0) != (base.batteryW > 0) }
                listOf(Intent.FieldLog, Intent.FieldAdjust(culprit.id), Intent.FieldLog, Intent.FieldRecord)
            }
            FieldKind.TIME_SCRUB -> {
                val all = f.slots.mapNotNull { sampleAt(case, it.id) }
                val lows = all.filter { it.low }.groupBy { it.time }.values.first { r -> r.map { it.day }.distinct().size >= 2 }.take(2)
                val normal = all.first { n -> !n.low && matches(lows.first(), n) }
                (lows + normal).flatMap { listOf(Intent.FieldAdjust(it.key), Intent.FieldLog) } + Intent.FieldRecord
            }
            FieldKind.METER_COMPARE -> {
                val lo = f.levels.minBy { it.loadW }
                val hi = f.levels.maxBy { it.loadW }
                listOf(Intent.FieldAdjust(lo.id), Intent.FieldLog, Intent.FieldAdjust(hi.id), Intent.FieldLog, Intent.FieldRecord)
            }
        }
    }
}

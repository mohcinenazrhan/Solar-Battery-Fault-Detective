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
    /** Scrub a clear day's output curve and compare output with the light at and below the inverter rating (C16). */
    CLIP_CURVE,
    /** Step through an outage and its recovery, comparing the house's local state with what the dashboard showed (C17). */
    RECOVERY_TIMELINE,
    /** Compare the dashboard's grid direction with the local meter at modelled operating points (C18). */
    FLOW_COMPARE,
    /** Drag an inspection frame over panel groups on the roof art and compare their output at the same ambient light (C02). */
    SHADE_FRAME,
    /** Vary simulated shade and battery charge path one at a time from the as-found baseline and compare what each changes (C12). */
    TRIAL_BENCH,
}

/**
 * One moment of a recovery timeline (C17): the house's local state then, and the newest dashboard sample at that moment
 * ([feedTime] is when that sample was taken; [feedGrid] is the grid state it recorded).
 */
@Serializable
data class FieldMoment(
    val id: String, val time: String, val label: String,
    val localGrid: Boolean, val inverter: String, val pvW: Int,
    val feedTime: String, val feedGrid: Boolean,
)

/** A modelled appliance that can be paused in the model. Loads not listed are the always-on remainder. */
@Serializable data class FieldLoad(val id: String, val label: String, val watts: Int)

/** One logged production sample on the day timeline. */
@Serializable data class FieldSlot(val id: String, val day: String, val time: String, val lightWm2: Int, val pvPowerW: Int)

/** A modelled house-load level for the meter comparison. */
@Serializable data class FieldLevel(val id: String, val label: String, val loadW: Int)

/**
 * A panel group on the roof (C02). [u0]..[u1] and [v0]..[v1] place it inside the array outline of the scene art (0..1
 * along and down the array). [shaded] groups share what the shaded part of the array makes; clear groups give their
 * full share for the light. Group outputs always add up to the case's inspected PV output.
 */
@Serializable
data class FieldZone(
    val id: String, val label: String, val panels: Int, val shaded: Boolean,
    val u0: Float, val u1: Float, val v0: Float = 0f, val v1: Float = 1f,
)

/**
 * One independent change a controlled-trials bench can make in the model (C12). [id] is "shade" (the shadow lifts) or
 * "path" (the battery link is restored); [offLabel] is the as-found state and [onLabel] the changed one.
 */
@Serializable data class FieldFactor(val id: String, val label: String, val offLabel: String, val onLabel: String)

/** One way to read a bench comparison; the clue is recorded only when the correct reading is chosen for a valid comparison. */
@Serializable data class FieldChoice(val id: String, val label: String, val correct: Boolean, val feedback: String)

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
    val moments: List<FieldMoment> = emptyList(),
    val zones: List<FieldZone> = emptyList(),
    val factors: List<FieldFactor> = emptyList(),
    /** When non-empty, a valid comparison must also be interpreted: the player picks one reading before the clue is recorded. */
    val interpretations: List<FieldChoice> = emptyList(),
    /** The neutral question asked with [interpretations]. */
    val question: String = "",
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
    /** C16: two at-rating samples must differ in light by at least this much to show output ignores the light. */
    const val CLIP_LIGHT_STEP = 60
    /** C17: a dashboard sample older than this while the house has changed state counts as stale. */
    private const val STALE_MIN = 15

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
        /** C16: array power the light could give, and whether output sits at the inverter rating. */
        val ratingW: Int = -1,
        val atRating: Boolean = false,
        /** C17: local grid state, inverter state and the dashboard sample shown at this moment. */
        val localGrid: Boolean = false,
        val inverter: String = "",
        val feedTime: String = "",
        val feedGrid: Boolean = false,
        val feedAgeMin: Int = 0,
        /** C18: signed grid flow (+ export, − import) at the local meter and on the dashboard. */
        val gridW: Int = 0,
        val dashGridW: Int = 0,
        /** C02: panels in the framed group and output per panel; the ambient light is the same for every group. */
        val panels: Int = 0,
        val perPanelW: Int = -1,
        /** C12: the factors changed from the as-found baseline in this trial (sorted ids). */
        val changed: List<String> = emptyList(),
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
            FieldKind.TIME_SCRUB, FieldKind.CLIP_CURVE -> listOf(s.fieldSetting.firstOrNull { id -> f.slots.any { it.id == id } } ?: defaultSlot(case).id)
            FieldKind.METER_COMPARE, FieldKind.FLOW_COMPARE -> listOf(s.fieldSetting.firstOrNull { id -> f.levels.any { it.id == id } } ?: f.levels.first().id)
            FieldKind.RECOVERY_TIMELINE -> listOf(s.fieldSetting.firstOrNull { id -> f.moments.any { it.id == id } } ?: f.moments.last().id)
            FieldKind.SHADE_FRAME -> listOf(s.fieldSetting.firstOrNull { id -> f.zones.any { it.id == id } } ?: f.zones.first().id)
            FieldKind.TRIAL_BENCH -> s.fieldSetting.filter { id -> f.factors.any { it.id == id } }.distinct().sorted()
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
        FieldKind.TRIAL_BENCH -> "trial:" + setting.sorted().joinToString(",")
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
            FieldKind.CLIP_CURVE -> {
                val slot = f.slots.firstOrNull { it.id == key } ?: return null
                val v = Sim.faulted(case)
                val avail = v.expectedPvW(slot.lightWm2)
                val r = sim.inverterRatingW
                Sample(
                    key, "${slot.day} ${slot.time}", pvW = slot.pvPowerW, lightWm2 = slot.lightWm2, expectedPvW = avail,
                    low = v.isLow(slot.lightWm2, slot.pvPowerW), day = slot.day, time = slot.time,
                    ratingW = r, atRating = r > 0 && slot.pvPowerW >= r && avail > r,
                )
            }
            FieldKind.RECOVERY_TIMELINE -> {
                val m = f.moments.firstOrNull { it.id == key } ?: return null
                Sample(
                    key, "${m.time} · ${m.label}", pvW = m.pvW, time = m.time, localGrid = m.localGrid, inverter = m.inverter,
                    feedTime = m.feedTime, feedGrid = m.feedGrid, feedAgeMin = (minutes(m.time) - minutes(m.feedTime)).coerceAtLeast(0),
                )
            }
            FieldKind.FLOW_COMPARE -> {
                val level = f.levels.firstOrNull { it.id == key } ?: return null
                val v = SimView(sim.copy(loadW = level.loadW), faultActive = true, lockout = false, minutes = 0)
                Sample(key, level.label, houseW = v.loadW, pvW = v.pvPowerW, batteryW = v.netBatteryW, gridW = v.netGridW, dashGridW = v.dashboardGridW)
            }
            FieldKind.SHADE_FRAME -> {
                val z = f.zones.firstOrNull { it.id == key } ?: return null
                val w = zoneW(case, z)
                Sample(key, z.label, pvW = w, lightWm2 = sim.irradianceWm2, panels = z.panels, perPanelW = Math.round(w.toFloat() / z.panels.coerceAtLeast(1)))
            }
            FieldKind.TRIAL_BENCH -> {
                if (!key.startsWith("trial:")) return null
                val on = key.removePrefix("trial:").split(',').filter { it.isNotBlank() }
                if (on.any { id -> f.factors.none { it.id == id } }) return null
                // Shade is cleared through the authored comparison sample; the path through the repaired fault. Same ambient light throughout.
                val v = SimView(sim, faultActive = "path" !in on, lockout = false, minutes = 0, after = "shade" in on)
                val avail = Sim.faulted(case).expectedPvW(v.lightWm2)
                val label = if (on.isEmpty()) "As found" else f.factors.filter { it.id in on }.joinToString(" + ") { it.onLabel } + if (on.size == 1) " only" else ""
                Sample(
                    key, label, houseW = v.loadW, pvW = v.pvPowerW, batteryW = v.netBatteryW, lightWm2 = v.lightWm2,
                    expectedPvW = avail, changed = on.sorted(),
                )
            }
        }
    }

    /**
     * C02 model: clear groups give their full share of what this light normally gives; the shaded groups share the rest
     * of the inspected output by panel count. The ambient light is the inspected sample's for every group.
     */
    fun zoneW(case: CaseDef, z: FieldZone): Int {
        val zones = case.field?.zones.orEmpty()
        val total = zones.sumOf { it.panels }.coerceAtLeast(1)
        val full = Sim.faulted(case).expectedPvW(case.sim.irradianceWm2).toDouble() / total
        if (!z.shaded) return Math.round(full * z.panels).toInt()
        val clearW = zones.filter { !it.shaded }.sumOf { Math.round(full * it.panels).toInt() }
        val shadedPanels = zones.filter { it.shaded }.sumOf { it.panels }.coerceAtLeast(1)
        return Math.round((case.sim.pvPowerW - clearW).coerceAtLeast(0).toDouble() * z.panels / shadedPanels).toInt()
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
            FieldKind.CLIP_CURVE -> clipVerdict(xs)
            FieldKind.RECOVERY_TIMELINE -> timelineVerdict(xs)
            FieldKind.FLOW_COMPARE -> flowVerdict(xs)
            FieldKind.SHADE_FRAME -> frameVerdict(xs)
            FieldKind.TRIAL_BENCH -> trialVerdict(xs)
        }
    }

    /** C12: the model's spare solar for a trial reading (solar the house is not using). */
    fun spareW(x: Sample): Int = (x.pvW - x.houseW).coerceAtLeast(0)

    private fun trialVerdict(xs: List<Sample>): Verdict {
        val base = xs.firstOrNull { it.changed.isEmpty() }
            ?: return no("Log the as-found setting first. Without a baseline there is nothing to compare a change with.")
        val shade = xs.firstOrNull { it.changed == listOf("shade") }
        val path = xs.firstOrNull { it.changed == listOf("path") }
        if (shade == null && path == null) return no(
            if (xs.any { it.changed.size > 1 }) "A reading with both changes together can't show which change did what. Go back to as found and change one thing at a time."
            else "Change one thing from the baseline and log it, then do the same with the other.",
        )
        if (shade == null) return no("You have tried one change on its own. Log the other change on its own too, from the as-found setting.")
        if (path == null) return no("You have tried one change on its own. Log the other change on its own too, from the as-found setting.")
        return Verdict(
            true,
            "Recorded: as found, solar ${base.pvW} W and battery ${flow(base.batteryW)} with ${spareW(base)} W spare. With only the shade cleared, solar was " +
                "${shade.pvW} W and the battery ${flow(shade.batteryW)} with ${spareW(shade)} W spare. With only the battery path restored, solar was ${path.pvW} W " +
                "and the battery ${flow(path.batteryW)}. Each change moved a different reading, in the same ${base.lightWm2} W/m² light.",
        )
    }

    /** C02: per-panel outputs this far apart in the same ambient light are a real difference, not noise. */
    private const val FRAME_GAP = 0.5

    private fun frameVerdict(xs: List<Sample>): Verdict {
        if (xs.size < 2) return no("Log a second panel group. One reading has nothing to compare with.")
        val hi = xs.maxBy { it.perPanelW }; val lo = xs.minBy { it.perPanelW }
        if (lo.perPanelW >= hi.perPanelW * FRAME_GAP)
            return no("These groups give about the same output per panel in the same light. Frame another part of the array and compare again.")
        return Verdict(
            true,
            "Recorded: in the same ${hi.lightWm2} W/m² ambient light, the ${hi.label.lowercase()} gave ${hi.perPanelW} W per panel but the " +
                "${lo.label.lowercase()} gave only ${lo.perPanelW} W per panel. The light at the sensor is the same, so part of the array " +
                "is getting less light than the rest: shade on part of the array.",
        )
    }

    /** "08:05" as minutes since midnight. */
    fun minutes(hhmm: String): Int = hhmm.split(':').let { (it.getOrNull(0)?.toIntOrNull() ?: 0) * 60 + (it.getOrNull(1)?.toIntOrNull() ?: 0) }

    private fun clipVerdict(xs: List<Sample>): Verdict {
        if (xs.size < 2) return no("Log at least two times on the curve. One sample can't show whether output follows the light.")
        val capped = xs.filter { it.atRating }.sortedBy { it.lightWm2 }
        val below = xs.filter { !it.atRating && !it.low && it.ratingW > 0 && it.pvW < it.ratingW }
        if (capped.isEmpty()) return no("Your readings don't include the strongest light of the day yet. Log times across the middle of the day too.")
        if (capped.size < 2 || capped.last().lightWm2 - capped.first().lightWm2 < CLIP_LIGHT_STEP)
            return no("Your strong-light readings have nearly the same light. Log strong-light times at least $CLIP_LIGHT_STEP W/m² apart, so a change in light could show in the output.")
        if (below.isEmpty()) return no("All your readings come from the strongest part of the day. Log a time with weaker light too, to compare against.")
        val lo = capped.first(); val hi = capped.last(); val t = below.maxBy { it.pvW }
        return Verdict(
            true,
            "Recorded: at ${lo.time} (${lo.lightWm2} W/m²) and ${hi.time} (${hi.lightWm2} W/m²) output held at exactly ${lo.pvW} W, while the light " +
                "could give about ${lo.expectedPvW} W and ${hi.expectedPvW} W. At ${t.time}, below the limit, output followed the light: ${t.pvW} W at ${t.lightWm2} W/m². " +
                "A flat top at the inverter rating while the light changes is clipping, not a loss.",
        )
    }

    private fun timelineVerdict(xs: List<Sample>): Verdict {
        if (xs.size < 2) return no("Log at least two moments. One moment can't show when the dashboard stopped following the house.")
        val during = xs.filter { !it.localGrid && !it.feedGrid }
        val after = xs.filter { it.localGrid && !it.feedGrid && it.feedAgeMin > STALE_MIN }
        if (after.isEmpty()) return no(
            if (during.isNotEmpty()) "During the outage the house and the dashboard agree: both say the grid is off. Log a moment after the utility returned."
            else "At these moments the dashboard matches the house. Log a moment during the outage and one after the utility returned.",
        )
        if (during.isEmpty()) return no("After the restore the dashboard still says offline. Log a moment during the outage too, to see when its last sample was taken.")
        val d = during.first(); val a = after.maxBy { it.feedAgeMin }
        return Verdict(
            true,
            "Recorded: at ${d.time} the grid was off and the dashboard agreed. At ${a.time} the local grid was back and the inverter read ${a.inverter}, " +
                "yet the dashboard still showed its ${a.feedTime} sample, ${SimView.age(a.feedAgeMin)} old, saying offline. Power came back; the data stopped at ${a.feedTime}.",
        )
    }

    private fun flowVerdict(xs: List<Sample>): Verdict {
        if (xs.size < 2) return no("Log a second operating point. One pair can't tell a swapped sign from a fixed offset or an old sample.")
        val exp = xs.filter { it.gridW > MATCH_W }
        val imp = xs.filter { it.gridW < -MATCH_W }
        if (exp.isEmpty() || imp.isEmpty()) return no(
            "At every point you logged the house flows the same way (${if (imp.isEmpty()) "exporting" else "importing"}). " +
                "Log one point where it exports and one where it imports: a swapped sign only shows when the direction changes.",
        )
        if (xs.all { abs(it.dashGridW - it.gridW) <= MATCH_W }) return no("Dashboard and meter agree on direction at these points. There is nothing to record.")
        val e = exp.maxBy { it.gridW }; val i = imp.minBy { it.gridW }
        if (abs(e.dashGridW + e.gridW) > MATCH_W || abs(i.dashGridW + i.gridW) > MATCH_W)
            return no("The dashboard doesn't simply mirror the meter at these points. Compare an export point and an import point again.")
        val gapE = e.dashGridW - e.gridW; val gapI = i.dashGridW - i.gridW
        return Verdict(
            true,
            "Recorded: the local meter was ${SimView.flowText(e.gridW)} and the dashboard said ${SimView.flowText(e.dashGridW)}; then the meter was " +
                "${SimView.flowText(i.gridW)} and the dashboard said ${SimView.flowText(i.dashGridW)}. Same size, opposite direction at both points. " +
                "The gap moved from ${if (gapE > 0) "+" else ""}$gapE W to ${if (gapI > 0) "+" else ""}$gapI W, so it is not a fixed offset, and the dashboard followed the house, so it is not an old sample.",
        )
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
                FieldKind.METER_COMPARE, FieldKind.FLOW_COMPARE -> {
                    val level = f.levels.firstOrNull { it.id == intent.id } ?: return reject(Reject.UNKNOWN_ID, "Unknown load level.")
                    ok(s.copy(fieldSetting = listOf(level.id), feedback = ""))
                }
                FieldKind.CLIP_CURVE -> {
                    val slot = f.slots.firstOrNull { it.id == intent.id } ?: return reject(Reject.UNKNOWN_ID, "Unknown time.")
                    ok(s.copy(fieldSetting = listOf(slot.id), feedback = ""))
                }
                FieldKind.RECOVERY_TIMELINE -> {
                    val m = f.moments.firstOrNull { it.id == intent.id } ?: return reject(Reject.UNKNOWN_ID, "Unknown moment.")
                    ok(s.copy(fieldSetting = listOf(m.id), feedback = ""))
                }
                FieldKind.SHADE_FRAME -> {
                    val z = f.zones.firstOrNull { it.id == intent.id } ?: return reject(Reject.UNKNOWN_ID, "Unknown panel group.")
                    ok(s.copy(fieldSetting = listOf(z.id), feedback = ""))
                }
                FieldKind.TRIAL_BENCH -> {
                    val fac = f.factors.firstOrNull { it.id == intent.id } ?: return reject(Reject.UNKNOWN_ID, "Unknown change.")
                    val now = setting(case, s)
                    val next = (if (fac.id in now) now - fac.id else now + fac.id).sorted()
                    val v = sampleAt(case, key(case, next))!!
                    val state = if (fac.id in next) fac.onLabel else fac.offLabel
                    ok(s.copy(fieldSetting = next, feedback = "Model: ${fac.label.lowercase()} ${state.lowercase()}. Solar ${v.pvW} W, battery ${flow(v.batteryW)}."))
                }
            }
            Intent.FieldLog -> {
                val k = key(case, setting(case, s))
                val v = sampleAt(case, k)!!
                if (k in s.fieldSamples) ok(s.copy(feedback = "Already logged: ${v.label}. Change the setting to log a new reading."))
                // A changed set of readings needs a fresh check before it can be interpreted.
                else ok(s.copy(fieldSamples = (s.fieldSamples + k).takeLast(MAX_SAMPLES), fieldAsk = false, feedback = "Logged: ${v.label}."))
            }
            Intent.FieldClear -> ok(s.copy(fieldSamples = emptyList(), fieldAsk = false, feedback = "Readings cleared. Recorded clues stay in your notebook."))
            Intent.FieldRecord -> {
                if (f.clue in Engine.cluesFound(case, s)) return ok(s.copy(feedback = "Already in your notebook."))
                val v = verdict(case, s)
                if (!v.ok) return reject(Reject.INCONCLUSIVE, v.text)
                // The comparison is valid; benches with interpretations ask what it shows before anything is recorded.
                if (f.interpretations.isNotEmpty()) return ok(s.copy(fieldAsk = true, feedback = f.question.ifBlank { "What do your readings show?" }))
                record(case, f, s, v)
            }
            is Intent.FieldInterpret -> {
                if (f.interpretations.isEmpty()) return reject(Reject.NOT_APPLICABLE, "This bench records without a reading choice.")
                if (f.clue in Engine.cluesFound(case, s)) return ok(s.copy(fieldAsk = false, feedback = "Already in your notebook."))
                val choice = f.interpretations.firstOrNull { it.id == intent.id } ?: return reject(Reject.UNKNOWN_ID, "Unknown reading.")
                // Interpreting needs a valid comparison first, re-checked against the readings now logged.
                val v = verdict(case, s)
                if (!s.fieldAsk || !v.ok) return reject(Reject.INCONCLUSIVE, if (v.ok) "Tap Record comparison first." else v.text)
                if (!choice.correct) {
                    val tried = if (choice.id in s.fieldWrong) s.fieldWrong else s.fieldWrong + choice.id
                    return Step(s.copy(fieldWrong = tried, feedback = "${Engine.render(case, choice.feedback)} Look at your readings again and choose another answer."), Outcome.Rejected(Reject.MISREAD))
                }
                record(case, f, s.copy(fieldAsk = false), v)
            }
            else -> reject(Reject.NOT_APPLICABLE, "Not a field bench action.")
        }
    }

    private fun record(case: CaseDef, f: FieldDef, s: MissionState, v: Verdict): Step = Step(
        s.copy(fieldClues = s.fieldClues + f.clue, fieldRecord = v.text, feedback = v.text, hintText = if (f.clue == s.hintTarget) "" else s.hintText),
        Outcome.Accepted,
    )

    /** The interpretation the bench accepts, or null when the bench records without one. */
    fun answer(case: CaseDef): FieldChoice? = case.field?.interpretations?.firstOrNull { it.correct }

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
        return compare(case, f) + listOfNotNull(answer(case)?.let { Intent.FieldInterpret(it.id) })
    }

    private fun compare(case: CaseDef, f: FieldDef): List<Intent> {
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
            FieldKind.CLIP_CURVE -> {
                val all = f.slots.mapNotNull { sampleAt(case, it.id) }
                val capped = all.filter { it.atRating }
                val pick = listOf(capped.minBy { it.lightWm2 }, capped.maxBy { it.lightWm2 }, all.first { !it.atRating && !it.low })
                pick.flatMap { listOf(Intent.FieldAdjust(it.key), Intent.FieldLog) } + Intent.FieldRecord
            }
            FieldKind.RECOVERY_TIMELINE -> {
                val all = f.moments.mapNotNull { sampleAt(case, it.id) }
                val pick = listOf(all.first { !it.localGrid && !it.feedGrid }, all.last { it.localGrid && !it.feedGrid })
                pick.flatMap { listOf(Intent.FieldAdjust(it.key), Intent.FieldLog) } + Intent.FieldRecord
            }
            FieldKind.FLOW_COMPARE -> {
                val all = f.levels.mapNotNull { sampleAt(case, it.id) }
                val pick = listOf(all.maxBy { it.gridW }, all.minBy { it.gridW })
                pick.flatMap { listOf(Intent.FieldAdjust(it.key), Intent.FieldLog) } + Intent.FieldRecord
            }
            FieldKind.TRIAL_BENCH -> {
                val ids = f.factors.map { it.id }
                listOf(Intent.FieldLog) + ids.flatMap { listOf(Intent.FieldAdjust(it), Intent.FieldLog, Intent.FieldAdjust(it)) } + Intent.FieldRecord
            }
            FieldKind.SHADE_FRAME -> {
                val all = f.zones.mapNotNull { sampleAt(case, it.id) }
                listOf(all.maxBy { it.perPanelW }, all.minBy { it.perPanelW }).flatMap { listOf(Intent.FieldAdjust(it.key), Intent.FieldLog) } + Intent.FieldRecord
            }
        }
    }
}

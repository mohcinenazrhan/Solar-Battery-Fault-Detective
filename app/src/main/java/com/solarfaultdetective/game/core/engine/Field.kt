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
    /** Drag a sun across the day and compare a dark sample with a daylight one: solar output follows the light, the system is healthy (C01). */
    DAYLIGHT_DIAL,
    /** Trace the branches of a symbolic block diagram: the controller grants charge, yet one branch is open (C03 Callout A). */
    PATH_TRACE,
    /** Step through charge requests and controller responses and pair a refused request with its logged hold while the path is closed (C03 Callout B). */
    REQUEST_STEPS,
    /** Step the modelled house demand through reference levels and compare the live local meter with a dashboard sample that never moves (C04). */
    REFERENCE_LOAD,
    /** Sort sourced evidence cards into Commissioned and Loaded now slots, then observe export at fixed modelled conditions (C05). */
    PROFILE_MAT,
    /** Scrub a recorded morning of battery temperature, outdoor air, charge permission and charge power; log a blocked and a charging sample (C07). */
    TEMP_LOG,
    /** Move a cursor along a charge-vs-level recorder trace and capture two levels into slots A and B at the same spare solar (C08). */
    CHARGE_TRACE,
    /** Place a virtual probe on the utility feed and the inverter response in two stored conditions (interrupted as found, utility-present reference) at the same light and load (C06). */
    GRID_PROBE,
    /** Set both ends of a range over a step-load chart and read the energy used in it against the battery's fall (C13). */
    ENERGY_LEDGER,
    /** Place time-stamped evidence entries in before / during / after slots, in order, and contrast the closeout claim with the readings (C14). */
    CHRONOLOGY,
    /** Turn a controller analyzer's mode selector through stored history and two matched warm states: the incident as found and a normal reference (C15). */
    CONTROLLER_ANALYZER,
    /** Scrub logged days and compare the inverter's two inputs at clearly different light (C19). */
    INPUT_COMPARE,
    /** Scrub a sunny day's log of light, output and the inverter's AC voltage, and compare a dropout with a running time at matching light (C20). */
    VOLTAGE_TRACE,
    /** Scrub logged mornings of light, output, weather and the inverter's start-up insulation reading, and compare a missed start with a start at matching light (C21). */
    START_LOG,
}

/** A slot on the C14 chronology board. [phase] is the heading it sits under (several beats may share one); beats run in time order. */
@Serializable data class FieldBeat(val id: String, val phase: String, val label: String)

/**
 * A sourced evidence entry for the chronology board (C14). [time] is authored text and shown exactly. [beat] is the slot the entry
 * belongs in; blank means it is a claim or opinion that can never take a place in the timeline ([reject] says why). [link] names the
 * entry this one responds to, which must sit directly before it. [claim] marks the written claim the readings are set against
 * (the visit closeout). [text] and [source] may hold simulation tokens.
 */
@Serializable
data class FieldEvent(
    val id: String, val time: String, val source: String, val title: String, val text: String,
    val beat: String = "", val link: String = "", val reject: String = "", val claim: Boolean = false,
)

/**
 * One position of the C15 analyzer's mode selector. A [source] of [Field.MODE_HISTORY] is a stored controller-log entry: only the
 * authored [time], [batteryC], [event], [reason] and [detail] exist, and no charge or solar figure is ever shown for it. Other
 * sources ([Field.COND_FOUND], [Field.COND_REFERENCE]) read the model, so their values come from [SimView].
 */
@Serializable
data class FieldMode(
    val id: String, val label: String, val note: String, val source: String,
    val time: String = "", val batteryC: Int = 0, val event: String = "", val reason: String = "", val detail: String = "",
    /** Model positions only: the charge limit the battery's screen offers, the last one the inverter received, and when (-1 = not shown). */
    val bmsLimitA: Int = -1, val invLimitA: Int = -1, val invLimitNote: String = "", val invLimitFresh: Boolean = false,
)

/**
 * One stored simulator condition of a grid station (C06). [id] is [Field.COND_FOUND] (the house as inspected, from the
 * model's inspected state) or [Field.COND_REFERENCE] (a stored utility-present comparison run, from its comparison state).
 */
@Serializable data class FieldCondition(val id: String, val label: String, val note: String)

/** One step of the evening ledger (C13): the house drew [watts] from [start] to [end] (clock text). */
@Serializable data class FieldInterval(val start: String, val end: String, val watts: Int)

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

/**
 * One logged production sample on the day timeline. [stringW] optionally splits [pvPowerW] across the inverter's string
 * inputs, in the order of [FieldDef.stringLabels] (C10: upper and lower string); the parts add up to [pvPowerW].
 */
@Serializable
data class FieldSlot(
    val id: String, val day: String, val time: String, val lightWm2: Int, val pvPowerW: Int,
    val stringW: List<Int> = emptyList(),
    /** C20: the inverter's AC voltage (10-minute average at its terminals) and the supply at the meter, logged at this time. */
    val inverterV: Int = 0,
    val meterV: Int = 0,
    /** C20: at a dropout, the output in the last average before the inverter stopped (the voltages above belong to it). */
    val preTripW: Int = 0,
    /** C21: the weather noted that morning and the inverter's last start-up insulation reading (kΩ). */
    val weather: String = "",
    val isoKohm: Int = 0,
)

/** A modelled house-load level for the meter comparison. */
@Serializable data class FieldLevel(val id: String, val label: String, val loadW: Int)

/**
 * A panel group on the roof (C02). [u0]..[u1] and [v0]..[v1] place it inside the array outline of the scene art (0..1
 * along and down the array). [shaded] describes visible tree cover. Zones with the same named [input] share
 * one inverter reading.
 */
@Serializable
data class FieldZone(
    val id: String, val label: String, val panels: Int, val shaded: Boolean,
    val u0: Float, val u1: Float, val v0: Float = 0f, val v1: Float = 1f,
    val input: String = "",
)

/**
 * One independent change a controlled-trials bench can make in the model (C12). [id] is "shade" (the shadow lifts) or
 * "path" (the battery link is restored); [offLabel] is the as-found state and [onLabel] the changed one.
 */
@Serializable data class FieldFactor(val id: String, val label: String, val offLabel: String, val onLabel: String)

/** A branch or signal of the symbolic block diagram a path trace can highlight (C03A). [id] is one of pv, permit, house, grid, battery. */
@Serializable data class FieldLink(val id: String, val label: String)

/** One charge request the battery controller was sent, and what it answered (C03B). Whether the path was closed comes from the model. */
@Serializable data class FieldRequest(val id: String, val time: String, val watts: Int, val granted: Boolean, val response: String)

/** One controller log line (C03B). [requestId] names the request a hold entry answers; blank for unrelated lines. */
@Serializable data class FieldLogLine(val id: String, val time: String, val code: String, val text: String, val hold: Boolean, val requestId: String = "")

/** What an evidence card on the profile mat states. Only one card per case states each profile; the rest are context. */
@Serializable
enum class FieldCardRole { COMMISSIONED, LOADED, OTHER }

/**
 * A sourced evidence card for the profile mat (C05). A [FieldCardRole.COMMISSIONED] or [FieldCardRole.LOADED] card shows the
 * case's own profile text for that role ([SimParams.profileCommissioned] / [SimParams.profileLoaded]); nothing is parsed out of
 * free text. [text] and [source] may hold simulation tokens. [reject] explains why a context card does not belong in a slot.
 */
@Serializable
data class FieldCard(
    val id: String, val source: String, val title: String, val text: String,
    val role: FieldCardRole = FieldCardRole.OTHER, val reject: String = "",
)

/**
 * One recorded sample of the cold-morning log (C07): the battery's own temperature and the outdoor air, both in °C. Charge
 * permission and charge power are never authored here: they are computed from these temperatures through [SimView].
 */
@Serializable data class FieldTemp(val id: String, val time: String, val batteryC: Int, val ambientC: Int)

/** One level on the charge recorder's trace (C08), as a battery state of charge in percent. Charge power is computed through [SimView]. */
@Serializable data class FieldPoint(val id: String, val socPercent: Double)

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
    /** Names of the string inputs a [FieldSlot.stringW] split refers to, e.g. "Upper string", "Lower string". */
    val stringLabels: List<String> = emptyList(),
    val levels: List<FieldLevel> = emptyList(),
    val moments: List<FieldMoment> = emptyList(),
    val zones: List<FieldZone> = emptyList(),
    val factors: List<FieldFactor> = emptyList(),
    val links: List<FieldLink> = emptyList(),
    val requests: List<FieldRequest> = emptyList(),
    val logLines: List<FieldLogLine> = emptyList(),
    val cards: List<FieldCard> = emptyList(),
    val temps: List<FieldTemp> = emptyList(),
    val points: List<FieldPoint> = emptyList(),
    /** C06: the two stored conditions compared. The ports probed are [links] (ids [Field.PORT_FEED] and [Field.PORT_INVERTER]). */
    val conditions: List<FieldCondition> = emptyList(),
    /** C13: the evening's load steps, in order and contiguous. The model's inspected state ends the last one. */
    val intervals: List<FieldInterval> = emptyList(),
    /** C13: minutes between the places a range end can sit. */
    val stepMin: Int = 30,
    /** C14: the board's slots in time order, and the evidence entries (timeline events and claims) that can be placed on them. */
    val beats: List<FieldBeat> = emptyList(),
    val events: List<FieldEvent> = emptyList(),
    /** C15: the selector positions in dial order: stored history, the incident as found and the same-temperature reference. */
    val modes: List<FieldMode> = emptyList(),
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
    private const val RATIO_MATCH_PERCENT = 3
    /** C16: two at-rating samples must differ in light by at least this much to show output ignores the light. */
    const val CLIP_LIGHT_STEP = 60
    /** C19: two readings must differ in light by at least this much to show which input follows the light. */
    const val INPUT_LIGHT_STEP = 200
    /** C21: from this light a healthy inverter has started for the morning; below it waiting is normal. */
    const val START_WM2 = 100
    /** C21: the weather note for a dry morning. */
    const val DRY = "Dry"
    /** C20: a running time this many minutes after a stop has a 10-minute window clear of the stop and its reconnect. */
    const val AVG_CLEAR_MIN = 15
    /** C21: weather notes that count as damp for a missed start. */
    val DAMP = setOf("Heavy dew", "Fog", "Rain", "Drizzle")
    /** C20: a running reading's meter-to-inverter gap must be at least this much smaller than the dropout's to show the gap grows with output. */
    const val VOLT_GAP_STEP = 2
    /** C01: a sample at or below this light is dark; at or above [DAY_WM2] it is real daylight. Dawn and dusk count as neither. */
    const val DARK_WM2 = 10
    const val DAY_WM2 = 300
    /** C17: a dashboard sample older than this while the house has changed state counts as stale. */
    private const val STALE_MIN = 15
    /** C05 mat: the two drop targets, the tray they return to, and the setting token for "export observed for this pair". */
    const val SLOT_COMMISSIONED = "commissioned"
    const val SLOT_LOADED = "loaded"
    const val TRAY = "tray"
    const val EXPORT = "export"
    /** C08 recorder: the two capture slots (slots reuse [TRAY] to be emptied). */
    const val SLOT_A = "slotA"
    const val SLOT_B = "slotB"
    /** C06 grid station: the two stored conditions and the two ports the probe sits on. */
    const val COND_FOUND = "found"
    const val COND_REFERENCE = "reference"
    const val PORT_FEED = "feed"
    const val PORT_INVERTER = "inverter"
    /** C13 ledger: range-end intent prefixes ("s:t1845" sets the start, "e:t2215" the end), and how close the ledger must be to the battery's fall. */
    const val START = "s:"
    const val END = "e:"
    private const val RECONCILE_WH = 50
    /** C14 board: a placed entry moves one slot with "earlier:ID" / "later:ID" (FieldAdjust). */
    const val EARLIER = "earlier:"
    const val LATER = "later:"
    /** C15 analyzer: the selector's stored history positions, its source for history entries, and the turn-one-detent controls. */
    const val MODE_COLD = "cold"
    const val MODE_CLEAR = "clear"
    const val MODE_HISTORY = "history"
    const val PREV = "prev"
    const val NEXT = "next"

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
        /** C10/C19: output of each string input at this time, in the order of [FieldDef.stringLabels]; empty when not split. */
        val stringW: List<Int> = emptyList(),
        /** C20: the inverter's AC voltage and its trip limit. C21: the weather, insulation reading and start limit. */
        val inverterV: Int = 0,
        val meterV: Int = 0,
        val preTripW: Int = 0,
        /** C21: below the start light, where waiting is normal and no output is expected. */
        val belowStart: Boolean = false,
        val tripV: Int = 0,
        val weather: String = "",
        val isoKohm: Int = 0,
        val isoLimit: Int = 0,
        /** C02: panels in the framed group and output per panel; the ambient light is the same for every group. */
        val panels: Int = 0,
        val perPanelW: Int = -1,
        /** C12: the factors changed from the as-found baseline in this trial (sorted ids). */
        val changed: List<String> = emptyList(),
        /** C03A: the traced branch, what it reads, the power on it (-1 for a signal) and whether it is carrying / granting. */
        val link: String = "",
        val linkState: String = "",
        val linkW: Int = -1,
        val linkOk: Boolean = true,
        /** C03B: the request answered, the log line paired with it (blank when none chosen) and how the pair lines up. */
        val response: String = "",
        val granted: Boolean = false,
        val requestW: Int = -1,
        val logId: String = "",
        val logTime: String = "",
        val logCode: String = "",
        val holdLogged: Boolean = false,
        val matched: Boolean = false,
        val pathClosed: Boolean = true,
        /** C05: card ids in the Commissioned and Loaded now slots (blank = empty), the profile text each card states, whether the pair is right, and the export observed for it. */
        val commissionedCard: String = "",
        val loadedCard: String = "",
        val commissionedProfile: String = "",
        val loadedProfile: String = "",
        val cardsOk: Boolean = false,
        val exportObserved: Boolean = false,
        val surplusW: Int = -1,
        val exportW: Int = -1,
        val heldW: Int = -1,
        /** C07: battery and outdoor temperature (°C), the model's charge minimum, whether charge permission is active, the charge stage and the logged event. */
        val battC: Int = 0,
        val ambC: Int = 0,
        val limitC: Int = 0,
        val permitted: Boolean = false,
        val stage: String = "",
        val event: String = "",
        /** C08: the level (%) of a single trace reading, the level where the model starts limiting charge, and the two captured levels with the charge each took. */
        val soc: Double = -1.0,
        val taperStart: Double = -1.0,
        val aPoint: String = "",
        val bPoint: String = "",
        val aSoc: Double = -1.0,
        val bSoc: Double = -1.0,
        val aW: Int = -1,
        val bW: Int = -1,
        /** C06: the stored condition and port read, and the array voltage (light available is [lightWm2]; solar delivered is [pvW]). The utility is [localGrid]; the inverter's state is [inverter]. */
        val cond: String = "",
        val port: String = "",
        val arrayV: Int = -1,
        /** C13: the window's ends, its energy (Wh), the whole ledger's energy and the battery's fall (Wh), the level at each end, and how the window splits over the load steps. */
        val fromTime: String = "",
        val toTime: String = "",
        val energyWh: Int = -1,
        val ledgerWh: Int = -1,
        val fallWh: Int = -1,
        val startPct: Double = -1.0,
        val endPct: Double = -1.0,
        val fullWindow: Boolean = false,
        val reconciled: Boolean = false,
        val parts: List<Part> = emptyList(),
        /** C14: the event id on each board slot (blank = empty); [matched] is true when every slot holds its own entry. */
        val placed: List<String> = emptyList(),
        /** C15: the selector position, its kind (history, found or reference), whether power figures exist for it (never for history), and the reason the controller gives. */
        val mode: String = "",
        val source: String = "",
        val recorded: Boolean = true,
        val reason: String = "",
    ) {
        val offsetW: Int get() = if (dashboardW >= 0) dashboardW - houseW else 0
        /** Dashboard reading as a percentage of the local meter (meter compare); 100 when they agree or nothing is read. */
        val ratioPercent: Int get() = if (dashboardW >= 0 && houseW > 0) Math.round(dashboardW * 100.0 / houseW).toInt() else 100
        /** 0..1 share of output lost to shade at this light (time bench). */
        val shade: Float get() = if (expectedPvW > 0) (1f - pvW.toFloat() / expectedPvW).coerceIn(0f, 1f) else 0f
    }

    /** [pair] names the readings an accepted comparison rests on, shown with the reading question when more were logged. */
    data class Verdict(val ok: Boolean, val text: String, val pair: String = "")

    /** One load step's share of a ledger window: [watts] for [minutes] between [from] and [to] is [wh] watt-hours. */
    data class Part(val from: String, val to: String, val minutes: Int, val watts: Int, val wh: Int)

    /** A place a ledger range end can sit: [id] "t1845", its minute count and clock text. */
    data class Tick(val id: String, val min: Int, val time: String)

    /** The places a range end can sit, from the first step's start to the last step's end, [FieldDef.stepMin] apart. */
    fun ticks(f: FieldDef): List<Tick> {
        if (f.intervals.isEmpty() || f.stepMin <= 0) return emptyList()
        val a = minutes(f.intervals.first().start); val b = minutes(f.intervals.last().end)
        return (a..b step f.stepMin).map { m -> clock(m).let { Tick("t" + it.replace(":", ""), m, it) } }
    }

    /** Watt-hours for [watts] over [min] minutes. */
    private fun wh(watts: Int, min: Int) = Math.round(watts * min / 60.0).toInt()

    /** How the window [fromMin]..[toMin] splits over the ledger's load steps; steps the window does not touch are left out. */
    fun ledgerParts(f: FieldDef, fromMin: Int, toMin: Int): List<Part> = f.intervals.mapNotNull { i ->
        val a = maxOf(minutes(i.start), fromMin); val b = minOf(minutes(i.end), toMin)
        if (b > a) Part(clock(a), clock(b), b - a, i.watts, wh(i.watts, b - a)) else null
    }

    /** Energy of the whole ledger in Wh. */
    fun ledgerWh(f: FieldDef): Int = f.intervals.sumOf { wh(it.watts, minutes(it.end) - minutes(it.start)) }

    /** How far the battery fell over the ledger, in Wh, from the model's inspected level to full. */
    /** Energy the battery gives up to deliver [houseWh] to the house, conversion losses included. */
    fun drawnWh(houseWh: Int): Int = Math.round(houseWh / SimView.DISCHARGE_EFF).toInt()

    fun fallWh(case: CaseDef): Int = Math.round((100.0 - case.sim.socPercent) / 100.0 * case.sim.batteryCapacityWh).toInt()

    /** Text helpers for the ledger: "1.65 kWh", "1.1 kW" (trailing zeros trimmed) and "1.5 h". */
    fun kwhText(wh: Int) = "%.2f kWh".format(java.util.Locale.US, wh / 1000.0)
    fun kwText(w: Int) = trimmed("%.2f".format(java.util.Locale.US, w / 1000.0)) + " kW"
    fun hoursText(min: Int) = trimmed("%.2f".format(java.util.Locale.US, min / 60.0)) + " h"
    private fun trimmed(s: String) = if ('.' in s) s.trimEnd('0').trimEnd('.') else s

    /** True when the case has a bench and this run must earn the bench clue on the bench. */
    fun gated(case: CaseDef, s: MissionState): Boolean = case.field != null && s.fieldGated

    /** The setting on screen, with defaults: everything running / the slot "now" / the first load level. */
    fun setting(case: CaseDef, s: MissionState): List<String> {
        val f = case.field ?: return emptyList()
        return when (f.kind) {
            FieldKind.LOAD_TOGGLE -> s.fieldSetting.filter { id -> f.loads.any { it.id == id } }.sorted()
            FieldKind.TIME_SCRUB, FieldKind.CLIP_CURVE, FieldKind.DAYLIGHT_DIAL,
            FieldKind.INPUT_COMPARE, FieldKind.VOLTAGE_TRACE, FieldKind.START_LOG -> listOf(s.fieldSetting.firstOrNull { id -> f.slots.any { it.id == id } } ?: defaultSlot(case).id)
            FieldKind.METER_COMPARE, FieldKind.FLOW_COMPARE -> listOf(s.fieldSetting.firstOrNull { id -> f.levels.any { it.id == id } } ?: f.levels.first().id)
            FieldKind.REFERENCE_LOAD -> listOf(s.fieldSetting.firstOrNull { id -> f.levels.any { it.id == id } } ?: defaultLevel(case).id)
            FieldKind.PROFILE_MAT -> listOf(
                s.fieldSetting.getOrNull(0).orEmpty().takeIf { id -> f.cards.any { it.id == id } }.orEmpty(),
                s.fieldSetting.getOrNull(1).orEmpty().takeIf { id -> f.cards.any { it.id == id } }.orEmpty(),
                if (s.fieldSetting.getOrNull(2) == EXPORT) EXPORT else "",
            )
            FieldKind.TEMP_LOG -> listOf(s.fieldSetting.firstOrNull { id -> f.temps.any { it.id == id } } ?: f.temps.first().id)
            FieldKind.CHARGE_TRACE -> listOf(
                s.fieldSetting.getOrNull(0).orEmpty().takeIf { id -> f.points.any { it.id == id } } ?: f.points.first().id,
                s.fieldSetting.getOrNull(1).orEmpty().takeIf { id -> f.points.any { it.id == id } }.orEmpty(),
                s.fieldSetting.getOrNull(2).orEmpty().takeIf { id -> f.points.any { it.id == id } }.orEmpty(),
            )
            FieldKind.GRID_PROBE -> listOf(
                s.fieldSetting.getOrNull(0).orEmpty().takeIf { id -> f.conditions.any { it.id == id } } ?: f.conditions.first().id,
                s.fieldSetting.getOrNull(1).orEmpty().takeIf { id -> f.links.any { it.id == id } } ?: f.links.first().id,
            )
            FieldKind.ENERGY_LEDGER -> {
                val ticks = ticks(f)
                val a = ticks.indexOfFirst { it.id == s.fieldSetting.getOrNull(0) }
                val b = ticks.indexOfFirst { it.id == s.fieldSetting.getOrNull(1) }
                // A saved window that no longer makes sense (unknown or reversed ends) falls back to the opening window.
                if (a >= 0 && b > a) listOf(ticks[a].id, ticks[b].id) else listOf(ticks.first().id, ticks[minOf(3, ticks.lastIndex)].id)
            }
            FieldKind.CHRONOLOGY -> {
                // Only timeline entries can sit on the board, each at most once; a saved board that no longer fits the content drops what it can't place.
                val timeline = f.events.filter { it.beat.isNotBlank() }.map { it.id }.toSet()
                val seen = mutableSetOf<String>()
                f.beats.indices.map { i -> s.fieldSetting.getOrNull(i).orEmpty().takeIf { it in timeline && seen.add(it) }.orEmpty() }
            }
            FieldKind.CONTROLLER_ANALYZER -> listOf(s.fieldSetting.firstOrNull { id -> f.modes.any { it.id == id } } ?: (f.modes.firstOrNull { it.id == COND_FOUND } ?: f.modes.first()).id)
            FieldKind.RECOVERY_TIMELINE -> listOf(s.fieldSetting.firstOrNull { id -> f.moments.any { it.id == id } } ?: f.moments.last().id)
            FieldKind.SHADE_FRAME -> listOf(s.fieldSetting.firstOrNull { id -> f.zones.any { it.id == id } } ?: f.zones.first().id)
            FieldKind.TRIAL_BENCH -> s.fieldSetting.filter { id -> f.factors.any { it.id == id } }.distinct().sorted()
            FieldKind.PATH_TRACE -> listOf(s.fieldSetting.firstOrNull { id -> f.links.any { it.id == id } } ?: f.links.first().id)
            FieldKind.REQUEST_STEPS -> listOfNotNull(
                s.fieldSetting.firstOrNull { id -> f.requests.any { it.id == id } } ?: f.requests.first().id,
                s.fieldSetting.firstOrNull { id -> f.logLines.any { it.id == id } },
            )
        }
    }

    /** The reference level matching the inspected house load (C04), else the first. */
    fun defaultLevel(case: CaseDef): FieldLevel = case.field!!.levels.let { ls -> ls.firstOrNull { it.loadW == case.sim.loadW } ?: ls.first() }

    /** The slot matching the inspected sample (last day at the case's time), else the last slot. */
    fun defaultSlot(case: CaseDef): FieldSlot {
        val slots = case.field!!.slots
        require(slots.isNotEmpty()) { "${case.id}: a timeline bench needs slots" }
        val lastDay = slots.last().day
        return slots.firstOrNull { it.day == lastDay && it.time == case.sim.timeLabel } ?: slots.last()
    }

    fun key(case: CaseDef, setting: List<String>): String = when (case.field?.kind) {
        FieldKind.LOAD_TOGGLE -> "off:" + setting.sorted().joinToString(",")
        FieldKind.TRIAL_BENCH -> "trial:" + setting.sorted().joinToString(",")
        FieldKind.REQUEST_STEPS -> "pair:${setting.getOrNull(0).orEmpty()}:${setting.getOrNull(1).orEmpty()}"
        FieldKind.PROFILE_MAT -> "mat:${setting.getOrNull(0).orEmpty()}:${setting.getOrNull(1).orEmpty()}:${if (setting.getOrNull(2) == EXPORT) 1 else 0}"
        FieldKind.CHARGE_TRACE -> "cmp:${setting.getOrNull(1).orEmpty()}:${setting.getOrNull(2).orEmpty()}"
        FieldKind.GRID_PROBE -> "gp:${setting.getOrNull(0).orEmpty()}:${setting.getOrNull(1).orEmpty()}"
        FieldKind.ENERGY_LEDGER -> "win:${setting.getOrNull(0).orEmpty()}:${setting.getOrNull(1).orEmpty()}"
        FieldKind.CHRONOLOGY -> "tl:" + setting.joinToString(",")
        FieldKind.CONTROLLER_ANALYZER -> "mode:${setting.firstOrNull().orEmpty()}"
        else ->setting.firstOrNull().orEmpty()
    }

    /** C08: the cursor's own reading on the trace, which is never logged by itself (only a captured pair is). */
    fun cursorReading(case: CaseDef, s: MissionState): Sample? = sampleAt(case, "pt:${setting(case, s).first()}")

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
                    stringW = slot.stringW,
                )
            }
            FieldKind.INPUT_COMPARE, FieldKind.VOLTAGE_TRACE, FieldKind.START_LOG -> {
                val slot = f.slots.firstOrNull { it.id == key } ?: return null
                val v = Sim.faulted(case)
                Sample(
                    key, "${slot.day} ${slot.time}", pvW = slot.pvPowerW, lightWm2 = slot.lightWm2,
                    expectedPvW = v.expectedPvW(slot.lightWm2), low = v.isLow(slot.lightWm2, slot.pvPowerW) && (f.kind != FieldKind.START_LOG || slot.lightWm2 >= START_WM2),
                    day = slot.day, time = slot.time, stringW = slot.stringW, inverterV = slot.inverterV, meterV = slot.meterV, preTripW = slot.preTripW,
                    belowStart = f.kind == FieldKind.START_LOG && slot.lightWm2 < START_WM2, tripV = sim.tripVoltageV,
                    weather = slot.weather, isoKohm = slot.isoKohm, isoLimit = sim.isoLimitKohm,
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
                val panels = zonesForReading(f.zones, z).sumOf { it.panels }
                val label = if (z.input.isBlank()) z.label else "${z.input} · seen at ${z.label.lowercase()}"
                Sample(key, label, pvW = w, lightWm2 = sim.irradianceWm2, panels = panels, perPanelW = Math.round(w.toFloat() / panels.coerceAtLeast(1)))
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
            FieldKind.DAYLIGHT_DIAL -> {
                val slot = f.slots.firstOrNull { it.id == key } ?: return null
                // The house keeps its load; the battery covers any shortfall and takes any spare solar. Same model as the HUD.
                Sample(
                    key, slot.time, houseW = sim.loadW, pvW = slot.pvPowerW, batteryW = slot.pvPowerW - sim.loadW,
                    lightWm2 = slot.lightWm2, day = slot.day, time = slot.time,
                )
            }
            FieldKind.REFERENCE_LOAD -> {
                val level = f.levels.firstOrNull { it.id == key } ?: return null
                // The local meter follows the modelled demand; the dashboard keeps the authored snapshot, with the stamp it was taken at.
                val v = SimView(sim.copy(loadW = level.loadW), faultActive = true, lockout = false, minutes = 0)
                Sample(
                    key, level.label, houseW = v.loadW, pvW = v.pvPowerW, dashboardW = v.gatewayLoadW,
                    time = v.timeLabel, feedTime = clock(minutes(v.timeLabel) - v.feedAgeMin), feedAgeMin = v.feedAgeMin,
                )
            }
            FieldKind.PROFILE_MAT -> {
                val parts = key.removePrefix("mat:").split(':')
                if (!key.startsWith("mat:") || parts.size != 3) return null
                val a = parts[0].takeIf { it.isNotBlank() }?.let { id -> f.cards.firstOrNull { it.id == id } ?: return null }
                val b = parts[1].takeIf { it.isNotBlank() }?.let { id -> f.cards.firstOrNull { it.id == id } ?: return null }
                val exp = parts[2] == "1"
                val v = Sim.faulted(case)
                Sample(
                    key, "${a?.title ?: "Empty"} + ${b?.title ?: "Empty"}${if (exp) " · export checked" else ""}",
                    houseW = v.loadW, pvW = v.pvPowerW, time = v.timeLabel,
                    commissionedCard = a?.id.orEmpty(), loadedCard = b?.id.orEmpty(),
                    commissionedProfile = a?.let { cardProfile(case, it) }.orEmpty(), loadedProfile = b?.let { cardProfile(case, it) }.orEmpty(),
                    cardsOk = a != null && b != null && a.id != b.id && a.role == FieldCardRole.COMMISSIONED && b.role == FieldCardRole.LOADED,
                    exportObserved = exp, surplusW = v.surplusW, exportW = v.exportW, heldW = v.curtailedW,
                )
            }
            FieldKind.TEMP_LOG -> {
                val t = f.temps.firstOrNull { it.id == key } ?: return null
                // Only the two temperatures change from sample to sample; solar, house, light, level and path are the inspected ones.
                val v = SimView(sim.copy(batteryTempC = t.batteryC, ambientC = t.ambientC), faultActive = true, lockout = false, minutes = 0)
                Sample(
                    key, "${t.time} · battery ${t.batteryC} °C", time = t.time, pvW = v.pvPowerW, houseW = v.loadW, surplusW = v.surplusW,
                    batteryW = v.chargeW, lightWm2 = v.lightWm2, battC = t.batteryC, ambC = t.ambientC, limitC = sim.chargeMinTempC ?: 0,
                    permitted = v.bmsPermits, stage = v.chargeStage, event = v.eventCode, pathClosed = v.pathClosed,
                )
            }
            FieldKind.CHARGE_TRACE -> {
                fun at(id: String): Sample? = f.points.firstOrNull { it.id == id }?.let { p ->
                    // Only the level changes from reading to reading; solar and house, so the available surplus, are the inspected ones.
                    val v = SimView(sim.copy(socPercent = p.socPercent), faultActive = true, lockout = false, minutes = 0)
                    Sample(
                        "pt:${p.id}", "${SimView.pct(p.socPercent)} level", pvW = v.pvPowerW, houseW = v.loadW, surplusW = v.surplusW, batteryW = v.chargeW,
                        soc = p.socPercent, taperStart = sim.taperStartPercent, stage = v.chargeStage, event = v.eventCode, pathClosed = v.pathClosed,
                    )
                }
                when {
                    key.startsWith("pt:") -> at(key.removePrefix("pt:"))
                    key.startsWith("cmp:") -> {
                        val parts = key.removePrefix("cmp:").split(':')
                        if (parts.size != 2) return null
                        val a = parts[0].takeIf { it.isNotBlank() }?.let { at(it) ?: return null }
                        val b = parts[1].takeIf { it.isNotBlank() }?.let { at(it) ?: return null }
                        val base = a ?: b ?: at(f.points.first().id)!!
                        Sample(
                            key, "A ${a?.let { SimView.pct(it.soc) } ?: "empty"} · B ${b?.let { SimView.pct(it.soc) } ?: "empty"}",
                            pvW = base.pvW, houseW = base.houseW, surplusW = base.surplusW, pathClosed = base.pathClosed, taperStart = base.taperStart,
                            aPoint = parts[0], bPoint = parts[1], aSoc = a?.soc ?: -1.0, bSoc = b?.soc ?: -1.0, aW = a?.batteryW ?: -1, bW = b?.batteryW ?: -1,
                        )
                    }
                    else -> null
                }
            }
            FieldKind.GRID_PROBE -> {
                if (!key.startsWith("gp:")) return null
                val (cid, pid) = key.removePrefix("gp:").split(':').let { it.getOrElse(0) { "" } to it.getOrElse(1) { "" } }
                val c = f.conditions.firstOrNull { it.id == cid } ?: return null
                val p = f.links.firstOrNull { it.id == pid } ?: return null
                // As found is the inspected state. The reference is the stored comparison state of the same model: same light and house, utility present.
                val v = if (c.id == COND_REFERENCE) SimView(sim, faultActive = false, lockout = false, minutes = 0, after = true) else Sim.faulted(case)
                Sample(
                    key, "${c.label} · ${p.label}", cond = c.id, port = p.id, localGrid = v.gridConnected, inverter = v.inverterStatus,
                    pvW = v.pvPowerW, arrayV = v.pvVoltageV, lightWm2 = v.lightWm2, houseW = v.loadW, exportW = v.exportW, event = v.eventCode,
                )
            }
            FieldKind.ENERGY_LEDGER -> {
                if (!key.startsWith("win:")) return null
                val ids = key.removePrefix("win:").split(':')
                if (ids.size != 2) return null
                val ticks = ticks(f)
                val a = ticks.firstOrNull { it.id == ids[0] } ?: return null
                val b = ticks.firstOrNull { it.id == ids[1] } ?: return null
                if (b.min <= a.min) return null
                val v = Sim.faulted(case)
                val cap = sim.batteryCapacityWh.coerceAtLeast(1)
                val total = ledgerWh(f); val fall = fallWh(case)
                // The level at the start of the ledger is what the inspected level plus everything used since gives; a window's ends follow from the steps before it.
                // The battery gives a little more than the house uses: conversion losses come out of it too.
                val ledgerStart = sim.socPercent + drawnWh(total) * 100.0 / cap
                val before = drawnWh(ledgerParts(f, minutes(f.intervals.first().start), a.min).sumOf { it.wh })
                val parts = ledgerParts(f, a.min, b.min)
                val energy = parts.sumOf { it.wh }
                val startPct = ledgerStart - before * 100.0 / cap
                Sample(
                    key, "${a.time}–${b.time}", time = v.timeLabel, houseW = v.loadW, pvW = v.pvPowerW, lightWm2 = v.lightWm2, batteryW = -v.dischargeW,
                    fromTime = a.time, toTime = b.time, energyWh = energy, ledgerWh = total, fallWh = fall,
                    startPct = startPct, endPct = startPct - drawnWh(energy) * 100.0 / cap, parts = parts,
                    fullWindow = a.id == ticks.first().id && b.id == ticks.last().id, reconciled = abs(drawnWh(total) - fall) <= RECONCILE_WH,
                )
            }
            FieldKind.CHRONOLOGY -> {
                if (!key.startsWith("tl:")) return null
                val ids = key.removePrefix("tl:").split(',')
                if (ids.size != f.beats.size) return null
                val byId = f.events.associateBy { it.id }
                val filled = ids.filter { it.isNotBlank() }
                // Unknown entries, claims and an entry in two slots are not boards this bench can show.
                if (filled.any { byId[it]?.beat.isNullOrBlank() } || filled.size != filled.toSet().size) return null
                val v = Sim.faulted(case)
                Sample(
                    key, "Board · ${filled.size} of ${f.beats.size} placed", time = v.timeLabel, pvW = v.pvPowerW, houseW = v.loadW,
                    surplusW = v.surplusW, exportW = v.exportW, batteryW = v.chargeW, permitted = v.bmsPermits, pathClosed = v.pathClosed,
                    event = v.eventCode, inverter = v.inverterStatus, placed = ids,
                    matched = filled.size == f.beats.size && f.beats.indices.all { byId[ids[it]]?.beat == f.beats[it].id },
                )
            }
            FieldKind.CONTROLLER_ANALYZER -> {
                if (!key.startsWith("mode:")) return null
                val m = f.modes.firstOrNull { it.id == key.removePrefix("mode:") } ?: return null
                val clearC = f.modes.firstOrNull { it.id == MODE_CLEAR }?.batteryC ?: 0
                if (m.source == MODE_HISTORY) {
                    // A stored log entry: only what the controller wrote down. No charge, solar or path figure is invented for it.
                    return Sample(
                        key, "${m.time} · ${m.label}", time = m.time, mode = m.id, source = m.source, recorded = false, battC = m.batteryC,
                        limitC = clearC, permitted = false, event = m.event, reason = m.reason,
                    )
                }
                // The incident is the inspected state. The reference is a stored run of the same model with the controller behaving normally.
                val v = if (m.source == COND_REFERENCE) SimView(sim, faultActive = false, lockout = false, minutes = 0) else Sim.faulted(case)
                Sample(
                    key, m.label, time = v.timeLabel, mode = m.id, source = m.source, battC = v.batteryTempC ?: 0, ambC = v.ambientC ?: 0, limitC = clearC,
                    pvW = v.pvPowerW, houseW = v.loadW, surplusW = v.surplusW, batteryW = v.chargeW, permitted = v.bmsPermits, pathClosed = v.pathClosed,
                    event = v.eventCode, stage = v.chargeStage, reason = liveReason(v),
                )
            }
            FieldKind.PATH_TRACE -> {
                val l = f.links.firstOrNull { it.id == key } ?: return null
                val v = Sim.faulted(case)
                when (l.id) {
                    "pv" -> Sample(key, l.label, link = l.id, linkState = "Carrying ${v.pvPowerW} W", linkW = v.pvPowerW, linkOk = v.pvPowerW > 0, pvW = v.pvPowerW)
                    "permit" -> Sample(key, l.label, link = l.id, linkState = if (v.bmsPermits) "Charge granted" else "Charge withheld", linkOk = v.bmsPermits)
                    "house" -> Sample(key, l.label, link = l.id, linkState = "Carrying ${minOf(v.loadW, v.pvPowerW)} W", linkW = minOf(v.loadW, v.pvPowerW), linkOk = true, houseW = v.loadW)
                    "grid" -> Sample(key, l.label, link = l.id, linkState = "Carrying ${v.exportW} W", linkW = v.exportW, linkOk = true)
                    else -> Sample(
                        key, l.label, link = l.id, pathClosed = v.pathClosed, linkW = v.chargeW, batteryW = v.chargeW, linkOk = v.pathClosed,
                        linkState = if (v.pathClosed) "Closed · carrying ${v.chargeW} W" else "OPEN · carrying ${v.chargeW} W", houseW = v.surplusW,
                    )
                }
            }
            FieldKind.REQUEST_STEPS -> {
                if (!key.startsWith("pair:")) return null
                val (rid, lid) = key.removePrefix("pair:").split(':').let { it.getOrElse(0) { "" } to it.getOrElse(1) { "" } }
                val r = f.requests.firstOrNull { it.id == rid } ?: return null
                val line = if (lid.isBlank()) null else f.logLines.firstOrNull { it.id == lid } ?: return null
                val v = Sim.faulted(case)
                Sample(
                    key, "${r.time} request · ${r.response}", time = r.time, requestW = r.watts, granted = r.granted, response = r.response,
                    logId = line?.id.orEmpty(), logTime = line?.time.orEmpty(), logCode = line?.code.orEmpty(), holdLogged = line?.hold == true,
                    matched = line != null && line.requestId == r.id, pathClosed = v.pathClosed,
                )
            }
        }
    }

    private fun zonesForReading(zones: List<FieldZone>, z: FieldZone): List<FieldZone> =
        if (z.input.isBlank()) listOf(z) else zones.filter { it.input == z.input }

    /** Clear panels contribute their full share. The remaining power is shared by shaded panels. */
    fun zoneW(case: CaseDef, z: FieldZone): Int {
        val zones = case.field?.zones.orEmpty()
        val total = zones.sumOf { it.panels }.coerceAtLeast(1)
        val full = Sim.faulted(case).expectedPvW(case.sim.irradianceWm2).toDouble() / total
        val readingZones = zonesForReading(zones, z)
        val readingClearW = readingZones.filter { !it.shaded }.sumOf { Math.round(full * it.panels).toInt() }
        val readingShadedPanels = readingZones.filter { it.shaded }.sumOf { it.panels }
        if (readingShadedPanels == 0) return readingClearW
        val clearW = zones.filter { !it.shaded }.sumOf { Math.round(full * it.panels).toInt() }
        val shadedPanels = zones.filter { it.shaded }.sumOf { it.panels }.coerceAtLeast(1)
        return readingClearW + Math.round((case.sim.pvPowerW - clearW).coerceAtLeast(0).toDouble() * readingShadedPanels / shadedPanels).toInt()
    }

    /** "14:20" style clock text for a minute count (wraps past midnight). */
    fun clock(min: Int): String = (((min % 1440) + 1440) % 1440).let { "%02d:%02d".format(java.util.Locale.US, it / 60, it % 60) }

    /** The profile text a card states, taken from the case's own fields by role; context cards state none. */
    fun cardProfile(case: CaseDef, c: FieldCard): String = when (c.role) {
        FieldCardRole.COMMISSIONED -> case.sim.profileCommissioned
        FieldCardRole.LOADED -> case.sim.profileLoaded
        FieldCardRole.OTHER -> ""
    }

    private fun no(text: String) = Verdict(false, text)

    /** Whether the logged readings prove the bench clue, with player-facing feedback either way. */
    fun verdict(case: CaseDef, s: MissionState): Verdict {
        val f = case.field ?: return no("This case has no field bench.")
        return verdictOf(f, samples(case, s))
    }

    private fun verdictOf(f: FieldDef, xs: List<Sample>): Verdict {
        return when (f.kind) {
            FieldKind.LOAD_TOGGLE -> loadVerdict(f, xs)
            FieldKind.TIME_SCRUB -> timeVerdict(xs)
            FieldKind.METER_COMPARE -> meterVerdict(xs)
            FieldKind.CLIP_CURVE -> clipVerdict(xs)
            FieldKind.INPUT_COMPARE -> inputVerdict(f, xs)
            FieldKind.VOLTAGE_TRACE -> voltageVerdict(xs)
            FieldKind.START_LOG -> startVerdict(xs)
            FieldKind.RECOVERY_TIMELINE -> timelineVerdict(xs)
            FieldKind.FLOW_COMPARE -> flowVerdict(xs)
            FieldKind.SHADE_FRAME -> frameVerdict(f, xs)
            FieldKind.TRIAL_BENCH -> trialVerdict(xs)
            FieldKind.DAYLIGHT_DIAL -> dialVerdict(xs)
            FieldKind.PATH_TRACE -> traceVerdict(xs)
            FieldKind.REQUEST_STEPS -> requestVerdict(xs)
            FieldKind.REFERENCE_LOAD -> referenceVerdict(xs)
            FieldKind.PROFILE_MAT -> matVerdict(xs)
            FieldKind.TEMP_LOG -> coldVerdict(xs)
            FieldKind.CHARGE_TRACE -> recorderVerdict(xs)
            FieldKind.GRID_PROBE -> gridVerdict(f, xs)
            FieldKind.ENERGY_LEDGER -> ledgerVerdict(f, xs)
            FieldKind.CHRONOLOGY -> chronologyVerdict(f, xs)
            FieldKind.CONTROLLER_ANALYZER -> analyzerVerdict(f, xs)
        }
    }

    /** What the controller says is the reason for a live analyzer state, computed from the model: cold range, a hold, or no restriction. */
    private fun liveReason(v: SimView) = when {
        v.bmsPermits -> "No restriction · charging allowed"
        !v.tempOk -> "Battery below its allowed charge range"
        else -> "Charge hold still set · temperature is in range"
    }

    /**
     * C14: a full board, logged, where every entry sits in its own slot and each response sits directly after the entry that
     * caused it, while the model reads the battery link open with spare solar going to the grid. A partial or misordered board
     * is explained by its times and phases, never accepted.
     */
    private fun chronologyVerdict(f: FieldDef, xs: List<Sample>): Verdict {
        if (xs.isEmpty()) return no("Place the evidence entries on the board in time order, then log the board.")
        val full = xs.filter { x -> x.placed.all { it.isNotBlank() } }
        if (full.isEmpty()) {
            val n = xs.maxOf { x -> x.placed.count { it.isNotBlank() } }
            return no("Your fullest board has $n of ${f.beats.size} entries. A chronology needs every slot filled, so nothing in the sequence is guessed. Place the rest and log again.")
        }
        val byId = f.events.associateBy { it.id }
        val good = full.firstOrNull { it.matched } ?: return no(sequenceFault(f, byId, full.last()))
        for (e in f.events.filter { it.link.isNotBlank() && it.beat.isNotBlank() }) {
            val cause = good.placed.indexOf(e.link)
            if (cause < 0 || good.placed.indexOf(e.id) != cause + 1) return no("The ${e.time} entry answers the ${byId[e.link]?.time.orEmpty()} entry, so it has to sit directly after it.")
        }
        if (good.pathClosed || good.exportW <= 0) return no("The model doesn't read the battery link open with spare solar going to the grid at this inspection, so this board can't show what happened.")
        val line = good.placed.joinToString(", ") { id -> byId.getValue(id).let { "${it.time} ${it.title.replaceFirstChar { c -> c.lowercase() }}" } }
        val resp = f.events.first { it.link.isNotBlank() && it.beat.isNotBlank() }
        val cause = byId.getValue(resp.link)
        return Verdict(
            true,
            "Recorded: the board reads $line. The ${cause.time} report is followed at ${resp.time} by its response: ${good.exportW} W of the ${good.surplusW} W of spare solar goes to the grid while the battery takes ${good.batteryW} W. " +
                "The closeout marked the battery link restored, but the ${good.time} readings still show the link open and the controller ${if (good.permitted) "permitting" else "withholding"} charging. " +
                "The firmware's self-test passed before the open-path report and did not check the battery link. The readings, not the closeout or the self-test, show the link stayed open after the work.",
        )
    }

    /** Why a full board is wrong: an entry in the wrong phase, a response before its cause, or two entries out of order inside a phase. */
    private fun sequenceFault(f: FieldDef, byId: Map<String, FieldEvent>, x: Sample): String {
        val beatOf = f.beats.associateBy { it.id }
        for (e in f.events.filter { it.link.isNotBlank() && it.beat.isNotBlank() }) {
            val cause = x.placed.indexOf(e.link); val at = x.placed.indexOf(e.id)
            if (at in 0..cause && f.beats[at].phase == f.beats[cause].phase) return "The ${e.time} entry is a response to the ${byId[e.link]?.time.orEmpty()} entry. A response can't come before the thing it answers."
        }
        for ((i, id) in x.placed.withIndex()) {
            val e = byId.getValue(id)
            val right = beatOf.getValue(e.beat)
            if (right.phase != f.beats[i].phase) return "The ${e.time} entry, ${e.title.replaceFirstChar { it.lowercase() }}, doesn't belong under ${f.beats[i].phase.lowercase()}. Check its time against the entries around it."
        }
        val i = x.placed.indices.first { byId.getValue(x.placed[it]).beat != f.beats[it].id }
        val e = byId.getValue(x.placed[i])
        val j = f.beats.indexOfFirst { it.id == e.beat }
        return "Under ${f.beats[i].phase.lowercase()} the entries are out of order: the ${e.time} entry belongs ${if (j < i) "earlier" else "later"}. Compare the times and reorder."
    }

    /**
     * C15: the cold night history, the incident as found and the same-temperature reference, all logged, where the incident and the
     * reference share the battery temperature, the spare solar and a closed path, are warmer than where the cold inhibit cleared, and
     * differ only in whether charge permission is active. Without that, cold, sun or the path could explain the idle battery.
     */
    private fun analyzerVerdict(f: FieldDef, xs: List<Sample>): Verdict {
        if (xs.isEmpty()) return no("Turn the selector to a state and log it. Read the cold night, the incident as found, and a same-temperature reference.")
        val cold = xs.firstOrNull { it.mode == MODE_COLD }
        val found = xs.firstOrNull { it.source == COND_FOUND }
        val ref = xs.firstOrNull { it.source == COND_REFERENCE }
        if (cold == null) return no("You haven't logged the cold night history. Turn the selector to the 02:40 record and log it, so you know what a real cold inhibit looks like.")
        if (found == null) return no("You haven't logged the incident as found. Turn the selector to it and log its reading.")
        if (ref == null) return no("One warm reading can't say whether the hold is the cause. Turn to the same-temperature reference and log it, to see what a normal controller does at this temperature.")
        if (found.battC != ref.battC) return no("The incident and the reference read different battery temperatures, so temperature could explain the difference. Compare states at the same temperature.")
        if (found.surplusW != ref.surplusW || found.surplusW <= 0) return no("The spare solar differs between the incident and the reference, or there is none, so the sun could explain the difference.")
        if (!found.pathClosed || !ref.pathClosed) return no("The charge path doesn't read closed in both states, so the path could explain the difference.")
        if (found.battC <= cold.battC || found.battC < found.limitC) return no("The incident isn't clearly warmer than the cold night, or than where the cold inhibit cleared, so the cold could still be the reason.")
        if (found.permitted) return no("Charge permission reads active in the incident, so there is no hold to explain.")
        if (!ref.permitted || ref.batteryW <= 0) return no("The reference isn't charging, so it can't show what a normal controller does at this temperature.")
        return Verdict(
            true,
            "Recorded: at ${cold.time} the battery read ${degrees(cold.battC)} and the controller logged ${cold.event.lowercase().replace('_', ' ')}, with charge permission withheld and no charge or solar figures stored. " +
                "${f.modes.firstOrNull { it.id == MODE_CLEAR }?.let { "The log shows the cold inhibit clearing at ${it.time} at ${degrees(it.batteryC)}. " }.orEmpty()}In the incident the battery reads ${degrees(found.battC)} with ${found.surplusW} W of spare solar and the charge path closed, " +
                "yet permission is withheld (${found.event}) and ${found.batteryW} W charges. In the reference at the same ${degrees(ref.battC)}, the same ${ref.surplusW} W and the same closed path, " +
                "permission is active and ${ref.batteryW} W charges. Same temperature, same sun, same path: the controller's hold outlasted the cold.",
        )
    }

    private fun degrees(c: Int) = "$c °C"

    /**
     * C06: both ports read in both stored conditions, at the same light and house load, where the utility differs between the
     * conditions and the array has light and voltage as found. Without that, light, load or the array itself could explain the idle inverter.
     */
    private fun gridVerdict(f: FieldDef, xs: List<Sample>): Verdict {
        if (xs.isEmpty()) return no("Put the probe on a port, log the reading, then switch condition and read again.")
        val found = xs.filter { it.cond == COND_FOUND }
        val ref = xs.filter { it.cond == COND_REFERENCE }
        if (ref.isEmpty()) return no("Everything you logged is from the interrupted condition as found. Switch to the utility-present reference and read the same ports there.")
        if (found.isEmpty()) return no("Everything you logged is from the reference. Read the same ports in the interrupted condition as found too.")
        for (l in f.links) {
            val inFound = found.any { it.port == l.id }; val inRef = ref.any { it.port == l.id }
            if (!inFound || !inRef) return no(
                "You haven't read the ${l.label.lowercase()} " +
                    (if (!inFound && !inRef) "in either condition" else if (!inFound) "as found" else "in the reference") + ". Read it in both conditions to compare.",
            )
        }
        if (xs.map { it.lightWm2 }.distinct().size > 1 || xs.map { it.houseW }.distinct().size > 1)
            return no("The light or the house load differs between your readings, so the sun or the load could explain the change. Compare readings in the same light and load.")
        val feedFound = found.firstOrNull { it.port == PORT_FEED }; val feedRef = ref.firstOrNull { it.port == PORT_FEED }
        val invFound = found.firstOrNull { it.port == PORT_INVERTER }; val invRef = ref.firstOrNull { it.port == PORT_INVERTER }
        if (feedFound == null || feedRef == null || invFound == null || invRef == null) return no("Read the utility feed and the inverter response in both conditions.")
        if (feedFound.localGrid || !feedRef.localGrid) return no("The utility reads the same in both conditions, so there is nothing to compare. The interrupted one needs no supply and the reference needs one present.")
        if (invFound.lightWm2 < DAY_WM2 || invFound.arrayV <= 0)
            return no("There isn't strong light and array voltage as found, so a quiet inverter could just mean no sun. Compare in real daylight.")
        if (invRef.pvW <= invFound.pvW) return no("The inverter delivers no more in the reference than as found, so the utility doesn't change what it does here.")
        return Verdict(
            true,
            "Recorded: in the same ${invFound.lightWm2} W/m² of light and with the same ${invFound.houseW} W of house demand, the utility feed read not available as found and present in the reference. " +
                "As found the inverter read ${invFound.inverter} and delivered ${invFound.pvW} W, exporting ${invFound.exportW} W, while the idle array sat at its open-circuit ${invFound.arrayV} V and the house had no supply. " +
                "In the reference it read ${invRef.inverter}, delivered ${invRef.pvW} W and exported ${invRef.exportW} W. Only the utility supply changed.",
        )
    }

    /**
     * C13: the whole ledger logged as one window, and it must add up to the battery's fall from the model. A part of the night
     * proves only the energy it covers; the other part could hold the rest of the fall.
     */
    private fun ledgerVerdict(f: FieldDef, xs: List<Sample>): Verdict {
        if (xs.isEmpty()) return no("Set both ends of the range over the load steps, then log it. A window shows the energy used inside it.")
        val full = xs.firstOrNull { it.fullWindow } ?: run {
            val w = xs.maxBy { it.energyWh }
            val first = f.intervals.first().start; val last = f.intervals.last().end
            val share = Math.round(drawnWh(w.energyWh) * 100.0 / w.fallWh.coerceAtLeast(1)).toInt()
            return no(
                "Your widest window, ${w.fromTime}–${w.toTime}, used ${kwhText(w.energyWh)}, which took about ${kwhText(drawnWh(w.energyWh))} from the battery: $share% of the ${kwhText(w.fallWh)} it fell. " +
                    "The rest of the fall could be outside it. Log the whole evening, $first–$last, to compare.",
            )
        }
        if (!full.reconciled) return no(
            "The whole ledger adds up to ${kwhText(full.ledgerWh)}, about ${kwhText(drawnWh(full.ledgerWh))} from the battery with conversion losses, but the battery fell ${kwhText(full.fallWh)}. They don't match, so this ledger can't explain the fall.",
        )
        if (full.pvW > 0 || full.lightWm2 > DARK_WM2) return no("Solar still reads power at the inspected time, so some of the fall could be covered by it. A night ledger needs no solar.")
        val steps = full.parts.joinToString(", ", limit = 4, truncated = "…") { "${kwhText(it.wh)} (${kwText(it.watts)} for ${hoursText(it.minutes)})" }
        val sum = full.parts.joinToString(" + ") { "%.2f".format(java.util.Locale.US, it.wh / 1000.0) }
        return Verdict(
            true,
            "Recorded: from ${full.fromTime} to ${full.toTime} the house used $steps. $sum = ${kwhText(full.energyWh)}. " +
                "Delivering that took about ${kwhText(drawnWh(full.energyWh))} from the battery, about 5% more, lost as heat in conversion. " +
                "The battery went from ${SimView.pct(full.startPct)} to ${SimView.pct(full.endPct)}, a fall of ${kwhText(full.fallWh)}. The house's use plus the conversion loss matches the battery's fall.",
        )
    }

    /**
     * C07: a blocked sample and a charging sample under the same spare solar, where the charging one was taken while the outdoor
     * air was still below the limit. Without that the outdoor air and the battery cross the limit together and the log can't say
     * which one permission follows.
     */
    private fun coldVerdict(xs: List<Sample>): Verdict {
        if (xs.size < 2) return no("Log a blocked sample and a charging sample. One sample can't show what changes charge permission.")
        val blocked = xs.filter { !it.permitted }
        val charging = xs.filter { it.permitted }
        if (blocked.isEmpty()) return no("None of your samples has charge permission withheld. Scrub to an earlier time and log a blocked sample too.")
        if (charging.isEmpty()) return no("Every sample you logged is blocked, so there is nothing to compare it with. Scrub to a later time, when charging runs, and log that too.")
        if (xs.map { it.surplusW }.distinct().size > 1) return no("The spare solar differs between your samples, so the sun could explain the change. Compare samples under the same spare solar.")
        if (xs.any { !it.pathClosed }) return no("The charge path doesn't read closed at these samples, so the path could explain the change. Re-check the path before you compare.")
        val limit = xs.first().limitC
        val apart = charging.filter { it.ambC < limit }
        if (apart.isEmpty()) return no(
            "At every charging sample you logged, the outdoor air is already at or above ${degrees(limit)}, so the air and the battery crossed the limit together and the log can't tell which one charge permission follows. " +
                "Log a charging sample from earlier, while the outdoor air is still below ${degrees(limit)}.",
        )
        val b = blocked.maxBy { it.battC }; val w = apart.minBy { it.battC }
        return Verdict(
            true,
            "Recorded: with the same ${b.surplusW} W of spare solar (${b.pvW} W solar, ${b.houseW} W house) and the charge path closed, the battery read ${degrees(b.battC)} at ${b.time} " +
                "with charge permission withheld and ${b.batteryW} W charging. At ${w.time} it read ${degrees(w.battC)} against the model's ${degrees(limit)} minimum, permission was active and " +
                "${w.batteryW} W was charging, while the outdoor air was still only ${degrees(w.ambC)}. Charge permission followed the battery's own temperature, not the outdoor air.",
        )
    }

    private enum class Draw { ZERO, REDUCED, FULL }

    private fun draw(w: Int, surplus: Int) = when { w <= 0 -> Draw.ZERO; w >= surplus -> Draw.FULL; else -> Draw.REDUCED }

    /**
     * C08: a pair of captured levels at the same spare solar where the lower level takes all of the surplus and the higher level
     * still charges but takes less. A zero reading at a full battery is not a reduced charge.
     */
    private fun recorderVerdict(xs: List<Sample>): Verdict {
        if (xs.isEmpty()) return no("Move the cursor to a level and capture it in slot A, move to another level and capture it in slot B, then log the pair.")
        val pairs = xs.filter { it.aPoint.isNotBlank() && it.bPoint.isNotBlank() }
        if (pairs.isEmpty()) return no("A comparison needs both slots. Capture a level in A and another in B before you log.")
        val good = pairs.filter { p ->
            val lowIsA = p.aSoc <= p.bSoc
            val loSoc = if (lowIsA) p.aSoc else p.bSoc; val loW = if (lowIsA) p.aW else p.bW
            val hiSoc = if (lowIsA) p.bSoc else p.aSoc; val hiW = if (lowIsA) p.bW else p.aW
            draw(loW, p.surplusW) == Draw.FULL && draw(hiW, p.surplusW) == Draw.REDUCED && hiSoc > loSoc
        }
        if (good.isEmpty()) {
            val p = pairs.last()
            val dA = draw(p.aW, p.surplusW); val dB = draw(p.bW, p.surplusW)
            val zero = if (dA == Draw.ZERO) p.aSoc else p.bSoc
            return no(
                when {
                    dA == Draw.ZERO || dB == Draw.ZERO ->
                        "A reading of 0 W at ${SimView.pct(zero)} only shows the battery is full: a full battery takes nothing however much sun there is. It doesn't show how it charges while it still can. Compare two levels where it is still charging."
                    dA == Draw.FULL && dB == Draw.FULL ->
                        "Both levels take the whole ${p.surplusW} W, so there is no reduced charge to compare. Capture a higher level for the other slot."
                    dA == Draw.REDUCED && dB == Draw.REDUCED ->
                        "Both levels are already limited to the same reduced power. Capture a lower level, where the battery takes the whole ${p.surplusW} W, for one slot."
                    else -> "Those two readings don't line up with the order of the levels. Capture a lower and a higher level and compare again."
                },
            )
        }
        val p = good.first()
        val lowIsA = p.aSoc <= p.bSoc
        val loSoc = if (lowIsA) p.aSoc else p.bSoc; val loW = if (lowIsA) p.aW else p.bW
        val hiSoc = if (lowIsA) p.bSoc else p.aSoc; val hiW = if (lowIsA) p.bW else p.aW
        return Verdict(
            true,
            "Recorded: with the same ${p.surplusW} W of spare solar (${p.pvW} W solar, ${p.houseW} W house) and the charge path closed, the battery at ${SimView.pct(loSoc)} took ${loW} W, all of it. " +
                "At ${SimView.pct(hiSoc)} it took only $hiW W of the same ${p.surplusW} W and was still charging. Only the battery's level changed: at a high level it accepts less of the same surplus.",
        )
    }

    private fun referenceVerdict(xs: List<Sample>): Verdict {
        if (xs.size < 2) return no("Log the house at one demand, step the demand to another level, then log again. One reading can't show whether the dashboard follows the house.")
        val lo = xs.minBy { it.houseW }; val hi = xs.maxBy { it.houseW }
        if (hi.houseW - lo.houseW < LEVEL_STEP_W) return no("Those demands are too close together to tell. Log levels at least 0.5 kW apart.")
        if (xs.any { it.feedAgeMin <= STALE_MIN }) return no("The dashboard sample is fresh at these readings, so there is no old snapshot to explain. Check the stamp against the model time.")
        if (xs.map { it.dashboardW }.distinct().size > 1 || xs.map { it.feedTime }.distinct().size > 1)
            return no("The dashboard value or its stamp changed between your readings, so it is following the house. Compare readings where both stay the same.")
        if (xs.all { abs(it.dashboardW - it.houseW) <= MATCH_W }) return no("The dashboard and the local meter agree at these demands. There is nothing to record.")
        val d = lo.dashboardW
        return Verdict(
            true,
            "Recorded: the local meter followed the modelled demand, ${lo.houseW} W then ${hi.houseW} W, while the dashboard stayed at $d W with the same ${lo.feedTime} stamp " +
                "against model time ${lo.time} (${SimView.age(lo.feedAgeMin)} old). The gap changed from ${signedW(d - lo.houseW)} to ${signedW(d - hi.houseW)}, so it is not a fixed error, " +
                "and the local meter shows the house did not really fall to $d W. The dashboard is frozen on an old sample.",
        )
    }

    private fun signedW(w: Int) = (if (w > 0) "+" else "") + "$w W"

    private fun matVerdict(xs: List<Sample>): Verdict {
        if (xs.isEmpty()) return no("Place the commissioning record and the inverter report in their slots, check export, then log the reading.")
        val full = xs.filter { it.commissionedCard.isNotBlank() && it.loadedCard.isNotBlank() }
        if (full.isEmpty()) return no("A reading needs a card in both slots. Fill Commissioned and Loaded now before you log.")
        val right = full.filter { it.cardsOk }
        if (right.isEmpty()) return no("The cards you logged do not make the comparison: Commissioned needs the saved record and Loaded now needs the inverter's own report.")
        val seen = right.firstOrNull { it.exportObserved }
            ?: return no("The cards are right, but you have not observed export for this pair. Tap Check export at the modelled conditions, then log the reading again.")
        if (seen.commissionedProfile == seen.loadedProfile) return no("The two cards state the same profile, so there is nothing to compare.")
        return Verdict(
            true,
            "Recorded: the commissioning record says ${seen.commissionedProfile}, but the inverter reports ${seen.loadedProfile} now. In the same modelled conditions, with solar " +
                "${seen.pvW} W, house ${seen.houseW} W and ${seen.surplusW} W of surplus, export read ${seen.exportW} W with ${seen.heldW} W held back. The loaded profile is not the commissioned one.",
        )
    }

    private fun dialVerdict(xs: List<Sample>): Verdict {
        if (xs.size < 2) return no("Log at least two times. One sample can't show what changes between dark and daylight.")
        val dark = xs.filter { it.lightWm2 <= DARK_WM2 }
        val day = xs.filter { it.lightWm2 >= DAY_WM2 }
        if (dark.isEmpty()) return no("None of your samples is dark yet. Slide the sun below the horizon (night) and log that time too.")
        if (day.isEmpty()) return no("None of your samples is in real daylight yet. Slide to a time with strong light and log it. Dawn and dusk are too dim to compare.")
        val d = dark.first(); val l = day.maxBy { it.lightWm2 }
        // The answers rely on these flows: no solar and the battery supplying in the dark; solar and the battery charging by day.
        if (d.pvW != 0 || d.batteryW >= 0 || l.pvW <= 0 || l.batteryW <= 0) return no("These samples don't show the usual dark and daylight flows. Log another dark time and another daylight time.")
        return Verdict(
            true,
            "Recorded: at ${d.time} the light was ${d.lightWm2} W/m², solar made ${d.pvW} W and the battery was ${flow(d.batteryW)}. At ${l.time} the light was " +
                "${l.lightWm2} W/m², solar made ${l.pvW} W and the battery was ${flow(l.batteryW)}. The house load stayed ${d.houseW} W in both; only the light changed.",
        )
    }

    private fun traceVerdict(xs: List<Sample>): Verdict {
        val permit = xs.firstOrNull { it.link == "permit" }
        val batt = xs.firstOrNull { it.link == "battery" }
        val working = xs.filter { it.link in setOf("pv", "house", "grid") && it.linkW > 0 }
        if (permit == null) return no("Trace the controller's permission signal too. The branch alone can't tell you whether charging was allowed.")
        if (batt == null) return no("You haven't traced the battery branch yet. Select it on the diagram and log it.")
        if (!permit.linkOk) return no("The controller is withholding charge permission here, so a closed or open branch isn't the question. Re-check what the signal says.")
        if (batt.linkOk) return no("The battery branch reads closed at this point, so nothing stops power reaching the battery. Re-check which branch you traced.")
        if (working.isEmpty()) return no("Trace a branch that is carrying power (solar, house or grid) too, so there is something to compare the battery branch with.")
        val w = working.first()
        return Verdict(
            true,
            "Recorded: the controller signal read \"${permit.linkState.lowercase()}\" and the ${w.label.lowercase()} branch carried ${w.linkW} W, yet the battery branch read OPEN " +
                "and carried ${batt.linkW} W while ${batt.houseW} W of solar was spare. Permission was granted but one branch was open, so nothing reached the battery.",
        )
    }

    private fun requestVerdict(xs: List<Sample>): Verdict {
        val paired = xs.filter { it.logId.isNotBlank() }
        if (paired.isEmpty()) return no("Choose a log line to match with a request, then log the pair. A request on its own has nothing to compare with.")
        val refusedPaired = paired.filter { !it.granted }
        if (refusedPaired.isEmpty()) return no("That request was granted, so there is no refusal to explain. Step to a refused request and match it.")
        val holds = refusedPaired.filter { it.holdLogged }
        if (holds.isEmpty()) return no("${refusedPaired.first().logCode} is not a hold entry. Look for the log line that says the charge hold was active.")
        val good = holds.filter { it.matched }.distinctBy { it.time }
        if (good.isEmpty()) return no("That hold entry is stamped ${holds.first().logTime}, but the request was at ${holds.first().time}. Pair each refusal with the entry from the same moment.")
        if (good.any { !it.pathClosed }) return no("The path doesn't read closed at these requests, so a hold isn't the explanation. Re-check the path lane.")
        if (good.size < 2) return no("One refusal could be a one-off. Match a second refused request to its own hold entry.")
        val a = good[0]; val b = good[1]
        return Verdict(
            true,
            "Recorded: the ${a.time} and ${b.time} charge requests were both ${a.response.lowercase()}, and each lines up with a ${a.logCode} log entry stamped at the same time, " +
                "while the charge path read closed. The controller was holding charge back; the path was not what refused it.",
        )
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

    private fun frameVerdict(f: FieldDef, xs: List<Sample>): Verdict {
        val inputs = f.zones.filter { it.input.isNotBlank() }.associate { it.id to it.input }
        val readings = if (inputs.isEmpty()) xs else xs.filter { it.key in inputs }.distinctBy { inputs[it.key] }
        if (readings.size < 2) return no(
            when {
                inputs.isEmpty() -> "Log a second panel group. One reading has nothing to compare with."
                readings.isEmpty() -> "Log a roof zone from each of the inverter's two inputs."
                else -> "Log a zone on the other inverter input. Zones on the same input share one reading."
            },
        )
        val hi = readings.maxBy { it.perPanelW }
        val lo = readings.minBy { it.perPanelW }
        val hiName = inputs[hi.key] ?: "the ${hi.label.lowercase()}"
        val loName = inputs[lo.key] ?: "the ${lo.label.lowercase()}"
        if (lo.perPanelW >= hi.perPanelW * FRAME_GAP)
            return no(if (inputs.isEmpty()) "These groups give about the same output per panel in the same light. Frame another part of the array and compare again."
                else "These inputs give about the same output per panel in the same light. Compare readings with a larger difference.")
        return Verdict(
            true,
            "Recorded: in the same ${hi.lightWm2} W/m² ambient light, $hiName gave ${hi.perPanelW} W per panel but " +
                "$loName gave only ${lo.perPanelW} W per panel. The light at the sensor is the same, so part of the array " +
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
        // A delayed feed would catch up; a frozen one keeps the same stamp while time moves on. That needs two moments after the restore.
        val times = after.map { it.time }.toSet()
        if (times.size < 2) return no("One moment after the restore can't tell a slow dashboard from a stuck one. Log a later moment too and see whether its sample time moves.")
        if (after.none { it.inverter.startsWith("NORMAL") && it.pvW > 0 })
            return no("The inverter hasn't reconnected at the moments you logged after the restore. Log a moment once it is running normally, to see whether the dashboard catches up.")
        if (after.map { it.feedTime }.toSet().size > 1) return no("The dashboard's sample time moved between your moments after the restore, so it is still updating. Compare again.")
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

    /** C19: one input follows the light; the other gives nothing at any light. */
    private fun inputVerdict(f: FieldDef, xs: List<Sample>): Verdict {
        if (xs.size < 2) return no("Log at least two times with clearly different light. One reading can't show how each input follows the light.")
        val split = xs.filter { it.stringW.size == 2 }
        if (split.size < 2) return no("Log times where both inputs are read.")
        val lo = split.minBy { it.lightWm2 }; val hi = split.maxBy { it.lightWm2 }
        if (hi.lightWm2 - lo.lightWm2 < INPUT_LIGHT_STEP)
            return no("Your readings have nearly the same light. Log times at least $INPUT_LIGHT_STEP W/m² apart, so a change in light could show on each input.")
        val dead = (0..1).firstOrNull { i -> split.all { it.stringW[i] == 0 } }
            ?: return no("Both inputs give output in your readings. Compare what each input gives across the light.")
        val live = 1 - dead
        if (!risesWithLight(split.map { it.lightWm2 to it.stringW[live] }))
            return no("In your readings a brighter time gave the working input no more power than a dimmer one, so it doesn't follow the light across them. Compare other times.")
        if (split.any { it.stringW[live] <= 0 } || hi.stringW[live] <= lo.stringW[live])
            return no("The working input doesn't rise with the light in your readings yet. Log a weak-light and a strong-light time.")
        val names = f.stringLabels.ifEmpty { listOf("Input 1", "Input 2") }
        return Verdict(
            true,
            "Recorded: ${names[live]} gave ${lo.stringW[live]} W at ${lo.time} (${lo.lightWm2} W/m²) and ${hi.stringW[live]} W at ${hi.time} " +
                "(${hi.lightWm2} W/m²), following the light. ${names[dead]} gave 0 W at every reading you logged. One input followed the light; the other gave nothing at any light you logged.",
        )
    }

    /** C20: a daylight dropout with the meter below the limit and the inverter at it, and a lower-output running time with a smaller meter-to-inverter gap. */
    private fun voltageVerdict(xs: List<Sample>): Verdict {
        if (xs.size < 2) return no("Log at least two times. One reading can't show what changes when output drops.")
        val drops = xs.filter { it.pvW == 0 && it.lightWm2 >= DAY_WM2 }
        val runs = xs.filter { it.pvW > 0 }
        if (drops.isEmpty()) return no("None of your readings is a dropout. Scrub to a time when output fell to 0 W in daylight.")
        if (runs.isEmpty()) return no("Every reading is a dropout. Log a time when the inverter was running, to compare.")
        val good = drops.filter { it.tripV > 0 && it.preTripW > 0 && it.meterV in 1 until it.tripV && it.inverterV == it.tripV }
        if (good.isEmpty()) return no("None of your dropouts shows the meter below the trip limit and the inverter at it. Compare other times.")
        val (d, r) = good.flatMap { d -> runs.filter { voltagePair(d, it) }.map { d to it } }.minByOrNull { it.second.pvW }
            ?: return no("Your running readings show about the same meter-to-inverter gap as the dropout. Log a running time with clearly lower output than before the stop.")
        val dGap = d.inverterV - d.meterV
        return Verdict(
            true,
            "Recorded: in the last average before the ${d.time} stop, output was ${d.preTripW} W with the meter at ${d.meterV} V and the inverter at ${d.inverterV} V, " +
                "at its ${d.tripV} V limit. At ${r.time}, running at ${r.pvW} W, the meter read ${r.meterV} V and the inverter ${r.inverterV} V. The gap was $dGap V at ${d.preTripW} W and " +
                "${r.inverterV - r.meterV} V at lower output: it grows with output and takes the inverter to its limit while the meter stays below it.",
            pair = "${d.day} ${d.time} (just before the stop) and ${r.day} ${r.time} (running)",
        )
    }

    /** C20: [r] ran below the limit, at lower output than [d]'s last pre-stop average, with a gap at least [VOLT_GAP_STEP] smaller. */
    private fun voltagePair(d: Sample, r: Sample) = r.pvW > 0 && r.meterV in 1 until r.tripV && r.inverterV in r.meterV until r.tripV &&
        r.pvW < d.preTripW && r.inverterV - r.meterV <= (d.inverterV - d.meterV) - VOLT_GAP_STEP

    /** Timeline benches must have slots to show; checked when the bundled cases load. */
    fun validate(case: CaseDef) {
        val f = case.field ?: return
        require(f.question.isBlank() || f.interpretations.isNotEmpty()) { "${case.id}: a reading question needs its answers" }
        if (f.interpretations.isNotEmpty()) require(f.interpretations.map { it.id }.distinct().size == f.interpretations.size && f.interpretations.map { it.label }.distinct().size == f.interpretations.size && f.interpretations.count { it.correct } == 1) {
            "${case.id}: the reading question needs unique answers and exactly one correct"
        }
        if (f.kind in SLOT_KINDS) require(f.slots.isNotEmpty()) { "${case.id}: a timeline bench needs slots" }
        if (f.kind in SLOT_KINDS) {
            for (s in f.slots) clockMinutes(case, s.time)
            require(f.slots.none { it.id.isBlank() } && f.slots.map { it.id }.distinct().size == f.slots.size) { "${case.id}: every slot needs its own id" }
            require(f.slots.map { it.day to it.time }.distinct().size == f.slots.size) { "${case.id}: every slot needs its own day and time" }
            // Chips and the scrub slider follow slot order, so each day's times run forward.
            for ((_, day) in f.slots.groupBy { it.day }) require(day.zipWithNext().all { (a, b) -> clockMinutes(case, a.time) < clockMinutes(case, b.time) }) { "${case.id}: each day's slots run in time order" }
        }
        if (f.kind == FieldKind.INPUT_COMPARE) {
            require(f.slots.all { it.stringW.size == 2 }) { "${case.id}: every logged time reads both inputs" }
            val dead = (0..1).filter { i -> f.slots.all { it.stringW[i] == 0 } }
            require(dead.size == 1) { "${case.id}: the same input is dead at every logged time" }
            require(f.slots.all { it.stringW[1 - dead[0]] > 0 }) { "${case.id}: the working input gives power at every logged time" }
            require(f.slots.all { it.pvPowerW == it.stringW.sum() }) { "${case.id}: each time's output is the sum of its inputs" }
            // The case text names the inputs "Input 1" and "Input 2"; one reading per light keeps "follows the light" unambiguous.
            require(f.stringLabels == listOf("Input 1", "Input 2")) { "${case.id}: the bench names both inputs Input 1 and Input 2" }
            require(f.slots.map { it.lightWm2 }.distinct().size == f.slots.size) { "${case.id}: each logged time has its own light level" }
            // The simulator opens Input 2's string, and the case text names Input 2.
            require(case.sim.openInputPercent in 1..99 && dead[0] == 1) { "${case.id}: the logged dead input is the simulator's open Input 2" }
            val ref = f.slots.firstOrNull { it.lightWm2 == case.sim.irradianceWm2 }
            require(case.sim.fault == FaultKind.INPUT_OPEN && ref != null && kotlin.math.abs(Sim.faulted(case).input1W - ref.stringW[0]) <= 10 &&
                kotlin.math.abs(Sim.faulted(case).pvPowerW - ref.pvPowerW) <= 10) {
                "${case.id}: the simulator's Input 1 matches the logged reading at the inspected light"
            }
            require(Sim.afterWindow(case).let { a -> a.gridConnected && a.pvPowerW > Sim.faulted(case).pvPowerW && a.input2W > 0 }) { "${case.id}: the repair restores Input 2 and delivered output" }
            require(risesWithLight(f.slots.map { it.lightWm2 to it.stringW[1 - dead[0]] })) { "${case.id}: the working input gives more power at every brighter time" }
            val all = f.slots.mapNotNull { sampleAt(case, it.id) }
            require(all.any { a -> all.any { b -> inputVerdict(f, listOf(a, b)).ok } }) { "${case.id}: no pair of slots proves the comparison" }
        }
        if (f.kind == FieldKind.START_LOG) for (s in f.slots) {
            require(s.lightWm2 < START_WM2 || s.isoKohm > 0) { "${case.id} ${s.id}: a daylight start needs its insulation reading" }
            require(s.lightWm2 >= START_WM2 || (s.pvPowerW == 0 && s.isoKohm == 0)) { "${case.id} ${s.id}: below the start light there is no output and no start check" }
            require(s.weather.isNotBlank()) { "${case.id} ${s.id}: the start log shows the weather" }
            if (s.lightWm2 >= START_WM2) require((s.pvPowerW > 0) == (s.isoKohm >= case.sim.isoLimitKohm)) {
                "${case.id} ${s.id}: in daylight it runs exactly when the start reading is at or above the limit"
            }
        }
        if (f.kind == FieldKind.VOLTAGE_TRACE || f.kind == FieldKind.START_LOG) {
            val all = f.slots.mapNotNull { sampleAt(case, it.id) }
            val v = if (f.kind == FieldKind.VOLTAGE_TRACE) ::voltageVerdict else ::startVerdict
            require(all.any { a -> all.any { b -> v(listOf(a, b)).ok } }) { "${case.id}: no pair of slots proves the comparison" }
            if (f.kind == FieldKind.START_LOG) for (a in all) for (b in all) if (startVerdict(listOf(a, b)).ok) {
                val (w, r) = if (a.pvW == 0) a to b else b to a
                // The weather distractor's feedback says it was damp while waiting and dry while running.
                require(w.weather in DAMP && r.weather == DRY) { "${case.id} ${w.key}/${r.key}: an accepted pair must wait damp and run dry" }
            }
            if (f.kind == FieldKind.VOLTAGE_TRACE) for (s in all) {
                require(s.meterV > 0 && s.inverterV >= s.meterV) { "${case.id} ${s.key}: every trace time needs meter and inverter voltages" }
                require(s.pvW > 0 || s.lightWm2 < DAY_WM2 || s.preTripW > 0) { "${case.id} ${s.key}: a dropout needs its pre-stop output" }
                if (s.pvW > 0) require(s.inverterV < s.tripV && s.preTripW == 0) { "${case.id} ${s.key}: a running time is below the limit and has no pre-stop output" }
                if (s.pvW == 0 && s.lightWm2 >= DAY_WM2) require(s.inverterV == s.tripV && s.meterV < s.tripV) { "${case.id} ${s.key}: a dropout has the inverter at the limit and the meter below it" }
            }
            if (f.kind == FieldKind.VOLTAGE_TRACE) {
                fun hm(t: String) = clockMinutes(case, t)
                require(Sim.faulted(case).terminalV == case.sim.tripVoltageV) { "${case.id}: the faulted inverter's average sits at the trip limit, like the logged stops" }
                require(Sim.faulted(case).voltageTripped && Sim.afterWindow(case).let { it.gridConnected && it.terminalV < case.sim.tripVoltageV && it.pvPowerW > 0 && it.exportW > 0 }) { "${case.id}: the repair brings the inverter below the limit and running" }
                // The hint promises the same light after the repair.
                require(case.sim.afterIrradianceWm2 < 0 || case.sim.afterIrradianceWm2 == case.sim.irradianceWm2) { "${case.id}: the repair is verified at the same light" }
                // A stop shown on the bench (pre-stop output) is a daylight dropout, the same stop the overlap rule checks.
                for (s in f.slots) require(s.preTripW == 0 || (s.pvPowerW == 0 && s.lightWm2 >= DAY_WM2)) { "${case.id} ${s.id}: a stop with pre-stop output is a daylight dropout" }
                // The voltage trace has no dark times: a 0 W time is a daylight stop, or the bench would show an unexplained 0 W.
                for (s in f.slots) require(s.pvPowerW > 0 || s.preTripW > 0) { "${case.id} ${s.id}: a 0 W time on the voltage trace is a daylight stop ($DAY_WM2 W/m² or more) with pre-stop output" }
                require(hm(case.sim.afterTimeLabel) - hm(case.sim.timeLabel) >= AVG_CLEAR_MIN) { "${case.id}: the verify time must clear the stop's averaging window" }
                // A running time's averaging window must not include a stop and its reconnect.
                for (r in f.slots.filter { it.pvPowerW > 0 || it.preTripW > 0 }) for (d in f.slots.filter { it.pvPowerW == 0 && it.day == r.day && it.lightWm2 >= DAY_WM2 && it.id != r.id })
                    require(hm(r.time) - hm(d.time) !in 0 until AVG_CLEAR_MIN) { "${case.id} ${r.id}: its 10-minute window overlaps the ${d.time} stop" }
                // The text quotes the sim ({meterV}, {riseV}, {time}): it must be the logged stops' numbers.
                for (s in f.slots.filter { it.preTripW > 0 }) require(s.meterV == case.sim.gridVoltageV) { "${case.id} ${s.id}: a stop's meter reading is the sim's grid voltage" }
                require(f.slots.any { it.time == case.sim.timeLabel && it.preTripW == case.sim.pvPowerW && it.lightWm2 == case.sim.irradianceWm2 }) { "${case.id}: the inspected stop is a logged stop at the sim's output and light" }
            }
        }
        if (f.kind in SLOT_KINDS) {
            // Some two or three logged times must earn the bench's clue, or the player can never finish it.
            val xs = f.slots.mapNotNull { sampleAt(case, it.id) }
            val small = xs.indices.flatMap { i -> (i + 1..xs.lastIndex).flatMap { j -> listOf(listOf(xs[i], xs[j])) + (j + 1..xs.lastIndex).map { k -> listOf(xs[i], xs[j], xs[k]) } } }
            require(small.any { verdictOf(f, it).ok }) { "${case.id}: no two or three logged times earn the bench's clue" }
        }
    }

    /** Minutes since midnight for an "HH:MM" time, refusing any other form with the case id. */
    private fun clockMinutes(case: CaseDef, t: String): Int {
        val ok = Regex("\\d{2}:\\d{2}").matches(t) && t.take(2).toInt() < 24 && t.takeLast(2).toInt() < 60
        require(ok) { "${case.id}: time \"$t\" must be HH:MM" }
        return t.take(2).toInt() * 60 + t.takeLast(2).toInt()
    }

    /** (light, watts) readings: every reading at a brighter light gives more than every reading at a dimmer one, in any logging order. */
    private fun risesWithLight(xs: List<Pair<Int, Int>>): Boolean =
        xs.groupBy({ it.first }, { it.second }).toSortedMap().values.zipWithNext().all { (a, b) -> b.min() > a.max() }

    private val SLOT_KINDS = setOf(FieldKind.TIME_SCRUB, FieldKind.CLIP_CURVE, FieldKind.DAYLIGHT_DIAL, FieldKind.INPUT_COMPARE, FieldKind.VOLTAGE_TRACE, FieldKind.START_LOG)

    /** C21: a missed start and a start at matching light, with the start-up insulation reading at each. */
    private fun startVerdict(xs: List<Sample>): Verdict {
        if (xs.size < 2) return no("Log at least two mornings' readings. One reading can't show what decides the start.")
        val blocked = xs.filter { it.pvW == 0 && it.lightWm2 >= START_WM2 }
        val running = xs.filter { it.pvW > 0 }
        if (blocked.isEmpty()) return no("None of your readings shows the inverter waiting with at least $START_WM2 W/m² of light. Below that, waiting is normal.")
        if (running.isEmpty()) return no("Every reading shows the inverter waiting. Log a time when it was running, to compare.")
        val lit = blocked.flatMap { b -> running.filter { matches(b, it) && b.lightWm2 >= it.lightWm2 }.map { b to it } }
        if (lit.isEmpty()) return no("Pick a running time with matching light, no brighter than the waiting one, so light can't explain the difference.")
        val (b, r) = lit.firstOrNull { (b, r) -> b.isoLimit > 0 && b.isoKohm in 1 until b.isoLimit && r.isoKohm >= r.isoLimit }
            ?: return no("These readings don't separate waiting from running by the insulation reading. Compare other times.")
        return Verdict(
            true,
            "Recorded: on ${b.day} at ${b.time} (${b.lightWm2} W/m²) the inverter waited with an insulation reading of ${b.isoKohm} kΩ; on ${r.day} at " +
                "${r.time} (${r.lightWm2} W/m²) it ran at ${r.pvW} W with ${r.isoKohm} kΩ. At matching light it waited below the ${b.isoLimit} kΩ start limit and ran at or above it.",
            pair = "${b.day} ${b.time} (waiting) and ${r.day} ${r.time} (running)",
        )
    }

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
        val (l, l2, n) = dipSet(xs)
            ?: return no("Your repeated dips aren't both at light matching a normal time. Log dips and a normal time that share similar light.")
        return Verdict(
            true,
            "Recorded: at matching light the array gave ${n.pvW} W at ${n.time} (${n.lightWm2} W/m²) but only ${l.pvW} W at ${l.time} " +
                "(${l.lightWm2} W/m²), and the ${l.time} dip repeats on ${l.day} and ${l2.day}. Same light, less output, same time each day.",
        )
    }

    /** C10: two dips at one time on different days, and one normal time whose light matches both. Used by the verdict, validate and demo. */
    private fun dipSet(xs: List<Sample>): Triple<Sample, Sample, Sample>? {
        val normals = xs.filter { !it.low }
        for (r in xs.filter { it.low }.groupBy { it.time }.values) for (a in r) for (b in r) {
            if (a.day == b.day) continue
            // The normal time matches both dips' light and gave more than either: "same light, less output".
            val n = normals.firstOrNull { matches(a, it) && matches(b, it) && it.pvW > a.pvW && it.pvW > b.pvW } ?: continue
            return Triple(a, b, n)
        }
        return null
    }

    private fun meterVerdict(xs: List<Sample>): Verdict {
        if (xs.size < 2) return no("One pair of readings can't tell a fixed offset from a gap that grows with load. Log a second pair at a different load.")
        val lo = xs.minBy { it.houseW }
        val hi = xs.maxBy { it.houseW }
        if (hi.houseW - lo.houseW < LEVEL_STEP_W) return no("Those loads are too close together to tell. Log pairs at least 0.5 kW apart.")
        val offsets = xs.map { it.offsetW }
        if (offsets.all { abs(it) <= MATCH_W }) return no("Dashboard and meter agree at these loads. There is no offset to record.")
        if (offsets.max() - offsets.min() > MATCH_W) {
            // A gap that grows in step with the load is a scale error: the dashboard is the same multiple of the meter each time.
            val ratios = xs.map { it.ratioPercent }
            if (ratios.max() - ratios.min() > RATIO_MATCH_PERCENT)
                return no("The gap changes with load (${offsets.joinToString(" W, ")} W) and not by one steady multiple, so these pairs show no single sensor error yet.")
            val x = SimView.scaleText(lo.ratioPercent)
            return Verdict(
                true,
                "Recorded: the dashboard read ${lo.dashboardW} W for ${lo.houseW} W and ${hi.dashboardW} W for ${hi.houseW} W. " +
                    "The gap grows with the load but the dashboard is always $x the meter. A steady multiple points to how the feed's source clamp is scaled, not to the house.",
            )
        }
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

    /** Why the bench cannot log its current setting yet, or null when it can. The UI shows a refusal as a caution. */
    fun logBlocked(case: CaseDef, s: MissionState): String? {
        val f = case.field ?: return null
        val now = setting(case, s)
        return when {
            f.kind == FieldKind.PROFILE_MAT && now.take(2).any { it.isBlank() } ->
                "Place a card in both slots first. A reading needs a Commissioned card and a Loaded now card."
            f.kind == FieldKind.CHARGE_TRACE && now.drop(1).any { it.isBlank() } ->
                "Capture a level in both slot A and slot B first. A reading is the pair."
            f.kind == FieldKind.REQUEST_STEPS && now.getOrNull(1).isNullOrBlank() ->
                "Pick a log line to pair with the request first. A reading is the pair."
            f.kind == FieldKind.CHRONOLOGY && now.all { it.isBlank() } ->
                "Place at least one evidence entry on the board first. A reading is the board as you have set it."
            else -> null
        }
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
                FieldKind.CLIP_CURVE, FieldKind.INPUT_COMPARE, FieldKind.VOLTAGE_TRACE, FieldKind.START_LOG -> {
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
                FieldKind.DAYLIGHT_DIAL -> {
                    val slot = f.slots.firstOrNull { it.id == intent.id } ?: return reject(Reject.UNKNOWN_ID, "Unknown time.")
                    ok(s.copy(fieldSetting = listOf(slot.id), feedback = ""))
                }
                FieldKind.PATH_TRACE -> {
                    val l = f.links.firstOrNull { it.id == intent.id } ?: return reject(Reject.UNKNOWN_ID, "Unknown branch.")
                    ok(s.copy(fieldSetting = listOf(l.id), feedback = ""))
                }
                FieldKind.REFERENCE_LOAD -> {
                    val level = f.levels.firstOrNull { it.id == intent.id } ?: return reject(Reject.UNKNOWN_ID, "Unknown demand level.")
                    val v = sampleAt(case, level.id)!!
                    ok(s.copy(fieldSetting = listOf(level.id), feedback = "Model: house demand ${level.loadW} W. Local meter ${v.houseW} W; dashboard still ${v.dashboardW} W, stamped ${v.feedTime}."))
                }
                FieldKind.TEMP_LOG -> {
                    val t = f.temps.firstOrNull { it.id == intent.id } ?: return reject(Reject.UNKNOWN_ID, "Unknown time.")
                    ok(s.copy(fieldSetting = listOf(t.id), feedback = ""))
                }
                FieldKind.CHARGE_TRACE -> {
                    val p = f.points.firstOrNull { it.id == intent.id } ?: return reject(Reject.UNKNOWN_ID, "Unknown level.")
                    val now = setting(case, s)
                    ok(s.copy(fieldSetting = listOf(p.id, now[1], now[2]), feedback = ""))
                }
                FieldKind.GRID_PROBE -> {
                    val cond = f.conditions.firstOrNull { it.id == intent.id }
                    val port = f.links.firstOrNull { it.id == intent.id }
                    if (cond == null && port == null) return reject(Reject.UNKNOWN_ID, "Unknown condition or port.")
                    val now = setting(case, s)
                    ok(s.copy(fieldSetting = if (cond != null) listOf(cond.id, now[1]) else listOf(now[0], port!!.id), feedback = ""))
                }
                FieldKind.ENERGY_LEDGER -> {
                    val isStart = intent.id.startsWith(START)
                    if (!isStart && !intent.id.startsWith(END)) return reject(Reject.UNKNOWN_ID, "Unknown range control.")
                    val ticks = ticks(f)
                    val t = ticks.firstOrNull { it.id == intent.id.drop(2) } ?: return reject(Reject.UNKNOWN_ID, "Unknown time.")
                    val now = setting(case, s)
                    val start = ticks.first { it.id == now[0] }; val end = ticks.first { it.id == now[1] }
                    // The ends never cross: a window runs forward in time.
                    if (isStart && t.min >= end.min) return reject(Reject.INCONCLUSIVE, "The start must be earlier than the end, ${end.time}. Move the end later first.")
                    if (!isStart && t.min <= start.min) return reject(Reject.INCONCLUSIVE, "The end must be later than the start, ${start.time}. Move the start earlier first.")
                    ok(s.copy(fieldSetting = if (isStart) listOf(t.id, end.id) else listOf(start.id, t.id), feedback = ""))
                }
                FieldKind.CHRONOLOGY -> {
                    val earlier = intent.id.startsWith(EARLIER)
                    if (!earlier && !intent.id.startsWith(LATER)) return reject(Reject.UNKNOWN_ID, "Unknown board control.")
                    val e = f.events.firstOrNull { it.id == intent.id.substringAfter(':') && it.beat.isNotBlank() } ?: return reject(Reject.UNKNOWN_ID, "Unknown entry.")
                    val now = setting(case, s)
                    val at = now.indexOf(e.id)
                    if (at < 0) return reject(Reject.INCONCLUSIVE, "Place ${e.title} on the board before moving it.")
                    val to = if (earlier) at - 1 else at + 1
                    if (to !in now.indices) return reject(Reject.INCONCLUSIVE, "The ${e.time} entry is already in the ${if (earlier) "first" else "last"} slot.")
                    val next = now.toMutableList().also { it[at] = now[to]; it[to] = e.id }
                    ok(s.copy(fieldSetting = next, feedback = "Moved the ${e.time} entry ${if (earlier) "earlier" else "later"}."))
                }
                FieldKind.CONTROLLER_ANALYZER -> {
                    val idx = f.modes.indexOfFirst { it.id == setting(case, s).first() }
                    val target = when (intent.id) {
                        PREV -> f.modes.getOrNull(idx - 1) ?: return reject(Reject.INCONCLUSIVE, "The selector is already at its first position, ${f.modes.first().label}.")
                        NEXT -> f.modes.getOrNull(idx + 1) ?: return reject(Reject.INCONCLUSIVE, "The selector is already at its last position, ${f.modes.last().label}.")
                        else -> f.modes.firstOrNull { it.id == intent.id } ?: return reject(Reject.UNKNOWN_ID, "Unknown selector position.")
                    }
                    ok(s.copy(fieldSetting = listOf(target.id), feedback = ""))
                }
                FieldKind.PROFILE_MAT -> {
                    if (intent.id != EXPORT) return reject(Reject.UNKNOWN_ID, "Unknown mat control.")
                    val now = setting(case, s)
                    if (now[0].isBlank() || now[1].isBlank()) return reject(Reject.INCONCLUSIVE, "Place a card in both slots first. Export is checked for the pair you have placed.")
                    val v = sampleAt(case, key(case, now.take(2) + EXPORT))!!
                    ok(s.copy(fieldSetting = now.take(2) + EXPORT, feedback = "Export checked for this pair: solar ${v.pvW} W, house ${v.houseW} W, ${v.surplusW} W spare. Export reads ${v.exportW} W with ${v.heldW} W held back."))
                }
                FieldKind.REQUEST_STEPS -> {
                    val now = setting(case, s)
                    val next = when {
                        f.requests.any { it.id == intent.id } -> listOfNotNull(intent.id, now.getOrNull(1))
                        // Choosing the chosen log line again clears it.
                        f.logLines.any { it.id == intent.id } -> listOfNotNull(now[0], intent.id.takeUnless { it == now.getOrNull(1) })
                        else -> return reject(Reject.UNKNOWN_ID, "Unknown request or log line.")
                    }
                    ok(s.copy(fieldSetting = next, feedback = ""))
                }
            }
            is Intent.FieldPlace -> place(case, f, s, intent)
            Intent.FieldLog -> {
                logBlocked(case, s)?.let { return reject(Reject.INCONCLUSIVE, it) }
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
                if (f.interpretations.isNotEmpty()) return ok(s.copy(fieldAsk = true, feedback = Engine.render(case, f.question.ifBlank { "What do your readings show?" })))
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

    /** C05: drop a card on a slot, or back on the tray. A wrong, duplicate or unrelated card is refused with the reason and nothing is placed. */
    /**
     * C08: capture the level at [Intent.FieldPlace.cardId] into slot A or B, or empty the slot holding it ([TRAY]). The cursor
     * moves to the captured level. One level cannot fill both slots; the other slot keeps whatever it held.
     */
    private fun capture(case: CaseDef, f: FieldDef, s: MissionState, i: Intent.FieldPlace): Step {
        fun reject(r: Reject, msg: String) = Step(s.copy(feedback = msg), Outcome.Rejected(r))
        val p = f.points.firstOrNull { it.id == i.cardId } ?: return reject(Reject.UNKNOWN_ID, "Unknown level.")
        val now = setting(case, s)
        val idx = when (i.slotId) {
            SLOT_A -> 1
            SLOT_B -> 2
            TRAY -> -1
            else -> return reject(Reject.UNKNOWN_ID, "Unknown slot.")
        }
        val pct = SimView.pct(p.socPercent)
        if (idx < 0) {
            if (p.id !in now.drop(1)) return Step(s.copy(feedback = ""), Outcome.Accepted)
            val next = listOf(now[0], now[1].takeIf { it != p.id }.orEmpty(), now[2].takeIf { it != p.id }.orEmpty())
            return Step(s.copy(fieldSetting = next, feedback = "Emptied the slot holding $pct."), Outcome.Accepted)
        }
        val name = if (idx == 1) "A" else "B"
        if (now[idx] == p.id) return Step(s.copy(fieldSetting = listOf(p.id, now[1], now[2]), feedback = ""), Outcome.Accepted)
        if (now[3 - idx] == p.id) return reject(Reject.MISREAD, "Same level in both slots: $pct is already in slot ${if (idx == 1) "B" else "A"}. Move the cursor to a different level to compare.")
        val next = if (idx == 1) listOf(p.id, p.id, now[2]) else listOf(p.id, now[1], p.id)
        val v = sampleAt(case, "pt:${p.id}")!!
        return Step(s.copy(fieldSetting = next, feedback = "Captured $pct in slot $name: charging ${v.batteryW} W of ${v.surplusW} W spare."), Outcome.Accepted)
    }

    /**
     * C14: put an evidence entry in a board slot (a beat id), or back on the tray. An entry dropped on an occupied slot swaps places with
     * what was there, so a placed entry can be reordered by dropping it on another slot. Claims and opinions are refused with the reason.
     * The order is never judged here: the board is judged when it is logged and recorded.
     */
    private fun placeEvent(case: CaseDef, f: FieldDef, s: MissionState, i: Intent.FieldPlace): Step {
        val e = f.events.firstOrNull { it.id == i.cardId } ?: return Step(s.copy(feedback = "Unknown entry."), Outcome.Rejected(Reject.UNKNOWN_ID))
        val now = setting(case, s)
        val at = now.indexOf(e.id)
        if (i.slotId == TRAY) {
            if (at < 0) return Step(s.copy(feedback = ""), Outcome.Accepted)
            return Step(s.copy(fieldSetting = now.toMutableList().also { it[at] = "" }, feedback = "Put the ${e.time} entry back on the tray."), Outcome.Accepted)
        }
        val to = f.beats.indexOfFirst { it.id == i.slotId }
        if (to < 0) return Step(s.copy(feedback = "Unknown slot."), Outcome.Rejected(Reject.UNKNOWN_ID))
        if (e.beat.isBlank()) return Step(s.copy(feedback = Engine.render(case, e.reject.ifBlank { "${e.title} is a claim, not a time-stamped reading, so it can't take a place in the timeline." })), Outcome.Rejected(Reject.MISREAD))
        if (at == to) return Step(s.copy(feedback = ""), Outcome.Accepted)
        val next = now.toMutableList()
        // Dropping on an occupied slot swaps with it when the entry came from another slot; from the tray, the occupant returns to the tray.
        if (at >= 0) next[at] = now[to]
        next[to] = e.id
        return Step(s.copy(fieldSetting = next, feedback = "Placed the ${e.time} entry in ${f.beats[to].phase.lowercase()}, slot ${to + 1}."), Outcome.Accepted)
    }

    private fun place(case: CaseDef, f: FieldDef, s: MissionState, i: Intent.FieldPlace): Step {
        fun reject(msg: String) = Step(s.copy(feedback = msg), Outcome.Rejected(Reject.MISREAD))
        if (f.kind == FieldKind.CHRONOLOGY) return placeEvent(case, f, s, i)
        if (f.kind == FieldKind.CHARGE_TRACE) return capture(case, f, s, i)
        if (f.kind != FieldKind.PROFILE_MAT) return Step(s.copy(feedback = "This bench has no card slots."), Outcome.Rejected(Reject.NOT_APPLICABLE))
        val card = f.cards.firstOrNull { it.id == i.cardId } ?: return Step(s.copy(feedback = "Unknown card."), Outcome.Rejected(Reject.UNKNOWN_ID))
        val now = setting(case, s)
        val idx = when (i.slotId) {
            SLOT_COMMISSIONED -> 0
            SLOT_LOADED -> 1
            TRAY -> -1
            else -> return Step(s.copy(feedback = "Unknown slot."), Outcome.Rejected(Reject.UNKNOWN_ID))
        }
        // A changed pair needs its own export check.
        fun done(a: String, b: String, msg: String) = Step(s.copy(fieldSetting = listOf(a, b, ""), feedback = msg), Outcome.Accepted)
        if (idx < 0) return if (card.id !in now.take(2)) Step(s.copy(feedback = ""), Outcome.Accepted)
            else done(now[0].takeIf { it != card.id }.orEmpty(), now[1].takeIf { it != card.id }.orEmpty(), "Put ${card.title} back on the tray.")
        val slotName = if (idx == 0) "Commissioned" else "Loaded now"
        if (now[idx] == card.id) return Step(s.copy(feedback = ""), Outcome.Accepted)
        if (now[1 - idx] == card.id) return reject("Duplicate: ${card.title} is already in ${if (idx == 0) "Loaded now" else "Commissioned"}. Each slot needs its own card.")
        if (card.role == FieldCardRole.OTHER) return reject(Engine.render(case, card.reject.ifBlank { "${card.title} names neither profile, so it can't go in a slot." }))
        val wanted = if (idx == 0) FieldCardRole.COMMISSIONED else FieldCardRole.LOADED
        if (card.role != wanted) return reject(
            if (idx == 0) "Swapped: ${card.title} shows what the inverter has loaded now, not what was commissioned. Put it in Loaded now, and put the saved commissioning record here."
            else "Swapped: ${card.title} shows the commissioned profile, not what the inverter has loaded now. Put it in Commissioned, and put the inverter's own report here.",
        )
        val next = if (idx == 0) card.id to now[1] else now[0] to card.id
        return done(next.first, next.second, "Placed ${card.title} in $slotName.")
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
                val (a, b, normal) = dipSet(all)!!
                listOf(a, b, normal).flatMap { listOf(Intent.FieldAdjust(it.key), Intent.FieldLog) } + Intent.FieldRecord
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
            FieldKind.INPUT_COMPARE -> {
                val all = f.slots.mapNotNull { sampleAt(case, it.id) }.filter { it.stringW.size == 2 }
                listOf(all.minBy { it.lightWm2 }, all.maxBy { it.lightWm2 }).flatMap { listOf(Intent.FieldAdjust(it.key), Intent.FieldLog) } + Intent.FieldRecord
            }
            FieldKind.VOLTAGE_TRACE -> {
                val all = f.slots.mapNotNull { sampleAt(case, it.id) }
                val (d, r) = all.flatMap { d -> all.map { d to it } }.first { (d, r) -> voltageVerdict(listOf(d, r)).ok }
                listOf(d, r).flatMap { listOf(Intent.FieldAdjust(it.key), Intent.FieldLog) } + Intent.FieldRecord
            }
            FieldKind.START_LOG -> {
                val all = f.slots.mapNotNull { sampleAt(case, it.id) }
                val (b, r) = all.flatMap { b -> all.map { b to it } }.first { (b, r) -> startVerdict(listOf(b, r)).ok }
                listOf(b, r).flatMap { listOf(Intent.FieldAdjust(it.key), Intent.FieldLog) } + Intent.FieldRecord
            }
            FieldKind.RECOVERY_TIMELINE -> {
                val all = f.moments.mapNotNull { sampleAt(case, it.id) }
                val pick = listOf(all.first { !it.localGrid && !it.feedGrid }, all.first { it.localGrid && !it.feedGrid }, all.last { it.localGrid && !it.feedGrid })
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
            FieldKind.DAYLIGHT_DIAL -> {
                val all = f.slots.mapNotNull { sampleAt(case, it.id) }
                listOf(all.first { it.lightWm2 <= DARK_WM2 }, all.maxBy { it.lightWm2 }).flatMap { listOf(Intent.FieldAdjust(it.key), Intent.FieldLog) } + Intent.FieldRecord
            }
            FieldKind.PATH_TRACE -> listOf("permit", "pv", "battery").flatMap { listOf(Intent.FieldAdjust(it), Intent.FieldLog) } + Intent.FieldRecord
            FieldKind.REQUEST_STEPS -> f.logLines.filter { it.hold && it.requestId.isNotBlank() }.take(2)
                .flatMap { listOf(Intent.FieldAdjust(it.requestId), Intent.FieldAdjust(it.id), Intent.FieldLog) } + Intent.FieldRecord
            FieldKind.REFERENCE_LOAD -> {
                val lo = f.levels.minBy { it.loadW }; val hi = f.levels.maxBy { it.loadW }
                listOf(Intent.FieldAdjust(lo.id), Intent.FieldLog, Intent.FieldAdjust(hi.id), Intent.FieldLog, Intent.FieldRecord)
            }
            FieldKind.PROFILE_MAT -> listOf(
                Intent.FieldPlace(f.cards.first { it.role == FieldCardRole.COMMISSIONED }.id, SLOT_COMMISSIONED),
                Intent.FieldPlace(f.cards.first { it.role == FieldCardRole.LOADED }.id, SLOT_LOADED),
                Intent.FieldAdjust(EXPORT), Intent.FieldLog, Intent.FieldRecord,
            )
            FieldKind.SHADE_FRAME -> {
                val all = f.zones.mapNotNull { sampleAt(case, it.id) }
                listOf(all.maxBy { it.perPanelW }, all.minBy { it.perPanelW }).flatMap { listOf(Intent.FieldAdjust(it.key), Intent.FieldLog) } + Intent.FieldRecord
            }
            FieldKind.GRID_PROBE -> listOf(COND_FOUND to PORT_FEED, COND_FOUND to PORT_INVERTER, COND_REFERENCE to PORT_INVERTER, COND_REFERENCE to PORT_FEED)
                .flatMap { (c, p) -> listOf(Intent.FieldAdjust(c), Intent.FieldAdjust(p), Intent.FieldLog) } + Intent.FieldRecord
            FieldKind.ENERGY_LEDGER -> {
                val ticks = ticks(f)
                listOf(Intent.FieldAdjust(START + ticks.first().id), Intent.FieldAdjust(END + ticks.last().id), Intent.FieldLog, Intent.FieldRecord)
            }
            FieldKind.CHRONOLOGY ->
                f.beats.map { b -> Intent.FieldPlace(f.events.first { it.beat == b.id }.id, b.id) } + Intent.FieldLog + Intent.FieldRecord
            FieldKind.CONTROLLER_ANALYZER ->
                listOf(MODE_COLD, COND_FOUND, COND_REFERENCE).flatMap { listOf(Intent.FieldAdjust(it), Intent.FieldLog) } + Intent.FieldRecord
            FieldKind.TEMP_LOG -> {
                val all = f.temps.mapNotNull { sampleAt(case, it.id) }
                val pick = listOf(all.first { !it.permitted }, all.first { it.permitted && it.ambC < it.limitC })
                pick.flatMap { listOf(Intent.FieldAdjust(it.key), Intent.FieldLog) } + Intent.FieldRecord
            }
            FieldKind.CHARGE_TRACE -> {
                val all = f.points.mapNotNull { p -> sampleAt(case, "pt:${p.id}")?.let { p.id to it } }
                val lo = all.first { (_, x) -> draw(x.batteryW, x.surplusW) == Draw.FULL }.first
                // The reduced level nearest the inspected battery.
                val hi = all.filter { (_, x) -> draw(x.batteryW, x.surplusW) == Draw.REDUCED }.minBy { (_, x) -> abs(x.soc - case.sim.socPercent) }.first
                listOf(
                    Intent.FieldAdjust(lo), Intent.FieldPlace(lo, SLOT_A), Intent.FieldAdjust(hi), Intent.FieldPlace(hi, SLOT_B),
                    Intent.FieldLog, Intent.FieldRecord,
                )
            }
        }
    }
}

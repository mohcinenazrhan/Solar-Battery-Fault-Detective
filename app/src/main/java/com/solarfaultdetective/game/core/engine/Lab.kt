package com.solarfaultdetective.game.core.engine

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

/**
 * Solar Lab: an unscored sandbox over the same pure [SimView] model the callouts use. Nothing here touches callout saves,
 * score, XP, badges or the daily job; the screen keeps one [LabState] in memory only (saveable across configuration).
 *
 * Instantaneous flows come from [SimView] (PV feeds the house first, surplus charges the battery subject to the taper near
 * full and the cold-temperature hold, the battery covers any shortfall, leftover surplus is exported). On top of that the lab
 * adds the physical bounds a time-stepping sandbox needs: an empty battery cannot discharge (the grid imports the rest),
 * and, as in C06, with the grid unavailable this virtual inverter waits in GRID WAIT: no solar is delivered, the battery
 * holds and nothing is exported, so the house has no supply until the grid returns.
 */
enum class LabSun(val label: String, val lightWm2: Int, val short: String) {
    NIGHT("Night", 0, "Dark, no sun"),
    DUSK("Sunset", 120, "Low evening light"),
    CLOUDY("Cloudy", 320, "Overcast"),
    BRIGHT("Bright", 620, "Clear morning"),
    FULL("Full sun", 860, "Clear midday"),
}

enum class LabLoad(val label: String, val watts: Int, val short: String) {
    STANDBY("Standby", 300, "Fridge and standby"),
    NORMAL("Normal", 700, "Lights and devices"),
    EVENING("Evening", 1400, "Cooking and TV"),
    SPIKE("Spike", 3200, "Big appliance on"),
}

enum class LabTemp(val label: String, val batteryC: Int, val ambientC: Int, val short: String) {
    MILD("Mild", 20, 18, "Battery 20 °C"),
    COLD("Cold", 2, 0, "Battery 2 °C"),
}

enum class LabPreset(val label: String, val detail: String) {
    SUNSET("Sunset", "Sun goes down with the evening load on"),
    LOAD_SPIKE("Load spike", "A big appliance in the afternoon"),
    NEAR_FULL("Near-full battery", "Bright sun, battery almost full"),
    COLD_BATTERY("Cold battery", "Sunny frosty morning"),
}

/** One energy path in the house right now. */
enum class LabNode(val label: String) { SOLAR("Solar"), BATTERY("Battery"), GRID("Grid"), HOUSE("House") }

data class LabFlow(val from: LabNode, val to: LabNode, val watts: Int)

@Serializable
data class LabState(
    val sun: LabSun = LabSun.FULL,
    val load: LabLoad = LabLoad.NORMAL,
    val gridOn: Boolean = true,
    val temp: LabTemp = LabTemp.MILD,
    /** Charge the run started from; Reset returns here. Multiple of [Lab.SOC_STEP]. */
    val startSoc: Int = 50,
    val soc: Double = 50.0,
    val minutes: Int = 0,
    /** Totals since the start of the run, in Wh. */
    val solarWh: Double = 0.0,
    val loadWh: Double = 0.0,
    val chargeWh: Double = 0.0,
    val dischargeWh: Double = 0.0,
    val importWh: Double = 0.0,
    val exportWh: Double = 0.0,
    val unservedWh: Double = 0.0,
    /** Solar held back with nowhere to go (Solar Lab Pro only). */
    val curtailedWh: Double = 0.0,
    /** Charge at the start of the most recent step; negative before the first step. */
    val lastStepFromSoc: Double = -1.0,
    val lastStepMinutes: Int = 0,
    val stepMinutes: Int = 30,
)

/** Everything the lab shows for one instant. Balance: solar + discharge + import == served + charge + export. */
data class LabReading(
    val lightWm2: Int,
    val pvAvailableW: Int,
    val pvW: Int,
    val pvVoltageV: Int,
    val loadW: Int,
    val servedW: Int,
    val chargeW: Int,
    val dischargeW: Int,
    val importW: Int,
    val exportW: Int,
    val inverter: String,
    val stage: String,
    val event: String,
    val chargeAllowed: Boolean,
    val soc: Double,
    /** Solar the inverter holds back because nothing can take it (Solar Lab Pro islands only; the simple lab never curtails). */
    val curtailedW: Int = 0,
    /** Whether a live grid is behind this reading; with none, a clipped step is curtailed or unserved instead of traded. */
    val gridLive: Boolean = true,
) {
    val unservedW: Int get() = loadW - servedW
    /** Positive charging, negative supplying the house. */
    val batteryW: Int get() = chargeW - dischargeW
    val balanced: Boolean get() = pvW + dischargeW + importW == servedW + chargeW + exportW

    /** Non-zero paths, largest first within each source: solar to house/battery/grid, battery to house, grid to house. */
    fun flows(): List<LabFlow> = listOf(
        LabFlow(LabNode.SOLAR, LabNode.HOUSE, minOf(pvW, servedW)),
        LabFlow(LabNode.SOLAR, LabNode.BATTERY, chargeW),
        LabFlow(LabNode.SOLAR, LabNode.GRID, exportW),
        LabFlow(LabNode.BATTERY, LabNode.HOUSE, dischargeW),
        LabFlow(LabNode.GRID, LabNode.HOUSE, importW),
    ).filter { it.watts > 0 }
}

object Lab {
    const val CAPACITY_WH = 10_000
    const val TAPER_START = 90.0
    const val CHARGE_MIN_C = 5
    const val SOC_STEP = 5
    val STEP_CHOICES = listOf(15, 30, 60)
    /**
     * Watts of AC solar per W/m² of light for the virtual array: a 4.2 kWp array (STC nameplate) gives about 3.5 kW AC at
     * 1000 W/m² once hot-cell and conversion losses are taken (about 0.83 performance ratio), and about 3 kW at 860 W/m² like the callouts.
     */
    const val ARRAY_KWP = 4.2
    private const val W_PER_LIGHT = 3.5
    /** Usable battery energy and the battery's charge/discharge rating. */
    const val BATTERY_KWH = 10
    const val BATTERY_KW = 5
    /** Integration step; one virtual minute keeps the taper and the empty/full bounds exact enough for display. */
    private const val DT_MIN = 1

    fun preset(p: LabPreset, stepMinutes: Int = 30): LabState = when (p) {
        LabPreset.SUNSET -> fresh(LabSun.DUSK, LabLoad.EVENING, gridOn = true, LabTemp.MILD, startSoc = 80, stepMinutes)
        LabPreset.LOAD_SPIKE -> fresh(LabSun.BRIGHT, LabLoad.SPIKE, gridOn = true, LabTemp.MILD, startSoc = 70, stepMinutes)
        LabPreset.NEAR_FULL -> fresh(LabSun.FULL, LabLoad.NORMAL, gridOn = true, LabTemp.MILD, startSoc = 95, stepMinutes)
        LabPreset.COLD_BATTERY -> fresh(LabSun.BRIGHT, LabLoad.NORMAL, gridOn = true, LabTemp.COLD, startSoc = 55, stepMinutes)
    }

    private fun fresh(sun: LabSun, load: LabLoad, gridOn: Boolean, temp: LabTemp, startSoc: Int, stepMinutes: Int) =
        LabState(sun = sun, load = load, gridOn = gridOn, temp = temp, startSoc = startSoc, soc = startSoc.toDouble(), stepMinutes = stepMinutes)

    /** Back to the starting charge at 0 minutes with the current conditions; totals cleared. */
    fun reset(s: LabState): LabState =
        LabState(sun = s.sun, load = s.load, gridOn = s.gridOn, temp = s.temp, startSoc = s.startSoc, soc = s.startSoc.toDouble(), stepMinutes = s.stepMinutes)

    /** Changing the starting charge starts a new run from it. Bounded to 0..100 in [SOC_STEP] steps. */
    fun withStartSoc(s: LabState, soc: Int): LabState = reset(s.copy(startSoc = (soc / SOC_STEP * SOC_STEP).coerceIn(0, 100)))

    /** The authored-style parameters for the current instant, so [SimView] computes the same flows a callout would. */
    fun params(s: LabState, soc: Double = s.soc): SimParams {
        val light = s.sun.lightWm2
        val pv = if (s.gridOn) (light * W_PER_LIGHT).roundToInt() else 0
        return SimParams(
            pvVoltageV = if (light > 0) 360 + light / 50 else 0, pvPowerW = pv, loadW = s.load.watts,
            socPercent = soc, batteryCapacityWh = CAPACITY_WH, sampleMinutes = 0, gridConnected = s.gridOn,
            condition = if (light == 0) SimCondition.NIGHT else SimCondition.DAY, irradianceWm2 = light,
            batteryTempC = s.temp.batteryC, ambientC = s.temp.ambientC, chargeMinTempC = CHARGE_MIN_C,
            taperStartPercent = TAPER_START, batteryCoversLoad = true,
        )
    }

    fun read(s: LabState, soc: Double = s.soc): LabReading {
        val v = SimView(params(s, soc), faultActive = false, lockout = false, minutes = 0)
        val available = (s.sun.lightWm2 * W_PER_LIGHT).roundToInt()
        if (!s.gridOn) {
            // C06 behaviour: the inverter waits for the grid. Nothing flows; the house has no supply.
            return LabReading(
                s.sun.lightWm2, available, 0, v.pvVoltageV, s.load.watts, 0, 0, 0, 0, 0,
                v.inverterStatus, "Standby", v.eventCode, v.tempOk, soc, gridLive = false,
            )
        }
        val charge = v.chargeW
        // An empty battery has nothing to give; the grid covers the rest.
        val discharge = if (soc <= 0.0) 0 else v.dischargeW
        val served = s.load.watts
        val import = (served - v.pvPowerW - discharge).coerceAtLeast(0)
        val stage = stage(v, charge, discharge, soc)
        return LabReading(
            s.sun.lightWm2, available, v.pvPowerW, v.pvVoltageV, s.load.watts, served, charge, discharge, import, v.exportW,
            v.inverterStatus, stage, v.eventCode, v.tempOk, soc,
        )
    }

    /** Solar the virtual array could make in this light, before anything decides where it goes. */
    fun pvAvailableW(sun: LabSun): Int = (sun.lightWm2 * W_PER_LIGHT).roundToInt()

    /** Battery stage label shared by the simple lab and Pro. */
    internal fun stage(v: SimView, charge: Int, discharge: Int, soc: Double): String = when {
        charge > 0 -> v.chargeStage
        discharge > 0 -> "Discharging"
        !v.tempOk && v.surplusW > 0 -> v.chargeStage
        soc >= 100.0 && v.surplusW > 0 -> "Full"
        soc <= 0.0 -> "Empty"
        else -> "Idle"
    }

    /** Advances the virtual clock by [minutes], accruing charge or discharge minute by minute within 0..100%. */
    fun step(s: LabState, minutes: Int = s.stepMinutes): LabState = integrate(s, minutes) { read(s, it) }

    /**
     * The shared time stepper: [readAt] gives the instant for a charge level (simple lab or a Pro topology). When the 0..100%
     * bound clips a minute, the clipped share is traded with a live grid, or curtailed / left unserved without one.
     */
    internal fun integrate(s: LabState, minutes: Int, readAt: (Double) -> LabReading): LabState {
        if (minutes <= 0) return s
        var soc = s.soc
        var solar = s.solarWh; var load = s.loadWh; var charge = s.chargeWh; var discharge = s.dischargeWh
        var imp = s.importWh; var exp = s.exportWh; var unserved = s.unservedWh; var curtailed = s.curtailedWh
        var t = 0
        while (t < minutes) {
            val dt = minOf(DT_MIN, minutes - t)
            val r = readAt(soc)
            val h = dt / 60.0
            // Stored energy, after conversion and cell losses each way (see SimView.storedW).
            val netWh = (r.chargeW * SimView.CHARGE_EFF - r.dischargeW / SimView.DISCHARGE_EFF) * h
            // Bound the energy actually stored or drawn by the room left in the battery.
            val stored = netWh.coerceIn(-soc / 100.0 * CAPACITY_WH, (100.0 - soc) / 100.0 * CAPACITY_WH)
            val scale = if (netWh == 0.0) 1.0 else stored / netWh
            soc = snap((soc + stored / CAPACITY_WH * 100.0).coerceIn(0.0, 100.0))
            // When the bound clips a step, the clipped share is exported (charging) or imported (discharging) instead.
            val cWh = r.chargeW * h * (if (netWh > 0) scale else 1.0)
            val dWh = r.dischargeW * h * (if (netWh < 0) scale else 1.0)
            val clipC = r.chargeW * h - cWh
            val clipD = r.dischargeW * h - dWh
            charge += cWh; discharge += dWh
            unserved += r.unservedW * h; curtailed += r.curtailedW * h
            if (r.gridLive) {
                solar += r.pvW * h; load += r.servedW * h
                exp += r.exportW * h + clipC
                imp += r.importW * h + clipD
            } else {
                solar += r.pvW * h - clipC; curtailed += clipC
                load += r.servedW * h - clipD; unserved += clipD
                exp += r.exportW * h; imp += r.importW * h
            }
            t += dt
        }
        return s.copy(
            soc = soc, minutes = s.minutes + minutes,
            solarWh = solar, loadWh = load, chargeWh = charge, dischargeWh = discharge,
            importWh = imp, exportWh = exp, unservedWh = unserved, curtailedWh = curtailed,
            lastStepFromSoc = s.soc, lastStepMinutes = minutes,
        )
    }

    /** Removes floating-point dust so a battery that reached a bound reads exactly 0% or 100%. */
    private fun snap(soc: Double): Double = when {
        soc < 1e-6 -> 0.0
        soc > 100.0 - 1e-6 -> 100.0
        else -> soc
    }

    /** Plain-language explanation of the current instant. Simulation only; no equipment procedure. */
    fun explain(s: LabState, r: LabReading = read(s)): String = when {
        !s.gridOn -> "The grid is unavailable, so this virtual inverter waits (GRID WAIT), as in the Grid Not Available case. " +
            "No solar is delivered, the battery holds and nothing is exported."
        r.dischargeW > 0 && r.pvW == 0 -> "No sun, so the battery supplies the house. That is normal discharge, not a fault."
        r.dischargeW > 0 -> "The house uses more than the panels make, so the battery covers the gap. Normal behaviour."
        r.importW > 0 && r.soc <= 0.0 -> "The battery is empty, so the grid supplies what solar cannot."
        !r.chargeAllowed && r.pvW > r.servedW -> "The battery is below ${CHARGE_MIN_C} °C, so charging is held. Spare solar is exported until it warms."
        r.stage == "Taper" -> "Near full, the battery's charge limit falls toward 0 W, so it takes less and less. The rest of the surplus is exported. Expected, not a fault."
        r.stage == "Full" -> "The battery is full and accepts nothing more. All spare solar is exported."
        r.chargeW > 0 -> "Solar covers the house first, and the spare charges the battery."
        r.pvW > 0 && r.pvW == r.servedW -> "Solar exactly covers the house."
        else -> "Nothing to charge or cover right now."
    }

    private val json = Json { ignoreUnknownKeys = true }

    /** Compact round trip for rememberSaveable; a bad or older bundle starts a fresh lab. */
    fun encode(s: LabState): String = json.encodeToString(s)
    fun decode(raw: String?): LabState = raw?.let { runCatching { json.decodeFromString<LabState>(it) }.getOrNull() } ?: LabState()
}

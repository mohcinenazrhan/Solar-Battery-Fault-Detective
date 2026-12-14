package com.solarfaultdetective.game.core.engine

import java.util.Locale

/**
 * Pure, deterministic snapshot of the virtual house. One instance drives the HUD telemetry, every
 * tool reading, the event log text, component checks and the verification before/after values, so
 * they cannot disagree. All values are synthetic.
 *
 * Model: PV feeds house load first; the remaining surplus charges the battery only while the charge
 * path is closed AND the battery controller permits charging AND the system is not in the virtual
 * lockout. Energy added is charge power times elapsed virtual minutes. Observation cases (night, shade)
 * carry no fault; when PV falls short of the load the battery covers the deficit. State of charge stays within 0..100%.
 */
/** A low that recurs at one time of day while the light stays steady. */
data class Dip(val time: String, val days: Int, val lightMin: Int, val lightMax: Int)

class SimView(
    val params: SimParams,
    /** True until the matching symbolic repair has been applied. */
    val faultActive: Boolean,
    /** Virtual safe state is depicted as inhibiting charge and export. */
    val lockout: Boolean,
    /** Virtual minutes elapsed since the start of the sample window. */
    val minutes: Int,
    /** True for the comparison sample (daylight, or the shadow has passed). Only authored after-values change. */
    val after: Boolean = false,
) {
    /** Faults that raise the inverter warning. A stale gateway feed is a data problem, not an inverter one. */
    private val serviceFault: Boolean get() =
        // An open string is silent: the inverter runs normally on its other input and raises nothing (C19).
        faultActive && params.fault != FaultKind.NONE && !feedFault && params.fault != FaultKind.INPUT_OPEN
    val feedStale: Boolean get() = faultActive && params.fault == FaultKind.STALE_FEED
    /** A fresh gateway feed whose source sensor reads high: the data is current but wrong. */
    val sensorBiased: Boolean get() = faultActive && params.fault == FaultKind.SENSOR_BIAS
    private val feedFault: Boolean get() =
        params.fault == FaultKind.STALE_FEED || params.fault == FaultKind.SENSOR_BIAS || params.fault == FaultKind.SIGN_INVERTED
    /** A fresh gateway feed whose grid channel reports export and import with the sign swapped (C18). */
    val signInverted: Boolean get() = faultActive && params.fault == FaultKind.SIGN_INVERTED
    /** C17: the grid state the dashboard shows. A frozen sample keeps the state it recorded; otherwise it follows the house. */
    val feedGridConnected: Boolean get() = if (feedStale && params.staleGridConnected != null) params.staleGridConnected else gridConnected
    val feedStatus: String get() = if (feedGridConnected) "Online · grid connected" else "Offline · grid lost"
    val profileMismatch: Boolean get() = faultActive && params.fault == FaultKind.PROFILE_MISMATCH
    val loadW: Int get() = if (after && params.afterLoadW >= 0) params.afterLoadW else params.loadW
    val gridConnected: Boolean get() = if (after) params.afterGridConnected ?: params.gridConnected else params.gridConnected
    /** Age of the gateway's newest sample in virtual minutes; a refreshed feed is under a minute old. */
    val feedAgeMin: Int get() = if (feedStale) params.staleAgeMin else 0
    /** What the gateway dashboard shows for house load: the old snapshot while stale, otherwise the live value. */
    val gatewayLoadW: Int get() = when {
        feedStale -> params.staleLoadW
        sensorBiased -> if (params.sensorScalePercent > 0) loadW * params.sensorScalePercent / 100 else loadW + params.sensorBiasW
        else -> loadW
    }
    val profileText: String get() = if (profileMismatch) params.profileLoaded else params.profileCommissioned
    val pathClosed: Boolean get() = !(faultActive && params.fault == FaultKind.PATH_OPEN)
    /** Whether charging is allowed overall: the pack's own permission and any configured or received charge limit. */
    val bmsPermits: Boolean get() = !(faultActive && params.fault == FaultKind.CONTROLLER_HOLD) && tempOk
    /** The pack's own permission only. With a site or stale limit holding (see [SimParams.holdSource]) the pack still permits. */
    val packPermits: Boolean get() = tempOk && !(faultActive && params.fault == FaultKind.CONTROLLER_HOLD && params.holdSource.isBlank())
    /** Plain text naming what holds charge when it is a limit rather than the pack; blank otherwise. */
    val holdNote: String get() = if (!(faultActive && params.fault == FaultKind.CONTROLLER_HOLD) || !tempOk) "" else when (params.holdSource) {
        HOLD_SITE_LIMIT -> "Pack permits · site charge limit 0 A"
        HOLD_STALE_LIMIT -> "Pack permits · inverter keeps a stale 0 A limit"
        else -> ""
    }

    /** What the array would deliver at its maximum power point in this sample, before anything limits it. */
    private val mppPvW: Int get() = if (after && params.afterPvPowerW >= 0) params.afterPvPowerW else params.pvPowerW
    /**
     * An export-limiting profile cannot "hold back" harvested power: the inverter moves the array off its maximum power point
     * and harvests only what the house and battery take. In the virtual safe state the inverter is isolated and harvests nothing.
     */
    private val curtailing: Boolean get() = profileMismatch && !lockout
    /** No utility and no backup circuit: anti-islanding holds the inverter, so nothing flows at all. */
    val islanded: Boolean get() = !gridConnected && !params.backupCircuit
    /** C19: the open input carries nothing while the fault is active; the other input gives its share of the array. */
    val inputOpen: Boolean get() = faultActive && params.fault == FaultKind.INPUT_OPEN
    val input1W: Int get() = if (params.openInputPercent <= 0) mppPvW else mppPvW * (100 - params.openInputPercent) / 100
    val input2W: Int get() = if (params.openInputPercent <= 0 || inputOpen) 0 else mppPvW * params.openInputPercent / 100
    /** C20: the AC cable's rise at full export, and the inverter's terminal voltage while exporting (what its trip limit watches). */
    val riseV: Int get() = if (faultActive && params.fault == FaultKind.VOLTAGE_RISE) params.cableRiseV else params.fixedRiseV
    val terminalV: Int get() = params.gridVoltageV + riseV
    /** Exporting would put the terminals at or above the trip limit, so the inverter keeps disconnecting. */
    val voltageTripped: Boolean get() = params.tripVoltageV > 0 && gridConnected && terminalV >= params.tripVoltageV
    /** C21: the array's insulation reading, and whether it is below the inverter's start limit (the inverter waits). */
    val isoReadKohm: Int get() = if (faultActive && params.fault == FaultKind.INSULATION_LOW) params.isoKohm else params.fixedIsoKohm
    val isoBlocked: Boolean get() = params.isoLimitKohm > 0 && isoReadKohm < params.isoLimitKohm
    val pvPowerW: Int get() = when {
        lockout || islanded || voltageTripped || isoBlocked -> 0
        inputOpen -> input1W
        curtailing -> minOf(mppPvW, loadW + chargeW)
        else -> mppPvW
    }
    /** Off the maximum power point the string voltage rises toward open circuit (about 1.2 × the working voltage). */
    val pvVoltageV: Int get() {
        val v = if (after && params.afterPvVoltageV >= 0) params.afterPvVoltageV else params.pvVoltageV
        return when {
            curtailing && pvPowerW < mppPvW -> Math.round(v * CURTAIL_V_RATIO).toInt()
            // Not converting (tripped or waiting to start): a lit array sits at its open-circuit voltage.
            (voltageTripped || isoBlocked) && mppPvW > 0 -> Math.round(v * OPEN_CIRCUIT_RATIO).toInt()
            // Isolated in the safe state, a lit array sits at its open-circuit voltage (C06 authors its own as-found value).
            lockout && mppPvW > 0 -> Math.round(v * OPEN_CIRCUIT_RATIO).toInt()
            else -> v
        }
    }
    val lightWm2: Int get() = if (after && params.afterIrradianceWm2 >= 0) params.afterIrradianceWm2 else params.irradianceWm2
    val timeLabel: String get() = if (after && params.afterTimeLabel.isNotBlank()) params.afterTimeLabel else params.timeLabel
    val condition: SimCondition get() = if (after) SimCondition.DAY else params.condition

    val batteryTempC: Int? get() = if (after && params.afterBatteryTempC != null) params.afterBatteryTempC else params.batteryTempC
    val ambientC: Int? get() = if (after && params.afterAmbientC != null) params.afterAmbientC else params.ambientC
    /** Fictional temperature protection: charging is permitted only at or above the model's minimum. */
    val tempOk: Boolean get() {
        val min = params.chargeMinTempC ?: return true
        return (batteryTempC ?: Int.MAX_VALUE) >= min
    }
    /** State of charge at the start of this sample (the comparison sample may start lower). */
    val startSocPercent: Double get() = if (after && params.afterSocPercent >= 0) params.afterSocPercent else params.socPercent
    /** The taper's charge limit at this level: the full rating at the taper start, falling with the square of the room left, down to the tail. */
    private val taperCapW: Int get() {
        val start = params.taperStartPercent
        if (start < 0 || startSocPercent < start) return Int.MAX_VALUE
        val r = ((100.0 - startSocPercent) / (100.0 - start)).coerceIn(0.0, 1.0)
        // A real charger finishes at a small tail current rather than creeping toward zero, so full is reached in finite time.
        return maxOf(Math.round(params.batteryMaxChargeW * r * r).toInt(), TAIL_W)
    }
    /** The most the battery will take right now: its rating, lowered by the taper near full. */
    val chargeLimitW: Int get() = if (startSocPercent >= 100.0) 0 else minOf(params.batteryMaxChargeW, taperCapW)
    val taperActive: Boolean get() = !lockout && pathClosed && bmsPermits && startSocPercent < 100.0 && taperCapW < params.batteryMaxChargeW && surplusW > taperCapW

    /** Spare solar the array could give beyond the house load (taken at the maximum power point, so a curtailed array still shows it). */
    val surplusW: Int get() = ((if (voltageTripped || isoBlocked) 0 else if (inputOpen) input1W else mppPvW) - loadW).coerceAtLeast(0)
    /** A battery already at 100% accepts nothing; a taper limits power near full. */
    val chargeW: Int get() = if (!lockout && !islanded && pathClosed && bmsPermits && startSocPercent < 100.0) minOf(surplusW, chargeLimitW) else 0
    /** Battery output covering a shortfall. Observation cases (non-DAY condition) and heavy-load cases model it. */
    val dischargeW: Int get() =
        if (lockout || islanded || startSocPercent <= 0.0 || (params.condition == SimCondition.DAY && !params.batteryCoversLoad)) 0
        else (loadW - pvPowerW).coerceIn(0, params.batteryMaxDischargeW)
    val modelsStage: Boolean get() = params.chargeMinTempC != null || params.taperStartPercent >= 0
    val chargeStage: String get() = when {
        !tempOk -> "Held · cold"
        taperActive -> "Taper"
        chargeW > 0 -> "Bulk"
        else -> "Idle"
    }
    /** Positive = charging, negative = battery supplying the house. */
    val netBatteryW: Int get() = chargeW - dischargeW
    /** A disconnected grid exports nothing; a mismatched control profile also holds export back (curtailed). */
    val exportW: Int get() = if (lockout || !gridConnected || profileMismatch) 0 else surplusW - chargeW
    /** Power drawn from the grid when solar (and any battery output) falls short of the house and charge. In the safe state the grid carries the house. */
    val importW: Int get() = if (!gridConnected) 0 else (loadW + chargeW - pvPowerW - dischargeW).coerceAtLeast(0)
    /**
     * House load actually supplied. None of the authored houses has a backup circuit, so with the utility gone and the inverter
     * waiting (anti-islanding) nothing supplies the house: it is dark, and [loadW] is only the demand waiting for supply.
     */
    val servedLoadW: Int get() = if (islanded) 0 else if (!gridConnected) minOf(loadW, pvPowerW + dischargeW) else loadW
    /** Signed grid flow at the local meter: + export, − import. */
    val netGridW: Int get() = exportW - importW
    /** The dashboard's grid figure: the local flow, sign-swapped while the C18 fault is active. */
    val dashboardGridW: Int get() = if (signInverted) -netGridW else netGridW
    /** Array power the light could give before the inverter's rating caps it (C16). */
    val availablePvW: Int get() = expectedPvW(lightWm2)
    val atRating: Boolean get() = params.inverterRatingW > 0 && pvPowerW >= params.inverterRatingW && availablePvW > params.inverterRatingW
    /** Surplus the inverter holds back because of the loaded profile. */
    val curtailedW: Int get() = if (curtailing) mppPvW - pvPowerW else 0

    /** Synthetic event code the controller log currently shows, derived from the injected fault and operating state. */
    val eventCode: String get() = when {
        faultActive && params.fault == FaultKind.PATH_OPEN -> "VIRTUAL_BATT_PATH_OPEN"
        faultActive && params.fault == FaultKind.CONTROLLER_HOLD -> "CHG_HOLD_ACTIVE"
        !tempOk -> "CHG_INHIBIT_COLD"
        sensorBiased -> if (params.sensorScalePercent > 0) "GW_SOURCE_SCALE" else "GW_SOURCE_OFFSET"
        voltageTripped -> "GRID_DISCONNECT"
        isoBlocked -> "START_ABORTED"
        signInverted -> "GW_GRID_DIR_MISMATCH"
        taperActive -> "CHG_TAPER_ACTIVE"
        feedStale -> "GW_SAMPLE_STALE"
        profileMismatch -> "PROFILE_MISMATCH"
        lockout -> "VIRTUAL_SAFE_LOCKOUT"
        !gridConnected -> "GRID_UNAVAILABLE"
        else -> "NO_ACTIVE_EVENT"
    }

    private val exportNote: String get() = when {
        exportW > 0 -> " Surplus is leaving the house instead of charging."
        !gridConnected -> " The grid is off, so nothing is exported."
        else -> ""
    }
    val inverterStatus: String get() = when {
        lockout -> "LOCKOUT"
        voltageTripped -> "GRID FAULT"
        isoBlocked -> "WAITING"
        serviceFault -> "WARNING"
        !gridConnected -> "GRID WAIT"
        // At night a hybrid inverter is not idle: it inverts battery power for the house. It only idles with nothing to supply.
        condition == SimCondition.NIGHT -> if (dischargeW > 0) "BATTERY MODE" else "STANDBY"
        else -> "NORMAL"
    }
    /**
     * Charge and discharge are measured at the battery system's AC side; conversion and storage lose about 5% each way
     * (about 90% round trip), so stored energy rises a little slower than charge power and falls a little faster than the house draws.
     */
    val storedW: Double get() = chargeW * CHARGE_EFF - dischargeW / DISCHARGE_EFF
    /**
     * Level after [minutes] of this sample, stepped minute by minute (as the Lab does) so the taper, the empty and full bounds and
     * the battery's limits apply as the level moves, not frozen at the starting level.
     */
    val socPercent: Double get() {
        var soc = startSocPercent.coerceIn(0.0, 100.0)
        if (minutes <= 0) return soc
        repeat(minutes) { soc = (soc + atSoc(soc).storedW / 60.0 / params.batteryCapacityWh * 100.0).coerceIn(0.0, 100.0) }
        return soc
    }
    /** This sample's operating point with the battery at [soc] at the start (no time elapsed). */
    private fun atSoc(soc: Double) = SimView(
        params.copy(socPercent = soc, afterSocPercent = if (after && params.afterSocPercent >= 0) soc else params.afterSocPercent),
        faultActive, lockout, 0, after,
    )
    /** Average charge power over the window (the level-dependent limit can lower it as the battery fills). */
    val windowChargeW: Int get() = if (minutes <= 0) chargeW
        else Math.round((socPercent - startSocPercent) / 100.0 * params.batteryCapacityWh / (minutes / 60.0) / CHARGE_EFF).toInt().coerceAtLeast(0)
    /** Terminal voltage of the fictional 16-cell LFP pack (51.2 V nominal) at this level, a little higher while charging and lower while discharging. */
    val batteryV: Double get() {
        val pts = LFP_CURVE
        val soc = socPercent
        val i = pts.indexOfLast { it.first <= soc }.coerceIn(0, pts.size - 2)
        val (s0, v0) = pts[i]; val (s1, v1) = pts[i + 1]
        val rest = v0 + (v1 - v0) * ((soc - s0) / (s1 - s0)).coerceIn(0.0, 1.0)
        return rest + when { chargeW > 0 -> 0.4; dischargeW > 0 -> -0.3; else -> 0.0 }
    }
    /** Battery DC current magnitude at the terminals. */
    val batteryA: Double get() = if (chargeW > 0) chargeW * CHARGE_EFF / batteryV else if (dischargeW > 0) dischargeW / DISCHARGE_EFF / batteryV else 0.0

    fun telemetry() = Telemetry(
        pvVoltageV = pvVoltageV, pvPowerW = pvPowerW, loadW = servedLoadW,
        socPercent = socPercent, inverterStatus = inverterStatus, gridConnected = gridConnected,
        bmsAllowsCharging = bmsPermits, batteryChargeW = chargeW, exportW = exportW, holdNote = holdNote,
        feedAgeText = if (feedFault) age(feedAgeMin) else "",
        gatewayLoadW = if (feedFault) gatewayLoadW else -1,
        lightWm2 = lightWm2,
        profileText = if (params.fault == FaultKind.PROFILE_MISMATCH) profileText else "",
        batteryTempC = batteryTempC, ambientC = ambientC, dischargeW = dischargeW,
        chargeStage = if (modelsStage) chargeStage else "",
        ratingW = params.inverterRatingW,
        feedStatusText = if (params.staleGridConnected != null) feedStatus else "",
        gridFlowW = if (params.fault == FaultKind.SIGN_INVERTED) netGridW else null,
        dashGridW = if (params.fault == FaultKind.SIGN_INVERTED) dashboardGridW else null,
    )

    /** What this array normally gives per W/m², taken from the clear comparison sample. */
    private val wattsPerLight: Double get() {
        val pv = if (params.afterPvPowerW >= 0) params.afterPvPowerW else params.pvPowerW
        val irr = if (params.afterIrradianceWm2 >= 0) params.afterIrradianceWm2 else params.irradianceWm2
        return if (irr > 0) pv.toDouble() / irr else 0.0
    }

    /** What this array normally gives at [lightWm2], from the clear comparison sample. */
    fun expectedPvW(lightWm2: Int): Int = Math.round(lightWm2 * wattsPerLight).toInt()

    /** True when [pvW] is well below what [lightWm2] normally gives. */
    fun isLow(lightWm2: Int, pvW: Int): Boolean = wattsPerLight > 0 && pvW < LOW_RATIO * lightWm2 * wattsPerLight

    /** The earlier samples plus the sample on screen, each flagged low or normal for its light. Empty when the case has no trace. */
    fun traceRows(): List<TraceRow> =
        if (params.trace.isEmpty()) emptyList()
        else params.trace.map { TraceRow(it.label, it.lightWm2, it.pvPowerW, isLow(it.lightWm2, it.pvPowerW), false) } +
            TraceRow("Now · $timeLabel", lightWm2, pvPowerW, isLow(lightWm2, pvPowerW), true)

    /** The recurring low at one time of day across the trace and the inspected sample, if there is exactly one. */
    fun recurringDip(): Dip? {
        if (params.trace.isEmpty()) return null
        val rows = params.trace + TracePoint("Now $timeLabelBefore", params.irradianceWm2, params.pvPowerW)
        val byTime = rows.groupBy { it.label.substringAfterLast(' ') }
        val dips = byTime.filter { (_, r) -> r.size >= 2 && r.all { isLow(it.lightWm2, it.pvPowerW) } }
        val others = byTime.filter { (k, r) -> k !in dips && r.any { isLow(it.lightWm2, it.pvPowerW) } }
        val lights = rows.map { it.lightWm2 }
        val steady = lights.max() - lights.min() <= lights.max() / 10
        if (dips.size != 1 || others.isNotEmpty() || !steady) return null
        val (time, hits) = dips.entries.first()
        return Dip(time, hits.size, lights.min(), lights.max())
    }

    private val timeLabelBefore: String get() = params.timeLabel.ifBlank { "" }

    /** The comparison sample as a fresh view (start of its window), used by forecast tokens in authored text. */
    private fun comparison() = SimView(params, faultActive = false, lockout = false, minutes = 0, after = true)

    /** The comparison operating point with the fault still present (C18's second direction), at the start of its window. */
    private fun loaded() = SimView(params, faultActive = faultActive, lockout = false, minutes = 0, after = true)

    /** Short controller status used by the optional verification check. */
    fun controllerStatus(): String =
        "path ${if (pathClosed) "closed" else "open"} · " + holdNote.ifBlank { "BMS ${if (bmsPermits) "permits" else "holds"}" }

    /** Replaces simulation tokens in authored text with values from this state. */
    fun fill(template: String): String {
        if ('{' !in template) return template
        // The array's DC current: the inverter's AC solar output plus its conversion loss, over the string voltage.
        val amps = if (pvVoltageV > 0) pvPowerW / INVERTER_EFF / pvVoltageV else 0.0
        val afterPv = if (params.afterPvPowerW >= 0) params.afterPvPowerW else params.pvPowerW
        val afterLight = if (params.afterIrradianceWm2 >= 0) params.afterIrradianceWm2 else params.irradianceWm2
        val cmp = comparison()
        val baseLoad = if (params.afterLoadW >= 0) params.afterLoadW else params.loadW
        val tokens = mapOf(
            "battC" to "${batteryTempC ?: 0}", "ambC" to "${ambientC ?: 0}", "tempMin" to "${params.chargeMinTempC ?: 0}",
            "afterBattC" to "${cmp.batteryTempC ?: 0}", "afterAmbC" to "${cmp.ambientC ?: 0}",
            "stage" to chargeStage, "afterStage" to cmp.chargeStage,
            "afterSoc" to pct(cmp.startSocPercent), "taperStart" to pct(params.taperStartPercent.coerceAtLeast(0.0)), "taperW" to "$chargeLimitW",
            "battV" to "%.1f".format(Locale.US, batteryV), 
            // What the inverter sees on its battery input: the pack voltage through a closed link, nothing through an open one.
            "invBattV" to if (pathClosed) "%.1f".format(Locale.US, batteryV) else "0.0",
            "battA" to "%.1f".format(Locale.US, batteryA),
            "battDcW" to "${Math.round(batteryA * batteryV)}",
            "loadA" to "%.1f".format(Locale.US, servedLoadW / AC_V), "gridA" to "%.1f".format(Locale.US, kotlin.math.abs(netGridW) / AC_V),
            "afterChargeW" to "${cmp.chargeW}", "afterSurplusW" to "${cmp.surplusW}", "afterExportW" to "${cmp.exportW}",
            "afterLoadW" to "${cmp.loadW}", "baseLoadW" to "$baseLoad", "branchW" to "${(params.loadW - baseLoad).coerceAtLeast(0)}",
            "afterDischargeW" to "${cmp.dischargeW}", "servedW" to "$servedLoadW", "mppW" to "$mppPvW",
            "pvKw" to kw(pvPowerW), "pvW" to "$pvPowerW", "pvV" to "$pvVoltageV",
            "pvA" to "%.1f".format(Locale.US, amps), "loadW" to "$loadW",
            "gwAge" to age(feedAgeMin), "gwLoadW" to "$gatewayLoadW", "profile" to profileText,
            "loadedProfile" to params.profileLoaded, "commissionedProfile" to params.profileCommissioned,
            "curtailW" to "$curtailedW",
            "surplusW" to "$surplusW", "surplusKw" to kw(surplusW), "chargeW" to "$chargeW", "exportW" to "$exportW",
            "dischargeW" to "$dischargeW", "irr" to "$lightWm2", "time" to timeLabel,
            "afterPvKw" to kw(afterPv), "afterPvW" to "$afterPv", "afterIrr" to "$afterLight",
            "afterTime" to params.afterTimeLabel.ifBlank { params.timeLabel },
            "soc" to pct(socPercent), "inverter" to inverterStatus,
            "path" to if (pathClosed) "CLOSED" else "OPEN",
            "bms" to if (bmsPermits) "permits" else "withholds",
            "grid" to if (gridConnected) "connected" else "off",
            "event" to eventCode, "exportNote" to exportNote,
            "biasW" to "${if (params.sensorScalePercent > 0) params.loadW * params.sensorScalePercent / 100 - params.loadW else params.sensorBiasW}",
            "scaleX" to scaleText(params.sensorScalePercent),
            "afterGwLoadW" to "${cmp.gatewayLoadW}",
            "pathFixChargeW" to "${SimView(params, faultActive = false, lockout = false, minutes = 0).chargeW}",
            "clearOnlyChargeW" to "${SimView(params, faultActive = true, lockout = false, minutes = 0, after = true).chargeW}",
            "ratingKw" to kw(params.inverterRatingW), "ratingW" to "${params.inverterRatingW}", "availW" to "$availablePvW",
            "afterAvailW" to "${cmp.availablePvW}",
            "feedStatus" to feedStatus, "afterFeedStatus" to cmp.feedStatus,
            "localFlow" to flowText(netGridW), "dashFlow" to flowText(dashboardGridW), "importW" to "$importW",
            "loadedLocalFlow" to flowText(loaded().netGridW), "loadedDashFlow" to flowText(loaded().dashboardGridW),
            "dipTime" to (recurringDip()?.time ?: ""), "dipDays" to "${recurringDip()?.days ?: 0}",
            "lightMin" to "${recurringDip()?.lightMin ?: 0}", "lightMax" to "${recurringDip()?.lightMax ?: 0}",
            "in1W" to "$input1W", "in2W" to "$input2W", "in2SetW" to "${mppPvW * params.openInputPercent / 100}",
            "meterV" to "${params.gridVoltageV}", "riseV" to "$riseV", "termV" to "$terminalV", "tripV" to "${params.tripVoltageV}",
            "fixedTermV" to "${params.gridVoltageV + params.fixedRiseV}",
            "isoK" to "$isoReadKohm", "isoLimitK" to "${params.isoLimitKohm}", "fixedIsoK" to "${params.fixedIsoKohm}",
        )
        return tokens.entries.fold(template) { acc, (k, v) -> acc.replace("{$k}", v) }
    }

    companion object {
        /** Snapshot age as shown to the player; a refreshed feed reads "under 1 min". */
        fun age(min: Int) = when {
            min < 1 -> "under 1 min"
            min < 60 -> "$min min"
            else -> "${min / 60} h ${"%02d".format(Locale.US, min % 60)} min"
        }
        private const val LOW_RATIO = 0.75
        private const val CURTAIL_V_RATIO = 1.12
        /** Share of charge power that ends up stored, and stored energy needed per watt delivered (battery conversion + cell losses). */
        const val CHARGE_EFF = 0.95
        /** Tail charge power at which the fictional BMS finishes charging and reports full. */
        const val TAIL_W = 150
        /** Open-circuit over working voltage for a crystalline string (module- and temperature-dependent; about 1.2). */
        const val OPEN_CIRCUIT_RATIO = 1.2
        const val DISCHARGE_EFF = 0.95
        /** The inverter's DC-to-AC conversion efficiency for solar. */
        const val INVERTER_EFF = 0.97
        /** Nominal single-phase house voltage, for currents on AC cables. */
        const val AC_V = 230.0
        /** Rest voltage of a 16-cell LFP pack against state of charge (flat in the middle, steep at both ends). */
        private val LFP_CURVE = listOf(0.0 to 44.8, 10.0 to 50.4, 20.0 to 51.6, 50.0 to 52.3, 80.0 to 52.9, 90.0 to 53.3, 100.0 to 54.4)
        /** Signed grid flow as words: "exporting 2700 W", "importing 1500 W" or "0 W". */
        fun flowText(w: Int) = when {
            w > 0 -> "exporting $w W"
            w < 0 -> "importing ${-w} W"
            else -> "0 W"
        }
        fun kw(w: Int) = "%.1f".format(Locale.US, w / 1000.0)
        /** A reading ratio as "×2", "×1.5" or "×1" from a percentage. */
        fun scaleText(percent: Int) = "×" + "%.2f".format(Locale.US, percent / 100.0).trimEnd('0').trimEnd('.')
        fun pct(d: Double) = "%.1f".format(Locale.US, d).removeSuffix(".0") + "%"
    }
}

object Sim {
    /** The system as inspected: fault present, operating normally, no time elapsed. */
    fun faulted(case: CaseDef) = SimView(case.sim, faultActive = true, lockout = false, minutes = 0)

    /** The repaired (or comparison) system after the sample window: back in operation for the full window. */
    fun afterWindow(case: CaseDef) = SimView(case.sim, faultActive = false, lockout = false, minutes = case.sim.sampleMinutes, after = true)

    /**
     * Live state for a mission state. The fault clears when the symbolic repair is applied (phase
     * REPAIRED). The safe state inhibits energy until the verification window returns the system to
     * virtual operation. v1 saves that finished in DEBRIEF carry no window, so the authored window is assumed.
     * Observation cases show their comparison sample once the window has run.
     */
    fun at(case: CaseDef, s: MissionState): SimView {
        val minutes = when {
            s.sampleMinutes > 0 -> s.sampleMinutes
            s.phase == Phase.DEBRIEF -> case.sim.sampleMinutes
            else -> 0
        }
        return SimView(
            case.sim,
            faultActive = s.phase < Phase.REPAIRED,
            lockout = case.isService && (s.phase == Phase.SAFE || (s.phase == Phase.REPAIRED && s.sampleMinutes == 0)),
            minutes = minutes,
            after = sampleShown(case, s),
        )
    }

    /** True once the comparison sample is on screen: an observation case's window, or a service case that also clears its shade. */
    fun sampleShown(case: CaseDef, s: MissionState): Boolean =
        (!case.isService || case.sim.clearAfterRepair) && (s.sampleMinutes > 0 || s.phase == Phase.DEBRIEF)

    /** Rows of the generation trace as currently shown; empty until the case's trace clue is found (or the case is diagnosed). */
    fun traceRows(case: CaseDef, s: MissionState): List<TraceRow> =
        if (case.traceClue.isBlank() || (case.traceClue !in Engine.cluesFound(case, s) && s.phase < Phase.DIAGNOSED)) emptyList()
        else at(case, s).traceRows()

    private fun signed(w: Int) = if (w > 0) "+$w W" else "$w W"

    private fun permission(v: SimView) = when {
        v.bmsPermits -> "Active"
        !v.tempOk -> "Withheld (battery below allowed range)"
        v.holdNote.isNotBlank() -> "Withheld (${v.holdNote.substringAfter("· ")})"
        else -> "Withheld"
    }

    private fun sample(v: SimView): String {
        val time = if (v.timeLabel.isBlank()) "" else " · ${v.timeLabel}"
        return "${v.pvPowerW} W at ${v.lightWm2} W/m²$time"
    }

    /** One verification measurement, before (fault, operating) versus after (repaired, sample window). */
    fun reading(case: CaseDef, check: CheckDef): Reading {
        val b = faulted(case)
        val a = afterWindow(case)
        val role = check.role.name
        return when (check.id) {
            CHARGE_POWER -> Reading("Charge power", "${b.chargeW} W", "${a.chargeW} W", a.chargeW > b.chargeW, role)
            SOC_TREND -> Reading(
                "State of charge", SimView.pct(b.socPercent),
                "${SimView.pct(a.socPercent)} after ${a.minutes} virtual min", a.socPercent > b.socPercent, role,
            )
            CONTROLLER_STATUS -> Reading(
                "Controller status", b.controllerStatus(), a.controllerStatus(),
                a.pathClosed && a.bmsPermits && a.inverterStatus == "NORMAL", role,
            )
            PV_OUTPUT -> Reading("PV output", "${b.pvPowerW} W", "${a.pvPowerW} W", true, role)
            PV_COMPARE -> Reading("Solar output", sample(b), sample(a), a.pvPowerW > b.pvPowerW, role)
            LIGHT_REF -> Reading(
                "Light reference", "${b.lightWm2} W/m²",
                "${a.lightWm2} W/m² (${if (a.lightWm2 == b.lightWm2) "same reference" else "reference changed"})",
                a.lightWm2 == b.lightWm2 && b.lightWm2 > 0, role,
            )
            EVENT_STATUS -> Reading(
                "Event status", b.eventCode, a.eventCode,
                b.eventCode == "NO_ACTIVE_EVENT" && a.eventCode == "NO_ACTIVE_EVENT", role,
            )
            CHARGE_BALANCE -> Reading(
                "Battery balance", signed(b.netBatteryW) + if (b.netBatteryW < 0) " (supplying house)" else "",
                signed(a.netBatteryW) + " over ${a.minutes} virtual min, ${SimView.pct(a.socPercent)}", a.netBatteryW > b.netBatteryW, role,
            )
            HOUSE_LOAD -> Reading("House load", "${b.params.loadW} W", "${a.params.loadW} W", true, role)
            INVERTER_MODE -> Reading("Inverter status", b.inverterStatus, a.inverterStatus, b.inverterStatus != "NORMAL" && a.inverterStatus == "NORMAL", role)
            GRID_STATUS -> Reading(
                "Grid supply", if (b.gridConnected) "Connected" else "Not available", if (a.gridConnected) "Connected" else "Not available",
                !b.gridConnected && a.gridConnected, role,
            )
            EXPORT_FLOW -> Reading("Grid export", "${b.exportW} W", "${a.exportW} W", a.exportW > b.exportW, role)
            PROFILE_STATE -> Reading(
                "Control profile", "${b.params.profileLoaded} (loaded)", "${a.profileText} (matches commissioned)",
                a.profileText == a.params.profileCommissioned && b.profileText != b.params.profileCommissioned, role,
            )
            FEED_AGE -> Reading(
                "Gateway sample age", SimView.age(b.feedAgeMin), SimView.age(a.feedAgeMin),
                b.feedAgeMin > FRESH_MIN && a.feedAgeMin <= FRESH_MIN, role,
            )
            FEED_MATCH -> Reading(
                "Gateway vs local load", "gateway ${b.gatewayLoadW} W · local ${b.loadW} W", "gateway ${a.gatewayLoadW} W · local ${a.loadW} W",
                kotlin.math.abs(b.gatewayLoadW - b.loadW) > MATCH_W && kotlin.math.abs(a.gatewayLoadW - a.loadW) <= MATCH_W, role,
            )
            LOCAL_STEADY -> Reading("Local meter", "${b.loadW} W", "${a.loadW} W (still live)", a.loadW > 0 && b.loadW > 0, role)
            PERMISSION_STATE -> Reading(
                "Charge permission", permission(b), permission(a), !b.bmsPermits && a.bmsPermits, role,
            )
            TEMP_RANGE -> {
                val min = case.sim.chargeMinTempC
                fun t(v: SimView) = "${v.batteryTempC ?: "n/a"} °C" + if (min == null) "" else if (v.tempOk) " (in range)" else " (below range)"
                Reading("Battery temperature", t(b), t(a), min != null && !b.tempOk && a.tempOk, role)
            }
            TAPER_COMPARE -> Reading(
                "Charge vs available surplus",
                "${b.chargeW} W of ${b.surplusW} W at ${SimView.pct(b.startSocPercent)}",
                "${a.chargeW} W of ${a.surplusW} W at ${SimView.pct(a.startSocPercent)}",
                b.chargeW > 0 && b.chargeW < b.surplusW && a.chargeW == a.surplusW && a.surplusW > 0, role,
            )
            SOC_CAP -> {
                val bw = SimView(case.sim, faultActive = true, lockout = false, minutes = case.sim.sampleMinutes)
                val gainB = bw.socPercent - b.startSocPercent
                val gainA = a.socPercent - a.startSocPercent
                Reading(
                    "State of charge over the window",
                    "${SimView.pct(b.startSocPercent)} → ${SimView.pct(bw.socPercent)} in ${bw.minutes} virtual min (average ${bw.windowChargeW} W as the limit falls)",
                    "${SimView.pct(a.startSocPercent)} → ${SimView.pct(a.socPercent)} in ${a.minutes} virtual min",
                    bw.socPercent <= 100.0 && a.socPercent <= 100.0 && gainB >= 0 && gainA > gainB, role,
                )
            }
            ENERGY_BALANCE -> {
                fun balanced(v: SimView) = v.pvPowerW + v.dischargeW + v.importW == v.servedLoadW + v.chargeW + v.exportW
                fun line(v: SimView) = "solar ${v.pvPowerW} W + battery ${v.dischargeW} W" + (if (v.importW > 0) " + grid ${v.importW} W" else "") +
                    " = house ${v.loadW} W + charge ${v.chargeW} W + export ${v.exportW} W"
                Reading(
                    "Energy balance", line(b), line(a),
                    balanced(b) && balanced(a) && (a.loadW != b.loadW || a.chargeW != b.chargeW), role,
                )
            }
            LOAD_DROP -> Reading("House load", "${b.loadW} W", "${a.loadW} W", a.loadW < b.loadW, role)
            TRACE_PATTERN -> {
                val dip = b.recurringDip()
                Reading(
                    "Output pattern over time",
                    dip?.let { "Low at ${it.time} on ${it.days} days · light ${it.lightMin}–${it.lightMax} W/m²" } ?: "No recurring low",
                    "${a.timeLabel}: ${a.pvPowerW} W at ${a.lightWm2} W/m² (${if (b.isLow(a.lightWm2, a.pvPowerW)) "still low" else "normal for the light"})",
                    dip != null && !b.isLow(a.lightWm2, a.pvPowerW) && a.pvPowerW > b.pvPowerW, role,
                )
            }
            SOURCE_OFFSET -> {
                fun off(v: SimView) = v.gatewayLoadW - v.loadW
                fun txt(v: SimView) = (if (off(v) > 0) "+" else "") + "${off(v)} W vs local meter"
                // A scale error has no single gap in watts, so it is reported as the ratio of dashboard to meter.
                fun ratio(v: SimView) = if (v.loadW > 0) SimView.scaleText(Math.round(v.gatewayLoadW * 100.0 / v.loadW).toInt()) + " the local meter" else txt(v)
                if (case.sim.sensorScalePercent > 0)
                    Reading("Feed scale", ratio(b), ratio(a), kotlin.math.abs(off(b)) > MATCH_W && off(a) in -MATCH_W..MATCH_W, role)
                else Reading("Feed offset", txt(b), txt(a), off(b) > MATCH_W && off(a) in -MATCH_W..MATCH_W, role)
            }
            LEVELS_AGREE -> {
                val bHigh = SimView(case.sim, faultActive = true, lockout = false, minutes = 0, after = true)
                val aLow = SimView(case.sim, faultActive = false, lockout = false, minutes = 0)
                fun gap(v: SimView) = kotlin.math.abs(v.gatewayLoadW - v.loadW)
                fun line(x: SimView, y: SimView) =
                    "${x.loadW} W local → ${x.gatewayLoadW} W dashboard · ${y.loadW} W local → ${y.gatewayLoadW} W dashboard"
                Reading(
                    "Dashboard vs local at two loads", line(b, bHigh), line(aLow, a),
                    gap(b) > MATCH_W && gap(bHigh) > MATCH_W && gap(aLow) <= MATCH_W && gap(a) <= MATCH_W &&
                        kotlin.math.abs(aLow.loadW - a.loadW) >= LEVEL_STEP_W, role,
                )
            }
            ISOLATED_EFFECTS -> {
                val pathOnly = SimView(case.sim, faultActive = false, lockout = false, minutes = 0)
                val clearOnly = SimView(case.sim, faultActive = true, lockout = false, minutes = 0, after = true)
                Reading(
                    "Each change on its own",
                    "Path fix only: ${pathOnly.pvPowerW} W solar, ${pathOnly.chargeW} W charge · Clear window only: ${clearOnly.pvPowerW} W solar, ${clearOnly.chargeW} W charge",
                    "Both: ${a.pvPowerW} W solar, ${a.chargeW} W charge",
                    a.pvPowerW > b.pvPowerW && a.chargeW > b.chargeW && pathOnly.pvPowerW == b.pvPowerW && pathOnly.chargeW < a.chargeW &&
                        pathOnly.chargeW > b.chargeW && clearOnly.pvPowerW == a.pvPowerW && clearOnly.chargeW < a.chargeW, role,
                )
            }
            CLIP_CEILING -> {
                val r = case.sim.inverterRatingW
                fun line(v: SimView) = "${v.pvPowerW} W at ${v.lightWm2} W/m² · light could give ≈${v.availablePvW} W"
                Reading(
                    "Output vs ${SimView.kw(r)} kW rating", line(b) + if (b.atRating) " (held at rating)" else "",
                    line(a) + if (a.pvPowerW < r && !a.isLow(a.lightWm2, a.pvPowerW)) " (below rating, follows the light)" else "",
                    r > 0 && b.atRating && a.pvPowerW < r && !a.isLow(a.lightWm2, a.pvPowerW) && a.lightWm2 < b.lightWm2, role,
                )
            }
            FEED_STATUS -> {
                fun line(v: SimView) = "dashboard ${v.feedStatus} · house grid ${if (v.gridConnected) "connected" else "off"}"
                Reading(
                    "Dashboard status vs house", line(b), line(a),
                    b.feedGridConnected != b.gridConnected && a.feedGridConnected == a.gridConnected && a.gridConnected, role,
                )
            }
            FLOW_DIRECTION -> {
                val bLoaded = SimView(case.sim, faultActive = true, lockout = false, minutes = 0, after = true)
                val aLight = SimView(case.sim, faultActive = false, lockout = false, minutes = 0)
                fun pt(v: SimView) = "local ${SimView.flowText(v.netGridW)} → dashboard ${SimView.flowText(v.dashboardGridW)}"
                Reading(
                    "Grid direction at two operating points", "${pt(b)} · ${pt(bLoaded)}", "${pt(aLight)} · ${pt(a)}",
                    b.netGridW.toLong() * bLoaded.netGridW < 0 && b.dashboardGridW == -b.netGridW && bLoaded.dashboardGridW == -bLoaded.netGridW &&
                        aLight.dashboardGridW == aLight.netGridW && a.dashboardGridW == a.netGridW, role,
                )
            }
            DASH_BALANCE -> {
                fun net(v: SimView) = v.pvPowerW + v.dischargeW - v.loadW - v.chargeW
                fun line(v: SimView) = "solar ${v.pvPowerW} W − house ${v.loadW} W = ${signed(net(v))}; dashboard grid ${signed(v.dashboardGridW)}"
                Reading("Dashboard adds up", line(b), line(a), net(b) != b.dashboardGridW && net(a) == a.dashboardGridW, role)
            }
            INPUT_SPLIT -> {
                fun line(v: SimView) = "Input 1 ${v.input1W} W · Input 2 ${v.input2W} W"
                Reading("Inverter inputs", line(b), line(a), b.input2W == 0 && a.input2W > 0 && a.input1W > 0 && a.pvPowerW > b.pvPowerW, role)
            }
            TERMINAL_VOLTAGE -> {
                val t = case.sim.tripVoltageV
                fun line(v: SimView) = "${v.terminalV} V, 10-minute average ${if (v.voltageTripped) "just before it stopped" else "while exporting"} (limit $t V) · ${if (v.voltageTripped) "output at the stop" else "output"} ${v.pvPowerW} W"
                Reading("Inverter AC voltage", line(b), line(a), t > 0 && b.terminalV >= t && a.terminalV < t && a.pvPowerW > 0 && a.exportW > 0, role)
            }
            CABLE_RISE -> Reading(
                "Meter to inverter, 10-minute averages", "${b.params.gridVoltageV} V → ${b.terminalV} V (+${b.riseV} V) ${if (b.voltageTripped) "just before it stopped" else "while exporting"}",
                "${a.params.gridVoltageV} V → ${a.terminalV} V (+${a.riseV} V) ${if (a.voltageTripped) "just before it stopped" else "while exporting"}", a.riseV < b.riseV, role,
            )
            INSULATION_STATE -> {
                val lim = case.sim.isoLimitKohm
                fun line(v: SimView) = "${v.isoReadKohm} kΩ (start limit $lim kΩ)"
                Reading("Insulation reading", line(b), line(a), lim > 0 && b.isoBlocked && !a.isoBlocked, role)
            }
            else -> Reading(check.label, "n/a", "n/a", false, role)
        }
    }

    private const val FRESH_MIN = 1
    private const val MATCH_W = 50
    private const val LEVEL_STEP_W = 500
    const val CLIP_CEILING = "CLIP_CEILING"
    const val INPUT_SPLIT = "INPUT_SPLIT"
    const val TERMINAL_VOLTAGE = "TERMINAL_VOLTAGE"
    const val CABLE_RISE = "CABLE_RISE"
    const val INSULATION_STATE = "INSULATION_STATE"
    const val FEED_STATUS = "FEED_STATUS"
    const val FLOW_DIRECTION = "FLOW_DIRECTION"
    const val DASH_BALANCE = "DASH_BALANCE"
    const val TRACE_PATTERN = "TRACE_PATTERN"
    const val SOURCE_OFFSET = "SOURCE_OFFSET"
    const val LEVELS_AGREE = "LEVELS_AGREE"
    const val ISOLATED_EFFECTS = "ISOLATED_EFFECTS"
    const val INVERTER_MODE = "INVERTER_MODE"
    const val GRID_STATUS = "GRID_STATUS"
    const val EXPORT_FLOW = "EXPORT_FLOW"
    const val PROFILE_STATE = "PROFILE_STATE"
    const val FEED_AGE = "FEED_AGE"
    const val FEED_MATCH = "FEED_MATCH"
    const val LOCAL_STEADY = "LOCAL_STEADY"
    const val PERMISSION_STATE = "PERMISSION_STATE"
    const val TEMP_RANGE = "TEMP_RANGE"
    const val TAPER_COMPARE = "TAPER_COMPARE"
    const val SOC_CAP = "SOC_CAP"
    const val ENERGY_BALANCE = "ENERGY_BALANCE"
    const val LOAD_DROP = "LOAD_DROP"

    const val CHARGE_POWER = "CHARGE_POWER"
    const val SOC_TREND = "SOC_TREND"
    const val CONTROLLER_STATUS = "CONTROLLER_STATUS"
    const val PV_OUTPUT = "PV_OUTPUT"
    const val PV_COMPARE = "PV_COMPARE"
    const val LIGHT_REF = "LIGHT_REF"
    const val EVENT_STATUS = "EVENT_STATUS"
    const val CHARGE_BALANCE = "CHARGE_BALANCE"
    const val HOUSE_LOAD = "HOUSE_LOAD"
    const val REPLACE_PATH = "REPLACE_PATH"
    const val CLEAR_HOLD = "CLEAR_HOLD"
}

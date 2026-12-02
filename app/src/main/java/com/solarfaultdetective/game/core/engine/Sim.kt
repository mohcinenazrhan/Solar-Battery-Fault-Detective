package com.solarfaultdetective.game.core.engine

import java.util.Locale

/**
 * Pure, deterministic snapshot of the virtual house. One instance drives the HUD telemetry, every
 * tool reading, the event log text, component checks and the verification before/after values, so
 * they cannot disagree. All values are synthetic.
 *
 * Model: PV feeds house load first; the remaining surplus charges the battery only while the charge
 * path is closed AND the battery controller permits charging AND the system is not in the virtual
 * lockout. Energy added is charge power times elapsed virtual minutes.
 */
class SimView(
    val params: SimParams,
    /** True until the matching symbolic repair has been applied. */
    val faultActive: Boolean,
    /** Virtual safe state is depicted as inhibiting charge and export. */
    val lockout: Boolean,
    /** Virtual minutes elapsed since the start of the sample window. */
    val minutes: Int,
) {
    val pathClosed: Boolean get() = !(faultActive && params.fault == FaultKind.PATH_OPEN)
    val bmsPermits: Boolean get() = !(faultActive && params.fault == FaultKind.CONTROLLER_HOLD)
    val surplusW: Int get() = (params.pvPowerW - params.loadW).coerceAtLeast(0)
    val chargeW: Int get() = if (!lockout && pathClosed && bmsPermits) surplusW else 0
    /** A disconnected grid exports nothing; surplus with nowhere to go is simply not produced in the model. */
    val exportW: Int get() = if (lockout || !params.gridConnected) 0 else surplusW - chargeW

    /** Synthetic event code the controller log currently shows, derived from the injected fault and operating state. */
    val eventCode: String get() = when {
        faultActive && params.fault == FaultKind.PATH_OPEN -> "VIRTUAL_BATT_PATH_OPEN"
        faultActive && params.fault == FaultKind.CONTROLLER_HOLD -> "CHG_HOLD_ACTIVE"
        lockout -> "VIRTUAL_SAFE_LOCKOUT"
        else -> "NO_ACTIVE_EVENT"
    }

    private val exportNote: String get() = when {
        exportW > 0 -> " Surplus is leaving the house instead of charging."
        !params.gridConnected -> " The grid is off, so nothing is exported."
        else -> ""
    }
    val inverterStatus: String get() = when {
        lockout -> "LOCKOUT"
        faultActive -> "WARNING"
        else -> "NORMAL"
    }
    val socPercent: Double
        get() = params.socPercent + chargeW * (minutes / 60.0) / params.batteryCapacityWh * 100.0

    fun telemetry() = Telemetry(
        pvVoltageV = params.pvVoltageV, pvPowerW = params.pvPowerW, loadW = params.loadW,
        socPercent = socPercent, inverterStatus = inverterStatus, gridConnected = params.gridConnected,
        bmsAllowsCharging = bmsPermits, batteryChargeW = chargeW,
    )

    /** Short controller status used by the optional verification check. */
    fun controllerStatus(): String =
        "path ${if (pathClosed) "closed" else "open"} · BMS ${if (bmsPermits) "permits" else "holds"}"

    /** Replaces simulation tokens in authored text with values from this state. */
    fun fill(template: String): String {
        if ('{' !in template) return template
        val amps = if (params.pvVoltageV > 0) params.pvPowerW.toDouble() / params.pvVoltageV else 0.0
        val tokens = mapOf(
            "pvKw" to kw(params.pvPowerW), "pvW" to "${params.pvPowerW}", "pvV" to "${params.pvVoltageV}",
            "pvA" to "%.1f".format(Locale.US, amps), "loadW" to "${params.loadW}",
            "surplusW" to "$surplusW", "surplusKw" to kw(surplusW), "chargeW" to "$chargeW", "exportW" to "$exportW",
            "soc" to pct(socPercent), "inverter" to inverterStatus,
            "path" to if (pathClosed) "CLOSED" else "OPEN",
            "bms" to if (bmsPermits) "permits" else "withholds",
            "grid" to if (params.gridConnected) "connected" else "off",
            "event" to eventCode, "exportNote" to exportNote,
        )
        return tokens.entries.fold(template) { acc, (k, v) -> acc.replace("{$k}", v) }
    }

    companion object {
        fun kw(w: Int) = "%.1f".format(Locale.US, w / 1000.0)
        fun pct(d: Double) = "%.1f".format(Locale.US, d).removeSuffix(".0") + "%"
    }
}

object Sim {
    /** The system as inspected: fault present, operating normally, no time elapsed. */
    fun faulted(case: CaseDef) = SimView(case.sim, faultActive = true, lockout = false, minutes = 0)

    /** The repaired system after the sample window: back in operation for the full window. */
    fun afterWindow(case: CaseDef) = SimView(case.sim, faultActive = false, lockout = false, minutes = case.sim.sampleMinutes)

    /**
     * Live state for a mission state. The fault clears when the symbolic repair is applied (phase
     * REPAIRED). The safe state inhibits energy until the verification window returns the system to
     * virtual operation. v1 saves that finished in DEBRIEF carry no window, so the authored window is assumed.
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
            lockout = s.phase == Phase.SAFE || (s.phase == Phase.REPAIRED && s.sampleMinutes == 0),
            minutes = minutes,
        )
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
            PV_OUTPUT -> Reading("PV output", "${b.params.pvPowerW} W", "${a.params.pvPowerW} W", true, role)
            else -> Reading(check.label, "n/a", "n/a", false, role)
        }
    }

    const val CHARGE_POWER = "CHARGE_POWER"
    const val SOC_TREND = "SOC_TREND"
    const val CONTROLLER_STATUS = "CONTROLLER_STATUS"
    const val PV_OUTPUT = "PV_OUTPUT"
    const val REPLACE_PATH = "REPLACE_PATH"
    const val CLEAR_HOLD = "CLEAR_HOLD"
}

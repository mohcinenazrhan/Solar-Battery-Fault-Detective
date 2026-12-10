package com.solarfaultdetective.game.core.engine

import java.util.Locale
import kotlin.math.abs

/**
 * Simplified power picture of the modelled house for a daily job. Flows are symbolic arrows between blocks, never wiring.
 * Battery and grid flows are evidence, so the work order shows them as unknown until the tool round is solved.
 */
data class DailyFlow(
    val solarW: Int, val loadW: Int, val socPercent: Double,
    /** Positive: charging; negative: battery supplying the house. */
    val batteryW: Int,
    val exportW: Int, val gridConnected: Boolean,
    /** Surplus the model holds back (profile mismatch) or surplus that has nowhere to go. */
    val heldW: Int,
)

/** One bar of a comparison chart. [fraction] is the bar length (0..1); [highlight] marks the value the evidence is about. */
data class DailyBar(val label: String, val value: String, val fraction: Float, val highlight: Boolean = false)

/** [takeaway] is the one-line comparison to read off the bars; the screen shows it only once the evidence is unlocked. */
data class DailyChart(val title: String, val caption: String, val bars: List<DailyBar>, val takeaway: String = "")

/** Everything the daily screen draws for a job, from the case's modelled values. */
data class DailyVisual(
    val scene: String, val partId: String, val partX: Float, val partY: Float,
    val flow: DailyFlow, val chart: DailyChart,
)

object DailyVisuals {
    fun of(c: CaseDef, job: DailyJob): DailyVisual {
        val v = Sim.faulted(c)
        val hs = c.hotspots.firstOrNull { it.id == job.partId }
        val flow = DailyFlow(
            solarW = v.pvPowerW, loadW = v.loadW, socPercent = v.socPercent, batteryW = v.netBatteryW,
            exportW = v.exportW, gridConnected = v.gridConnected,
            heldW = (v.surplusW - v.chargeW - v.exportW).coerceAtLeast(0),
        )
        return DailyVisual(c.scene, job.partId, hs?.x ?: 0.5f, hs?.y ?: 0.5f, flow, chart(c, v, job))
    }

    /** Picks the comparison that matches the evidence target: trace, light vs output, temperatures, feed vs meter, charge level, or flows. */
    fun chart(c: CaseDef, v: SimView, job: DailyJob): DailyChart {
        val part = job.partId
        val tool = job.tool.options.firstOrNull { it.correct }?.id ?: ""
        val rows = v.traceRows()
        val p = c.sim
        return when {
            rows.isNotEmpty() && part in setOf("inverter", "pv", "weather") -> {
                val max = rows.maxOf { it.pvPowerW }.coerceAtLeast(1)
                DailyChart(
                    "Output at steady light",
                    "Earlier samples from the model. Highlighted rows give less than that light normally gives.",
                    rows.map { DailyBar(it.label, "${it.pvPowerW} W · ${it.lightWm2} W/m²", it.pvPowerW / max.toFloat(), it.low) },
                    rows.count { it.low }.let { n ->
                        if (n > 0) "$n of ${rows.size} samples give less than that light normally gives." else "Output matches the light in every sample."
                    },
                )
            }
            part in setOf("gateway", "meter") && (p.fault == FaultKind.STALE_FEED || p.fault == FaultKind.SENSOR_BIAS) -> {
                val max = maxOf(v.gatewayLoadW, v.loadW).coerceAtLeast(1)
                DailyChart(
                    "Dashboard vs local meter",
                    "Dashboard sample age: ${SimView.age(v.feedAgeMin)}. Both numbers come from the model.",
                    listOf(
                        DailyBar("Dashboard shows", "${v.gatewayLoadW} W", v.gatewayLoadW / max.toFloat(), part == "gateway"),
                        DailyBar("Local meter", "${v.loadW} W", v.loadW / max.toFloat(), part == "meter"),
                    ),
                    (v.gatewayLoadW - v.loadW).let { d ->
                        if (d == 0) "Dashboard and local meter agree." else "Dashboard reads ${abs(d)} W ${if (d > 0) "higher" else "lower"} than the local meter."
                    },
                )
            }
            part in setOf("battery", "gateway") && tool != "clamp" && v.batteryTempC != null && (v.ambientC != null || p.chargeMinTempC != null) -> {
                val min = p.chargeMinTempC
                val temps = listOfNotNull(v.batteryTempC, v.ambientC, min)
                // Temperatures can be negative, so the bars use a stated range instead of a zero baseline.
                val lo = minOf(temps.min(), 0) - 5
                val hi = maxOf(temps.max(), 30) + 5
                fun f(t: Int) = ((t - lo) / (hi - lo).toFloat()).coerceIn(0.02f, 1f)
                DailyChart(
                    "Temperatures in the model",
                    (if (min != null) "The model only allows charging from $min °C upward." else "Modelled battery and outdoor temperatures right now.") +
                        " Bars span $lo to $hi °C.",
                    listOfNotNull(
                        DailyBar("Battery", "${v.batteryTempC} °C", f(v.batteryTempC!!), part == "battery"),
                        v.ambientC?.let { DailyBar("Outdoor air", "$it °C", f(it), part == "gateway") },
                        min?.let { DailyBar("Charging allowed from", "$it °C", f(it)) },
                    ),
                    when {
                        min != null -> v.batteryTempC!!.let { t ->
                            if (t < min) "Battery is ${min - t} °C below the charging minimum." else "Battery is at or above the charging minimum."
                        }
                        v.ambientC != null -> v.batteryTempC!!.let { t ->
                            val d = t - v.ambientC!!
                            if (d == 0) "Battery matches the outdoor air." else "Battery is ${abs(d)} °C ${if (d > 0) "warmer" else "colder"} than the outdoor air."
                        }
                        else -> ""
                    },
                )
            }
            part == "battery" && p.taperStartPercent >= 0 && tool != "clamp" -> DailyChart(
                "Charge level",
                "Near full, the battery's charge limit falls toward 0 W.",
                listOf(
                    DailyBar("Battery now", SimView.pct(v.socPercent), (v.socPercent / 100.0).toFloat(), true),
                    DailyBar("Taper starts", SimView.pct(p.taperStartPercent), (p.taperStartPercent / 100.0).toFloat()),
                ),
                if (v.socPercent >= p.taperStartPercent) "Above the taper start, so charging is limited to ${v.chargeLimitW} W at this level."
                else "Below the taper start, so charging is not limited yet.",
            )
            part in setOf("weather", "pv") && v.lightWm2 > 0 && v.expectedPvW(v.lightWm2) > 0 -> {
                val expected = v.expectedPvW(v.lightWm2)
                val max = maxOf(expected, v.pvPowerW).coerceAtLeast(1)
                DailyChart(
                    "Light vs output",
                    "At ${v.lightWm2} W/m² this array normally gives about $expected W in the model.",
                    listOf(
                        DailyBar("Normal for this light", "$expected W", expected / max.toFloat()),
                        DailyBar("Array output now", "${v.pvPowerW} W", v.pvPowerW / max.toFloat(), true),
                    ),
                    "Array gives ${Math.round(v.pvPowerW * 100f / expected)}% of what this light normally gives.",
                )
            }
            else -> flowChart(v, part)
        }
    }

    /** Where the modelled power goes right now. */
    fun flowChart(v: SimView, part: String = ""): DailyChart {
        val battery = v.netBatteryW
        val held = (v.surplusW - v.chargeW - v.exportW).coerceAtLeast(0)
        // The bar that matches the inspected part is highlighted, so jobs on one callout point at different flows.
        val focus = when (part) {
            "pv", "weather" -> 0
            "monitor", "dryer", "gateway" -> 1
            "battery" -> 2
            "grid", "meter" -> 3
            else -> if (held > 0) 4 else 2
        }
        val bars = buildList {
            add(DailyBar("Solar", w(v.pvPowerW), 0f, focus == 0))
            add(DailyBar("House load", w(v.loadW), 0f, focus == 1))
            add(DailyBar(if (battery < 0) "Battery supplying" else "Into battery", w(abs(battery)), 0f, focus == 2))
            add(DailyBar("To grid", if (v.gridConnected) w(v.exportW) else "grid off", 0f, focus == 3))
            if (held > 0) add(DailyBar("Held back", w(held), 0f, focus == 4))
        }
        val values = listOf(v.pvPowerW, v.loadW, abs(battery), v.exportW, held)
        val max = values.max().coerceAtLeast(1)
        val scaled = bars.mapIndexed { i, b -> b.copy(fraction = values.getOrElse(i) { 0 } / max.toFloat()) }
        val takeaway = when {
            held > 0 -> "${w(held)} of spare solar is not being used."
            battery < 0 -> "The battery is covering ${w(-battery)} of the house load."
            v.exportW > 0 -> "${w(v.exportW)} of spare solar is going to the grid."
            battery > 0 -> "Spare solar is charging the battery at ${w(battery)}."
            else -> "No spare solar and no battery flow."
        }
        return DailyChart("Where the power goes", "Modelled flows at the inspected moment, all in watts.", scaled, takeaway)
    }

    private fun w(watts: Int) = if (watts >= 1000) "%.1f kW".format(Locale.US, watts / 1000.0) else "$watts W"
}

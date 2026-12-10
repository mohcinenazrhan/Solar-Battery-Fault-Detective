package com.solarfaultdetective.game.designsystem

import java.util.Locale

/** Device codes read as plain words everywhere they appear, so the notebook, sheets and debrief all show one spelling. */
object Words {
    private val code = Regex("""\b[A-Z][A-Z0-9]*(?:_[A-Z0-9]+)+\b""")
    private val abbreviations = mapOf(
        "CHG" to "charge", "BATT" to "battery", "CTRL" to "controller", "PV" to "PV", "BMS" to "BMS", "SOC" to "SOC", "EV" to "EV",
    )

    private fun word(token: String) = abbreviations[token] ?: token.lowercase(Locale.US)

    /** NO_ACTIVE_EVENT -> "No active event", CHG_HOLD_ACTIVE -> "Charge hold active". Measured values and prose pass through. */
    fun plain(text: String): String = code.replace(text) { m ->
        m.value.split('_').mapIndexed { i, t -> word(t).let { if (i == 0) it.replaceFirstChar { c -> c.uppercase() } else it } }.joinToString(" ")
    }

    /** A whole-value status such as NORMAL or GRID WAIT reads as "Normal" / "Grid wait"; mixed-case values are unchanged. */
    fun status(value: String): String {
        val v = value.trim()
        // Anything with a digit is a measurement ("12 V", "0 W"); only all-caps words are a status.
        if (v.isEmpty() || v.any { it.isLowerCase() || it.isDigit() } || v.none { it.isLetter() }) return value
        return v.split(' ', '_').filter { it.isNotEmpty() }
            .mapIndexed { i, t -> word(t).let { if (i == 0) it.replaceFirstChar { c -> c.uppercase() } else it } }.joinToString(" ")
    }
}

package com.solarfaultdetective.game.designsystem

import org.junit.Assert.assertEquals
import org.junit.Test

class WordsTest {
    @Test fun codesInsideProseBecomeWords() {
        assertEquals("Log shows No active event since 06:10.", Words.plain("Log shows NO_ACTIVE_EVENT since 06:10."))
        assertEquals("Charge hold active", Words.plain("CHG_HOLD_ACTIVE"))
        assertEquals("Virtual battery path open", Words.plain("VIRTUAL_BATT_PATH_OPEN"))
    }

    @Test fun measuredValuesAndProseAreUntouched() {
        for (v in listOf("3,010 W", "64%", "Charge 0 W", "PV 0.0 kW", "Grid wait", "")) assertEquals(v, Words.plain(v))
    }

    @Test fun wholeStatusValuesReadAsOneSpelling() {
        assertEquals("Normal", Words.status("NORMAL"))
        assertEquals("Grid wait", Words.status("GRID WAIT"))
        assertEquals("No active event", Words.status("NO_ACTIVE_EVENT"))
        assertEquals("BMS hold", Words.status("BMS_HOLD"))
        assertEquals("Permits charging", Words.status("Permits charging"))
        assertEquals("12 V", Words.status("12 V"))
    }
}

package com.solarfaultdetective.game.feature.mission

import com.solarfaultdetective.game.core.engine.FieldKind
import org.junit.Assert.assertEquals
import org.junit.Test

/** C20 names a stop reading and a 10-minute average differently, on screen, in the log and to TalkBack. */
class OutputWordsTest {
    @Test fun voltageTraceSaysWhichWindowEachOutputCovers() {
        assertEquals(OutputWords("AT STOP", "output at the stop", " at stop"), outputWords(FieldKind.VOLTAGE_TRACE, 4660))
        assertEquals(OutputWords("10-MIN OUTPUT", "10-minute average output", " avg"), outputWords(FieldKind.VOLTAGE_TRACE, 0))
        assertEquals(OutputWords("OUTPUT", "output", ""), outputWords(FieldKind.INPUT_COMPARE, 0))
    }

    @Test fun loggedVoltagesNameTheirWindow() {
        assertEquals("880 W/m² · 10-min average before the stop: 4660 W, meter 248 V, inverter 253 V", voltageRowDetail(880, 4660, 248, 253))
        assertEquals("300 W/m² · 10-min average: meter 246 V, inverter 248 V", voltageRowDetail(300, 0, 246, 248))
    }

    @Test fun liveReadoutNamesItsWindowAndRowsStack() {
        assertEquals("10-minute averages: meter 246 volts, inverter AC voltage 248 volts. Trip limit, a fixed setting: 253 volts", voltageReadoutDescription(0, 246, 248, 253))
        assertEquals("10-minute average before the stop: output 4660 watts, meter 248 volts, inverter AC voltage 253 volts. Trip limit, a fixed setting: 253 volts", voltageReadoutDescription(4660, 248, 253, 253))
        assertEquals("Meter and inverter: 10-minute averages.", voltageReadoutCaption(0))
        assertEquals("Before stop, meter and inverter: 10-minute averages before the stop.", voltageReadoutCaption(4660))
        assertEquals(true, stackLoggedRows(1.0f, FieldKind.VOLTAGE_TRACE))
        assertEquals(false, stackLoggedRows(1.15f, FieldKind.INPUT_COMPARE))
        assertEquals(true, stackLoggedRows(1.3f, FieldKind.INPUT_COMPARE))
    }
}

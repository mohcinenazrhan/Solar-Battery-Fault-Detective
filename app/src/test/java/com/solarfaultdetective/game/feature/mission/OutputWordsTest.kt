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
}

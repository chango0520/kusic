package com.kusic.app.player

import org.junit.Assert.*
import org.junit.Test

class ListeningClockTest {
    @Test fun pauseAndBufferDoNotCountAndReportIsUnique() {
        val clock = ListeningClock()
        assertNull(clock.sample(0, true))
        assertNull(clock.sample(7000, false))
        assertNull(clock.sample(27000, false))
        assertNull(clock.sample(28000, true))
        assertNull(clock.sample(35999, true))
        assertEquals(15, clock.sample(36000, true))
        assertNull(clock.sample(48000, false))
    }
    @Test fun lastPartialTickCountsAtTrackEnd() {
        val clock = ListeningClock()
        assertNull(clock.sample(1234, true))
        assertEquals(15, clock.sample(16234, false))
        assertNull(ListeningClock().sample(16234, false))
    }
}

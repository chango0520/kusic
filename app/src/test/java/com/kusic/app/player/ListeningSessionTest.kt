package com.kusic.app.player

import org.junit.Assert.*
import org.junit.Test

class ListeningSessionTest {
    private fun session(duration: Long = 180_000) = ListeningSession(8, 1, 2, duration, 1000)

    @Test fun onlyCountsActualPlayingTime() {
        val play = session()
        play.playing(false, 11_000)
        play.playing(false, 41_000)
        play.playing(true, 81_000)
        play.playing(true, 91_000)
        assertEquals(30L, play.playedSeconds(101_000))
    }

    @Test fun skippingBeforeThresholdDoesNotCount() {
        val play = session()
        play.playing(false, 30_999)
        assertNull(play.playedSeconds(200_000))
        assertNull(session(0).playedSeconds(30_999))
    }

    @Test fun shortSongsUseHalfTheirLength() {
        assertNull(session(45_000).playedSeconds(23_499))
        assertEquals(22L, session(45_000).playedSeconds(23_500))
        assertEquals(65L, session().playedSeconds(66_500))
    }
}

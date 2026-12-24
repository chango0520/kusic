package com.kusic.app.player

import org.junit.Assert.*
import org.junit.Test

class AudioFadeTest {
    @Test fun fadeOutStartsAtOneAndEndsAtZeroMonotonically() {
        assertEquals(1f, AudioFade.fadeOutGain(0f), 1e-5f)
        assertEquals(0f, AudioFade.fadeOutGain(1f), 1e-5f)
        assertEquals(1f, AudioFade.fadeOutGain(-0.5f), 1e-5f)
        assertEquals(0f, AudioFade.fadeOutGain(1.5f), 1e-5f)
        var prev = AudioFade.fadeOutGain(0f)
        for (i in 1..20) {
            val cur = AudioFade.fadeOutGain(i / 20f)
            assertTrue("expected monotonic decrease at step $i", cur <= prev)
            prev = cur
        }
    }

    @Test fun fadeInStartsAtZeroAndEndsAtOneMonotonically() {
        assertEquals(0f, AudioFade.fadeInGain(0f), 1e-5f)
        assertEquals(1f, AudioFade.fadeInGain(1f), 1e-5f)
        assertEquals(0f, AudioFade.fadeInGain(-0.5f), 1e-5f)
        assertEquals(1f, AudioFade.fadeInGain(1.5f), 1e-5f)
        var prev = AudioFade.fadeInGain(0f)
        for (i in 1..20) {
            val cur = AudioFade.fadeInGain(i / 20f)
            assertTrue("expected monotonic increase at step $i", cur >= prev)
            prev = cur
        }
    }

    @Test fun skipNoticeFormatsSingleAndMultipleCounts() {
        assertNull(formatSkipMessage(emptyList()))
        assertEquals("已跳过不可播歌曲：晴天", formatSkipMessage(listOf("晴天")))
        assertEquals("已跳过 3 首不可播歌曲", formatSkipMessage(listOf("A", "B", "C")))
    }
}

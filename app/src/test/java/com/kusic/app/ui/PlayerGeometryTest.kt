package com.kusic.app.ui

import com.kusic.app.model.LyricLine
import org.junit.Assert.*
import org.junit.Test

class PlayerGeometryTest {
    @Test fun spreadFinishesEarly() {
        assertEquals(0f,waveSpread(0f),.001f)
        assertEquals(.75f,waveSpread(.17f),.001f)
        assertEquals(1f,waveSpread(.34f),.001f)
        assertEquals(1f,waveSpread(1f),.001f)
    }
    @Test fun timingBoundsAndFastCues() {
        assertEquals(100, lyricDurationMs(0))
        assertEquals(135, lyricDurationMs(300))
        assertTrue(lyricDurationMs(650) < lyricDurationMs(1200))
        assertEquals(400, lyricDurationMs(Long.MAX_VALUE))
    }
    @Test fun foldIsContinuousAndClamped() {
        assertEquals(0f,titleFold(60f,48f,150f),.001f)
        assertEquals(.5f,titleFold(60f,48f,84f),.001f)
        assertEquals(1f,titleFold(60f,48f,-50f),.001f)
    }
    @Test fun flingOverridesPosition() {
        assertFalse(expandAfterDrag(.9f,800f,650f))
        assertTrue(expandAfterDrag(.1f,-800f,650f))
        assertTrue(expandAfterDrag(.51f,0f,650f))
    }
    @Test fun lyricLeadAndRepeatedTimes() {
        val lines = listOf(500L,1000L,1000L,5000L).map { LyricLine(it,"a") }
        assertEquals(0,lyricIndex(lines,0))
        assertEquals(0,lyricIndex(lines,879))
        assertEquals(2,lyricIndex(lines,880))
        assertEquals(3,lyricIndex(lines,9999))
    }
}

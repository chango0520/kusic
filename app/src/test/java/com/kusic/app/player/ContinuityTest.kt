package com.kusic.app.player
import org.junit.Assert.*
import org.junit.Test

class ContinuityTest {
    @Test fun prefetchWindowAndRetryBudget() {
        val c = Continuity()
        assertFalse(c.reserve(0,0))
        assertFalse(c.reserve(0,45001))
        assertTrue(c.reserve(0,45000))
        assertFalse(c.reserve(4999,40001))
        assertTrue(c.reserve(5000,40000))
        assertFalse(c.reserve(44999,1))
    }
    @Test fun failedStreamCannotRetryForever() {
        val c = Continuity()
        assertTrue(c.canRecover()); assertTrue(c.canRecover()); assertFalse(c.canRecover())
        assertTrue(Continuity().canRecover())
    }
}

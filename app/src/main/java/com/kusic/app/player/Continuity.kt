package com.kusic.app.player

/** One buffered successor at most. Avoid a tight retry loop near the end of a track. */
internal class Continuity {
    private var attempts = 0
    private var nextTry = 0L
    private var recoveries = 0
    fun reserve(now: Long, remaining: Long): Boolean {
        if (remaining !in 1L..45000L || attempts >= 2 || now < nextTry) return false
        attempts++
        nextTry = now + 5000L
        return true
    }
    fun canRecover(): Boolean = recoveries++ < 2
}

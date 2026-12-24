package com.kusic.app.player

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow

internal object AudioFade {
    const val PAUSE_DURATION_MS = 220L
    const val RESUME_DURATION_MS = 200L
    const val STEP_MS = 16L

    /** Cosine-eased fade-out gain in [0f, 1f] for normalized progress t in [0f, 1f]. */
    fun fadeOutGain(t: Float): Float {
        val clamped = t.coerceIn(0f, 1f).toDouble()
        return (0.5 * (1.0 + cos(PI * clamped))).pow(1.5).toFloat().coerceIn(0f, 1f)
    }

    /** Cosine-eased fade-in gain in [0f, 1f] for normalized progress t in [0f, 1f]. */
    fun fadeInGain(t: Float): Float {
        val clamped = t.coerceIn(0f, 1f).toDouble()
        return (0.5 * (1.0 - cos(PI * clamped))).toFloat().coerceIn(0f, 1f)
    }
}

internal fun formatSkipMessage(skippedNames: List<String>): String? = when (skippedNames.size) {
    0 -> null
    1 -> "已跳过不可播歌曲：${skippedNames.first()}"
    else -> "已跳过 ${skippedNames.size} 首不可播歌曲"
}

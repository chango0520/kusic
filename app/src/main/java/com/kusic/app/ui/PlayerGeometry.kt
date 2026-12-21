package com.kusic.app.ui

import com.kusic.app.model.LyricLine

internal fun titleFold(edge:Float, span:Float, center:Float):Float {
    val u=((edge+span-center)/span.coerceAtLeast(1f)).coerceIn(0f,1f)
    return u*u*(3-2*u)
}

internal fun expandAfterDrag(progress:Float, speed:Float, threshold:Float) =
    if (kotlin.math.abs(speed)>threshold) speed<0 else progress>.5f

internal fun lyricIndex(lines:List<LyricLine>, position:Long):Int {
    var left=0
    var right=lines.size
    while(left<right) {
        val mid=(left+right) ushr 1
        if(lines[mid].timeMs<=position+120L) left=mid+1 else right=mid
    }
    return (left-1).coerceAtLeast(0)
}

/** Leave room for a line to settle before the next cue. */
internal fun lyricDurationMs(gap: Long): Int = (gap.coerceIn(0L, 1600L) * 0.21 + 72).toInt().coerceIn(100, 400)

// Width and bottom inset settle before the leading edge reaches the status bar.
internal fun waveSpread(progress: Float): Float {
    val t = (progress / .34f).coerceIn(0f, 1f)
    return 1f - (1f - t) * (1f - t)
}

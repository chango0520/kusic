package com.kusic.app.model

import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.round

@Serializable
data class Playlist(
    val id: Long,
    val name: String,
    val coverUrl: String = "",
    val trackCount: Int = 0,
    val playCount: Long = 0L,
    val creatorName: String = "",
    val description: String = "",
    val isMine: Boolean = false,
    val favorites: Boolean = false,
) {
    val thumbCoverUrl: String get() = coverWithParam(coverUrl, 240)

    val playCountText: String
        get() = when {
            playCount >= 100_000_000L -> formatCompact(playCount / 100_000_000.0, "亿")
            playCount >= 10_000L -> formatCompact(playCount / 10_000.0, "万")
            else -> playCount.toString()
        }
}

private fun formatCompact(scaled: Double, suffix: String): String {
    val rounded = round(scaled * 10.0) / 10.0
    val value = if (rounded == rounded.toLong().toDouble()) {
        rounded.toLong().toString()
    } else {
        String.format(Locale.ROOT, "%.1f", rounded)
    }
    return value + suffix
}

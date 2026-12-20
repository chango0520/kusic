package com.kusic.app.model

import kotlinx.serialization.Serializable

@Serializable
data class Track(
    val id: Long,
    val name: String,
    val artists: String,
    val albumId: Long = 0L,
    val albumName: String = "",
    val coverUrl: String = "",
    val durationMs: Long = 0L,
    val fee: Int = 0,
) {
    val isVip: Boolean get() = fee == 1

    val thumbCoverUrl: String get() = coverWithParam(coverUrl, 120)

    val largeCoverUrl: String get() = coverWithParam(coverUrl, 500)
}

internal fun coverWithParam(url: String, size: Int): String {
    if (url.isBlank() || url.contains("param=", ignoreCase = true)) return url
    val separator = if (url.contains('?')) '&' else '?'
    return "$url${separator}param=${size}y$size"
}

package com.kusic.app.model

import kotlinx.serialization.Serializable

@Serializable
data class AppSettings(
    val quality: AudioQuality = AudioQuality.EXHIGH,
    val playMode: PlayMode = PlayMode.SEQUENTIAL,
    val showLyricsTranslation: Boolean = true,
)

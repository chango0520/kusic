package com.kusic.app.model

import kotlinx.serialization.Serializable

@Serializable
data class HeartMemory(
    val recentTrackIds: List<Long> = emptyList(),
    val recentSeedIds: List<Long> = emptyList(),
)

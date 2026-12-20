package com.kusic.app.model

import kotlinx.serialization.Serializable

@Serializable
enum class PlayMode(val label: String) {
    SEQUENTIAL("列表循环"),
    SINGLE_LOOP("单曲循环"),
    SHUFFLE("随机播放");

    fun next(): PlayMode = when (this) {
        SEQUENTIAL -> SINGLE_LOOP
        SINGLE_LOOP -> SHUFFLE
        SHUFFLE -> SEQUENTIAL
    }
}

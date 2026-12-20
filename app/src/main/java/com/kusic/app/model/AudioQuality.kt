package com.kusic.app.model

import kotlinx.serialization.Serializable

@Serializable
enum class AudioQuality(
    val apiLevel: String,
    val displayName: String,
    val badgeText: String,
    val prefersFlac: Boolean,
    val requiresVip: Boolean
) {
    STANDARD("standard", "标准音质", "标准", false, false),
    HIGHER("higher", "较高音质", "较高", false, false),
    EXHIGH("exhigh", "极高音质", "极高", false, true),
    LOSSLESS("lossless", "无损音质", "SQ", true, true),
    HIRES("hires", "Hi-Res", "Hi-Res", true, true),
    SPATIAL("jyeffect", "高清臻音", "臻音", true, true),
    MASTER("jymaster", "超清母带", "母带", true, true);

    companion object {
        fun fromApiLevel(level: String?, bitrate: Long = 0L): AudioQuality {
            return when (level?.lowercase()) {
                "jymaster" -> MASTER
                "jyeffect", "sky", "dolby" -> SPATIAL
                "hires" -> HIRES
                "lossless" -> LOSSLESS
                "exhigh" -> EXHIGH
                "higher" -> HIGHER
                "standard" -> STANDARD
                else -> when {
                    bitrate >= 900_000 -> LOSSLESS
                    bitrate >= 300_000 -> EXHIGH
                    bitrate >= 180_000 -> HIGHER
                    else -> STANDARD
                }
            }
        }
    }
}

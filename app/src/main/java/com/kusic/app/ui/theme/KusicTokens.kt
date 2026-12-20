package com.kusic.app.ui.theme

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

val KusicShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),   // VIP、音质微徽章
    small = RoundedCornerShape(10.dp),       // TrackRow 封面、输入框
    medium = RoundedCornerShape(16.dp),      // 歌单卡片、歌单大封面、引导卡
    large = RoundedCornerShape(24.dp),       // 播放页大封面、弹窗顶部圆角
    extraLarge = RoundedCornerShape(28.dp)   // 悬浮胶囊 MiniPlayerBar、搜索框
)

object KusicMotion {
    const val FAST_MS = 180
    const val MEDIUM_MS = 280
    const val SLOW_MS = 400

    fun <T> crispSpring() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium
    )

    fun <T> bouncySpring() = spring<T>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    fun <T> standardTween(durationMs: Int = MEDIUM_MS) = tween<T>(
        durationMillis = durationMs,
        easing = FastOutSlowInEasing
    )
}

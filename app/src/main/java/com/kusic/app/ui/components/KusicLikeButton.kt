package com.kusic.app.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import kotlin.math.*
import kotlinx.coroutines.launch

@Composable
fun KusicLikeButton(liked: Boolean, large: Boolean = false, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) .88f else 1f, tween(70), label = "heartPress")
    val bloom = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val pink = if (large || MaterialTheme.colorScheme.surface.luminance() < .4f) Color(0xFFFFADB9) else Color(0xFFC63859)
    IconButton(interactionSource = interaction, onClick = {
        val before = liked
        onClick()
        scope.launch {
            bloom.snapTo(0f)
            bloom.animateTo(1f, tween(if (before) 200 else if (large) 400 else 300, easing = LinearEasing))
        }
        view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
    }, modifier = Modifier.size(48.dp).drawBehind {
        val t = bloom.value
        if (liked && t < .8f) {
            val radius = size.minDimension * (.23f + .31f * t)
            val ink = pink.copy(alpha = .65f * (1f - t / .8f))
            drawCircle(ink, radius, style = Stroke(1.dp.toPx()))
            if (large) repeat(5) { i ->
                val a = i * 2 * PI / 5 - PI / 2
                drawCircle(ink, 2.dp.toPx(), center + Offset(cos(a).toFloat(), sin(a).toFloat()) * (radius * 1.16f))
            }
        }
    }) {
        Icon(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            if (liked) "取消喜欢" else "喜欢", tint = if (liked) pink else if (large) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(if (large) 28.dp else 22.dp).graphicsLayer {
                val t = bloom.value
                val delta = if (liked) (if (large) .42f else .29f) * sin(t * 2 * PI).toFloat() * (1-t)*(1-t) else -.1f * sin(t * PI).toFloat()
                scaleX = press * (1 + delta); scaleY = scaleX
            })
    }
}

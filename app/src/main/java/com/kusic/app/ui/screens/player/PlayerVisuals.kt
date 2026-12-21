package com.kusic.app.ui.screens.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import coil.imageLoader
import coil.request.ImageRequest
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.*

private val tones = android.util.LruCache<String, Color>(64)

@Composable
internal fun artworkColor(url: String): Color {
    val context = LocalContext.current
    val fallback = Color(0xFF384363)
    var tone by remember { mutableStateOf(tones[url] ?: fallback) }
    LaunchedEffect(url) {
        tones[url]?.let { tone = it; return@LaunchedEffect }
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val req = ImageRequest.Builder(context).data(url).size(64).allowHardware(false).build()
                val bitmap = context.imageLoader.execute(req).drawable?.toBitmap(32,32) ?: return@runCatching fallback
                val bins = Array(18) { FloatArray(4) }
                val hsv = FloatArray(3)
                for (y in 0..31) for (x in 0..31) {
                    android.graphics.Color.colorToHSV(bitmap.getPixel(x,y),hsv)
                    val w = hsv[1]*hsv[2]
                    val bin = bins[(hsv[0]/20).toInt().coerceIn(0,17)]
                    bin[0] += w; bin[1] += hsv[0]*w; bin[2] += hsv[1]*w; bin[3] += hsv[2]*w
                }
                val b = bins.maxBy { it[0] }
                if (b[0] < 4f) fallback else Color(android.graphics.Color.HSVToColor(floatArrayOf(
                    b[1]/b[0],(b[2]/b[0]).coerceIn(.36f,.72f),(.34f+.21f*b[3]/b[0]).coerceAtMost(.52f))))
            }.getOrDefault(fallback)
        }
        ensureActive()
        if (result != fallback) tones.put(url,result)
        tone = result
    }
    return animateColorAsState(tone,tween(550),label="albumTone").value
}

@Composable
internal fun MorphButton(playing:Boolean, click:()->Unit) {
    val t by animateFloatAsState(if(playing) 1f else 0f,tween(260),label="playMorph")
    Surface(onClick=click,shape=RoundedCornerShape((36-13*t).dp),color=Color.White,
        modifier=Modifier.size(72.dp).semantics { contentDescription=if(playing) "暂停" else "播放" }) {
        Canvas(Modifier.fillMaxSize().padding(19.dp)) {
            fun part(a:FloatArray,b:FloatArray) {
                val v=FloatArray(8) { (a[it]+(b[it]-a[it])*t)*size.width/32f }
                val path=Path().apply {
                    moveTo(v[0],v[1]);lineTo(v[2],v[3]);lineTo(v[4],v[5]);lineTo(v[6],v[7]);close()
                }
                val ink=Color(0xFF1A1B24)
                drawPath(path,ink);drawPath(path,ink,style=Stroke(2.dp.toPx(),join=StrokeJoin.Round))
            }
            part(floatArrayOf(8f,5f,15f,9f,15f,23f,8f,27f),floatArrayOf(8f,6f,12f,6f,12f,26f,8f,26f))
            part(floatArrayOf(15f,9f,27f,16f,27f,16f,15f,23f),floatArrayOf(20f,6f,24f,6f,24f,26f,20f,26f))
        }
    }
}

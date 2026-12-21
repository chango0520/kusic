package com.kusic.app.ui.screens.player

import android.content.Context
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil.imageLoader
import coil.request.ImageRequest
import com.kusic.app.model.Track
import com.kusic.app.ui.components.KusicImage
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

// Use the same request for display and prefetch, regardless of drag bounds.
private fun Context.artRequest(url: String) = ImageRequest.Builder(this).data(url)
    .size(500, 500).crossfade(false).build()

@Composable
internal fun WarmArtwork(vm: PlayerViewModel) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(vm, owner, context) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            vm.state.map { it.playback.adjacentArtwork }.distinctUntilChanged().collectLatest { urls ->
                delay(300) // Don't chase covers while the user skips through a queue.
                for (url in urls) {
                    ensureActive()
                    context.imageLoader.execute(context.artRequest(url))
                }
            }
        }
    }
}

@Composable
internal fun PlayerArtwork(track: Track, large: Boolean) {
    if (!large) {
        KusicImage(track.thumbCoverUrl, track.name, Modifier.fillMaxSize())
        return
    }
    val context = LocalContext.current
    var cover by remember(context) { mutableStateOf<BitmapDrawable?>(null) }
    val url = track.largeCoverUrl
    LaunchedEffect(url) {
        val fallback = launch {
            delay(180)
            cover = null // Slow network: show the new song's thumbnail, never a stale cover.
        }
        val next = if (url.isBlank()) null else withTimeoutOrNull(4000) {
            context.imageLoader.execute(context.artRequest(url)).drawable as? BitmapDrawable
        }
        ensureActive()
        fallback.cancel()
        cover = next
    }
    // Keep the previous image until the replacement decodes; never fade through an empty box.
    Crossfade(cover, animationSpec = tween(220), label = "decodedArtwork") { ready ->
        if (ready == null) KusicImage(track.thumbCoverUrl, track.name, Modifier.fillMaxSize())
        else Image(ready.bitmap.asImageBitmap(), track.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

package com.kusic.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.remember
import coil.request.ImageRequest
import com.kusic.app.ui.theme.KusicShapes

@Composable
fun KusicImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    shape: Shape = KusicShapes.small,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val context = LocalContext.current
    val request = remember(context, model) {
        ImageRequest.Builder(context).data(model).crossfade(false).build()
    }
    val note = painterResource(com.kusic.app.R.drawable.cover_placeholder)
    AsyncImage(
        model = request,
        contentDescription = contentDescription,
        modifier = modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentScale = contentScale,
        placeholder = note, error = note, fallback = note,
    )
}

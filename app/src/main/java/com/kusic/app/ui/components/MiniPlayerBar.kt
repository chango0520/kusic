package com.kusic.app.ui.components

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kusic.app.model.Track
import com.kusic.app.ui.screens.player.PlayerViewModel

@Composable
fun MiniPlayerBar(track: Track, playing: Boolean, vm: PlayerViewModel, queue: () -> Unit, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(68.dp).clickable(onClick = open).padding(start=70.dp,end=6.dp),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(track.name,fontSize=15.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
            Text(track.artists,fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=1,overflow=TextOverflow.Ellipsis)
        }
        IconButton(onClick=vm::togglePlayPause) {
            val state = vm.state.collectAsStateWithLifecycle()
            val ink = MaterialTheme.colorScheme.primary
            Canvas(Modifier.size(36.dp)) {
                val b = state.value.playback
                val stroke = Stroke(2.dp.toPx())
                drawCircle(ink.copy(alpha=.14f),style=stroke)
                drawArc(ink,-90f,360f*(b.positionMs.toFloat()/b.durationMs.coerceAtLeast(1L)).coerceIn(0f,1f),false,style=stroke)
            }
            Icon(if(playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,if(playing) "暂停" else "播放",Modifier.size(20.dp))
        }
        IconButton(onClick=queue) { Icon(Icons.Rounded.QueueMusic,"播放队列") }
    }
}

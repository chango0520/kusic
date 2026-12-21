package com.kusic.app.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kusic.app.AppContainer
import com.kusic.app.ui.components.KusicImage
import com.kusic.app.ui.screens.home.HomeViewModel

@Composable
fun SettingsScreen(container: AppContainer, home: HomeViewModel, back: () -> Unit, login: () -> Unit) {
    val user by container.authRepository.user.collectAsStateWithLifecycle()
    val logged = user?.isLoggedIn == true
    val uid = user?.userId
    val colors = MaterialTheme.colorScheme
    var confirm by remember(uid) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(colors.background).statusBarsPadding().navigationBarsPadding().padding(horizontal = 18.dp)) {
        Row(Modifier.fillMaxWidth().height(64.dp),verticalAlignment=Alignment.CenterVertically) {
            IconButton(onClick=back,modifier=Modifier.background(colors.surfaceContainerHigh,RoundedCornerShape(16.dp))) {
                Icon(Icons.Rounded.ArrowBack,"返回")
            }
            Spacer(Modifier.width(16.dp))
            Text("设置", style=MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top=12.dp,bottom=112.dp),
            verticalArrangement=Arrangement.spacedBy(16.dp)) {
            Surface(shape=RoundedCornerShape(22.dp),color=colors.surfaceContainer,modifier=Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
                    KusicImage(user?.avatarUrl,null,Modifier.size(54.dp),shape=CircleShape)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(user?.nickname ?: "未登录",style=MaterialTheme.typography.titleMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
                        Text(if(user?.isVip==true) "网易云音乐 · VIP" else "网易云音乐",style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
                    }
                    if (logged) TextButton(onClick={confirm=true}) { Text("退出登录",color=colors.error) }
                    else TextButton(onClick=login) { Text("登录") }
                }
            }
            Text("Kusic  ·  ${com.kusic.app.BuildConfig.VERSION_NAME}",modifier=Modifier.align(Alignment.CenterHorizontally),style=MaterialTheme.typography.labelSmall,color=colors.onSurfaceVariant)
        }
    }
    if (confirm && logged) AlertDialog(onDismissRequest={confirm=false},title={Text("退出登录？")},
        text={Text("退出后将无法同步你的歌单与喜欢的音乐。")},
        confirmButton={ TextButton(onClick={confirm=false;home.logout()}) { Text("退出",color=colors.error) } },
        dismissButton={ TextButton(onClick={confirm=false}) { Text("取消") } })
}

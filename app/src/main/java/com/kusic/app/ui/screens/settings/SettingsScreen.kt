package com.kusic.app.ui.screens.settings
import com.kusic.app.data.visitKusic
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh

import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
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
            val theme by container.themes.current.collectAsStateWithLifecycle()
            Surface(shape = RoundedCornerShape(20.dp), color = colors.surfaceContainer) {
                Column(Modifier.fillMaxWidth().padding(vertical = 10.dp).selectableGroup()) {
                    Text("主题配色", Modifier.padding(horizontal = 18.dp, vertical = 6.dp), style = MaterialTheme.typography.titleMedium)
                    container.themes.options.forEach { option ->
                        val selected = option == theme
                        Row(Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton) {
                            container.themes.select(option)
                        }.heightIn(min = 48.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(option.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                            RadioButton(selected = selected, onClick = null)
                        }
                    }
                }
            }
            val upload by container.listeningHistory.enabled.collectAsStateWithLifecycle()
            val uploadFailed by container.listeningHistory.uploadFailed.collectAsStateWithLifecycle()
            Surface(shape = RoundedCornerShape(20.dp), color = colors.surfaceContainer) {
                Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("上传听歌记录", style = MaterialTheme.typography.bodyLarge)
                        Text("登录后同步到网易云最近播放和听歌排行。关闭不影响本机记录。",
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        if (upload && logged && uploadFailed) Text("上次上传失败，请检查网络或登录状态。",
                            style = MaterialTheme.typography.bodySmall, color = colors.error)
                    }
                    Switch(checked = upload, onCheckedChange = container.listeningHistory::setEnabled)
                }
            }
            val context = LocalContext.current
            val update by container.updates.ui.collectAsStateWithLifecycle()
            Text("关于 Kusic",style=MaterialTheme.typography.titleMedium)
            Surface(shape=RoundedCornerShape(20.dp), color=colors.surfaceContainer) {
                Column {
                    Surface(onClick={context.visitKusic()},color=colors.surfaceContainer) {
                        Row(Modifier.fillMaxWidth().padding(18.dp),verticalAlignment=Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("GitHub 仓库",style=MaterialTheme.typography.bodyLarge)
                                Text("chango0520/kusic",style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
                            }
                            Icon(Icons.Rounded.OpenInNew,null)
                        }
                    }
                    HorizontalDivider(Modifier.padding(horizontal=18.dp),color=colors.outlineVariant)
                    Surface(onClick={container.updates.checkLatest(manual=true)}, enabled=!update.checking,color=colors.surfaceContainer) {
                        Row(Modifier.fillMaxWidth().padding(18.dp),verticalAlignment=Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(if(update.checking) "正在检查…" else "检查更新",style=MaterialTheme.typography.bodyLarge)
                                Text(update.message ?: "启动时检查 GitHub 正式版",style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
                            }
                            if(update.checking) CircularProgressIndicator(Modifier.size(22.dp),strokeWidth=2.dp)
                            else Icon(Icons.Rounded.Refresh,null)
                        }
                    }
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

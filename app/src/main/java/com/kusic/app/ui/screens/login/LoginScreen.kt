package com.kusic.app.ui.screens.login

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kusic.app.core.qr.QrBitmapGenerator
import com.kusic.app.ui.theme.KusicMotion
import com.kusic.app.ui.theme.KusicShapes
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(
    viewModel: LoginViewModel = viewModel(),
    onBack: () -> Unit = {},
    onLoginSuccess: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var selectedTab by rememberSaveable { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        if (viewModel.state.value.qrStatus == QrLoginStatus.IDLE) {
            viewModel.refreshQr()
        }
    }

    LaunchedEffect(state.isLoggedIn) {
        if (state.isLoggedIn) {
            onLoginSuccess()
        }
    }

    LaunchedEffect(state.qrError) {
        state.qrError?.let { message -> snackbarHostState.showSnackbar(message) }
    }

    LaunchedEffect(state.cookieError) {
        state.cookieError?.let { message -> snackbarHostState.showSnackbar(message) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowBack,
                        contentDescription = "返回",
                    )
                }
                Text(
                    text = "登录网易云音乐",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                SegmentedButton(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                ) {
                    Text("扫码登录")
                }
                SegmentedButton(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                ) {
                    Text("Cookie 登录")
                }
            }
            AnimatedContent(
                targetState = selectedTab,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                transitionSpec = {
                    fadeIn(animationSpec = tween(KusicMotion.MEDIUM_MS)) togetherWith
                        fadeOut(animationSpec = tween(KusicMotion.FAST_MS))
                },
                label = "loginTabContent",
            ) { tab ->
                if (tab == 0) {
                    QrLoginPanel(
                        state = state,
                        onRefresh = viewModel::refreshQr,
                        onSaveQr = { bitmap ->
                            val saved = saveBitmapToGallery(context, bitmap)
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    if (saved) "二维码已保存到相册" else "保存失败",
                                )
                            }
                        },
                    )
                } else {
                    CookieLoginPanel(
                        state = state,
                        onInputChange = viewModel::onCookieInputChange,
                        onSubmit = viewModel::loginWithCookie,
                    )
                }
            }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 16.dp),
        )
    }
}

@Composable
private fun QrLoginPanel(
    state: LoginUiState,
    onRefresh: () -> Unit,
    onSaveQr: (Bitmap) -> Unit,
) {
    val bitmap = remember(state.qrContent) {
        state.qrContent?.let { content -> QrBitmapGenerator.generate(content, 600) }
    }
    val hasQr = bitmap != null && state.qrStatus != QrLoginStatus.LOADING

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Surface(
            modifier = Modifier.size(240.dp),
            shape = RoundedCornerShape(20.dp),
            color = Color.White,
            shadowElevation = 8.dp,
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Crossfade(
                    targetState = hasQr,
                    animationSpec = tween(KusicMotion.MEDIUM_MS),
                    label = "qrFade",
                ) { showQr ->
                    if (showQr && bitmap != null) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "登录二维码",
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                        )
                    } else if (state.qrStatus == QrLoginStatus.LOADING) {
                        CircularProgressIndicator()
                    } else {
                        Text(
                            text = state.qrError ?: "二维码不可用",
                            color = Color.Black,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
                if (state.qrStatus == QrLoginStatus.EXPIRED) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Button(
                            onClick = onRefresh,
                            shape = KusicShapes.extraLarge,
                        ) {
                            Text("点击刷新")
                        }
                    }
                }
            }
        }
        Text(
            text = qrStatusText(state),
            style = MaterialTheme.typography.bodyLarge,
        )
        if (state.qrStatus == QrLoginStatus.ERROR) {
            Button(
                onClick = onRefresh,
                shape = KusicShapes.extraLarge,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("刷新二维码")
            }
        }
        if (bitmap != null && state.qrStatus != QrLoginStatus.LOADING) {
            OutlinedButton(
                onClick = { onSaveQr(bitmap) },
                shape = KusicShapes.extraLarge,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Save,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("保存到相册")
            }
        }
        Text(
            text = "使用网易云音乐 App 扫描二维码登录",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun qrStatusText(state: LoginUiState): String = when (state.qrStatus) {
    QrLoginStatus.IDLE, QrLoginStatus.LOADING -> "正在生成二维码…"
    QrLoginStatus.WAITING -> "请使用网易云音乐 App 扫码"
    QrLoginStatus.SCANNED -> "已扫码，请在手机上确认登录"
    QrLoginStatus.EXPIRED -> "二维码已过期，请刷新"
    QrLoginStatus.SUCCESS -> "登录成功"
    QrLoginStatus.ERROR -> state.qrError ?: "二维码加载失败，请刷新重试"
}

@Composable
private fun CookieLoginPanel(
    state: LoginUiState,
    onInputChange: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "粘贴 MUSIC_U Cookie 值",
            style = MaterialTheme.typography.titleMedium,
        )
        OutlinedTextField(
            value = state.cookieInput,
            onValueChange = onInputChange,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 120.dp),
            shape = KusicShapes.small,
            minLines = 4,
            maxLines = 8,
            placeholder = { Text("MUSIC_U=... 或直接粘贴值") },
        )
        Button(
            onClick = onSubmit,
            enabled = !state.isVerifyingCookie,
            shape = KusicShapes.extraLarge,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (state.isVerifyingCookie) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(8.dp))
            }
            Text("验证登录")
        }
        Text(
            text = "提示：在网易云音乐网页版登录后，从浏览器 Cookie 中找到 MUSIC_U 的值并粘贴到这里。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun saveBitmapToGallery(context: Context, bitmap: Bitmap): Boolean {
    return runCatching {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "kusic_qr_${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Kusic")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        resolver.openOutputStream(uri)?.use { output ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val done = ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }
            resolver.update(uri, done, null, null)
        }
        true
    }.getOrDefault(false)
}

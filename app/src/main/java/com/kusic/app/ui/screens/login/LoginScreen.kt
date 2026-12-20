package com.kusic.app.ui.screens.login

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kusic.app.core.qr.QrBitmapGenerator

@Composable
fun LoginScreen(
    viewModel: LoginViewModel = viewModel(),
    onBack: () -> Unit = {},
    onLoginSuccess: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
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

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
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
        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("扫码登录") },
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Cookie 登录") },
            )
        }
        when (selectedTab) {
            0 -> QrLoginPanel(state = state, onRefresh = viewModel::refreshQr)
            else -> CookieLoginPanel(
                state = state,
                onInputChange = viewModel::onCookieInputChange,
                onSubmit = viewModel::loginWithCookie,
            )
        }
    }
}

@Composable
private fun QrLoginPanel(
    state: LoginUiState,
    onRefresh: () -> Unit,
) {
    val context = LocalContext.current
    val bitmap = remember(state.qrContent) {
        state.qrContent?.let { content -> QrBitmapGenerator.generate(content, 600) }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            modifier = Modifier
                .size(240.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White),
            contentAlignment = Alignment.Center,
        ) {
            when {
                state.qrStatus == QrLoginStatus.LOADING -> CircularProgressIndicator()
                bitmap != null -> Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "登录二维码",
                    modifier = Modifier.fillMaxSize(),
                )
                else -> Text(
                    text = state.qrError ?: "二维码不可用",
                    color = Color.Black,
                )
            }
        }
        Text(
            text = qrStatusText(state),
            style = MaterialTheme.typography.bodyLarge,
        )
        if (state.qrStatus == QrLoginStatus.EXPIRED || state.qrStatus == QrLoginStatus.ERROR) {
            Button(onClick = onRefresh) {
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
            OutlinedButton(onClick = {
                val saved = saveBitmapToGallery(context, bitmap)
                Toast.makeText(
                    context,
                    if (saved) "二维码已保存到相册" else "保存失败",
                    Toast.LENGTH_SHORT,
                ).show()
            }) {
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
            minLines = 4,
            maxLines = 8,
            placeholder = { Text("MUSIC_U=... 或直接粘贴值") },
        )
        state.cookieError?.let { error ->
            Text(
                text = error,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Button(
            onClick = onSubmit,
            enabled = !state.isVerifyingCookie,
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

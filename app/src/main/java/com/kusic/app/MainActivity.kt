package com.kusic.app

import android.Manifest
import android.content.Intent
import androidx.compose.runtime.mutableStateOf
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import com.kusic.app.ui.navigation.KusicNavHost
import com.kusic.app.ui.theme.KusicTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kusic.app.data.visitKusic

class MainActivity : ComponentActivity() {

    companion object {
        const val ACTION_OPEN_PLAYER = "com.kusic.app.OPEN_PLAYER"
    }

    private val playerRequested = mutableStateOf(false)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_OPEN_PLAYER) playerRequested.value = true
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        playerRequested.value = savedInstanceState == null && intent.action == ACTION_OPEN_PLAYER
        enableEdgeToEdge()
        val container = (application as KusicApp).container
        requestNotificationPermissionIfNeeded()
        setContent {
            KusicTheme(theme = container.themes.current.collectAsStateWithLifecycle().value) {
                KusicNavHost(container, playerRequested.value) { playerRequested.value = false }
                val updates = container.updates
                LaunchedEffect(updates) { updates.checkLatest(manual=false) }
                updates.ui.collectAsStateWithLifecycle().value.available?.let { tag ->
                    AlertDialog(
                        onDismissRequest = { updates.dismiss() },
                        title = { Text("发现新版本 $tag") },
                        text = { Text("当前版本 ${BuildConfig.VERSION_NAME}。前往 GitHub Releases 查看更新说明并下载签名 APK。") },
                        confirmButton = { TextButton(onClick = {
                            updates.dismiss()
                            this@MainActivity.visitKusic("/releases/tag/$tag")
                        }) { Text("前往下载") } },
                        dismissButton = { TextButton(onClick = { updates.dismiss(ignore=true) }) { Text("忽略此版本") } },
                    )
                }
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

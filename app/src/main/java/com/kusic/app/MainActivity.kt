package com.kusic.app

import android.Manifest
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

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as KusicApp).container
        requestNotificationPermissionIfNeeded()
        setContent {
            KusicTheme {
                KusicNavHost(container = container)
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

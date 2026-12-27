package com.kusic.app.data

import android.content.Context
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppTheme(val label: String) {
    ROSE("暖玫瑰"), BLUE("经典蓝"), DYNAMIC("系统取色");

    companion object {
        fun available(sdk: Int) = entries.filter { it != DYNAMIC || sdk >= Build.VERSION_CODES.S }
    }
}

class ThemePreferences(context: Context) {
    private val prefs = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
    val options = AppTheme.available(Build.VERSION.SDK_INT)
    private val selected = MutableStateFlow(
        options.firstOrNull { it.name == prefs.getString("theme", null) } ?: AppTheme.ROSE
    )
    val current = selected.asStateFlow()

    fun select(theme: AppTheme) {
        if (theme !in options || theme == selected.value) return
        prefs.edit().putString("theme", theme.name).apply()
        selected.value = theme
    }
}

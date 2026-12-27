package com.kusic.app.ui.theme

import android.os.Build
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.remember
import com.kusic.app.data.AppTheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val LightColors = lightColorScheme(
    primary = Color(0xFF505FCE),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD1E4FF),
    onPrimaryContainer = Color(0xFF001D36),
    secondary = Color(0xFF4E6075),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD2E4FA),
    onSecondaryContainer = Color(0xFF0B1D31),
    background = Color(0xFFFAFAFD),
    onBackground = Color(0xFF191C27),
    surface = Color(0xFFFAFAFD),
    onSurface = Color(0xFF191C27),
    surfaceVariant = Color(0xFFDCE3EE),
    onSurfaceVariant = Color(0xFF656A78),
    surfaceContainerLow = Color(0xFFF1F4F9),
    surfaceContainer = Color(0xFFEBF0F6),
    surfaceContainerHigh = Color(0xFFEFF0F5),
    surfaceContainerHighest = Color(0xFFDCE3EE),
    outlineVariant = Color(0xFFCFD7E2),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFAAB5FF),
    onPrimary = Color(0xFF003258),
    primaryContainer = Color(0xFF124874),
    onPrimaryContainer = Color(0xFFD1E4FF),
    secondary = Color(0xFFB8C8DF),
    onSecondary = Color(0xFF203243),
    secondaryContainer = Color(0xFF36485D),
    onSecondaryContainer = Color(0xFFD2E4FA),
    background = Color(0xFF111214),
    onBackground = Color(0xFFE3E8F0),
    surface = Color(0xFF111214),
    onSurface = Color(0xFFE3E8F0),
    surfaceVariant = Color(0xFF2B323D),
    onSurfaceVariant = Color(0xFF9CA7B5),
    surfaceContainerLow = Color(0xFF171B21),
    surfaceContainer = Color(0xFF1C2128),
    surfaceContainerHigh = Color(0xFF282A2F),
    surfaceContainerHighest = Color(0xFF2B323D),
    outlineVariant = Color(0xFF323A46),
)

private val RoseLight = lightColorScheme(
    primary = Color(0xFF984959), onPrimary = Color.White,
    primaryContainer = Color(0xFFFFD9DF), onPrimaryContainer = Color(0xFF591E30),
    secondary = Color(0xFF815642), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDDCB), onSecondaryContainer = Color(0xFF432719),
    background = Color(0xFFFFF9F8), onBackground = Color(0xFF281D1F),
    surface = Color(0xFFFFF9F8), onSurface = Color(0xFF281D1F),
    surfaceVariant = Color(0xFFF1E1E2), onSurfaceVariant = Color(0xFF705B60),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFFF2F2),
    surfaceContainer = Color(0xFFF9ECED), surfaceContainerHigh = Color(0xFFF4E6E7),
    surfaceContainerHighest = Color(0xFFEEDFE0), surfaceTint = Color(0xFF984959),
    outline = Color(0xFF877276), outlineVariant = Color(0xFFDDC7CB),
    inversePrimary = Color(0xFFFFB1BF),
)

private val RoseDark = darkColorScheme(
    primary = Color(0xFFF4ADBA), onPrimary = Color(0xFF50202D),
    primaryContainer = Color(0xFF743748), onPrimaryContainer = Color(0xFFFFD9DF),
    secondary = Color(0xFFEFB99D), onSecondary = Color(0xFF432719),
    secondaryContainer = Color(0xFF64402E), onSecondaryContainer = Color(0xFFFFDDCB),
    background = Color(0xFF191315), onBackground = Color(0xFFF3E1E4),
    surface = Color(0xFF191315), onSurface = Color(0xFFF3E1E4),
    surfaceVariant = Color(0xFF493B3F), onSurfaceVariant = Color(0xFFD2BCC1),
    surfaceContainerLowest = Color(0xFF140F10), surfaceContainerLow = Color(0xFF211A1C),
    surfaceContainer = Color(0xFF292123), surfaceContainerHigh = Color(0xFF352B2E),
    surfaceContainerHighest = Color(0xFF403538), surfaceTint = Color(0xFFF4ADBA),
    outline = Color(0xFFA28C91), outlineVariant = Color(0xFF544347),
    inversePrimary = Color(0xFF984959),
)

// The player and artwork banners always use dark backgrounds, even in light mode.
internal val LocalDarkPalette = staticCompositionLocalOf { RoseDark }

private val KusicTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 26.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.Bold,
    ),
    titleLarge = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Medium,
    ),
    bodyMedium = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal,
        fontFeatureSettings = "tnum",
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
    ),
)

@Composable
fun KusicTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    theme: AppTheme = AppTheme.ROSE,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val darkPalette = remember(theme, context) {
        when {
            theme == AppTheme.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> dynamicDarkColorScheme(context)
            theme == AppTheme.BLUE -> DarkColors
            else -> RoseDark
        }
    }
    val colorScheme = when {
        darkTheme -> darkPalette
        theme == AppTheme.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> dynamicLightColorScheme(context)
        theme == AppTheme.BLUE -> LightColors
        else -> RoseLight
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = KusicTypography,
        shapes = KusicShapes,
    ) {
        CompositionLocalProvider(LocalContentColor provides colorScheme.onBackground, LocalDarkPalette provides darkPalette, content = content)
    }
}

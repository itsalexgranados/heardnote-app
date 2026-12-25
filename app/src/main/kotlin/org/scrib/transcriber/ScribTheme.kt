package org.scrib.transcriber

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.core.view.WindowCompat

internal val LocalAppThemeMode = staticCompositionLocalOf { AppThemeMode.SYSTEM }
internal val LocalMaterialYouEnabled = staticCompositionLocalOf { false }

// The ink, coral and cream of the icon. Light needs a deeper coral for its text to be readable.
private val LightScheme = lightColorScheme(
    primary = Color(0xFFB23A1C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE3F7),
    onPrimaryContainer = Color(0xFF1D2B4F),
    secondary = Color(0xFF4A5678),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDCE3F7),
    onSecondaryContainer = Color(0xFF1D2B4F),
    tertiary = Color(0xFF7A5600),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFE3A8),
    onTertiaryContainer = Color(0xFF271900),
    background = Color(0xFFFFFAF1),
    onBackground = Color(0xFF1D2B4F),
    surface = Color(0xFFFFFAF1),
    onSurface = Color(0xFF1D2440),
    surfaceVariant = Color(0xFFEDE5D6),
    onSurfaceVariant = Color(0xFF50566B),
    surfaceTint = Color(0xFFB23A1C),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFBF4E8),
    surfaceContainer = Color(0xFFF6EEDF),
    surfaceContainerHigh = Color(0xFFF0E7D7),
    surfaceContainerHighest = Color(0xFFE9DFCD),
    outline = Color(0xFF7B7A80),
    outlineVariant = Color(0xFFD9D0C0),
    inverseSurface = Color(0xFF1D2B4F),
    inverseOnSurface = Color(0xFFFFF3DF),
    inversePrimary = Color(0xFFFF7A59),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002)
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFFFF7A59),
    onPrimary = Color(0xFF141D38),
    primaryContainer = Color(0xFF33436F),
    onPrimaryContainer = Color(0xFFFFF3DF),
    secondary = Color(0xFFBAC5E6),
    onSecondary = Color(0xFF1D2B4F),
    secondaryContainer = Color(0xFF33436F),
    onSecondaryContainer = Color(0xFFFFF3DF),
    tertiary = Color(0xFFFFC86B),
    onTertiary = Color(0xFF3A2600),
    tertiaryContainer = Color(0xFF5A4214),
    onTertiaryContainer = Color(0xFFFFE7B8),
    background = Color(0xFF0F1629),
    onBackground = Color(0xFFFFF3DF),
    surface = Color(0xFF0F1629),
    onSurface = Color(0xFFF3EBDD),
    surfaceVariant = Color(0xFF2A3555),
    onSurfaceVariant = Color(0xFFB9C0D6),
    surfaceTint = Color(0xFFFF7A59),
    surfaceContainerLowest = Color(0xFF0A1020),
    surfaceContainerLow = Color(0xFF151D35),
    surfaceContainer = Color(0xFF1B2542),
    surfaceContainerHigh = Color(0xFF243050),
    surfaceContainerHighest = Color(0xFF2E3B5F),
    outline = Color(0xFF8790AB),
    outlineVariant = Color(0xFF3B4768),
    inverseSurface = Color(0xFFFFF3DF),
    inverseOnSurface = Color(0xFF1D2B4F),
    inversePrimary = Color(0xFFB23A1C),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6)
)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ScribTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val prefs = remember(context) { AppThemePreferences.get(context) }
    fun readMode() = AppThemeMode.fromStorage(prefs.getString(AppThemePreferences.KEY, null))
    fun readMaterialYou() = prefs.getBoolean(AppThemePreferences.MATERIAL_YOU_KEY, false)
    var mode by remember(prefs) { mutableStateOf(readMode()) }
    var materialYou by remember(prefs) { mutableStateOf(readMaterialYou()) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == AppThemePreferences.KEY) mode = readMode()
            if (key == null || key == AppThemePreferences.MATERIAL_YOU_KEY) materialYou = readMaterialYou()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        mode = readMode()
        materialYou = readMaterialYou()
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val dark = mode.usesDarkColors(isSystemInDarkTheme())
    val scheme = materialYouPalette(context, mode, dark, materialYou)
        ?: withBlackBackground(if (dark) DarkScheme else LightScheme, mode)
    if (!view.isInEditMode && context is Activity) {
        SideEffect {
            val window = context.window
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                @Suppress("DEPRECATION")
                window.statusBarColor = scheme.background.toArgb()
                @Suppress("DEPRECATION")
                window.navigationBarColor = scheme.background.toArgb()
            }
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    CompositionLocalProvider(
        LocalAppThemeMode provides mode,
        LocalMaterialYouEnabled provides materialYou,
    ) {
        MaterialTheme(colorScheme = scheme) {
            Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
                content()
            }
        }
    }
}

internal fun materialYouPalette(context: Context, mode: AppThemeMode, dark: Boolean, enabled: Boolean): ColorScheme? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !enabled) return null
    return withBlackBackground(if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context), mode)
}

private fun withBlackBackground(palette: ColorScheme, mode: AppThemeMode): ColorScheme =
    if (mode == AppThemeMode.BLACK) {
        palette.copy(background = Color.Black, surface = Color.Black, surfaceContainerLowest = Color.Black)
    } else palette

package de.todonc.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import de.todonc.data.settings.SettingsStore
import de.todonc.data.settings.ThemeMode
import de.todonc.ui.AppStrings
import de.todonc.ui.LocalLanguage
import de.todonc.ui.resolveLanguage

private val SeedPurple = Color(0xFF6D28D9)
private val LightColors = lightColorScheme(primary = SeedPurple)
private val DarkColors = darkColorScheme(primary = Color(0xFFD8B4FE))

@Composable
fun ToDoNCTheme(settingsStore: SettingsStore, content: @Composable () -> Unit) {
    val settings by settingsStore.settings.collectAsState()
    val dark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val language = resolveLanguage(settings.language)
    SideEffect { AppStrings.globalLanguage = language }
    val context = LocalContext.current
    val colors = when {
        settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && dark -> dynamicDarkColorScheme(context)
        settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> dynamicLightColorScheme(context)
        dark -> DarkColors
        else -> LightColors
    }
    CompositionLocalProvider(LocalLanguage provides language) {
        MaterialTheme(colorScheme = colors, content = content)
    }
}

package de.todonc.data.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class AppLanguage { SYSTEM, GERMAN, ENGLISH, PORTUGUESE, FRENCH, SPANISH }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val language: AppLanguage = AppLanguage.SYSTEM,
)

class SettingsStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val mutableSettings = MutableStateFlow(readSettings())
    val settings: StateFlow<AppSettings> = mutableSettings.asStateFlow()

    fun setThemeMode(mode: ThemeMode) = update(mutableSettings.value.copy(themeMode = mode))

    fun setDynamicColor(enabled: Boolean) = update(mutableSettings.value.copy(dynamicColor = enabled))

    fun setLanguage(language: AppLanguage) = update(mutableSettings.value.copy(language = language))

    private fun update(settings: AppSettings) {
        preferences.edit()
            .putString(KEY_THEME_MODE, settings.themeMode.name)
            .putBoolean(KEY_DYNAMIC_COLOR, settings.dynamicColor)
            .putString(KEY_LANGUAGE, settings.language.name)
            .apply()
        mutableSettings.value = settings
    }

    private fun readSettings() = AppSettings(
        themeMode = preferences.getString(KEY_THEME_MODE, null)
            ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            ?: ThemeMode.SYSTEM,
        dynamicColor = preferences.getBoolean(KEY_DYNAMIC_COLOR, true),
        language = preferences.getString(KEY_LANGUAGE, null)
            ?.let { runCatching { AppLanguage.valueOf(it) }.getOrNull() }
            ?: AppLanguage.SYSTEM,
    )

    private companion object {
        const val PREFERENCES = "app_settings"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_DYNAMIC_COLOR = "dynamic_color"
        const val KEY_LANGUAGE = "language"
    }
}

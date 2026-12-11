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
    val tabletScope: String = "filter:MY_DAY",
    val trashRetentionDays: Int = 30,
    val trashShowAllProfiles: Boolean = false,
)

class SettingsStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val mutableSettings = MutableStateFlow(readSettings())
    val settings: StateFlow<AppSettings> = mutableSettings.asStateFlow()

    fun setThemeMode(mode: ThemeMode) = update(mutableSettings.value.copy(themeMode = mode))

    fun setDynamicColor(enabled: Boolean) = update(mutableSettings.value.copy(dynamicColor = enabled))

    fun setLanguage(language: AppLanguage) = update(mutableSettings.value.copy(language = language))

    fun setTabletScope(scope: String) = update(mutableSettings.value.copy(tabletScope = scope))

    fun setTrashRetentionDays(days: Int) = update(
        mutableSettings.value.copy(trashRetentionDays = days.coerceIn(1, 30)),
    )

    fun setTrashShowAllProfiles(enabled: Boolean) = update(
        mutableSettings.value.copy(trashShowAllProfiles = enabled),
    )

    private fun update(settings: AppSettings) {
        preferences.edit()
            .putString(KEY_THEME_MODE, settings.themeMode.name)
            .putBoolean(KEY_DYNAMIC_COLOR, settings.dynamicColor)
            .putString(KEY_LANGUAGE, settings.language.name)
            .putString(KEY_TABLET_SCOPE, settings.tabletScope)
            .putInt(KEY_TRASH_RETENTION_DAYS, settings.trashRetentionDays)
            .putBoolean(KEY_TRASH_SHOW_ALL_PROFILES, settings.trashShowAllProfiles)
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
        tabletScope = preferences.getString(KEY_TABLET_SCOPE, null) ?: "filter:MY_DAY",
        trashRetentionDays = preferences.getInt(KEY_TRASH_RETENTION_DAYS, 30).coerceIn(1, 30),
        trashShowAllProfiles = preferences.getBoolean(KEY_TRASH_SHOW_ALL_PROFILES, false),
    )

    private companion object {
        const val PREFERENCES = "app_settings"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_DYNAMIC_COLOR = "dynamic_color"
        const val KEY_LANGUAGE = "language"
        const val KEY_TABLET_SCOPE = "tablet_scope"
        const val KEY_TRASH_RETENTION_DAYS = "trash_retention_days"
        const val KEY_TRASH_SHOW_ALL_PROFILES = "trash_show_all_profiles"
    }
}

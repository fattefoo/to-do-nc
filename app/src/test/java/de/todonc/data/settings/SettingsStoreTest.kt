package de.todonc.data.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SettingsStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun clearSettings() {
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun defaultsToSystemThemeAndDynamicColor() {
        assertEquals(AppSettings(), SettingsStore(context).settings.value)
    }

    @Test
    fun themeAndDynamicColorChangesArePersisted() {
        val store = SettingsStore(context)
        store.setThemeMode(ThemeMode.DARK)
        store.setDynamicColor(false)

        assertEquals(AppSettings(ThemeMode.DARK, false), SettingsStore(context).settings.value)
    }

    @Test
    fun languageChangeIsPersisted() {
        val store = SettingsStore(context)
        store.setLanguage(AppLanguage.PORTUGUESE)

        assertEquals(AppLanguage.PORTUGUESE, store.settings.value.language)
        assertEquals(AppLanguage.PORTUGUESE, SettingsStore(context).settings.value.language)
    }
}

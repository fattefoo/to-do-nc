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
    fun tabletScopeIsPersisted() {
        val store = SettingsStore(context)
        store.setTabletScope("list:abc")

        assertEquals("list:abc", store.settings.value.tabletScope)
        assertEquals("list:abc", SettingsStore(context).settings.value.tabletScope)
    }

    @Test
    fun trashRetentionDefaultsToThirtyDaysAndIsPersisted() {
        val store = SettingsStore(context)
        assertEquals(30, store.settings.value.trashRetentionDays)
        store.setTrashRetentionDays(7)

        assertEquals(7, SettingsStore(context).settings.value.trashRetentionDays)
    }

    @Test
    fun allProfilesTrashSettingDefaultsOffAndPersists() {
        val store = SettingsStore(context)
        assertEquals(false, store.settings.value.trashShowAllProfiles)
        store.setTrashShowAllProfiles(true)

        assertEquals(true, SettingsStore(context).settings.value.trashShowAllProfiles)
    }

    @Test
    fun languageChangeIsPersisted() {
        val store = SettingsStore(context)
        store.setLanguage(AppLanguage.PORTUGUESE)

        assertEquals(AppLanguage.PORTUGUESE, store.settings.value.language)
        assertEquals(AppLanguage.PORTUGUESE, SettingsStore(context).settings.value.language)
    }
}

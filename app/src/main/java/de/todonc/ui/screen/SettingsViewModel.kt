package de.todonc.ui.screen

import androidx.lifecycle.ViewModel
import de.todonc.AppContainer
import de.todonc.data.sync.SyncScheduler

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    fun sync() = SyncScheduler.enqueueOneTime(container.applicationContext)

    fun logout() = container.launchLogout()
}

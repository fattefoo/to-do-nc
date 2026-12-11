package de.todonc.ui.screen

import androidx.lifecycle.ViewModel
import de.todonc.AppContainer
import de.todonc.data.sync.SyncScheduler

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    fun sync() {
        if (container.sessionManager.credentials.value?.isLocal != true) {
            SyncScheduler.enqueueOneTime(container.applicationContext)
        }
    }

    fun logout() = container.launchLogout()
}

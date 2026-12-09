package de.todonc.data.sync

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant

data class SyncStatus(
    val lastAttemptAt: Instant? = null,
    val lastSuccessAt: Instant? = null,
    val lastError: String? = null,
    val isRunning: Boolean = false,
)

class SyncStatusStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val mutableStatus = MutableStateFlow(preferences.readStatus())
    val status: StateFlow<SyncStatus> = mutableStatus.asStateFlow()

    @Synchronized
    fun markStarted(at: Instant = Instant.now()) {
        update(mutableStatus.value.copy(lastAttemptAt = at, lastError = null, isRunning = true))
    }

    @Synchronized
    fun markSucceeded(at: Instant = Instant.now()) {
        update(mutableStatus.value.copy(lastSuccessAt = at, lastError = null, isRunning = false))
    }

    @Synchronized
    fun markFailed(message: String) {
        update(mutableStatus.value.copy(lastError = message, isRunning = false))
    }

    @Synchronized
    fun markRetrying(message: String) {
        update(mutableStatus.value.copy(lastError = message, isRunning = false))
    }

    @Synchronized
    fun clear() {
        preferences.edit().clear().apply()
        mutableStatus.value = SyncStatus()
    }

    private fun update(status: SyncStatus) {
        preferences.edit().apply {
            putLong(KEY_LAST_ATTEMPT, status.lastAttemptAt?.toEpochMilli() ?: 0L)
            putLong(KEY_LAST_SUCCESS, status.lastSuccessAt?.toEpochMilli() ?: 0L)
            putString(KEY_LAST_ERROR, status.lastError)
            putBoolean(KEY_IS_RUNNING, status.isRunning)
        }.apply()
        mutableStatus.value = status
    }

    private fun SharedPreferences.readStatus(): SyncStatus = SyncStatus(
        lastAttemptAt = getLong(KEY_LAST_ATTEMPT, 0L).takeIf { it > 0L }?.let(Instant::ofEpochMilli),
        lastSuccessAt = getLong(KEY_LAST_SUCCESS, 0L).takeIf { it > 0L }?.let(Instant::ofEpochMilli),
        lastError = getString(KEY_LAST_ERROR, null),
        isRunning = getBoolean(KEY_IS_RUNNING, false),
    )

    private companion object {
        const val PREFERENCES_NAME = "sync_status"
        const val KEY_LAST_ATTEMPT = "last_attempt_at"
        const val KEY_LAST_SUCCESS = "last_success_at"
        const val KEY_LAST_ERROR = "last_error"
        const val KEY_IS_RUNNING = "is_running"
    }
}

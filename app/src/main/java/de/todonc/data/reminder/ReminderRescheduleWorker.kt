package de.todonc.data.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import de.todonc.ToDoNCApp
import de.todonc.data.local.toDomain
import de.todonc.domain.model.Task

interface ReminderRescheduleDependencies {
    suspend fun activeTasksWithReminders(): List<Task>
    fun rescheduleAll(tasks: List<Task>)
}

private class AppReminderRescheduleDependencies(context: Context) : ReminderRescheduleDependencies {
    private val container = (context.applicationContext as ToDoNCApp).container

    override suspend fun activeTasksWithReminders(): List<Task> = container.database.taskDao().getAll()
        .map { it.toDomain() }
        .filter { it.reminder != null }

    override fun rescheduleAll(tasks: List<Task>) = container.reminderScheduler.rescheduleAll(tasks)
}

class ReminderRescheduleWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    internal var dependenciesOverride: ReminderRescheduleDependencies? = null

    override suspend fun doWork(): Result = try {
        val dependencies = dependenciesOverride ?: AppReminderRescheduleDependencies(applicationContext)
        dependencies.rescheduleAll(dependencies.activeTasksWithReminders())
        Result.success()
    } catch (_: Exception) {
        Result.retry()
    }
}

object ReminderRescheduleWork {
    const val WORK_NAME = "todonc-reminder-reschedule"

    fun enqueue(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ReminderRescheduleWorker>().build(),
        )
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action in SYSTEM_ACTIONS) ReminderRescheduleWork.enqueue(context)
    }

    companion object {
        val SYSTEM_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
        )
    }
}

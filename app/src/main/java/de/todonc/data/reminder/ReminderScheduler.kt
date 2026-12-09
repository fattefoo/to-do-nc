package de.todonc.data.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import android.Manifest
import android.content.pm.PackageManager
import de.todonc.MainActivity
import de.todonc.R
import de.todonc.domain.model.Due
import de.todonc.domain.model.Task
import java.time.ZoneId

interface TaskReminderScheduler {
    fun schedule(task: Task)
    fun cancel(taskUid: String)
}

class ReminderScheduler(
    context: Context,
    private val exactAlarmAllowed: () -> Boolean = {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
    },
    private val setAlarm: (AlarmManager, Boolean, Long, PendingIntent) -> Unit = { manager, exact, triggerAt, pendingIntent ->
        if (exact) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
        else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
    },
) : TaskReminderScheduler {
    private val appContext = context.applicationContext
    private val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val preferences = appContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    init {
        NotificationManagerCompat.from(appContext).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(appContext.getString(R.string.notification_channel_reminders))
                .setVibrationEnabled(true)
                .build(),
        )
    }

    override fun schedule(task: Task) {
        val triggerAt = ReminderPlanner.triggerAt(task) ?: run {
            cancel(task.uid)
            return
        }
        val dueText = task.due?.toDisplayText()
        val intent = Intent(appContext, ReminderReceiver::class.java).apply {
            action = ACTION_SHOW_REMINDER
            data = reminderUri(task.uid)
            putExtra(EXTRA_UID, task.uid)
            putExtra(EXTRA_TITLE, task.title)
            putExtra(EXTRA_NOTES, task.notes)
            putExtra(EXTRA_DUE, dueText)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            requestId(task.uid),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        try {
            setAlarm(alarmManager, exactAlarmAllowed(), triggerAt.toEpochMilli(), pendingIntent)
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt.toEpochMilli(), pendingIntent)
        }
        val uids = scheduledUids().toMutableSet().apply { add(task.uid) }
        preferences.edit().putStringSet(KEY_UIDS, uids).apply()
    }

    override fun cancel(taskUid: String) {
        val intent = Intent(appContext, ReminderReceiver::class.java).apply {
            action = ACTION_SHOW_REMINDER
            data = reminderUri(taskUid)
        }
        PendingIntent.getBroadcast(
            appContext,
            requestId(taskUid),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )?.let(alarmManager::cancel)
        val uids = scheduledUids().toMutableSet().apply { remove(taskUid) }
        preferences.edit().putStringSet(KEY_UIDS, uids).apply()
    }

    fun rescheduleAll(tasks: List<Task>) {
        val eligible = tasks.filter { ReminderPlanner.triggerAt(it) != null }
        val nextUids = eligible.mapTo(mutableSetOf(), Task::uid)
        (scheduledUids() - nextUids).forEach(::cancel)
        eligible.forEach(::schedule)
    }

    fun cancelAll() {
        scheduledUids().toList().forEach(::cancel)
        NotificationManagerCompat.from(appContext).cancelAll()
    }

    private fun scheduledUids(): Set<String> = preferences.getStringSet(KEY_UIDS, emptySet()).orEmpty()

    companion object {
        const val CHANNEL_ID = "reminders"
        const val ACTION_SHOW_REMINDER = "de.todonc.action.SHOW_REMINDER"
        const val EXTRA_UID = "taskUid"
        const val EXTRA_TITLE = "taskTitle"
        const val EXTRA_NOTES = "taskNotes"
        const val EXTRA_DUE = "taskDue"
        private const val PREFERENCES = "reminder_schedule"
        private const val KEY_UIDS = "scheduled_uids"

        fun hasNotificationPermission(context: Context): Boolean =
            Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

        fun canScheduleExactAlarms(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()

        internal fun reminderUri(uid: String): Uri = Uri.parse("todonc://reminder/${Uri.encode(uid)}")
        internal fun requestId(uid: String): Int = uid.hashCode()

        private fun Due.toDisplayText(): String = when (this) {
            is Due.AllDay -> date.toString()
            is Due.AtTime -> dateTime.atZone(zoneId?.let(ZoneId::of) ?: ZoneId.systemDefault()).toString()
        }
    }
}

class ReminderReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!ReminderScheduler.hasNotificationPermission(context)) return
        val uid = intent.getStringExtra(ReminderScheduler.EXTRA_UID) ?: return
        val title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE).orEmpty().ifBlank { context.getString(R.string.notification_fallback_task) }
        val notes = intent.getStringExtra(ReminderScheduler.EXTRA_NOTES)?.trim()?.takeIf(String::isNotEmpty)?.take(180)
        val due = intent.getStringExtra(ReminderScheduler.EXTRA_DUE)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(ReminderScheduler.EXTRA_UID, uid)
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            ReminderScheduler.requestId(uid),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val text = listOfNotNull(notes, due?.let { context.getString(R.string.notification_due, it) }).joinToString(" · ").ifBlank { context.getString(R.string.notification_due_now) }
        val notification = androidx.core.app.NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setPriority(androidx.core.app.NotificationCompat.PRIORITY_DEFAULT)
            .build()
        NotificationManagerCompat.from(context).notify(ReminderScheduler.requestId(uid), notification)
    }
}

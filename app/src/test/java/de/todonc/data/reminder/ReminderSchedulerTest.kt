package de.todonc.data.reminder

import android.app.AlarmManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.todonc.domain.model.Reminder
import de.todonc.domain.model.Task
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class ReminderSchedulerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    @Before
    fun clearAlarms() {
        shadowOf(alarmManager).scheduledAlarms.forEach { it.operation?.let(alarmManager::cancel) }
        context.getSharedPreferences("reminder_schedule", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun schedulesExactAlarmWhenAllowedAndInexactFallbackOtherwise() {
        var exactSelected: Boolean? = null
        val defaultSetter: (AlarmManager, Boolean, Long, android.app.PendingIntent) -> Unit = { manager, exact, triggerAt, pendingIntent ->
            exactSelected = exact
            if (exact) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
            else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
        }
        ReminderScheduler(context, { true }, defaultSetter).schedule(task("exact"))
        val exact = shadowOf(alarmManager).scheduledAlarms.single()
        assertEquals(AlarmManager.RTC_WAKEUP, exact.type)
        assertTrue(exact.isAllowWhileIdle)
        assertEquals(0L, exact.windowLengthMs)
        assertEquals(true, exactSelected)

        shadowOf(alarmManager).scheduledAlarms.forEach { it.operation?.let(alarmManager::cancel) }
        ReminderScheduler(context, { false }, defaultSetter).schedule(task("inexact"))
        val inexact = shadowOf(alarmManager).scheduledAlarms.single()
        assertEquals(AlarmManager.RTC_WAKEUP, inexact.type)
        assertTrue(inexact.isAllowWhileIdle)
        assertEquals(false, exactSelected)
    }

    @Test
    fun cancelRemovesThePendingAlarm() {
        val scheduler = ReminderScheduler(context, exactAlarmAllowed = { true })
        scheduler.schedule(task("cancel-me"))
        assertEquals(1, shadowOf(alarmManager).scheduledAlarms.size)

        scheduler.cancel("cancel-me")

        assertTrue(shadowOf(alarmManager).scheduledAlarms.isEmpty())
    }

    private fun task(uid: String) = Task(
        uid = uid,
        listId = "list",
        title = "Reminder",
        reminder = Reminder.Absolute(Instant.now().plusSeconds(3600)),
    )
}

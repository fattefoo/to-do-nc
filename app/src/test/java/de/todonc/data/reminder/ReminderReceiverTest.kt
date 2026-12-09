package de.todonc.data.reminder

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class ReminderReceiverTest {
    @Test
    fun postsNotificationWithTaskTitleAndDueText() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ReminderScheduler(context)
        val intent = Intent(ReminderScheduler.ACTION_SHOW_REMINDER)
            .putExtra(ReminderScheduler.EXTRA_UID, "notification-task")
            .putExtra(ReminderScheduler.EXTRA_TITLE, "Milch kaufen")
            .putExtra(ReminderScheduler.EXTRA_NOTES, "Hafermilch")
            .putExtra(ReminderScheduler.EXTRA_DUE, "2030-03-05")

        ReminderReceiver().onReceive(context, intent)

        val notification = shadowOf(context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager)
            .getAllNotifications().single()
        assertNotNull(notification)
        assertEquals("Milch kaufen", notification.extras.getString(android.app.Notification.EXTRA_TITLE))
        assertEquals("Hafermilch · Due: 2030-03-05", notification.extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString())
        assertNotNull(notification.contentIntent)
    }
}

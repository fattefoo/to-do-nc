package de.todonc.data.reminder

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BootReceiverTest {
    @Test
    fun systemTimeAndBootActionsEnqueueRescheduleWorkOnly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().build())
        val receiver = BootReceiver()

        receiver.onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        receiver.onReceive(context, Intent(Intent.ACTION_TIMEZONE_CHANGED))
        receiver.onReceive(context, Intent(Intent.ACTION_TIME_CHANGED))
        receiver.onReceive(context, Intent("third.party.action"))

        val work = WorkManager.getInstance(context).getWorkInfosForUniqueWork(ReminderRescheduleWork.WORK_NAME).get()
        assertTrue(work.isNotEmpty())
        assertTrue(work.any { ReminderRescheduleWorker::class.java.name in it.tags })
        assertFalse(work.any { it.state == androidx.work.WorkInfo.State.FAILED })
    }
}

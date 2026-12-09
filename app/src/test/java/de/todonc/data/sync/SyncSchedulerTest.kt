package de.todonc.data.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.testing.WorkManagerTestInitHelper
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SyncSchedulerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun initializeWorkManager() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().build())
    }

    @Test
    fun schedulesUniqueQuarterHourlyConnectedWorker() {
        val periodic = SyncScheduler.createPeriodicRequest()
        assertEquals(TimeUnit.MINUTES.toMillis(15), periodic.workSpec.intervalDuration)
        assertEquals(NetworkType.CONNECTED, periodic.workSpec.constraints.requiredNetworkType)

        SyncScheduler.schedulePeriodic(context)
        val work = androidx.work.WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(SyncScheduler.PERIODIC_WORK_NAME).get()

        assertEquals(1, work.size)
        assertNotNull(work.single().id)
    }

    @Test
    fun oneTimeRequestAlsoRequiresConnectedNetwork() {
        assertEquals(NetworkType.CONNECTED, SyncScheduler.createOneTimeRequest().workSpec.constraints.requiredNetworkType)
        SyncScheduler.enqueueOneTime(context)
        val work = androidx.work.WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(SyncScheduler.ONE_TIME_WORK_NAME).get()
        assertEquals(1, work.size)
        assertNotNull(work.single().id)
    }
}

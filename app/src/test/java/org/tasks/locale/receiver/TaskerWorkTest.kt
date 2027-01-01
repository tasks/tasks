package org.tasks.locale.receiver

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker.Result
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.hilt.internal.GeneratedComponent
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.stub
import org.mockito.kotlin.verifyBlocking
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.tasks.Notifier
import org.tasks.data.dao.CaldavDao
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar
import org.tasks.filters.CaldavFilter
import org.tasks.filters.Filter
import org.tasks.filters.FilterPreferenceCodec
import org.tasks.filters.MyTasksFilter
import org.tasks.injection.UpgradeStateEntryPoint
import org.tasks.locale.bundle.ListNotificationBundle
import org.tasks.preferences.DefaultFilterProvider
import org.tasks.service.UpgradeState

@RunWith(RobolectricTestRunner::class)
@Config(application = TaskerWorkTest.TestApplication::class)
class TaskerWorkTest {
    private val caldavDao: CaldavDao = mock()
    private val notifier: Notifier = mock()
    private val codec = FilterPreferenceCodec(mock(), mock(), caldavDao, mock())

    private val account = CaldavAccount(uuid = "account")
    private val errands = CaldavCalendar(uuid = "errands", name = "Errands", account = "account")

    @Before
    fun setUp() {
        caldavDao.stub {
            onBlocking { getAccountByUuid("account") } doReturn account
        }
    }

    @Test
    fun notifyAboutSavedList() {
        caldavDao.stub {
            onBlocking { getCalendarByUuid("errands") } doReturn errands
        }

        assertEquals(Result.success(), fire(CaldavFilter(errands, account)))

        assertEquals("Errands", notifiedFilter().title)
    }

    @Test
    fun ignoreDeletedList() {
        assertEquals(Result.success(), fire(CaldavFilter(errands, account)))

        verifyBlocking(notifier, never()) { triggerFilterNotification(any()) }
    }

    @Test
    fun notifyAboutMyTasksWhenItWasSaved() {
        assertEquals(Result.success(), fire(MyTasksFilter("My Tasks")))

        assertEquals(MyTasksFilter::class, notifiedFilter()::class)
    }

    private fun fire(filter: Filter): Result {
        val bundle = ListNotificationBundle.generateBundle(codec.encode(filter))
        @Suppress("DEPRECATION")
        val data = workDataOf(*bundle.keySet().map { it to bundle.get(it) }.toTypedArray())
        val workerParams = mock<WorkerParameters> {
            on { inputData } doReturn data
        }
        return TaskerWork(
            context = ApplicationProvider.getApplicationContext(),
            workerParams = workerParams,
            firebase = mock(),
            notifier = notifier,
            defaultFilterProvider = DefaultFilterProvider(mock(), caldavDao, codec),
            taskerTaskCreator = mock(),
        ).doWork()
    }

    private fun notifiedFilter(): Filter {
        val captor = argumentCaptor<Filter>()
        verifyBlocking(notifier) { triggerFilterNotification(captor.capture()) }
        return captor.firstValue
    }

    class TestApplication : Application(), GeneratedComponent, UpgradeStateEntryPoint {
        override val upgradeState = UpgradeState().apply { ready() }
    }
}

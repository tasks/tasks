package com.todoroo.astrid.activity

import android.app.PendingIntent
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.tasks.data.entity.Task
import org.tasks.filters.FilterImpl
import org.tasks.filters.MyTasksFilter
import org.tasks.preferences.DefaultFilterProvider

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainIntentsTest {
    private val intents = MainIntents(mock(), mock(), mock())

    @Test
    fun openingATaskConsumesIt() = runTest {
        val task = Task(id = 42L)
        val intent = Intent().putExtra(MainActivity.OPEN_TASK, task)

        assertEquals(42L, intents.request(intent)?.task?.id)
        assertNull(intents.request(intent))
    }

    @Test
    fun aRelaunchFromRecentsOpensNoTask() = runTest {
        val intent = Intent()
            .putExtra(MainActivity.OPEN_TASK, Task(id = 42L))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)

        assertNull(intents.request(intent))
    }

    @Test
    fun addAccountIsConsumed() {
        val intent = Intent().putExtra(MainActivity.OPEN_ADD_ACCOUNT, true)

        assertEquals(true, intents.request(intent)?.addAccount)
        assertNull(intents.request(intent))
    }

    @Test
    fun aShortcutToADeletedListIsReportedOnce() = runTest {
        val provider = mock<DefaultFilterProvider> {
            onBlocking { getFilterOrNull("deleted") } doReturn null
            onBlocking { getFilterFromPreference("deleted") } doReturn MyTasksFilter.create()
        }
        val intents = MainIntents(provider, mock(), mock())
        val intent = Intent().putExtra(MainActivity.LOAD_FILTER, "deleted")
        var notFound = 0

        val request = intents.request(intent)!!

        assertNull(intents.filter(request) { notFound++ })
        assertEquals(1, notFound)
        assertNull(intents.request(intent))
    }

    @Test
    fun untrustedTaskAndFilterAreDropped() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val intent = Intent()
            .putExtra(MainActivity.OPEN_TASK, Task(id = 42L))
            .putExtra(MainActivity.OPEN_FILTER, FilterImpl(sql = "SELECT 1"))

        intent.removeUntrustedExtras(context)

        assertFalse(intent.hasExtra(MainActivity.OPEN_TASK))
        assertFalse(intent.hasExtra(MainActivity.OPEN_FILTER))
    }

    @Test
    fun markedTaskAndFilterAreKept() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val intent = MainActivity.intent(context)
            .putExtra(MainActivity.OPEN_TASK, Task(id = 42L))
            .putExtra(MainActivity.OPEN_FILTER, FilterImpl(sql = "SELECT 1"))

        intent.removeUntrustedExtras(context)

        assertTrue(intent.hasExtra(MainActivity.OPEN_TASK))
        assertTrue(intent.hasExtra(MainActivity.OPEN_FILTER))
    }

    @Test
    fun untrustedEditorTaskIsDropped() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val intent = Intent().putExtra("extra_task", Task(id = 42L))

        intent.removeUntrustedExtras(context)

        assertFalse(intent.hasExtra("extra_task"))
    }

    @Test
    fun otherTasksPendingIntentIsNotATrustedToken() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val other = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_MUTABLE,
        )
        val intent = Intent()
            .putExtra("caller_token", other)
            .putExtra(MainActivity.OPEN_TASK, Task(id = 42L))

        intent.removeUntrustedExtras(context)

        assertFalse(intent.hasExtra(MainActivity.OPEN_TASK))
    }

    @Test
    fun untrustedImportIsDropped() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val intent = Intent().putExtra("import_uri", "content://evil/backup.json")

        intent.removeUntrustedExtras(context)

        assertFalse(intent.hasExtra("import_uri"))
    }

    @Test
    fun untrustedShortcutExtrasAreKept() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val intent = Intent()
            .putExtra(MainActivity.LOAD_FILTER, "1:2")
            .putExtra(MainActivity.CREATE_TASK, "0")

        intent.removeUntrustedExtras(context)

        assertTrue(intent.hasExtra(MainActivity.LOAD_FILTER))
        assertTrue(intent.hasExtra(MainActivity.CREATE_TASK))
    }

    @Test
    fun untrustedCreateSourceIsDropped() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val intent = Intent()
            .putExtra(MainActivity.CREATE_TASK, "0")
            .putExtra(MainActivity.CREATE_SOURCE, "anything")

        intent.removeUntrustedExtras(context)

        assertTrue(intent.hasExtra(MainActivity.CREATE_TASK))
        assertFalse(intent.hasExtra(MainActivity.CREATE_SOURCE))
    }

    @Test
    fun untrustedLoadFilterMustBeAString() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val intent = Intent().putExtra(MainActivity.LOAD_FILTER, 1)

        intent.removeUntrustedExtras(context)

        assertFalse(intent.hasExtra(MainActivity.LOAD_FILTER))
    }

    @Test
    fun openSettingsIsConsumed() {
        val intent = Intent().putExtra(MainActivity.OPEN_SETTINGS, true)

        assertEquals(true, intents.request(intent)?.openSettings)
        assertNull(intents.request(intent))
    }

    @Test
    fun creatingATaskLeavesAnOpenTaskForLater() {
        val intent = Intent()
            .putExtra(MainActivity.CREATE_TASK, 0L)
            .putExtra(MainActivity.OPEN_TASK, Task(id = 42L))

        val request = intents.request(intent)!!

        assertTrue(request.createTask)
        assertNull(request.task)
        assertTrue(intent.hasExtra(MainActivity.OPEN_TASK))
    }

    @Test
    fun anIntentWithNothingToLaunchMakesNoRequest() {
        assertNull(intents.request(Intent().putExtra("unrelated", true)))
    }
}

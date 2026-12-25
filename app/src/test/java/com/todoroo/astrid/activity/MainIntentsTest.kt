package com.todoroo.astrid.activity

import android.content.Intent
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

        assertEquals(42L, intents.task(intent, null)?.id)
        assertNull(intents.task(intent, null))
    }

    @Test
    fun aRelaunchFromRecentsOpensNoTask() = runTest {
        val intent = Intent()
            .putExtra(MainActivity.OPEN_TASK, Task(id = 42L))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)

        assertNull(intents.task(intent, null))
    }

    @Test
    fun addAccountIsConsumed() {
        val intent = Intent().putExtra(MainActivity.OPEN_ADD_ACCOUNT, true)

        assertTrue(intents.addAccount(intent))
        assertFalse(intents.addAccount(intent))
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

        assertNull(intents.filter(intent) { notFound++ })
        assertNull(intents.filter(intent) { notFound++ })
        assertEquals(1, notFound)
    }
}

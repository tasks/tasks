package com.todoroo.astrid.activity

import android.content.Intent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.tasks.data.entity.Task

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
}

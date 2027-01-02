package com.todoroo.astrid.activity

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.tasks.MainDispatcherRule
import org.tasks.TaskRequests
import org.tasks.data.entity.Task

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LaunchViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val intents = MainIntents(mock(), mock(), mock())
    private val savedState = SavedStateHandle()

    @Test
    fun aRequestWaitsForStart() = runBlocking {
        val requests = TaskRequests()
        val viewModel = LaunchViewModel(savedState, intents, requests)

        viewModel.request(LaunchRequest(openSettings = true))

        assertNull(withTimeoutOrNull(100) { requests.launchRequests.first() })
        viewModel.start()
        assertTrue(requests.launchRequests.first().openSettings)
    }

    @Test
    fun aShortcutToADeletedListIsReportedAndLaunchesNothing() = runBlocking {
        val requests = TaskRequests()
        val viewModel = LaunchViewModel(savedState, intents, requests)
        viewModel.start()

        viewModel.request(LaunchRequest(filterPreference = "deleted"))

        assertEquals(Unit, withTimeoutOrNull(100) { viewModel.filterNotFound.first() })
        assertNull(withTimeoutOrNull(100) { requests.launchRequests.first() })
    }

    @Test
    fun aNewerRequestReplacesAnOlderOne() = runBlocking {
        val requests = TaskRequests()
        val viewModel = LaunchViewModel(savedState, intents, requests)
        viewModel.start()

        viewModel.request(LaunchRequest(openSettings = true))
        viewModel.request(LaunchRequest(task = Task(id = 42L)))

        val launch = requests.launchRequests.first()
        assertEquals(42L, launch.task?.taskId)
    }

    @Test
    fun aNewerRequestThatLaunchesNothingCancelsTheOlderOne() = runBlocking {
        val requests = TaskRequests()
        val viewModel = LaunchViewModel(savedState, intents, requests)
        viewModel.start()

        viewModel.request(LaunchRequest(openSettings = true))
        viewModel.request(LaunchRequest(filterPreference = "deleted"))

        assertNull(withTimeoutOrNull(100) { requests.launchRequests.first() })
    }

    @Test
    fun anUnhandledRequestIsLaunchedAgainAfterRestore() = runBlocking {
        LaunchViewModel(savedState, intents, TaskRequests()).apply {
            start()
            request(LaunchRequest(openSettings = true))
        }
        val restored = TaskRequests()

        LaunchViewModel(savedState, intents, restored).start()

        assertTrue(restored.launchRequests.first().openSettings)
    }

    @Test
    fun aHandledRequestIsNotLaunchedAgainAfterRestore() = runBlocking {
        val requests = TaskRequests()
        LaunchViewModel(savedState, intents, requests).apply {
            start()
            request(LaunchRequest(openSettings = true))
        }
        requests.consume(requests.launchRequests.first())
        val restored = TaskRequests()

        LaunchViewModel(savedState, intents, restored).start()

        assertNull(withTimeoutOrNull(100) { restored.launchRequests.first() })
    }
}

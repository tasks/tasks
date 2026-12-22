package org.tasks

import android.app.Activity
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock

class ForegroundActivityTest {
    private val main = mock<Activity>()
    private val billing = mock<Activity>()
    private val foreground = ForegroundActivity(hostsSignIn = { it === main })

    @Test
    fun theResumedHostIsUsed() = runTest {
        foreground.onActivityResumed(main)

        assertSame(main, foreground.awaitResumed())
    }

    @Test
    fun anotherActivityPausingLeavesTheResumedHostAvailable() = runTest {
        foreground.onActivityResumed(main)
        foreground.onActivityResumed(billing)
        foreground.onActivityPaused(billing)

        assertSame(main, foreground.awaitResumed())
    }

    @Test
    fun aFinishingHostIsNeverUsed() = runTest {
        val finishing = mock<Activity> { on { isFinishing } doReturn true }
        val foreground = ForegroundActivity(hostsSignIn = { true })
        foreground.onActivityResumed(finishing)

        assertNull(withTimeoutOrNull(1_000) { foreground.awaitResumed() })
    }

    @Test
    fun anActivityOnTopOfTheHostIsNeverUsed() = runTest {
        foreground.onActivityResumed(main)
        foreground.onActivityPaused(main)
        foreground.onActivityResumed(billing)

        assertNull(withTimeoutOrNull(1_000) { foreground.awaitResumed() })
    }

    @Test
    fun waitsForTheHostToResume() = runTest {
        foreground.onActivityResumed(billing)
        val activity = async { foreground.awaitResumed() }
        runCurrent()
        assertFalse(activity.isCompleted)

        foreground.onActivityPaused(billing)
        foreground.onActivityResumed(main)

        assertSame(main, activity.await())
    }
}

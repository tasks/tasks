package org.tasks.sync.microsoft

import com.microsoft.identity.common.java.AuthenticationConstants.LocalBroadcasterAliases.CANCEL_AUTHORIZATION_REQUEST
import com.microsoft.identity.common.java.util.ported.LocalBroadcaster
import com.microsoft.identity.common.java.util.ported.PropertyBag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds

class MsalInteractiveCancelTest {
    private val received = CountDownLatch(1)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val interactiveCancel = InteractiveCancel(scope, poll = 10.milliseconds)

    @After
    fun tearDown() {
        scope.cancel()
        LocalBroadcaster.INSTANCE.unregisterCallback(CANCEL_AUTHORIZATION_REQUEST)
    }

    private fun openPrompt() = LocalBroadcaster.INSTANCE.registerCallback(
        CANCEL_AUTHORIZATION_REQUEST,
        object : LocalBroadcaster.IReceiverCallback {
            override fun onReceive(propertyBag: PropertyBag) = received.countDown()
        },
    )

    @Test
    fun cancellingTellsTheOpenMsalPromptToClose() = runBlocking {
        openPrompt()

        cancelInteractiveRequest(Job())

        assertTrue(received.await(5, TimeUnit.SECONDS))
    }

    @Test
    fun cancellingBeforeThePromptOpensClosesItOnceItOpens() = runBlocking {
        val cancel = async(Dispatchers.IO) { cancelInteractiveRequest(Job(), poll = 10.milliseconds) }
        delay(100)
        openPrompt()
        cancel.await()

        assertTrue(received.await(5, TimeUnit.SECONDS))
    }

    @Test
    fun aRequestThatFinishedIsNotCancelledLater() = runBlocking {
        val finished = Job()
        val cancel = async(Dispatchers.IO) { cancelInteractiveRequest(finished, poll = 10.milliseconds) }
        delay(100)
        finished.complete()
        cancel.await()
        openPrompt()

        assertFalse(received.await(200, TimeUnit.MILLISECONDS))
    }

    @Test
    fun givingUpLeavesALaterPromptAlone() = runBlocking {
        cancelInteractiveRequest(Job(), timeout = 50.milliseconds, poll = 10.milliseconds)
        openPrompt()

        assertFalse(received.await(200, TimeUnit.MILLISECONDS))
    }

    @Test
    fun aCancelledRequestsPromptIsClosedWhenItOpens() = runBlocking {
        interactiveCancel.cancel(Job())
        delay(100)
        openPrompt()

        assertTrue(received.await(5, TimeUnit.SECONDS))
    }

    @Test
    fun aNewSignInStopsTheLeftoverCancelFromClosingItsPrompt() = runBlocking {
        interactiveCancel.cancel(Job())
        delay(100)
        interactiveCancel.supersede()
        openPrompt()

        assertFalse(received.await(200, TimeUnit.MILLISECONDS))
    }
}

package org.tasks.sync.microsoft

import android.app.Activity
import com.microsoft.identity.client.exception.MsalClientException
import com.microsoft.identity.client.exception.MsalUserCancelException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verifyBlocking
import org.mockito.kotlin.wheneverBlocking
import org.tasks.analytics.Analytics
import org.tasks.auth.ProviderSignInException

class MsalPlatformSignInTest {
    private val events = mutableListOf<String>()
    private val activity = mock<Activity>()
    private val analytics = mock<Analytics>()
    private val signedIn = MsalSignIn("alice@example.com", "1234")

    private val msal = mock<MsalClient>().also { msal ->
        wheneverBlocking { msal.addAccount(any(), any()) } doSuspendableAnswer {
            events += "account added"
        }
    }

    private fun tokenResult(result: () -> MsalSignIn?) {
        wheneverBlocking { msal.acquireToken(any(), anyOrNull()) } doSuspendableAnswer {
            events += "token requested"
            result()
        }
    }

    private fun signIn(activity: Activity? = this.activity) = runBlocking {
        runCatching {
            MsalPlatformSignIn(msal, { activity }, analytics)
                .signIn("alice@example.com") { events += "onAuthorized" }
        }.exceptionOrNull()
    }

    @Test
    fun theSessionIsToldAfterTheTokenAndBeforeTheAccountIsAdded() {
        tokenResult { signedIn }

        assertEquals(null, signIn())
        assertEquals(listOf("token requested", "onAuthorized", "account added"), events)
        verifyBlocking(msal) { addAccount(signedIn, analytics) }
    }

    @Test
    fun theSignInAsksForTheHintedAccount() {
        tokenResult { signedIn }

        signIn()

        verifyBlocking(msal) { acquireToken(activity, "alice@example.com") }
    }

    @Test
    fun cancellingThePromptCancelsTheSignInWithoutTellingTheSession() {
        tokenResult { null }

        assertTrue(signIn() is CancellationException)
        assertEquals(listOf("token requested"), events)
    }

    @Test
    fun aPromptCancelledThroughOnErrorCancelsTheSignIn() {
        tokenResult { throw MsalUserCancelException() }

        assertTrue(signIn() is CancellationException)
        assertEquals(listOf("token requested"), events)
    }

    @Test
    fun aFailedPromptDoesNotTellTheSession() {
        val failure = IllegalStateException("boom")
        tokenResult { throw failure }

        assertEquals(failure, signIn())
        assertEquals(listOf("token requested"), events)
    }

    @Test
    fun noForegroundActivityFailsBeforePrompting() {
        val e = signIn(activity = null)

        assertTrue(e is IllegalStateException)
        assertEquals(emptyList<String>(), events)
        verifyBlocking(msal, never()) { acquireToken(any(), anyOrNull()) }
    }

    @Test
    fun anMsalFailureIsReportedByItsErrorCode() {
        val failure = MsalClientException(MsalClientException.IO_ERROR, "offline")
        tokenResult { throw failure }

        val e = signIn() as ProviderSignInException

        assertEquals(MsalClientException.IO_ERROR, e.report)
        assertEquals("offline", e.message)
        assertSame(failure, e.cause)
    }
}

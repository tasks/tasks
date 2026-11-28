package org.tasks.auth

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.wheneverBlocking
import org.tasks.analytics.Analytics
import org.tasks.data.dao.CaldavDao
import org.tasks.gtasks.GoogleAccountManager
import org.tasks.gtasks.GoogleAccountPicker
import org.tasks.ui.DisplayableException
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.cannot_access_account

class DeviceGoogleTasksSignInTest {
    private object StopAfterPick : RuntimeException()

    private val events = mutableListOf<String>()

    private val picker: GoogleAccountPicker = mock<GoogleAccountPicker>().also { picker ->
        wheneverBlocking { picker.pick(anyOrNull(), any(), any()) } doSuspendableAnswer {
            events += "account chosen"
            it.getArgument<() -> Unit>(2).invoke()
            events += "authorized with google"
            throw StopAfterPick
        }
    }

    @Test
    fun theLegacyProgressDialogCoversTheTokenRequest() = runTest {
        signIn(authorizedOnAccountChosen = true)

        assertEquals(listOf("account chosen", "onAuthorized", "authorized with google"), events)
    }

    @Test
    fun theSharedSessionIsNotToldUntilGoogleHasAuthorized() = runTest {
        signIn(authorizedOnAccountChosen = false)

        assertEquals(listOf("account chosen", "authorized with google"), events)
    }

    @Test
    fun aMissingAccountIsShownAsCannotAccessAccount() = runTest {
        val signIn = CannotAccessAccountSignIn { _, _ ->
            throw GoogleAccountManager.AccountNotFoundException("user@example.com")
        }

        val e = runCatching { signIn.signIn(null) {} }.exceptionOrNull()

        assertEquals(Res.string.cannot_access_account, (e as DisplayableException).resource)
    }

    @Test
    fun otherFailuresPassThrough() = runTest {
        val failure = IllegalStateException("boom")
        val signIn = CannotAccessAccountSignIn { _, _ -> throw failure }

        val e = runCatching { signIn.signIn(null) {} }.exceptionOrNull()

        assertEquals(failure, e)
    }

    private suspend fun signIn(authorizedOnAccountChosen: Boolean) {
        val signIn = DeviceGoogleTasksSignIn(
            googleAccountPicker = picker,
            caldavDao = mock<CaldavDao>(),
            analytics = mock<Analytics>(),
            authorizedOnAccountChosen = authorizedOnAccountChosen,
        )
        runCatching { signIn.signIn(null) { events += "onAuthorized" } }
            .exceptionOrNull()
            .let { assertEquals(StopAfterPick, it) }
    }
}

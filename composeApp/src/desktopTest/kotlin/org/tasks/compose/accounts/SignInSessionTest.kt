package org.tasks.compose.accounts

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.tasks.auth.OAuthProvider
import org.tasks.auth.RedirectSupersededException
import org.tasks.auth.SignInHandler
import org.tasks.billing.PurchaseState

@OptIn(ExperimentalCoroutinesApi::class)
class SignInSessionTest {

    @Test
    fun aSignInThatSucceedsFinishesAsCreated() = runTest {
        val session = session {}

        session.signIn(Platform.TASKS_ORG, OAuthProvider.GOOGLE)

        assertEquals(SignInState.Finished(SignInOutcome.CREATED), session.state.value)
    }

    @Test
    fun dismissingTheBrowserFinishesAsCancelled() = runTest {
        val session = session { throw CancellationException("Sign in cancelled") }

        session.signIn(Platform.TASKS_ORG, OAuthProvider.GOOGLE)

        assertEquals(SignInState.Finished(SignInOutcome.CANCELLED), session.state.value)
    }

    @Test
    fun aSupersededSignInFinishesAsSuperseded() = runTest {
        val session = session { throw RedirectSupersededException() }

        session.signIn(Platform.TASKS_ORG, OAuthProvider.GOOGLE)

        assertEquals(SignInState.Finished(SignInOutcome.SUPERSEDED), session.state.value)
    }

    @Test
    fun choosingAnotherProviderAbandonsTheSignInStillWaitingOnTheBrowser() = runTest {
        val abandoned = mutableListOf<Boolean>()
        var first = true
        val session = session {
            if (first) {
                first = false
                try {
                    awaitCancellation()
                } finally {
                    abandoned += true
                }
            }
        }

        session.signIn(Platform.MICROSOFT)
        session.signIn(Platform.GOOGLE_TASKS)

        assertEquals(listOf(true), abandoned)
        assertEquals(SignInState.Finished(SignInOutcome.CREATED), session.state.value)
    }

    @Test
    fun leavingTheScreenCancelsTheSignInWaitingOnTheBrowser() = runTest {
        val session = session { awaitCancellation() }
        session.signIn(Platform.MICROSOFT)
        session.claim(session.attempts.value, listOf("list", "add_account"))

        session.onBackStackChanged(listOf("list"))

        assertEquals(SignInState.Idle, session.state.value)
    }

    @Test
    fun leavingTheScreenClearsItsError() = runTest {
        val session = session { throw IllegalStateException("boom") }
        session.signIn(Platform.MICROSOFT)
        session.claim(session.attempts.value, listOf("list", "add_account"))

        session.onBackStackChanged(listOf("list"))

        assertEquals(SignInState.Idle, session.state.value)
    }

    @Test
    fun openingAScreenOnTopKeepsTheSignIn() = runTest {
        val session = session { awaitCancellation() }
        session.signIn(Platform.MICROSOFT)
        session.claim(session.attempts.value, listOf("list", "add_account"))

        session.onBackStackChanged(listOf("list", "add_account", "pricing"))

        assertEquals(SignInState.Loading, session.state.value)
    }

    @Test
    fun leavingTheScreenAbandonsTheSignInWhenAnEqualScreenIsBelow() = runTest {
        val session = session { awaitCancellation() }
        session.signIn(Platform.GOOGLE_TASKS)
        session.claim(session.attempts.value, listOf("list", "pricing", "settings", "pricing"))

        session.onBackStackChanged(listOf("list", "pricing", "settings"))

        assertEquals(SignInState.Idle, session.state.value)
    }

    @Test
    fun aNewSignInBelongsToNoScreenUntilClaimed() = runTest {
        val session = session { awaitCancellation() }
        session.signIn(Platform.MICROSOFT)
        session.claim(session.attempts.value, listOf("list", "add_account"))

        session.signIn(Platform.TASKS_ORG, OAuthProvider.GOOGLE)
        session.onBackStackChanged(listOf("list"))

        assertEquals(SignInState.Loading, session.state.value)
    }

    @Test
    fun aClaimForAReplacedSignInIsIgnored() = runTest {
        val session = session { awaitCancellation() }
        session.signIn(Platform.MICROSOFT)
        val first = session.attempts.value
        session.signIn(Platform.TASKS_ORG, OAuthProvider.GOOGLE)

        session.claim(first, listOf("list", "add_account"))
        session.onBackStackChanged(listOf("list"))

        assertEquals(SignInState.Loading, session.state.value)
    }

    @Test
    fun theFirstClaimOwnsTheSignIn() = runTest {
        val session = session { awaitCancellation() }
        session.signIn(Platform.MICROSOFT)

        session.claim(session.attempts.value, listOf("list", "add_account"))
        session.claim(session.attempts.value, listOf("list", "add_account", "settings"))
        session.onBackStackChanged(listOf("list", "add_account"))

        assertEquals(SignInState.Loading, session.state.value)
    }

    @Test
    fun aSignInFromOutsideTheScreensCannotBeClaimed() = runTest {
        val session = session { awaitCancellation() }
        session.signIn(Platform.TASKS_ORG, OAuthProvider.GOOGLE, owned = false)

        session.claim(session.attempts.value, listOf("list", "task_edit"))
        session.onBackStackChanged(listOf("list"))

        assertEquals(SignInState.Loading, session.state.value)
    }

    @Test
    fun theSourceFollowsTheSignInThatReplacedIt() = runTest {
        val session = session { awaitCancellation() }
        session.signIn(Platform.MICROSOFT, source = "add_account")

        session.signIn(Platform.TASKS_ORG, OAuthProvider.GOOGLE, source = "sign_in_again")

        assertEquals("sign_in_again", session.source.value)
        assertEquals(Platform.TASKS_ORG, session.platform)
    }

    private fun TestScope.session(signIn: suspend () -> Unit) = SignInSession(
        scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)),
        signInHandler = object : SignInHandler {
            override suspend fun signIn(
                platform: Platform,
                provider: OAuthProvider?,
                loginHint: String?,
                onAuthorized: () -> Unit,
            ) = signIn()
        },
        purchaseState = object : PurchaseState {
            override val hasTasksAccount = false
            override val hasPro = false
            override val hasTasksSubscription = false
        },
    )
}

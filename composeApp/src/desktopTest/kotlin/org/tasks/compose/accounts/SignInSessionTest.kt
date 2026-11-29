package org.tasks.compose.accounts

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.auth.OAuthProvider
import org.tasks.auth.PaymentRequiredException
import org.tasks.auth.RedirectSupersededException
import org.tasks.auth.SignInHandler
import org.tasks.auth.WrongAccountException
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
    fun aPurchaseResumesTheSignInThatNeededPayment() = runTest {
        val resumed = mutableListOf<String>()
        val session = session { throw PaymentRequiredException(resume = { resumed += "setup" }) }
        session.signIn(Platform.TASKS_ORG, OAuthProvider.GOOGLE)
        session.awaitPurchase()

        assertTrue(session.resumeAfterPurchase())

        assertEquals(listOf("setup"), resumed)
        assertEquals(SignInState.Finished(SignInOutcome.CREATED), session.state.value)
    }

    @Test
    fun aResumeRunsTheFollowUpOnceTheAccountExists() = runTest {
        val steps = mutableListOf<String>()
        val session = session { throw PaymentRequiredException(resume = { steps += "setup" }) }
        session.signIn(Platform.TASKS_ORG, afterSignIn = { steps += "sync" })
        session.awaitPurchase()

        session.resumeAfterPurchase()

        assertEquals(listOf("setup", "sync"), steps)
    }

    @Test
    fun aPaymentRequiredWithoutAResumeSignsInAgainAfterPurchase() = runTest {
        var signIns = 0
        val session = session { if (signIns++ == 0) throw PaymentRequiredException() }
        session.signIn(Platform.TASKS_ORG, OAuthProvider.GOOGLE)
        session.awaitPurchase()

        session.resumeAfterPurchase()

        assertEquals(2, signIns)
        assertEquals(SignInState.Finished(SignInOutcome.CREATED), session.state.value)
    }

    @Test
    fun nothingResumesUntilThePaywallIsShown() = runTest {
        var resumes = 0
        val session = session { throw PaymentRequiredException(resume = { resumes++ }) }
        session.signIn(Platform.TASKS_ORG, OAuthProvider.GOOGLE)

        assertFalse(session.resumeAfterPurchase())
        assertEquals(0, resumes)
    }

    @Test
    fun aPurchaseIsOnlyResumedOnce() = runTest {
        var resumes = 0
        val session = session { throw PaymentRequiredException(resume = { resumes++ }) }
        session.signIn(Platform.TASKS_ORG, OAuthProvider.GOOGLE)
        session.awaitPurchase()

        session.resumeAfterPurchase()
        assertFalse(session.resumeAfterPurchase())

        assertEquals(1, resumes)
    }

    @Test
    fun dismissingThePaymentPromptAbandonsTheSignIn() = runTest {
        var resumes = 0
        val session = session { throw PaymentRequiredException(resume = { resumes++ }) }
        session.signIn(Platform.TASKS_ORG, OAuthProvider.GOOGLE)
        session.dismissError()
        session.awaitPurchase()

        assertFalse(session.resumeAfterPurchase())
        assertEquals(0, resumes)
    }

    @Test
    fun cancellingWhileAwaitingPaymentAbandonsTheSignIn() = runTest {
        var resumes = 0
        val session = session { throw PaymentRequiredException(resume = { resumes++ }) }
        session.signIn(Platform.TASKS_ORG, OAuthProvider.GOOGLE)
        session.awaitPurchase()

        session.cancel()

        assertEquals(SignInState.Idle, session.state.value)
        assertFalse(session.resumeAfterPurchase())
        assertEquals(0, resumes)
    }

    @Test
    fun aNewSignInDropsThePendingResume() = runTest {
        var resumes = 0
        var first = true
        val session = session {
            if (first) {
                first = false
                throw PaymentRequiredException(resume = { resumes++ })
            }
        }
        session.signIn(Platform.TASKS_ORG, OAuthProvider.GOOGLE)
        session.awaitPurchase()
        session.signIn(Platform.TASKS_ORG, OAuthProvider.GITHUB)

        assertFalse(session.resumeAfterPurchase())
        assertEquals(0, resumes)
    }

    @Test
    fun aCancelledSignInThatLaterNeedsPaymentIsNotResumed() = runTest {
        var resumes = 0
        val serverReplied = CompletableDeferred<Unit>()
        val session = session {
            withContext(NonCancellable) {
                serverReplied.await()
                throw PaymentRequiredException(resume = { resumes++ })
            }
        }
        session.signIn(Platform.TASKS_ORG, OAuthProvider.GOOGLE)
        session.cancel()
        serverReplied.complete(Unit)
        session.awaitPurchase()

        assertFalse(session.resumeAfterPurchase())
        assertEquals(0, resumes)
        assertEquals(SignInState.Idle, session.state.value)
    }

    @Test
    fun aResumeTheUserCancelsFinishesAsCancelled() = runTest {
        val session = session {
            throw PaymentRequiredException(resume = { throw CancellationException("Sign in cancelled") })
        }
        session.signIn(Platform.TASKS_ORG, OAuthProvider.GOOGLE)
        session.awaitPurchase()

        session.resumeAfterPurchase()

        assertEquals(SignInState.Finished(SignInOutcome.CANCELLED), session.state.value)
        assertFalse(session.resumeAfterPurchase())
    }

    @Test
    fun signingInAsAnotherAccountAfterAResumeAuthorizesAgain() = runTest {
        var signIns = 0
        val session = session {
            if (signIns++ == 0) {
                throw PaymentRequiredException(resume = {
                    throw WrongAccountException("bob@example.com", OAuthProvider.GOOGLE)
                })
            }
        }
        session.signIn(Platform.TASKS_ORG, OAuthProvider.GOOGLE)
        session.awaitPurchase()
        session.resumeAfterPurchase()
        assertTrue(session.state.value is SignInState.Error.DifferentAccount)

        session.retry()

        assertEquals(2, signIns)
        assertEquals(SignInState.Finished(SignInOutcome.CREATED), session.state.value)
    }

    @Test
    fun closingThePaywallAbandonsTheResume() = runTest {
        var resumes = 0
        val session = session { throw PaymentRequiredException(resume = { resumes++ }) }
        session.signIn(Platform.TASKS_ORG, OAuthProvider.GOOGLE, owned = false)
        session.awaitPurchase()

        session.onPaywallClosed()

        assertEquals(SignInState.Idle, session.state.value)
        assertFalse(session.resumeAfterPurchase())
        assertEquals(0, resumes)
    }

    @Test
    fun closingThePaywallLeavesTheResumedSignInRunning() = runTest {
        val session = session { throw PaymentRequiredException(resume = { awaitCancellation() }) }
        session.signIn(Platform.TASKS_ORG, OAuthProvider.GOOGLE)
        session.awaitPurchase()
        session.resumeAfterPurchase()

        session.onPaywallClosed()

        assertEquals(SignInState.Loading, session.state.value)
    }

    @Test
    fun closingAPaywallBeforeAnyPaymentPromptKeepsTheError() = runTest {
        val session = session { throw PaymentRequiredException() }
        session.signIn(Platform.TASKS_ORG, OAuthProvider.GOOGLE)

        session.onPaywallClosed()

        assertEquals(SignInState.Error.PaymentRequired, session.state.value)
    }

    @Test
    fun upgradeIsOfferedWithoutATasksSubscription() = runTest {
        assertTrue(session(hasTasksSubscription = false) {}.offersUpgrade)
    }

    @Test
    fun upgradeIsNotOfferedToATasksSubscriber() = runTest {
        assertFalse(session(hasTasksSubscription = true) {}.offersUpgrade)
    }

    @Test
    fun aResumeThatStillNeedsPaymentAsksAgain() = runTest {
        val session = session { throw PaymentRequiredException(resume = { throw PaymentRequiredException() }) }
        session.signIn(Platform.TASKS_ORG, OAuthProvider.GOOGLE)
        session.awaitPurchase()

        session.resumeAfterPurchase()

        assertEquals(SignInState.Error.PaymentRequired, session.state.value)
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
    fun leavingWhileAwaitingPaymentAbandonsTheResume() = runTest {
        var signIns = 0
        val session = session {
            signIns++
            throw PaymentRequiredException()
        }
        session.signIn(Platform.TASKS_ORG, OAuthProvider.GOOGLE)
        session.claim(session.attempts.value, listOf("list", "add_account"))
        session.awaitPurchase()

        session.onBackStackChanged(listOf("list"))

        assertFalse(session.resumeAfterPurchase())
        assertEquals(1, signIns)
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
    fun aResumedSignInStaysUnclaimable() = runTest {
        val session = session { throw PaymentRequiredException(resume = { awaitCancellation() }) }
        session.signIn(Platform.TASKS_ORG, OAuthProvider.GOOGLE, owned = false)
        session.awaitPurchase()
        session.resumeAfterPurchase()

        session.claim(session.attempts.value, listOf("list", "pricing"))
        session.onBackStackChanged(listOf("list"))

        assertEquals(SignInState.Loading, session.state.value)
    }

    @Test
    fun thePlatformFollowsTheSignInThatReplacedIt() = runTest {
        val session = session { awaitCancellation() }
        session.signIn(Platform.MICROSOFT, source = "add_account")

        session.signIn(Platform.TASKS_ORG, OAuthProvider.GOOGLE, source = "sign_in_again")

        assertEquals(Platform.TASKS_ORG, session.platform)
    }

    @Test
    fun anErrorIsLoggedWithTheSourceOfTheSignInThatReplacedIt() = runTest {
        val logged = mutableListOf<String?>()
        var calls = 0
        val session = session(reportError = { _, source -> logged += source }) {
            if (calls++ == 0) awaitCancellation()
            throw WrongAccountException("bob@example.com", OAuthProvider.GOOGLE)
        }
        session.signIn(Platform.MICROSOFT, source = "add_account")

        session.signIn(Platform.TASKS_ORG, OAuthProvider.GOOGLE, source = "sign_in_again")

        assertEquals(listOf<String?>("sign_in_again"), logged)
    }

    @Test
    fun aResumeKeepsThePlatformAndPaywallSource() = runTest {
        val session = session { throw PaymentRequiredException(resume = { awaitCancellation() }) }
        session.signIn(Platform.GOOGLE_TASKS, paywallSource = "account_settings")
        session.awaitPurchase()

        session.resumeAfterPurchase()

        assertEquals(Platform.GOOGLE_TASKS, session.platform)
        assertEquals("account_settings", session.paywallSource)
    }

    private fun TestScope.session(
        hasTasksSubscription: Boolean = false,
        reportError: (SignInState.Error, String?) -> Unit = { _, _ -> },
        signIn: suspend () -> Unit,
    ) = SignInSession(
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
            override val hasTasksSubscription = hasTasksSubscription
        },
        reportError = reportError,
    )
}

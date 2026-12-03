package org.tasks.auth

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyBlocking
import org.tasks.analytics.AnalyticsEvents
import org.tasks.analytics.Firebase
import org.tasks.billing.PurchaseState
import org.tasks.caldav.PurchaseTokenInUseException
import org.tasks.compose.accounts.Platform
import org.tasks.compose.accounts.SignInOutcome
import org.tasks.compose.accounts.SignInState
import org.tasks.data.entity.CaldavAccount
import org.tasks.http.HttpException
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class SignInViewModelTest {
    private val authorization = OAuthResult(accessToken = "token")
    private val account = CaldavAccount(name = "user@example.com")
    private val firebase = mock<Firebase>()
    private val purchaseState = object : PurchaseState {
        override val hasTasksAccount = false
        override val hasPro = false
        override val hasTasksSubscription = false
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun aCreatedAccountFinishesOk() {
        val viewModel = viewModel(signIn())

        viewModel.signIn(OAuthProvider.GOOGLE, loginHint = null)

        assertEquals(SignInState.Finished(SignInOutcome.CREATED), viewModel.state.value)
    }

    @Test
    fun dismissingTheBrowserFinishesAsCancelled() {
        val viewModel = viewModel(signIn(authorize = { throw CancellationException("Sign in cancelled") }))

        viewModel.signIn(OAuthProvider.GOOGLE, loginHint = null)

        assertEquals(SignInState.Finished(SignInOutcome.CANCELLED), viewModel.state.value)
    }

    @Test
    fun aSupersededSignInFinishesWithoutReportingACancellation() {
        val viewModel = viewModel(signIn(authorize = { throw RedirectSupersededException() }))

        viewModel.signIn(OAuthProvider.GOOGLE, loginHint = null)

        assertEquals(SignInState.Finished(SignInOutcome.SUPERSEDED), viewModel.state.value)
    }

    @Test
    fun cancellingWhileTheBrowserIsOpenStopsTheSignIn() {
        var cancelled = false
        val viewModel = viewModel(signIn(authorize = {
            try {
                awaitCancellation()
            } finally {
                cancelled = true
            }
        }))
        viewModel.signIn(OAuthProvider.GOOGLE, loginHint = null)

        assertTrue(viewModel.cancel())

        assertTrue(cancelled)
        assertEquals(SignInState.Idle, viewModel.state.value)
    }

    @Test
    fun cancellingAfterTheBrowserReturnsIsRefusedAndTheAccountIsStillCreated() {
        val serverReplied = CompletableDeferred<Unit>()
        val viewModel = viewModel(signIn(createAccount = {
            serverReplied.await()
            account
        }))
        viewModel.signIn(OAuthProvider.GOOGLE, loginHint = null)

        assertFalse(viewModel.cancel())
        assertEquals(SignInState.Finishing, viewModel.state.value)

        serverReplied.complete(Unit)

        assertEquals(SignInState.Finished(SignInOutcome.CREATED), viewModel.state.value)
    }

    @Test
    fun aSecondSignInWhileTheBrowserIsOpenIsIgnored() {
        val signIn = signIn(authorize = { awaitCancellation() })
        val viewModel = viewModel(signIn)

        viewModel.signIn(OAuthProvider.GOOGLE, loginHint = null)
        viewModel.signIn(OAuthProvider.GITHUB, loginHint = null)

        assertEquals(SignInState.Loading, viewModel.state.value)
        verifyBlocking(signIn, times(1)) { authorize(any(), any(), anyOrNull(), anyOrNull()) }
    }

    @Test
    fun paymentRequiredKeepsTheAuthorizationForARetry() {
        val signIn = signIn(createAccount = { throw PaymentRequiredException() })
        val viewModel = viewModel(signIn)

        viewModel.signIn(OAuthProvider.GITHUB, loginHint = null)

        assertEquals(SignInState.Error.PaymentRequired, viewModel.state.value)
        assertEquals(OAuthProvider.GITHUB, viewModel.provider)
    }

    @Test
    fun startingAPurchaseIsRememberedSoItIsNotStartedTwice() {
        val viewModel = viewModel(signIn(createAccount = { throw PaymentRequiredException() }))
        viewModel.signIn(OAuthProvider.GOOGLE, loginHint = null)

        viewModel.purchaseStarted()

        assertEquals(SignInState.AwaitingPurchase, viewModel.state.value)
    }

    @Test
    fun aRetryAfterPurchaseReusesTheAuthorizationWithoutOpeningTheBrowserAgain() {
        var attempts = 0
        val signIn = signIn(createAccount = {
            if (attempts++ == 0) throw PaymentRequiredException() else account
        })
        val viewModel = viewModel(signIn)
        viewModel.signIn(OAuthProvider.GOOGLE, loginHint = null)
        viewModel.purchaseStarted()

        viewModel.retryAfterPurchase()

        assertEquals(SignInState.Finished(SignInOutcome.CREATED), viewModel.state.value)
        verifyBlocking(signIn, times(1)) { authorize(any(), any(), anyOrNull(), anyOrNull()) }
        verifyBlocking(signIn, times(2)) { createAccount(eq(OAuthProvider.GOOGLE), eq(authorization)) }
    }

    @Test
    fun aPaymentRequiredWithoutAResumeSignsInAgainAfterPurchase() {
        var signIns = 0
        val handler = object : SignInHandler {
            override suspend fun signIn(
                platform: Platform,
                provider: OAuthProvider?,
                loginHint: String?,
                onAuthorized: () -> Unit,
            ) {
                if (signIns++ == 0) throw PaymentRequiredException()
            }
        }
        val viewModel = SignInViewModel(handler, purchaseState, firebase)
        viewModel.signIn(OAuthProvider.GOOGLE, loginHint = null)
        assertEquals(SignInState.Error.PaymentRequired, viewModel.state.value)
        viewModel.purchaseStarted()

        viewModel.retryAfterPurchase()

        assertEquals(SignInState.Finished(SignInOutcome.CREATED), viewModel.state.value)
        assertEquals(2, signIns)
        verify(firebase, never()).reportException(any(), any())
    }

    @Test
    fun aSecondRefusalAfterPurchaseIsRememberedSoThePaywallIsNotReopened() {
        val viewModel = viewModel(signIn(createAccount = { throw PaymentRequiredException() }))
        viewModel.signIn(OAuthProvider.GOOGLE, loginHint = null)
        viewModel.purchaseStarted()

        viewModel.retryAfterPurchase()

        assertEquals(SignInState.Error.PaymentRequired, viewModel.state.value)
        assertTrue(viewModel.retriedAfterPurchase)
    }

    @Test
    fun signingInWithADifferentAccountCanOpenThePaywallAgain() {
        var created = 0
        val signIn = signIn(createAccount = {
            when (created++) {
                0 -> throw PaymentRequiredException()
                1 -> throw WrongAccountException("bob@example.com", OAuthProvider.GITHUB)
                else -> throw PaymentRequiredException()
            }
        })
        val viewModel = viewModel(signIn)
        viewModel.signIn(OAuthProvider.GOOGLE, loginHint = null)
        viewModel.purchaseStarted()
        viewModel.retryAfterPurchase()

        viewModel.retry(OAuthProvider.GITHUB, "bob@example.com")

        assertEquals(SignInState.Error.PaymentRequired, viewModel.state.value)
        assertFalse(viewModel.retriedAfterPurchase)
    }

    @Test
    fun aRetryWithoutAPendingSubscriptionDoesNothing() {
        val signIn = signIn()
        val viewModel = viewModel(signIn)

        viewModel.retryAfterPurchase()

        assertEquals(SignInState.Idle, viewModel.state.value)
        verifyBlocking(signIn, never()) { createAccount(any(), any()) }
    }

    @Test
    fun aPurchaseTokenInUseShowsTheAccountItBelongsTo() {
        val viewModel = viewModel(
            signIn(createAccount = { throw PurchaseTokenInUseException("u***@example.com") })
        )

        viewModel.signIn(OAuthProvider.GOOGLE, loginHint = null)

        assertEquals(SignInState.Error.AccountInUse("u***@example.com"), viewModel.state.value)
    }

    @Test
    fun aFailureIsReportedAndFinishesWithItsMessage() {
        val error = IOException("boom")
        val viewModel = viewModel(signIn(authorize = { throw error }))

        viewModel.signIn(OAuthProvider.GOOGLE, loginHint = null)

        assertEquals("boom", (viewModel.state.value as SignInState.Error.Failed).message)
        verify(firebase).reportException(error)
    }

    @Test
    fun aServerRejectionIsNotReportedAndFinishesWithItsStatus() {
        val viewModel = viewModel(signIn(createAccount = { throw HttpException(403, "forbidden") }))

        viewModel.signIn(OAuthProvider.GOOGLE, loginHint = null)

        assertEquals("HTTP 403 - Forbidden", (viewModel.state.value as SignInState.Error.Failed).message)
        verify(firebase, never()).reportException(any(), any())
    }

    @Test
    fun signingInToADifferentAccountNamesTheExistingOneWithoutReporting() {
        val viewModel = viewModel(
            signIn(createAccount = { throw WrongAccountException("bob@example.com", OAuthProvider.GITHUB) })
        )

        viewModel.signIn(OAuthProvider.GOOGLE, loginHint = null)

        assertEquals(SignInState.Error.DifferentAccount("bob@example.com", OAuthProvider.GITHUB), viewModel.state.value)
        verify(firebase, never()).reportException(any(), any())
    }

    @Test
    fun signingInAgainAfterADifferentAccountAuthorizesWithTheGivenProviderAndHint() {
        var created = 0
        val signIn = signIn(createAccount = {
            if (created++ == 0) throw WrongAccountException("bob@example.com", OAuthProvider.GITHUB)
            account
        })
        val viewModel = viewModel(signIn)
        viewModel.signIn(OAuthProvider.GOOGLE, loginHint = null)

        viewModel.retry(OAuthProvider.GITHUB, "bob@example.com")

        verifyBlocking(signIn) { authorize(eq(OAuthProvider.GITHUB), any(), eq("bob@example.com"), anyOrNull()) }
        assertEquals(SignInState.Finished(SignInOutcome.CREATED), viewModel.state.value)
    }

    @Test
    fun signingInAgainWithoutADifferentAccountDoesNothing() {
        val signIn = signIn(createAccount = { throw PurchaseTokenInUseException("b**@e**.com") })
        val viewModel = viewModel(signIn)
        viewModel.signIn(OAuthProvider.GOOGLE, loginHint = null)

        viewModel.retry(OAuthProvider.GITHUB, "bob@example.com")

        verifyBlocking(signIn, times(1)) { authorize(any(), any(), anyOrNull(), anyOrNull()) }
        assertEquals(SignInState.Error.AccountInUse("b**@e**.com"), viewModel.state.value)
    }

    @Test
    fun anErrorIsLoggedWithTheSourceThatOpenedTheSignIn() {
        val viewModel = viewModel(signIn(createAccount = { throw HttpException(500, "error") }))

        viewModel.signIn(OAuthProvider.GOOGLE, loginHint = null, source = AnalyticsEvents.SOURCE_PAYWALL)

        verify(firebase).logEvent(
            AnalyticsEvents.SIGN_IN_ERROR,
            AnalyticsEvents.PARAM_MESSAGE to "http_500",
            AnalyticsEvents.PARAM_SOURCE to AnalyticsEvents.SOURCE_PAYWALL,
        )
    }

    private fun signIn(
        authorize: suspend () -> OAuthResult = { authorization },
        createAccount: suspend () -> CaldavAccount = { account },
    ): OAuthSignIn = mock {
        onBlocking { authorize(any(), any(), anyOrNull(), anyOrNull()) } doSuspendableAnswer { authorize() }
        onBlocking { createAccount(any(), any()) } doSuspendableAnswer { createAccount() }
    }

    private fun viewModel(signIn: OAuthSignIn) =
        SignInViewModel(OAuthSignInHandler(signIn, oauthPlatforms = setOf(Platform.TASKS_ORG)), purchaseState, firebase)
}

package org.tasks.compose.accounts

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.tasks.auth.OAuthProvider
import org.tasks.auth.PaymentRequiredException
import org.tasks.auth.SignInHandler
import org.tasks.auth.ProviderSignInException
import org.tasks.auth.SignInInterruptedException
import org.tasks.auth.WrongAccountException
import org.tasks.billing.PurchaseState
import org.tasks.caldav.PurchaseTokenInUseException
import org.tasks.http.ConnectionException
import org.tasks.ui.DisplayableException
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.cannot_access_account

@OptIn(ExperimentalCoroutinesApi::class)
class SignInSessionErrorTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = CoroutineScope(dispatcher + Job())
    private var failure: Exception = PaymentRequiredException()
    private var pro = false
    private var subscribed: Boolean? = null
    private var cloudTier = false

    private val purchaseState = object : PurchaseState {
        override val hasTasksAccount: Boolean get() = false
        override val hasPro: Boolean get() = pro
        override val hasTasksSubscription: Boolean get() = cloudTier
        override val hasSubscription: Boolean get() = subscribed ?: pro
    }

    private val requests = mutableListOf<Pair<Platform, OAuthProvider?>>()
    private val reported = mutableListOf<Throwable>()

    private val signInHandler = object : SignInHandler {
        override suspend fun signIn(
            platform: Platform,
            provider: OAuthProvider?,
            loginHint: String?,
            onAuthorized: () -> Unit,
        ) {
            requests += platform to provider
            throw failure
        }
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() {
        scope.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun aSupporterTierIsAskedToUpgradeRatherThanToldNothingWasFound() = runTest(dispatcher) {
        pro = true
        cloudTier = false

        assertEquals(SignInState.Error.UpgradeRequired, signIn())
    }

    @Test
    fun aCloudSubscriptionThatTheServerCannotFindIsAPaymentPrompt() = runTest(dispatcher) {
        pro = true
        cloudTier = true

        assertEquals(SignInState.Error.PaymentRequired, signIn())
    }

    @Test
    fun proWithoutASubscriptionIsAPaymentPrompt() = runTest(dispatcher) {
        pro = true
        subscribed = false

        assertEquals(SignInState.Error.PaymentRequired, signIn())
    }

    @Test
    fun holdingNothingIsAPaymentPrompt() = runTest(dispatcher) {
        assertEquals(SignInState.Error.PaymentRequired, signIn())
    }

    @Test
    fun aConflictNamesTheAccountAndReportsNoAddress() = runTest(dispatcher) {
        failure = PurchaseTokenInUseException("b**@e**.com")

        val state = signIn()

        assertEquals(SignInState.Error.AccountInUse("b**@e**.com"), state)
        assertEquals("purchase_token_in_use", (state as SignInState.Error).report)
    }

    @Test
    fun signingInAsADifferentAccountNamesItAndReportsNoAddress() = runTest(dispatcher) {
        failure = WrongAccountException("bob@example.com", OAuthProvider.GITHUB)

        val state = signIn()

        assertEquals(SignInState.Error.DifferentAccount("bob@example.com", OAuthProvider.GITHUB), state)
        assertEquals("different_account", (state as SignInState.Error).report)
    }

    @Test
    fun signingInAgainAfterADifferentAccountRepeatsTheRequest() = runTest(dispatcher) {
        failure = WrongAccountException("bob@example.com", OAuthProvider.GITHUB)
        val viewModel = SignInSession(scope, signInHandler, purchaseState)
        viewModel.signIn(Platform.TASKS_ORG, OAuthProvider.APPLE)
        runCurrent()

        viewModel.retry()
        runCurrent()

        assertEquals(
            listOf(Platform.TASKS_ORG to OAuthProvider.APPLE, Platform.TASKS_ORG to OAuthProvider.APPLE),
            requests,
        )
    }

    @Test
    fun signingInAgainWithoutAnErrorDoesNothing() = runTest(dispatcher) {
        val viewModel = SignInSession(scope, signInHandler, purchaseState)

        viewModel.retry()
        runCurrent()

        assertEquals(emptyList<Pair<Platform, OAuthProvider?>>(), requests)
    }

    @Test
    fun anInterruptedSignInIsAFailureReportedByItsType() = runTest(dispatcher) {
        failure = SignInInterruptedException(CancellationException("Parent job is Cancelled"))

        val viewModel = SignInSession(scope, signInHandler, purchaseState)
        viewModel.signIn(Platform.TASKS_ORG)

        assertEquals(
            SignInState.Error.Failed(message = "Sign-in failed", report = "SignInInterruptedException"),
            viewModel.state.first { it != SignInState.Loading },
        )
    }

    @Test
    fun aNetworkFailureIsNotReportedAsACrash() = runTest(dispatcher) {
        failure = ConnectionException()

        signIn()

        assertEquals(emptyList<Throwable>(), reported)
    }

    @Test
    fun aMessageForTheUserIsNotReportedAsACrash() = runTest(dispatcher) {
        failure = DisplayableException(Res.string.cannot_access_account)

        signIn()

        assertEquals(emptyList<Throwable>(), reported)
    }

    @Test
    fun anUnexpectedFailureIsReported() = runTest(dispatcher) {
        failure = IllegalStateException("boom")

        signIn()

        assertEquals(listOf<Throwable>(failure), reported)
    }

    @Test
    fun anExpectedProviderFailureIsNotReportedAsACrash() = runTest(dispatcher) {
        failure = ProviderSignInException("access_denied", expected = true, IllegalStateException("denied"))

        signIn()

        assertEquals(emptyList<Throwable>(), reported)
    }

    @Test
    fun anUnexpectedProviderFailureReportsTheProvidersException() = runTest(dispatcher) {
        val cause = IllegalStateException("redirect uri mismatch")
        failure = ProviderSignInException("invalid_request", expected = false, cause)

        signIn()

        assertEquals(listOf<Throwable>(cause), reported)
    }

    @Test
    fun aProviderFailureIsLoggedByItsCodeAndShownByItsMessage() = runTest(dispatcher) {
        failure = ProviderSignInException(
            "invalid_request",
            expected = false,
            IllegalStateException("AADSTS50011: The redirect URI does not match. Trace ID: 1b2c"),
        )

        assertEquals(
            SignInState.Error.Failed(
                message = "AADSTS50011: The redirect URI does not match. Trace ID: 1b2c",
                report = "invalid_request",
            ),
            signIn(),
        )
    }

    @Test
    fun anErrorIsLoggedOnceWithTheSourceThatStartedTheSignIn() = runTest(dispatcher) {
        failure = WrongAccountException("bob@example.com", OAuthProvider.GITHUB)
        val logged = mutableListOf<Pair<SignInState.Error, String?>>()
        val session = SignInSession(scope, signInHandler, purchaseState, reportError = { e, s -> logged += e to s })

        session.signIn(Platform.TASKS_ORG, source = "paywall")
        runCurrent()

        assertEquals(
            listOf(SignInState.Error.DifferentAccount("bob@example.com", OAuthProvider.GITHUB) to "paywall"),
            logged,
        )
    }

    @Test
    fun aCancelledSignInThatFailsLaterLogsNoError() = runTest(dispatcher) {
        val logged = mutableListOf<SignInState.Error>()
        val serverReplied = CompletableDeferred<Unit>()
        val handler = object : SignInHandler {
            override suspend fun signIn(
                platform: Platform,
                provider: OAuthProvider?,
                loginHint: String?,
                onAuthorized: () -> Unit,
            ) {
                withContext(NonCancellable) { serverReplied.await() }
                throw IllegalStateException("boom")
            }
        }
        val session = SignInSession(scope, handler, purchaseState, reportError = { e, _ -> logged += e })
        session.signIn(Platform.TASKS_ORG)
        runCurrent()

        session.cancel()
        serverReplied.complete(Unit)
        runCurrent()

        assertEquals(emptyList<SignInState.Error>(), logged)
    }

    private fun kotlinx.coroutines.test.TestScope.signIn(): SignInState {
        val viewModel = SignInSession(scope, signInHandler, purchaseState, reportFailure = { reported += it })
        viewModel.signIn(Platform.TASKS_ORG)
        runCurrent()
        return viewModel.state.value
    }
}

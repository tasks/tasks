package org.tasks.compose.settings

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Logger
import co.touchlab.kermit.Severity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.tasks.auth.OAuthProvider
import org.tasks.auth.PaymentRequiredException
import org.tasks.auth.SignInHandler
import org.tasks.billing.PurchaseState
import org.tasks.caldav.PurchaseTokenInUseException
import org.tasks.compose.accounts.Platform
import org.tasks.compose.accounts.SignInOutcome
import org.tasks.compose.accounts.SignInSession
import org.tasks.compose.accounts.SignInState
import org.tasks.http.HttpException
import org.tasks.sync.SyncAdapters
import org.tasks.sync.SyncSource
import org.tasks.ui.DisplayableException
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.microsoft_tasks_permission_not_granted
import java.io.EOFException

@OptIn(ExperimentalCoroutinesApi::class)
class SignInAgainTest {
    private val dispatcher = StandardTestDispatcher()
    private val syncAdapters = mock<SyncAdapters>()
    private val calls = mutableListOf<Triple<Platform, OAuthProvider?, String?>>()
    private val cancelled = mutableListOf<Int>()
    private var result = CompletableDeferred<Unit>()
    private var setup: CompletableDeferred<Unit>? = null
    private val scope = CoroutineScope(dispatcher + Job())

    private val session by lazy {
        SignInSession(
            scope = scope,
            signInHandler = object : SignInHandler {
                override suspend fun signIn(
                    platform: Platform,
                    provider: OAuthProvider?,
                    loginHint: String?,
                    onAuthorized: () -> Unit,
                ) {
                    calls += Triple(platform, provider, loginHint)
                    val call = calls.size
                    try {
                        result.await()
                    } catch (e: CancellationException) {
                        cancelled += call
                        throw e
                    }
                    setup?.let {
                        onAuthorized()
                        withContext(NonCancellable) { it.await() }
                    }
                }
            },
            purchaseState = object : PurchaseState {
                override val hasTasksAccount = false
                override val hasPro = false
                override val hasTasksSubscription = false
            },
        )
    }

    private fun signIn(platform: Platform, provider: OAuthProvider? = null, loginHint: String? = null) =
        session.signIn(platform, provider, loginHint, afterSignIn = { syncAdapters.sync(SyncSource.USER_INITIATED) })

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() {
        scope.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun tappingAgainAbandonsTheSignInStillWaitingOnTheBrowser() = runTest(dispatcher) {
        signIn(Platform.MICROSOFT, loginHint = "user@example.com")
        runCurrent()
        result = CompletableDeferred()
        signIn(Platform.MICROSOFT, loginHint = "user@example.com")
        runCurrent()

        assertEquals(2, calls.size)
        assertEquals(listOf(1), cancelled)
        assertEquals(SignInState.Loading, session.state.value)
    }

    @Test
    fun cancellingTheProviderPromptSyncsNothing() = runTest(dispatcher) {
        signIn(Platform.MICROSOFT)
        result.completeExceptionally(CancellationException("Sign in cancelled"))
        runCurrent()

        assertEquals(SignInState.Finished(SignInOutcome.CANCELLED), session.state.value)
        verify(syncAdapters, never()).sync(SyncSource.USER_INITIATED)
    }

    @Test
    fun cancellingTheSpinnerAbandonsTheSignIn() = runTest(dispatcher) {
        signIn(Platform.TASKS_ORG)
        runCurrent()

        session.cancel()
        runCurrent()

        assertEquals(listOf(1), cancelled)
        assertEquals(SignInState.Idle, session.state.value)
        verify(syncAdapters, never()).sync(SyncSource.USER_INITIATED)
    }

    @Test
    fun cancellingWhileTheAccountIsBeingSavedLetsItFinishAndSync() = runTest(dispatcher) {
        setup = CompletableDeferred()
        signIn(Platform.TASKS_ORG)
        result.complete(Unit)
        runCurrent()
        assertEquals(SignInState.Finishing, session.state.value)

        session.cancel()
        runCurrent()
        assertEquals(SignInState.Finishing, session.state.value)

        setup!!.complete(Unit)
        runCurrent()

        assertEquals(SignInState.Finished(SignInOutcome.CREATED), session.state.value)
        verify(syncAdapters).sync(SyncSource.USER_INITIATED)
    }

    @Test
    fun cancellingWhileTheAccountIsBeingSavedStillShowsItsFailure() = runTest(dispatcher) {
        setup = CompletableDeferred()
        signIn(Platform.TASKS_ORG)
        result.complete(Unit)
        runCurrent()

        session.cancel()
        setup!!.completeExceptionally(PaymentRequiredException())
        runCurrent()

        assertEquals(SignInState.Error.PaymentRequired, session.state.value)
    }

    @Test
    fun tappingAgainWhileTheAccountIsBeingSavedIsIgnored() = runTest(dispatcher) {
        setup = CompletableDeferred()
        session.signIn(Platform.TASKS_ORG, source = "onboarding")
        result.complete(Unit)
        runCurrent()

        session.signIn(Platform.MICROSOFT, source = "sign_in_again")
        setup!!.complete(Unit)
        runCurrent()

        assertEquals(listOf(Platform.TASKS_ORG), calls.map { it.first })
        assertEquals(SignInState.Finished(SignInOutcome.CREATED), session.state.value)
        assertEquals("onboarding", session.source.value)
    }

    @Test
    fun tappingAgainWhileAFailingAccountIsBeingSavedStillShowsItsFailure() = runTest(dispatcher) {
        setup = CompletableDeferred()
        signIn(Platform.TASKS_ORG)
        result.complete(Unit)
        runCurrent()

        signIn(Platform.MICROSOFT)
        setup!!.completeExceptionally(PaymentRequiredException())
        runCurrent()

        assertEquals(1, calls.size)
        assertEquals(SignInState.Error.PaymentRequired, session.state.value)
    }

    @Test
    fun leavingWhileTheAccountIsBeingSavedLetsItFinish() = runTest(dispatcher) {
        setup = CompletableDeferred()
        signIn(Platform.TASKS_ORG)
        result.complete(Unit)
        runCurrent()
        session.claim(session.attempts.value, listOf("list", "settings"))

        session.onBackStackChanged(listOf("list"))
        setup!!.complete(Unit)
        runCurrent()

        assertEquals(SignInState.Finished(SignInOutcome.CREATED), session.state.value)
        verify(syncAdapters).sync(SyncSource.USER_INITIATED)
    }

    @Test
    fun aFailureIsLoggedWithoutTheAddress() = runTest(dispatcher) {
        val logged = mutableListOf<Pair<String, Throwable?>>()
        val writers = Logger.config.logWriterList
        Logger.setLogWriters(object : LogWriter() {
            override fun log(severity: Severity, message: String, tag: String, throwable: Throwable?) {
                logged += message to throwable
            }
        })
        try {
            signIn(Platform.MICROSOFT)
            result.completeExceptionally(
                IllegalStateException("No account", IllegalStateException("for user@example.com")),
            )
            runCurrent()
        } finally {
            Logger.setLogWriters(writers)
        }

        val (message, throwable) = logged.single()
        assertEquals(null, throwable)
        assertFalse(message.contains("user@example.com"))
        assertTrue(message.contains("for <email>"))
    }

    @Test
    fun cancellingAfterAFailureLeavesTheErrorOnScreen() = runTest(dispatcher) {
        signIn(Platform.TASKS_ORG)
        result.completeExceptionally(PaymentRequiredException())
        runCurrent()

        session.cancel()

        assertEquals(SignInState.Error.PaymentRequired, session.state.value)
    }

    @Test
    fun aFailureReportsItsMessageWithoutTheAddress() = runTest(dispatcher) {
        signIn(Platform.MICROSOFT)
        result.completeExceptionally(IllegalStateException("No account for user@example.com"))
        runCurrent()

        assertEquals(
            SignInState.Error.Failed(
                message = "No account for user@example.com",
                report = "No account for <email>",
            ),
            session.state.value,
        )
    }

    @Test
    fun anErrorWithoutAMessageSaysTheSignInFailedAndReportsItsType() = runTest(dispatcher) {
        signIn(Platform.TASKS_ORG)
        result.completeExceptionally(NullPointerException())

        assertEquals(
            SignInState.Error.Failed("Sign-in failed", report = "NullPointerException"),
            session.state.first { it != SignInState.Loading },
        )
    }

    @Test
    fun aDroppedConnectionWithoutAMessageSaysItCouldNotConnectAndReportsItsType() = runTest(dispatcher) {
        signIn(Platform.TASKS_ORG)
        result.completeExceptionally(EOFException())

        assertEquals(
            SignInState.Error.Failed(
                "Could not connect",
                report = "EOFException",
            ),
            session.state.first { it != SignInState.Loading },
        )
    }

    @Test
    fun aMissingGrantReportsTheStringKeyRatherThanTheTranslation() = runTest(dispatcher) {
        signIn(Platform.MICROSOFT)
        result.completeExceptionally(
            DisplayableException(Res.string.microsoft_tasks_permission_not_granted),
        )

        assertEquals(
            SignInState.Error.Failed(
                "Microsoft To Do permission was not granted. Please sign in again and grant access to Microsoft To Do on the consent screen.",
                report = "microsoft_tasks_permission_not_granted",
            ),
            session.state.first { it != SignInState.Loading },
        )
    }

    @Test
    fun signingInAgainSyncsTheAccount() = runTest(dispatcher) {
        signIn(Platform.TASKS_ORG, OAuthProvider.GITHUB)
        result.complete(Unit)
        runCurrent()

        assertEquals(SignInState.Finished(SignInOutcome.CREATED), session.state.value)
        verify(syncAdapters).sync(SyncSource.USER_INITIATED)
    }

    @Test
    fun aFailureIsShownAndNothingSyncs() = runTest(dispatcher) {
        signIn(Platform.TASKS_ORG, OAuthProvider.GOOGLE)
        result.completeExceptionally(PurchaseTokenInUseException("b**@e**.com"))
        runCurrent()

        assertEquals(SignInState.Error.AccountInUse("b**@e**.com"), session.state.value)
        verify(syncAdapters, never()).sync(SyncSource.USER_INITIATED)
    }

    @Test
    fun aServerRejectionShowsItsStatusRatherThanTheRawResponse() = runTest(dispatcher) {
        signIn(Platform.TASKS_ORG)
        result.completeExceptionally(HttpException(403, "<html>Forbidden</html>"))
        runCurrent()

        assertEquals(
            SignInState.Error.Failed("HTTP 403 - Forbidden", report = "http_403"),
            session.state.value,
        )
    }

    @Test
    fun theButtonWorksAgainAfterAFailureIsDismissed() = runTest(dispatcher) {
        signIn(Platform.GOOGLE_TASKS)
        result.completeExceptionally(IllegalStateException("access_denied"))
        runCurrent()
        assertEquals(
            SignInState.Error.Failed("access_denied", report = "access_denied"),
            session.state.value,
        )

        session.dismissError()
        result = CompletableDeferred()
        signIn(Platform.GOOGLE_TASKS)
        runCurrent()

        assertEquals(2, calls.size)
    }
}

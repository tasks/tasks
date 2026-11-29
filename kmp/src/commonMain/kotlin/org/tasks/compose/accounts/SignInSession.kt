package org.tasks.compose.accounts

import co.touchlab.kermit.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import org.tasks.analytics.Analytics
import org.tasks.analytics.AnalyticsEvents
import org.tasks.auth.OAuthProvider
import org.tasks.auth.PaymentRequiredException
import org.tasks.auth.ProviderSignInException
import org.tasks.auth.RedirectSupersededException
import org.tasks.auth.SignInHandler
import org.tasks.auth.WrongAccountException
import org.tasks.auth.signInError
import org.tasks.billing.PurchaseState
import org.tasks.caldav.PurchaseTokenInUseException
import org.tasks.http.HttpException
import org.tasks.http.isConnectionFailure
import org.tasks.http.isReadTimeout
import org.tasks.ui.DisplayableException
import kotlin.coroutines.cancellation.CancellationException

enum class SignInOutcome {
    CREATED,
    CANCELLED,
    SUPERSEDED,
}

sealed interface SignInState {
    data object Idle : SignInState
    data object Loading : SignInState
    data object Finishing : SignInState
    data object AwaitingPurchase : SignInState
    data class Finished(val outcome: SignInOutcome) : SignInState

    sealed interface Error : SignInState {
        val report: String

        data class Failed(
            val message: String,
            override val report: String = "failed",
        ) : Error

        data object PaymentRequired : Error {
            override val report: String get() = "payment_required"
        }

        data object UpgradeRequired : Error {
            override val report: String get() = "insufficient_subscription"
        }

        data class AccountInUse(val existingAccount: String) : Error {
            override val report: String get() = "purchase_token_in_use"
        }

        data class DifferentAccount(
            val existingAccount: String?,
            val provider: OAuthProvider,
        ) : Error {
            override val report: String get() = "different_account"
        }
    }
}

class SignInSession(
    private val scope: CoroutineScope,
    private val signInHandler: SignInHandler,
    private val purchaseState: PurchaseState,
    private val reportFailure: (Throwable) -> Unit = {},
    private val reportError: (SignInState.Error, String?) -> Unit = { _, _ -> },
) {
    private class Attempt(
        val platform: Platform,
        val source: String?,
        val paywallSource: String?,
        val owned: Boolean,
        val run: suspend (onAuthorized: () -> Unit) -> Unit,
        val afterSignIn: suspend () -> Unit,
    )

    private val _state = MutableStateFlow<SignInState>(SignInState.Idle)
    val state: StateFlow<SignInState> = _state
    private val _attempts = MutableStateFlow(0)
    val attempts: StateFlow<Int> = _attempts
    val platform: Platform?
        get() = active?.platform
    val paywallSource: String?
        get() = active?.paywallSource
    val offersUpgrade: Boolean
        get() = !purchaseState.hasTasksSubscription
    private var owner: IndexedValue<Any>? = null
    private var active: Attempt? = null
    private var current: Job? = null
    private var last: Attempt? = null
    private var pendingResume: Attempt? = null

    fun signIn(
        platform: Platform,
        provider: OAuthProvider? = null,
        loginHint: String? = null,
        source: String? = null,
        paywallSource: String? = null,
        owned: Boolean = true,
        afterSignIn: suspend () -> Unit = {},
    ) {
        val attempt = Attempt(
            platform = platform,
            source = source,
            paywallSource = paywallSource,
            owned = owned,
            run = { onAuthorized -> signInHandler.signIn(platform, provider, loginHint, onAuthorized) },
            afterSignIn = afterSignIn,
        )
        if (_state.value == SignInState.Finishing) return
        last = attempt
        launch(attempt)
    }

    fun claim(attempt: Int, stack: List<Any>) {
        val top = stack.lastOrNull() ?: return
        if (attempt == _attempts.value && owner == null && active?.owned == true) {
            owner = IndexedValue(stack.lastIndex, top)
        }
    }

    fun onBackStackChanged(stack: List<Any>) {
        val owner = owner ?: return
        if (stack.getOrNull(owner.index) != owner.value) {
            abandon()
        }
    }

    private fun abandon() {
        owner = null
        when (_state.value) {
            SignInState.Finishing -> {}
            is SignInState.Error -> dismissError()
            else -> cancel()
        }
    }

    private fun launch(attempt: Attempt) {
        pendingResume = null
        current?.let { previous ->
            current = null
            previous.cancel()
        }
        active = attempt
        owner = null
        _attempts.value++
        _state.value = SignInState.Loading
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val self = coroutineContext.job
            val outcome = try {
                attempt.run {
                    if (current === self) {
                        _state.value = SignInState.Finishing
                    }
                }
                attempt.afterSignIn()
                SignInState.Finished(SignInOutcome.CREATED)
            } catch (e: CancellationException) {
                if (current === self) {
                    _state.value = SignInState.Finished(
                        if (e is RedirectSupersededException) SignInOutcome.SUPERSEDED else SignInOutcome.CANCELLED
                    )
                }
                throw e
            } catch (e: PurchaseTokenInUseException) {
                SignInState.Error.AccountInUse(e.existingAccount)
            } catch (e: WrongAccountException) {
                SignInState.Error.DifferentAccount(e.existingAccount, e.provider)
            } catch (e: PaymentRequiredException) {
                if (current === self) {
                    pendingResume = e.resume
                        ?.let { resume ->
                            Attempt(attempt.platform, attempt.source, attempt.paywallSource, attempt.owned, resume, attempt.afterSignIn)
                        }
                        ?: attempt
                }
                if (purchaseState.hasSubscription && !purchaseState.hasTasksSubscription) {
                    SignInState.Error.UpgradeRequired
                } else {
                    SignInState.Error.PaymentRequired
                }
            } catch (e: Exception) {
                Logger.e { "Sign in failed: ${scrubEmails(e.stackTraceToString())}" }
                if (e.isUnexpected()) {
                    reportFailure((e as? ProviderSignInException)?.cause ?: e)
                }
                SignInState.Error.Failed(message = e.signInError(), report = e.report())
            }
            if (current === self) {
                _state.value = outcome
                if (outcome is SignInState.Error) {
                    reportError(outcome, attempt.source)
                }
            }
        }
        current = job
        job.start()
    }

    fun awaitPurchase() {
        val state = _state.value
        if (state == SignInState.Error.PaymentRequired || state == SignInState.Error.UpgradeRequired) {
            _state.value = SignInState.AwaitingPurchase
        }
    }

    fun onPaywallClosed() {
        if (_state.value == SignInState.AwaitingPurchase) {
            cancel()
        }
    }

    fun resumeAfterPurchase(): Boolean {
        if (_state.value != SignInState.AwaitingPurchase) return false
        val resume = pendingResume ?: return false
        launch(resume)
        return true
    }

    fun cancel(): Boolean {
        if (_state.value == SignInState.Finishing) return false
        current?.let { job ->
            current = null
            job.cancel()
        }
        pendingResume = null
        if (_state.value == SignInState.Loading || _state.value == SignInState.AwaitingPurchase) {
            _state.value = SignInState.Idle
        }
        return true
    }

    fun retry() {
        if (_state.value !is SignInState.Error) return
        last?.let(::launch)
    }

    fun dismissError() {
        if (_state.value is SignInState.Error) {
            pendingResume = null
            _state.value = SignInState.Idle
        }
    }

    private fun Exception.isUnexpected(): Boolean =
        (this !is ProviderSignInException || !expected) &&
            this !is HttpException &&
            this !is DisplayableException &&
            !isConnectionFailure() &&
            !isReadTimeout()

    private fun Exception.report(): String = when (this) {
        is HttpException -> "http_$code"
        is ProviderSignInException -> report
        is DisplayableException -> resource.key
        else -> message?.let(::scrubEmails) ?: this::class.simpleName ?: "no_message"
    }
}

fun Analytics.logSignInError(error: SignInState.Error, source: String?) =
    logEvent(
        AnalyticsEvents.SIGN_IN_ERROR,
        AnalyticsEvents.PARAM_MESSAGE to error.report,
        AnalyticsEvents.PARAM_SOURCE to (source ?: AnalyticsEvents.SOURCE_ADD_ACCOUNT),
    )

private val EMAIL = Regex("[A-Za-z0-9._%+-]+(?:@|%40)[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+")

fun scrubEmails(text: String): String = EMAIL.replace(text, "<email>")

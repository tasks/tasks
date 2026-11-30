package org.tasks.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import org.tasks.analytics.Firebase
import org.tasks.billing.PurchaseState
import org.tasks.compose.accounts.Platform
import org.tasks.compose.accounts.SignInSession
import org.tasks.compose.accounts.SignInState
import org.tasks.compose.accounts.logSignInError
import javax.inject.Inject

@HiltViewModel
class SignInViewModel @Inject constructor(
    signInHandler: SignInHandler,
    purchaseState: PurchaseState,
    firebase: Firebase,
) : ViewModel() {
    private val session = SignInSession(
        scope = viewModelScope,
        signInHandler = signInHandler,
        purchaseState = purchaseState,
        reportFailure = { firebase.reportException(it) },
        reportError = firebase::logSignInError,
    )
    val state: StateFlow<SignInState> = session.state
    var provider: OAuthProvider? = null
        private set
    var retriedAfterPurchase = false
        private set

    fun signIn(provider: OAuthProvider, loginHint: String?, source: String? = null) {
        if (state.value != SignInState.Idle) {
            return
        }
        start(provider, loginHint, source)
    }

    fun retry(provider: OAuthProvider, loginHint: String?, source: String? = null) {
        if (state.value !is SignInState.Error.DifferentAccount) {
            return
        }
        retriedAfterPurchase = false
        start(provider, loginHint, source)
    }

    fun purchaseStarted() = session.awaitPurchase()

    fun cancel() = session.cancel()

    fun retryAfterPurchase(): Boolean = session.resumeAfterPurchase().also { retriedAfterPurchase = it }

    private fun start(provider: OAuthProvider, loginHint: String?, source: String?) {
        this.provider = provider
        session.signIn(Platform.TASKS_ORG, provider = provider, loginHint = loginHint, source = source)
    }
}

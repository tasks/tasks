package org.tasks.sync.microsoft

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import org.tasks.analytics.AnalyticsEvents
import org.tasks.analytics.Firebase
import org.tasks.auth.OAuthProvider
import org.tasks.auth.PlatformSignIn
import org.tasks.auth.SignInHandler
import org.tasks.billing.PurchaseState
import org.tasks.compose.accounts.Platform
import org.tasks.compose.accounts.SignInSession
import org.tasks.compose.accounts.SignInState
import org.tasks.compose.accounts.logSignInError
import java.lang.ref.WeakReference
import javax.inject.Inject

@HiltViewModel
class MicrosoftSignInViewModel @Inject constructor(
    private val microsoftSignIn: MicrosoftSignIn,
    purchaseState: PurchaseState,
    firebase: Firebase,
) : ViewModel() {
    private var platformSignIn: PlatformSignIn? = null
    val session = SignInSession(
        scope = viewModelScope,
        signInHandler = object : SignInHandler {
            override suspend fun signIn(
                platform: Platform,
                provider: OAuthProvider?,
                loginHint: String?,
                onAuthorized: () -> Unit,
            ) = checkNotNull(platformSignIn).signIn(loginHint, onAuthorized)
        },
        purchaseState = purchaseState,
        reportFailure = firebase::reportException,
        reportError = firebase::logSignInError,
    )
    val state: StateFlow<SignInState> = session.state

    fun signIn(
        activity: Activity,
        username: String? = null,
        source: String = AnalyticsEvents.SOURCE_ADD_ACCOUNT,
    ) {
        if (state.value == SignInState.Loading || state.value == SignInState.Finishing) {
            return
        }
        val ref = WeakReference(activity)
        platformSignIn = microsoftSignIn.from { ref.get() }
        session.signIn(Platform.MICROSOFT, loginHint = username, source = source)
    }

    fun dismissError() = session.dismissError()
}

package org.tasks.compose.accounts

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import org.tasks.analytics.Reporting
import org.tasks.auth.OAuthProvider
import org.tasks.auth.SignInHandler
import org.tasks.billing.PurchaseState

class SignInSessionViewModel(
    signInHandler: Lazy<SignInHandler>,
    purchaseState: PurchaseState,
    reporting: Reporting,
) : ViewModel() {
    val session = SignInSession(
        scope = viewModelScope,
        signInHandler = object : SignInHandler {
            override suspend fun signIn(
                platform: Platform,
                provider: OAuthProvider?,
                loginHint: String?,
                onAuthorized: () -> Unit,
            ) = signInHandler.value.signIn(platform, provider, loginHint, onAuthorized)
        },
        purchaseState = purchaseState,
        reportError = reporting::logSignInError,
    )
}

val LocalSignInSession = staticCompositionLocalOf<SignInSession> {
    error("No sign-in session for this window")
}

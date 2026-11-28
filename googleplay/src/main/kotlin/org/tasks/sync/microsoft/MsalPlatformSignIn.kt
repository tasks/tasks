package org.tasks.sync.microsoft

import android.app.Activity
import kotlinx.coroutines.CancellationException
import org.tasks.analytics.Analytics
import org.tasks.auth.PlatformSignIn

class MsalPlatformSignIn(
    private val msal: MsalClient,
    private val activity: () -> Activity?,
    private val analytics: Analytics,
) : PlatformSignIn {

    override suspend fun signIn(loginHint: String?, onAuthorized: () -> Unit) {
        val activity = activity()
            ?: throw IllegalStateException("Microsoft sign-in needs a foreground activity")
        val signIn = msal.acquireToken(activity, loginHint)
            ?: throw CancellationException("Sign in cancelled")
        onAuthorized()
        msal.addAccount(signIn, analytics)
    }
}

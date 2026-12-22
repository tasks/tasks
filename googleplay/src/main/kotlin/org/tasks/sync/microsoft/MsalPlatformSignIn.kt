package org.tasks.sync.microsoft

import android.app.Activity
import com.microsoft.identity.client.exception.MsalException
import com.microsoft.identity.client.exception.MsalUserCancelException
import kotlinx.coroutines.CancellationException
import org.tasks.analytics.Analytics
import org.tasks.auth.PlatformSignIn

class MsalPlatformSignIn(
    private val msal: MsalClient,
    private val activity: suspend () -> Activity?,
    private val analytics: Analytics,
) : PlatformSignIn {

    override suspend fun signIn(loginHint: String?, onAuthorized: () -> Unit) {
        val activity = activity()
            ?: throw IllegalStateException("Microsoft sign-in needs a foreground activity")
        val signIn = try {
            msal.acquireToken(activity, loginHint)
        } catch (e: MsalUserCancelException) {
            throw CancellationException("Sign in cancelled", e)
        } catch (e: MsalException) {
            throw e.toSignInException()
        } ?: throw CancellationException("Sign in cancelled")
        onAuthorized()
        msal.addAccount(signIn, analytics)
    }
}

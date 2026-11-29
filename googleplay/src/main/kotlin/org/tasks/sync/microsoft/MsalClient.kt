package org.tasks.sync.microsoft

import android.app.Activity
import android.content.Context
import co.touchlab.kermit.Logger
import com.microsoft.identity.client.AcquireTokenParameters
import com.microsoft.identity.client.AcquireTokenSilentParameters
import com.microsoft.identity.client.AuthenticationCallback
import com.microsoft.identity.client.IAccount
import com.microsoft.identity.client.IAuthenticationResult
import com.microsoft.identity.client.IMultipleAccountPublicClientApplication
import com.microsoft.identity.client.Prompt
import com.microsoft.identity.client.PublicClientApplication
import com.microsoft.identity.client.exception.MsalException
import com.microsoft.identity.common.java.AuthenticationConstants.LocalBroadcasterAliases.CANCEL_AUTHORIZATION_REQUEST
import com.microsoft.identity.common.java.util.ported.LocalBroadcaster
import com.microsoft.identity.common.java.util.ported.PropertyBag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.tasks.analytics.Analytics
import org.tasks.analytics.AnalyticsEvents
import org.tasks.analytics.Constants
import org.tasks.data.dao.CaldavDao
import org.tasks.data.entity.CaldavAccount
import org.tasks.http.UnauthorizedException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class MsalClient(
    private val context: Context,
    private val configResourceId: Int,
    private val caldavDao: CaldavDao,
) : MicrosoftTokenSource {
    private val logger = Logger.withTag(TAG)
    private val interactiveCancel = InteractiveCancel(CoroutineScope(SupervisorJob() + Dispatchers.IO))

    @Volatile private var application: IMultipleAccountPublicClientApplication? = null

    private fun application(): IMultipleAccountPublicClientApplication =
        application ?: synchronized(this) {
            application ?: PublicClientApplication
                .createMultipleAccountPublicClientApplication(context, configResourceId)
                .also { application = it }
        }

    override suspend fun hasCredentials(account: CaldavAccount): Boolean = withContext(Dispatchers.IO) {
        try {
            application().accounts.findFor(account.username, account.name) { it.identity() } != null
        } catch (e: Exception) {
            logger.e(e) { "Failed to read the Microsoft account list" }
            true
        }
    }

    override suspend fun getToken(account: CaldavAccount): String = acquireSilently(account, force = false)

    override suspend fun refreshToken(account: CaldavAccount, rejected: String?): String {
        val cached = acquireSilently(account, force = false)
        return if (rejected == null || cached == rejected) acquireSilently(account, force = true) else cached
    }

    private suspend fun acquireSilently(account: CaldavAccount, force: Boolean): String = withContext(Dispatchers.IO) {
        val app = application()
        val result = try {
            val msalAccount = app.accounts.findFor(account.username, account.name) { it.identity() }
                ?: throw UnauthorizedException("No matching account found")
            app.acquireTokenSilent(
                AcquireTokenSilentParameters.Builder()
                    .withScopes(SCOPES)
                    .forAccount(msalAccount)
                    .fromAuthority(msalAccount.authority)
                    .forceRefresh(force)
                    .build()
            )
        } catch (e: MsalException) {
            logger.e(e) { "Silent token acquisition failed" }
            throw e.toTokenException()
        }
        result.accessToken
    }

    override suspend fun subjectsByUsername(): Map<String, String> = withContext(Dispatchers.IO) {
        application().accounts.map { it.identity() }.subjectsByUsername()
    }

    suspend fun addAccount(signIn: MsalSignIn, analytics: Analytics) {
        setupMsalMicrosoftAccount(signIn, caldavDao) {
            analytics.logEvent(
                AnalyticsEvents.SYNC_ADD_ACCOUNT,
                AnalyticsEvents.PARAM_TYPE to Constants.SYNC_TYPE_MICROSOFT,
            )
        }
    }

    suspend fun acquireToken(activity: Activity, username: String?): MsalSignIn? =
        withContext(Dispatchers.IO) {
            val app = application()
            ensureActive()
            interactiveCancel.supersede()
            val finished = Job()
            suspendCancellableCoroutine<MsalSignIn?> { continuation ->
                val parameters = AcquireTokenParameters.Builder()
                    .startAuthorizationFromActivity(activity)
                    .withScopes(SCOPES)
                    .apply {
                        if (username.isNullOrBlank()) {
                            withPrompt(Prompt.SELECT_ACCOUNT)
                        } else {
                            withLoginHint(username)
                            withPrompt(Prompt.LOGIN)
                        }
                    }
                    .withCallback(object : AuthenticationCallback {
                        override fun onSuccess(authenticationResult: IAuthenticationResult) {
                            finished.complete()
                            val account = authenticationResult.account
                            val username = account.claims?.get(CLAIM_PREFERRED_USERNAME) as? String
                            if (username == null) {
                                continuation.resumeWithException(
                                    IllegalStateException("No email in the Microsoft response")
                                )
                            } else {
                                continuation.resume(MsalSignIn(username, account.identity().subject))
                            }
                        }

                        override fun onError(exception: MsalException?) {
                            finished.complete()
                            continuation.resumeWithException(
                                exception ?: IllegalStateException("Microsoft sign-in failed")
                            )
                        }

                        override fun onCancel() {
                            finished.complete()
                            continuation.resume(null)
                        }
                    })
                    .build()
                continuation.invokeOnCancellation { interactiveCancel.cancel(finished) }
                app.acquireToken(parameters)
            }
        }

    private fun IAccount.identity() = MsalIdentity(
        subject = claims?.get(CLAIM_SUBJECT) as? String,
        username = username,
    )

    companion object {
        private const val TAG = "MsalClient"
        private const val CLAIM_PREFERRED_USERNAME = "preferred_username"
        private const val CLAIM_SUBJECT = "sub"
        val SCOPES = listOf("https://graph.microsoft.com/.default")
    }
}

internal class InteractiveCancel(
    private val scope: CoroutineScope,
    private val timeout: Duration = 30.seconds,
    private val poll: Duration = 100.milliseconds,
) {
    @Volatile private var pending: Job? = null

    fun cancel(finished: Job) {
        pending = scope.launch { cancelInteractiveRequest(finished, timeout, poll) }
    }

    fun supersede() {
        pending?.cancel()
        pending = null
    }
}

internal suspend fun cancelInteractiveRequest(
    finished: Job,
    timeout: Duration = 30.seconds,
    poll: Duration = 100.milliseconds,
) {
    withTimeoutOrNull(timeout) {
        while (finished.isActive) {
            if (LocalBroadcaster.INSTANCE.hasReceivers(CANCEL_AUTHORIZATION_REQUEST)) {
                LocalBroadcaster.INSTANCE.broadcast(CANCEL_AUTHORIZATION_REQUEST, PropertyBag())
                return@withTimeoutOrNull
            }
            delay(poll)
        }
    }
}

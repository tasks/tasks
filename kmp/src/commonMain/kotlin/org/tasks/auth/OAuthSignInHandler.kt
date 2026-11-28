package org.tasks.auth

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.tasks.compose.accounts.Platform
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

fun interface PlatformSignIn {
    suspend fun signIn(loginHint: String?, onAuthorized: () -> Unit)
}

class OAuthSignInHandler(
    private val signIn: OAuthSignIn,
    private val oauthPlatforms: Set<Platform>,
    private val platformSignIns: Map<Platform, PlatformSignIn> = emptyMap(),
    private val openUrl: (String) -> Unit = {},
    private val authHeader: suspend (Platform) -> String? = { null },
    private val afterAuthorized: () -> Unit = {},
    private val clock: Clock = Clock.System,
) : SignInHandler {

    override suspend fun signIn(
        platform: Platform,
        provider: OAuthProvider?,
        loginHint: String?,
        onAuthorized: () -> Unit,
    ) {
        platformSignIns[platform]?.let {
            it.signIn(loginHint, onAuthorized)
            return
        }
        if (platform !in oauthPlatforms) {
            throw UnsupportedOperationException("$platform not supported")
        }
        val oauthProvider = provider ?: when (platform) {
            Platform.TASKS_ORG -> OAuthProvider.GOOGLE
            Platform.GOOGLE_TASKS -> OAuthProvider.GOOGLE_TASKS
            Platform.MICROSOFT -> OAuthProvider.MICROSOFT
            else -> throw UnsupportedOperationException("$platform not supported")
        }
        val result = signIn.authorize(
            provider = oauthProvider,
            openUrl = openUrl,
            loginHint = loginHint,
            authHeader = authHeader(platform),
        )
        val authorizedAt = clock.now()
        onAuthorized()
        try {
            createAccount(platform, oauthProvider, loginHint, result, authorizedAt)
        } finally {
            afterAuthorized()
        }
    }

    private suspend fun createAccount(
        platform: Platform,
        provider: OAuthProvider,
        loginHint: String?,
        result: OAuthResult,
        authorizedAt: Instant,
    ) {
        try {
            withContext(NonCancellable) {
                when (platform) {
                    Platform.GOOGLE_TASKS -> signIn.createGoogleTasksAccount(result)
                    Platform.MICROSOFT -> signIn.createMicrosoftAccount(result)
                    else -> signIn.createAccount(provider, result)
                }
            }
        } catch (e: PaymentRequiredException) {
            throw PaymentRequiredException(
                resume = { onAuthorized ->
                    if (result.expired(authorizedAt, clock.now())) {
                        signIn(
                            platform = platform,
                            provider = provider,
                            loginHint = loginHint,
                            onAuthorized = onAuthorized,
                        )
                    } else {
                        onAuthorized()
                        try {
                            createAccount(platform, provider, loginHint, result, authorizedAt)
                        } finally {
                            afterAuthorized()
                        }
                    }
                },
                cause = e,
            )
        }
    }
}

private val EXPIRY_MARGIN = 60.seconds

private val DEFAULT_TOKEN_LIFETIME = 1.hours

private fun OAuthResult.expired(authorizedAt: Instant, now: Instant): Boolean {
    val expiresAt = listOfNotNull(
        authorizedAt + (expiresIn?.seconds ?: DEFAULT_TOKEN_LIFETIME),
        idToken?.expiresAt,
    ).min()
    return now >= expiresAt - EXPIRY_MARGIN
}

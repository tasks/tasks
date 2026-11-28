package org.tasks.auth

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verifyBlocking
import org.tasks.InMemoryDataStore
import org.tasks.data.dao.CaldavDao
import org.tasks.data.entity.CaldavAccount
import org.tasks.preferences.TasksPreferences
import org.tasks.security.Encryption
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

class MicrosoftSignInTest {
    private val events = mutableListOf<String>()

    private val caldavDao = mock<CaldavDao> {
        onBlocking { findMicrosoftAccount(any(), anyOrNull(), anyOrNull()) } doReturn null
        onBlocking { insert(any<CaldavAccount>()) } doSuspendableAnswer {
            events += "account added"
            1L
        }
    }

    private val encryption = mock<Encryption> {
        onBlocking { encrypt(any()) } doReturn "encrypted"
    }

    private var authorize: suspend () -> OAuthResult = {
        events += "authorized"
        microsoftResult()
    }

    private val signIn = TasksOAuthSignIn(
        caldavDao = caldavDao,
        encryption = encryption,
        serverEnvironment = TasksServerEnvironment(TasksPreferences(InMemoryDataStore())),
        clientFactory = mock(),
        purchaseClaim = null,
        pushTokenManager = mock(),
        analytics = mock(),
        oauthClient = TasksOAuthClient(HttpClient(MockEngine { respondError(HttpStatusCode.NotFound) })),
        redirect = mock(),
        nativeAuthorizers = mapOf(OAuthProvider.MICROSOFT to NativeAuthorizer { _, _ -> authorize() }),
    )

    @Test
    fun theSessionIsToldAfterAuthorizingAndBeforeTheAccountIsAdded() = runBlocking {
        signIn.signInToMicrosoft(openUrl = {}) { events += "onAuthorized" }

        assertEquals(listOf("authorized", "onAuthorized", "account added"), events)
    }

    @Test
    fun aFailedAuthorizationDoesNotTellTheSession() = runBlocking {
        val failure = IllegalStateException("boom")
        authorize = { throw failure }

        val e = runCatching { signIn.signInToMicrosoft(openUrl = {}) { events += "onAuthorized" } }
            .exceptionOrNull()

        assertEquals(failure, e)
        assertEquals(emptyList<String>(), events)
    }

    @Test
    fun aSignInWaitingOnAnotherMicrosoftSetupCanBeAbandoned() = runBlocking {
        val authorized = CompletableDeferred<Unit>()
        microsoftSetupLock.lock()
        try {
            val job = launch(Dispatchers.Default) {
                signIn.signInToMicrosoft(openUrl = {}) { authorized.complete(Unit) }
            }
            authorized.await()

            withTimeout(5_000) { job.cancelAndJoin() }

            assertTrue(job.isCancelled)
        } finally {
            microsoftSetupLock.unlock()
        }
        verifyBlocking(caldavDao, never()) { insert(any<CaldavAccount>()) }
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun microsoftResult() = OAuthResult(
        accessToken = "access-token",
        refreshToken = "refresh-token",
        tokenEndpoint = "https://login.microsoftonline.com/common/oauth2/v2.0/token",
        clientId = "client-id",
        idToken = IdToken(
            "header." + Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
                .encode("""{"sub":"1234","preferred_username":"alice@example.com"}""".toByteArray()) +
                ".signature"
        ),
        grantedScopes = "https://graph.microsoft.com/$MICROSOFT_TASKS_SCOPE",
    )
}

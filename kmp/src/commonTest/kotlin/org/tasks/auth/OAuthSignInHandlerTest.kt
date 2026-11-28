package org.tasks.auth

import kotlinx.coroutines.test.runTest
import org.tasks.compose.accounts.Platform
import org.tasks.data.entity.CaldavAccount
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class OAuthSignInHandlerTest {

    private val events = mutableListOf<String>()
    private val clock = object : Clock {
        var now = Instant.fromEpochSeconds(1_800_000_000)
        override fun now() = now
    }
    private var result = OAuthResult(accessToken = "access", tokenEndpoint = "https://idp.example/token", clientId = "client")

    private val signIn = object : OAuthSignIn {
        var failSetup = false
        var paymentsRequired = 0

        override suspend fun authorize(
            provider: OAuthProvider,
            openUrl: (String) -> Unit,
            loginHint: String?,
            authHeader: String?,
        ): OAuthResult {
            events += "authorize $provider hint=$loginHint header=$authHeader"
            openUrl("https://idp.example/authorize")
            return result
        }

        override suspend fun createAccount(provider: OAuthProvider, result: OAuthResult): CaldavAccount {
            events += "tasks.org $provider"
            if (failSetup) throw IllegalStateException("setup failed")
            if (paymentsRequired > 0) {
                paymentsRequired--
                throw PaymentRequiredException()
            }
            return CaldavAccount()
        }

        override suspend fun createGoogleTasksAccount(result: OAuthResult) {
            events += "google tasks"
        }

        override suspend fun createMicrosoftAccount(result: OAuthResult) {
            events += "microsoft"
        }
    }

    private fun handler(
        oauthPlatforms: Set<Platform> = setOf(Platform.TASKS_ORG, Platform.GOOGLE_TASKS, Platform.MICROSOFT),
        platformSignIns: Map<Platform, PlatformSignIn> = emptyMap(),
        authHeader: suspend (Platform) -> String? = { null },
    ) = OAuthSignInHandler(
        signIn = signIn,
        oauthPlatforms = oauthPlatforms,
        platformSignIns = platformSignIns,
        openUrl = { events += "open $it" },
        authHeader = authHeader,
        afterAuthorized = { events += "after" },
        clock = clock,
    )

    @Test
    fun tasksOrgDefaultsToGoogle() = runTest {
        handler().signIn(Platform.TASKS_ORG, onAuthorized = { events += "authorized" })

        assertEquals(
            listOf(
                "authorize GOOGLE hint=null header=null",
                "open https://idp.example/authorize",
                "authorized",
                "tasks.org GOOGLE",
                "after",
            ),
            events,
        )
    }

    @Test
    fun tasksOrgUsesTheChosenProviderAndHint() = runTest {
        handler().signIn(Platform.TASKS_ORG, provider = OAuthProvider.GITHUB, loginHint = "octocat")

        assertEquals("authorize GITHUB hint=octocat header=null", events.first())
        assertTrue("tasks.org GITHUB" in events)
    }

    @Test
    fun googleTasksSetsUpAGoogleTasksAccountWithThePlatformHeader() = runTest {
        handler(authHeader = { if (it == Platform.GOOGLE_TASKS) "Bearer jwt" else null })
            .signIn(Platform.GOOGLE_TASKS)

        assertEquals("authorize GOOGLE_TASKS hint=null header=Bearer jwt", events.first())
        assertTrue("google tasks" in events)
    }

    @Test
    fun microsoftSetsUpAMicrosoftAccount() = runTest {
        handler().signIn(Platform.MICROSOFT, loginHint = "user@example.com")

        assertEquals("authorize MICROSOFT hint=user@example.com header=null", events.first())
        assertTrue("microsoft" in events)
    }

    @Test
    fun aPlatformSignInReplacesTheOAuthFlow() = runTest {
        handler(
            oauthPlatforms = setOf(Platform.TASKS_ORG),
            platformSignIns = mapOf(
                Platform.GOOGLE_TASKS to PlatformSignIn { hint, onAuthorized ->
                    events += "device picker hint=$hint"
                    onAuthorized()
                },
            ),
        ).signIn(Platform.GOOGLE_TASKS, loginHint = "me@gmail.com", onAuthorized = { events += "authorized" })

        assertEquals(listOf("device picker hint=me@gmail.com", "authorized"), events)
    }

    @Test
    fun anUnsupportedPlatformIsRejectedBeforeAuthorizing() = runTest {
        val failure = runCatching {
            handler(oauthPlatforms = setOf(Platform.TASKS_ORG, Platform.GOOGLE_TASKS)).signIn(Platform.MICROSOFT)
        }.exceptionOrNull()

        assertTrue(failure is UnsupportedOperationException)
        assertTrue(events.isEmpty())
    }

    @Test
    fun aFailedSetupStillRunsTheAfterHook() = runTest {
        signIn.failSetup = true

        val failure = runCatching { handler().signIn(Platform.TASKS_ORG) }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
        assertEquals("after", events.last())
    }

    @Test
    fun paymentRequiredOffersAResumeThatOnlyRetriesTheSetup() = runTest {
        signIn.paymentsRequired = 1

        val failure = runCatching { handler().signIn(Platform.TASKS_ORG) }.exceptionOrNull()
        val resume = assertNotNull((failure as PaymentRequiredException).resume)
        events.clear()
        resume { events += "authorized" }

        assertEquals(listOf("authorized", "tasks.org GOOGLE", "after"), events)
    }

    @Test
    fun paymentRequiredKeepsTheServerFailureAsItsCause() = runTest {
        signIn.paymentsRequired = 1

        val failure = runCatching { handler().signIn(Platform.TASKS_ORG) }.exceptionOrNull()

        assertTrue(failure?.cause is PaymentRequiredException)
    }

    @Test
    fun aResumeThatStillNeedsPaymentCanBeResumedAgain() = runTest {
        signIn.paymentsRequired = 2
        val first = runCatching { handler().signIn(Platform.TASKS_ORG, provider = OAuthProvider.GITHUB) }
            .exceptionOrNull() as PaymentRequiredException

        val second = runCatching { first.resume!!.invoke {} }.exceptionOrNull() as PaymentRequiredException
        events.clear()
        second.resume!!.invoke {}

        assertEquals(listOf("tasks.org GITHUB", "after"), events)
    }

    @Test
    fun aResumeAfterTheTokenExpiredSignsInAgain() = runTest {
        result = result.copy(expiresIn = 3600)
        signIn.paymentsRequired = 1
        val failure = runCatching {
            handler().signIn(Platform.TASKS_ORG, provider = OAuthProvider.GITHUB, loginHint = "octocat")
        }.exceptionOrNull() as PaymentRequiredException
        events.clear()
        clock.now += 60.minutes

        failure.resume!!.invoke { events += "authorized" }

        assertEquals(
            listOf(
                "authorize GITHUB hint=octocat header=null",
                "open https://idp.example/authorize",
                "authorized",
                "tasks.org GITHUB",
                "after",
            ),
            events,
        )
    }

    @Test
    fun aResumeWhileTheTokenIsFreshSkipsTheBrowser() = runTest {
        result = result.copy(expiresIn = 3600)
        signIn.paymentsRequired = 1
        val failure = runCatching { handler().signIn(Platform.TASKS_ORG) }.exceptionOrNull() as PaymentRequiredException
        events.clear()
        clock.now += 30.minutes

        failure.resume!!.invoke {}

        assertEquals(listOf("tasks.org GOOGLE", "after"), events)
    }

    @Test
    fun aTokenWithoutAnExpiryIsTreatedAsExpiringAfterAnHour() = runTest {
        signIn.paymentsRequired = 1
        val failure = runCatching { handler().signIn(Platform.TASKS_ORG) }.exceptionOrNull() as PaymentRequiredException
        events.clear()
        clock.now += 60.minutes

        failure.resume!!.invoke {}

        assertEquals("authorize GOOGLE hint=null header=null", events.first())
    }

    @Test
    fun aTokenWithoutAnExpiryIsReusedWithinAnHour() = runTest {
        signIn.paymentsRequired = 1
        val failure = runCatching { handler().signIn(Platform.TASKS_ORG) }.exceptionOrNull() as PaymentRequiredException
        events.clear()
        clock.now += 30.minutes

        failure.resume!!.invoke {}

        assertEquals(listOf("tasks.org GOOGLE", "after"), events)
    }

    @Test
    fun anIdTokenThatExpiresBeforeTheAccessTokenSignsInAgain() = runTest {
        result = result.copy(
            expiresIn = 3600,
            idToken = idToken(exp = (clock.now + 10.minutes).epochSeconds),
        )
        signIn.paymentsRequired = 1
        val failure = runCatching { handler().signIn(Platform.TASKS_ORG) }.exceptionOrNull() as PaymentRequiredException
        events.clear()
        clock.now += 15.minutes

        failure.resume!!.invoke {}

        assertEquals("authorize GOOGLE hint=null header=null", events.first())
    }

    private fun idToken(exp: Long): IdToken {
        val payload = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
            .encode("""{"sub":"user","exp":$exp}""".encodeToByteArray())
        return IdToken("header.$payload.signature")
    }
}

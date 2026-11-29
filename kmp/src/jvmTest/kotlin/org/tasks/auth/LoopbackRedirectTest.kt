package org.tasks.auth

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URI

class LoopbackRedirectTest {

    @Test(timeout = 30_000)
    fun aLoopbackPathWithoutALeadingSlashStillFormsAValidRedirect() = runBlocking {
        val app = object : OAuthApp {
            override val issuer = "test"
            override val desktop = RegisteredClient(loopbackPath = "callback")
            override val ios = RegisteredClient()
            override val android = RegisteredClient()
        }

        val result = LoopbackRedirect(timeoutMillis = 20_000).await(
            app = app,
            openUrl = { redirectUri ->
                Thread {
                    (URI("$redirectUri?code=the-code").toURL().openConnection() as HttpURLConnection)
                        .apply { responseCode }
                        .disconnect()
                }.start()
            },
            authUrl = { it },
            expectedState = { null },
        )

        assertEquals("/callback", URI(result.redirectUri).path)
        assertEquals("the-code", result.code)
    }
}

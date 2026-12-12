package org.tasks.caldav

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.utils.EmptyContent
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DeleteTasksAccountResponseTest {
    private var request: HttpRequestData? = null

    @Test
    fun deletesTheAccount() = runTest {
        assertTrue(client(HttpStatusCode.OK, """{"deleted":true}""").deleteAccount())

        assertEquals(HttpMethod.Delete, request!!.method)
        assertEquals("https://tasks.org/api/account", request!!.url.toString())
    }

    @Test
    fun sendsNoBody() = runTest {
        client(HttpStatusCode.OK, """{"deleted":true}""").deleteAccount()

        assertEquals(EmptyContent, request!!.body)
    }

    @Test
    fun anythingElseIsAFailure() = runTest {
        listOf(
            HttpStatusCode.Unauthorized to "",
            HttpStatusCode.Forbidden to """{"error":"app_password"}""",
            HttpStatusCode.TooManyRequests to "",
            HttpStatusCode.InternalServerError to """{"error":"Internal server error"}""",
            HttpStatusCode.ServiceUnavailable to """{"error":"temporarily_unavailable"}""",
        ).forEach { (status, body) ->
            assertFalse(client(status, body).deleteAccount(), status.toString())
        }
    }

    private fun client(status: HttpStatusCode, body: String) = TasksClient(
        HttpClient(MockEngine { req ->
            request = req
            respond(body, status, headersOf("Content-Type", "application/json"))
        }),
        Url("https://tasks.org"),
    )
}

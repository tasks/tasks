package org.tasks.caldav

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DeleteTasksAccountResponseTest {
    private var request: HttpRequestData? = null

    @Test
    fun deletesTheAccount() = runTest {
        assertTrue(client(HttpStatusCode.OK, """{"deleted":true}""").deleteAccount("google_1"))

        assertEquals(HttpMethod.Delete, request!!.method)
        assertEquals("https://tasks.org/api/account", request!!.url.toString())
    }

    @Test
    fun namesTheAccountInAJsonBody() = runTest {
        client(HttpStatusCode.OK, """{"deleted":true}""").deleteAccount("google_1")

        val body = request!!.body as TextContent
        assertEquals(ContentType.Application.Json, body.contentType.withoutParameters())
        assertEquals(
            JsonObject(mapOf("confirm" to JsonPrimitive("google_1"))),
            Json.parseToJsonElement(body.text),
        )
    }

    @Test
    fun aRejectedCredentialMeansTheAccountIsGone() = runTest {
        assertTrue(client(HttpStatusCode.Unauthorized, "").deleteAccount("google_1"))
    }

    @Test
    fun anythingElseIsAFailure() = runTest {
        listOf(
            HttpStatusCode.Forbidden to """{"error":"app_password"}""",
            HttpStatusCode.BadRequest to """{"error":"confirm_mismatch"}""",
            HttpStatusCode.TooManyRequests to "",
            HttpStatusCode.InternalServerError to """{"error":"Internal server error"}""",
            HttpStatusCode.ServiceUnavailable to """{"error":"temporarily_unavailable"}""",
        ).forEach { (status, body) ->
            assertFalse(client(status, body).deleteAccount("google_1"), status.toString())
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

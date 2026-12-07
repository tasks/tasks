package org.tasks.caldav

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.statement.HttpResponsePipeline
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.cancel
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ClaimAppleSubscriptionTest {
    private var request: HttpRequestData? = null
    private val transaction = "eyJhbGciOiJFUzI1NiIsIng1YyI6W119.eyJwcm9kdWN0SWQiOiJhbm51YWxfMzAifQ.c2ln"

    @Test
    fun sendsTheSignedTransactionToTheAccount() = runTest {
        val result = client(
            HttpStatusCode.OK,
            """{"product":"annual_30","expires":1760000000000,"status":1}""",
        ).claimAppleSubscription(transaction)

        assertEquals(AppleSubscriptionResult.Claimed, result)
        assertEquals(HttpMethod.Post, request!!.method)
        assertEquals("/apple/subscription", request!!.url.encodedPath)
        val body = Json.parseToJsonElement((request!!.body as TextContent).text).jsonObject
        assertEquals(transaction, body["signed_transaction"]?.jsonPrimitive?.content)
    }

    @Test
    fun aTransactionThatDoesNotVerifyIsRefused() = runTest {
        assertEquals(
            AppleSubscriptionResult.InvalidTransaction,
            client(HttpStatusCode.BadRequest, """{"error":"invalid_transaction"}""")
                .claimAppleSubscription(transaction),
        )
    }

    @Test
    fun aSubscriptionBelowTheCloudFloorIsInsufficient() = runTest {
        assertEquals(
            AppleSubscriptionResult.InsufficientSubscription,
            client(HttpStatusCode.PaymentRequired, """{"error":"insufficient_subscription"}""")
                .claimAppleSubscription(transaction),
        )
    }

    @Test
    fun aRejectedPasswordIsUnauthorized() = runTest {
        assertEquals(
            AppleSubscriptionResult.Unauthorized,
            client(HttpStatusCode.Unauthorized, "").claimAppleSubscription(transaction),
        )
    }

    @Test
    fun aFamilySharedSubscriptionDoesNotFundAnAccount() = runTest {
        assertEquals(
            AppleSubscriptionResult.FamilyShared,
            client(HttpStatusCode.PaymentRequired, """{"error":"family_shared_subscription"}""")
                .claimAppleSubscription(transaction),
        )
    }

    @Test
    fun aSubscriptionFundingAnotherAccountNamesIt() = runTest {
        assertEquals(
            AppleSubscriptionResult.TokenInUse("b**@e**.com"),
            client(
                HttpStatusCode.PaymentRequired,
                """{"error":"purchase_token_in_use","existing_account":"b**@e**.com"}""",
            ).claimAppleSubscription(transaction),
        )
    }

    @Test
    fun anAccountWithNoAddressToMaskNamesNobody() = runTest {
        assertEquals(
            AppleSubscriptionResult.TokenInUse(""),
            client(HttpStatusCode.PaymentRequired, """{"error":"purchase_token_in_use"}""")
                .claimAppleSubscription(transaction),
        )
    }

    @Test
    fun anAccountWithANullAddressNamesNobody() = runTest {
        assertEquals(
            AppleSubscriptionResult.TokenInUse(""),
            client(
                HttpStatusCode.PaymentRequired,
                """{"error":"purchase_token_in_use","existing_account":null}""",
            ).claimAppleSubscription(transaction),
        )
    }

    @Test
    fun aLapsedSubscriptionIsNoSubscription() = runTest {
        assertEquals(
            AppleSubscriptionResult.NoSubscription,
            client(HttpStatusCode.PaymentRequired, """{"error":"no_subscription"}""")
                .claimAppleSubscription(transaction),
        )
    }

    @Test
    fun anUnreachableAppStoreIsWorthRetrying() = runTest {
        assertEquals(
            AppleSubscriptionResult.Unavailable,
            client(HttpStatusCode.ServiceUnavailable, """{"error":"app_store_unavailable"}""")
                .claimAppleSubscription(transaction),
        )
    }

    @Test
    fun aRateLimitedClaimIsWorthRetrying() = runTest {
        assertEquals(
            AppleSubscriptionResult.Unavailable,
            client(HttpStatusCode.TooManyRequests, """{"error":"rate_limited"}""")
                .claimAppleSubscription(transaction),
        )
    }

    @Test
    fun anythingElseIsAFailure() = runTest {
        assertEquals(
            AppleSubscriptionResult.Failed,
            client(HttpStatusCode.InternalServerError, "").claimAppleSubscription(transaction),
        )
    }

    @Test
    fun aConnectionThatDropsMidBodyIsAFailure() = runTest {
        assertEquals(
            AppleSubscriptionResult.Failed,
            droppedBodyClient(HttpStatusCode.OK).claimAppleSubscription(transaction),
        )
    }

    @Test
    fun aConnectionThatDropsMidPaymentRequiredBodyIsAFailure() = runTest {
        assertEquals(
            AppleSubscriptionResult.Failed,
            droppedBodyClient(HttpStatusCode.PaymentRequired).claimAppleSubscription(transaction),
        )
    }

    @Test
    fun anUnreachableServerIsAFailure() = runTest {
        val client = TasksClient(
            HttpClient(MockEngine { throw IOException("offline") }),
            Url("https://caldav.example.com"),
        )

        assertEquals(AppleSubscriptionResult.Failed, client.claimAppleSubscription(transaction))
    }

    @Test
    fun anAccountWithNoServerIsAFailure() = runTest {
        var called = false
        val client = TasksClient(
            HttpClient(MockEngine {
                called = true
                respond("", HttpStatusCode.OK)
            }),
            null,
        )

        assertEquals(AppleSubscriptionResult.Failed, client.claimAppleSubscription(transaction))
        assertFalse(called)
    }

    @Test
    fun theSyncGatesOwnPurchaseTokenExceptionIsAnswerEnough() = runTest {
        val client = TasksClient(
            HttpClient(MockEngine { req ->
                request = req
                respond(
                    """{"error":"purchase_token_in_use","existing_account":"b**@e**.com"}""",
                    HttpStatusCode.PaymentRequired,
                    headersOf("Content-Type", "application/json"),
                )
            }) {
                install(TasksBasicAuth(user = "alice", token = "s3cret", tosVersion = 0))
            },
            Url("https://caldav.example.com"),
        )

        assertEquals(
            AppleSubscriptionResult.TokenInUse("b**@e**.com"),
            client.claimAppleSubscription(transaction),
        )
        assertEquals(HttpMethod.Post, request!!.method)
        assertEquals("/apple/subscription", request!!.url.encodedPath)
    }

    @Test
    fun aPaymentRequiredBodyThatCannotBeReadIsAFailure() = runTest {
        assertEquals(
            AppleSubscriptionResult.Failed,
            unreadableBodyClient(HttpStatusCode.PaymentRequired).claimAppleSubscription(transaction),
        )
    }

    @Test
    fun aNullAddressThroughTheSyncGateNamesNobody() = runTest {
        assertEquals(
            AppleSubscriptionResult.TokenInUse(""),
            gatedClient("""{"error":"purchase_token_in_use","existing_account":null}""")
                .claimAppleSubscription(transaction),
        )
    }

    private fun gatedClient(body: String) = TasksClient(
        HttpClient(MockEngine { req ->
            request = req
            respond(body, HttpStatusCode.PaymentRequired, headersOf("Content-Type", "application/json"))
        }) {
            install(TasksBasicAuth(user = "alice", token = "s3cret", tosVersion = 0))
        },
        Url("https://caldav.example.com"),
    )

    private fun droppedBodyClient(status: HttpStatusCode) = TasksClient(
        HttpClient(MockEngine {
            respond(
                ByteChannel().apply { cancel(IOException("connection reset")) },
                status,
                headersOf("Content-Type", "application/json"),
            )
        }) {
            install(TasksBasicAuth(user = "alice", token = "s3cret", tosVersion = 0))
        },
        Url("https://caldav.example.com"),
    )

    private fun unreadableBodyClient(status: HttpStatusCode) = TasksClient(
        HttpClient(MockEngine {
            respond(
                """{"error":"purchase_token_in_use"}""",
                status,
                headersOf("Content-Type", "application/json"),
            )
        }).apply {
            responsePipeline.intercept(HttpResponsePipeline.Receive) { throw IOException("unreadable body") }
        },
        Url("https://caldav.example.com"),
    )

    private fun client(status: HttpStatusCode, body: String) = TasksClient(
        HttpClient(MockEngine { req ->
            request = req
            respond(body, status, headersOf("Content-Type", "application/json"))
        }),
        Url("https://caldav.example.com"),
    )
}

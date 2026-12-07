package org.tasks.caldav

import at.bitfire.dav4jvm.ktor.exception.HttpException
import at.bitfire.dav4jvm.ktor.resolve
import co.touchlab.kermit.Logger
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.http.parameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.tasks.http.errorCode
import org.tasks.http.jsonField
import org.tasks.http.translateExceptions

class TasksClient(
        httpClient: HttpClient,
        private val httpUrl: Url?
) : CaldavClient(httpClient, httpUrl), TasksAccountClient {
    override suspend fun generateNewPassword(description: String?): JsonObject? = translateExceptions {
        withContext(Dispatchers.IO) {
            val url = httpUrl?.resolve(ENDPOINT_PASSWORDS) ?: return@withContext null
            httpClient
                .post(url) {
                    setBody(FormDataContent(parameters {
                        if (!description.isNullOrBlank()) {
                            append(FORM_DESCRIPTION, description)
                        }
                    }))
                }
                .checkSuccess()
                .json()
        }
    }

    override suspend fun deletePassword(id: Int): Unit = translateExceptions {
        withContext(Dispatchers.IO) {
            val url = httpUrl?.resolve(ENDPOINT_PASSWORDS) ?: return@withContext
            httpClient
                .delete(url) {
                    setBody(FormDataContent(parameters { append(FORM_SESSION_ID, id.toString()) }))
                }
                .checkSuccess()
        }
    }

    override suspend fun registerPushToken(token: String, provider: String?): Unit = translateExceptions {
        withContext(Dispatchers.IO) {
            val url = httpUrl?.resolve(ENDPOINT_PUSH_TOKEN) ?: return@withContext
            val body = buildMap {
                put("token", JsonPrimitive(token))
                provider?.let { put("provider", JsonPrimitive(it)) }
            }
            httpClient
                .post(url) {
                    contentType(ContentType.Application.Json)
                    setBody(JsonObject(body).toString())
                }
                .checkSuccess()
        }
    }

    override suspend fun unregisterPushToken(token: String): Unit = translateExceptions {
        withContext(Dispatchers.IO) {
            val url = httpUrl?.resolve(ENDPOINT_PUSH_TOKEN) ?: return@withContext
            httpClient
                .delete(url) {
                    contentType(ContentType.Application.Json)
                    setBody(JsonObject(mapOf("token" to JsonPrimitive(token))).toString())
                }
                .checkSuccess()
        }
    }

    override suspend fun getAccount(): String? = translateExceptions {
        withContext(Dispatchers.IO) {
            val url = httpUrl?.resolve(ENDPOINT_ACCOUNT) ?: return@withContext null
            httpClient
                .get(url)
                .checkSuccess()
                .bodyAsText()
        }
    }

    override suspend fun regenerateInboundEmail(): JsonObject? = translateExceptions {
        withContext(Dispatchers.IO) {
            val url = httpUrl?.resolve(ENDPOINT_INBOUND_EMAIL) ?: return@withContext null
            httpClient
                .post(url) {
                    contentType(ContentType.Application.Json)
                    setBody(JsonObject(mapOf("regenerate" to JsonPrimitive(true))).toString())
                }
                .checkSuccess()
                .json()
        }
    }

    override suspend fun setInboundCalendar(calendar: String?): JsonObject? = translateExceptions {
        withContext(Dispatchers.IO) {
            val url = httpUrl?.resolve(ENDPOINT_INBOUND_EMAIL) ?: return@withContext null
            httpClient
                .post(url) {
                    contentType(ContentType.Application.Json)
                    setBody(
                        JsonObject(mapOf(
                            "calendar" to if (calendar != null) JsonPrimitive(calendar) else JsonNull
                        )).toString()
                    )
                }
                .checkSuccess()
                .json()
        }
    }

    override suspend fun claimStripeSubscription(purchaseJwt: String): StripeSubscriptionResult =
        when (val reply = postClaim(ENDPOINT_STRIPE_SUBSCRIPTION, "purchase_jwt", purchaseJwt)) {
            ClaimReply.Failed -> StripeSubscriptionResult.Failed
            is ClaimReply.TokenInUse -> StripeSubscriptionResult.TokenInUse(reply.existingAccount)
            is ClaimReply.Answered -> when (reply.status) {
                in 200..299 -> StripeSubscriptionResult.Claimed
                400 -> StripeSubscriptionResult.InvalidPurchaseJwt
                401 -> StripeSubscriptionResult.Unauthorized
                402 -> when (reply.error) {
                    ERROR_INSUFFICIENT_SUBSCRIPTION -> StripeSubscriptionResult.InsufficientSubscription
                    else -> StripeSubscriptionResult.NoSubscription
                }
                404 -> StripeSubscriptionResult.UnknownPurchase
                409 -> StripeSubscriptionResult.AlreadyLinked
                429, 503 -> StripeSubscriptionResult.Unavailable
                else -> {
                    Logger.w(tag = TAG) { "Stripe claim failed: HTTP ${reply.status}" }
                    StripeSubscriptionResult.Failed
                }
            }
        }

    override suspend fun deleteAccount(confirm: String): Boolean = translateExceptions {
        withContext(Dispatchers.IO) {
            val url = httpUrl?.resolve(ENDPOINT_ACCOUNT) ?: return@withContext false
            val response = httpClient.delete(url) {
                contentType(ContentType.Application.Json)
                setBody(JsonObject(mapOf("confirm" to JsonPrimitive(confirm))).toString())
            }
            val status = response.status.value
            when {
                response.status.isSuccess() -> {
                    Logger.i(tag = TAG) { "Deleted account: HTTP $status" }
                    true
                }
                response.status == HttpStatusCode.Unauthorized -> {
                    Logger.i(tag = TAG) { "Delete account got HTTP 401, treating the account as already deleted" }
                    true
                }
                else -> {
                    Logger.w(tag = TAG) { "Delete account failed: HTTP $status ${response.bodyAsText().take(500)}" }
                    false
                }
            }
        }
    }

    override suspend fun claimAppleSubscription(signedTransaction: String): AppleSubscriptionResult =
        when (val reply = postClaim(ENDPOINT_APPLE_SUBSCRIPTION, "signed_transaction", signedTransaction)) {
            ClaimReply.Failed -> AppleSubscriptionResult.Failed
            is ClaimReply.TokenInUse -> AppleSubscriptionResult.TokenInUse(reply.existingAccount)
            is ClaimReply.Answered -> when (reply.status) {
                in 200..299 -> AppleSubscriptionResult.Claimed
                400 -> AppleSubscriptionResult.InvalidTransaction
                401 -> AppleSubscriptionResult.Unauthorized
                402 -> when (reply.error) {
                    ERROR_INSUFFICIENT_SUBSCRIPTION -> AppleSubscriptionResult.InsufficientSubscription
                    "family_shared_subscription" -> AppleSubscriptionResult.FamilyShared
                    else -> AppleSubscriptionResult.NoSubscription
                }
                429, 503 -> AppleSubscriptionResult.Unavailable
                else -> {
                    Logger.w(tag = TAG) { "App Store claim failed: HTTP ${reply.status}" }
                    AppleSubscriptionResult.Failed
                }
            }
        }

    private sealed interface ClaimReply {
        data class Answered(val status: Int, val error: String?) : ClaimReply

        data class TokenInUse(val existingAccount: String) : ClaimReply

        data object Failed : ClaimReply
    }

    private suspend fun postClaim(endpoint: String, field: String, value: String): ClaimReply =
        withContext(Dispatchers.IO) {
            val url = httpUrl?.resolve(endpoint) ?: return@withContext ClaimReply.Failed
            val response = try {
                httpClient.post(url) {
                    contentType(ContentType.Application.Json)
                    setBody(JsonObject(mapOf(field to JsonPrimitive(value))).toString())
                }
            } catch (e: PurchaseTokenInUseException) {
                return@withContext ClaimReply.TokenInUse(e.existingAccount)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                Logger.w(e, tag = TAG) { "$endpoint claim failed" }
                return@withContext ClaimReply.Failed
            } catch (e: Exception) {
                Logger.e(e, tag = TAG) { "$endpoint claim failed" }
                return@withContext ClaimReply.Failed
            }
            val status = response.status.value
            if (status != 402) {
                return@withContext ClaimReply.Answered(status, null)
            }
            val body = response.bodyOrNull() ?: return@withContext ClaimReply.Failed
            when (val error = body.errorCode()) {
                "purchase_token_in_use" ->
                    ClaimReply.TokenInUse(body.jsonField("existing_account").orEmpty())
                else -> ClaimReply.Answered(status, error)
            }
        }

    private suspend fun HttpResponse.checkSuccess(): HttpResponse {
        if (!status.isSuccess()) {
            throw HttpException.fromResponse(this)
        }
        return this
    }

    private suspend fun HttpResponse.bodyOrNull(): String? = try {
        bodyAsText()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Logger.w(e, tag = TAG) { "Unreadable HTTP ${status.value} body" }
        null
    }

    private suspend fun HttpResponse.json(): JsonObject =
        Json.parseToJsonElement(bodyAsText()).jsonObject

    companion object {
        private const val TAG = "TasksClient"
        private const val ENDPOINT_ACCOUNT = "/api/account"
        private const val ENDPOINT_APPLE_SUBSCRIPTION = "/apple/subscription"
        private const val ENDPOINT_PASSWORDS = "/app-passwords"
        private const val ENDPOINT_PUSH_TOKEN = "/push-token"
        private const val ENDPOINT_INBOUND_EMAIL = "/inbound-email"
        private const val ENDPOINT_STRIPE_SUBSCRIPTION = "/stripe/subscription"
        private const val FORM_DESCRIPTION = "description"
        private const val FORM_SESSION_ID = "session_id"
        private const val ERROR_INSUFFICIENT_SUBSCRIPTION = "insufficient_subscription"
    }
}

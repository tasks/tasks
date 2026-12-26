package org.tasks.caldav.push

import at.bitfire.dav4jvm.HttpUtils
import at.bitfire.dav4jvm.XmlUtils
import at.bitfire.dav4jvm.XmlUtils.propertyName
import at.bitfire.dav4jvm.ktor.Response
import at.bitfire.dav4jvm.property.push.PushMessage
import at.bitfire.dav4jvm.property.push.PushTransports
import at.bitfire.dav4jvm.property.push.SupportedTriggers
import at.bitfire.dav4jvm.property.push.Topic
import at.bitfire.dav4jvm.property.push.WebDAVPush
import at.bitfire.dav4jvm.property.push.WebPush
import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.delete
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import kotlinx.serialization.Serializable
import java.io.StringReader
import java.net.URI
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale

@Serializable
internal data class Target(val url: String, val topic: String, val vapid: String)

@Serializable
internal data class Endpoint(val url: String, val publicKey: String, val auth: String)

@Serializable
internal data class Lease(val target: Target, val location: String, val expires: Long, val renewAt: Long)

internal fun https(url: String): URI? = runCatching { URI(url) }.getOrNull()?.takeIf {
    it.scheme.equals("https", true) && it.host != null && it.userInfo == null && it.fragment == null
}

private fun sameOrigin(home: String, url: String): Boolean {
    val origin = https(home) ?: return false
    val target = https(url) ?: return false
    fun URI.portOrDefault() = if (port == -1) 443 else port
    return origin.host.equals(target.host, true) && origin.portOrDefault() == target.portOrDefault()
}

private fun validKey(key: String): Boolean = key.length == 87 && runCatching {
    val bytes = Base64.getUrlDecoder().decode(key)
    bytes.size == 65 && bytes.first().toInt() == 4
}.getOrDefault(false)

internal fun Endpoint.valid() = https(url) != null && validKey(publicKey) &&
    auth.matches(Regex("[A-Za-z0-9_-]{22}"))

internal fun Response.pushTarget(home: String): Target? {
    val url = href.toString()
    if (!sameOrigin(home, url)) return null
    val topic = this[Topic::class]?.topic?.takeIf { it.isNotBlank() } ?: return null
    // dav_push 1.0.3 advertises transports but omits supported-triggers and key type.
    this[SupportedTriggers::class]?.let {
        val update = it.contentUpdate ?: return null
        if (update.depth?.depth == 0) return null
    }
    val web = this[PushTransports::class]?.transports?.filterIsInstance<WebPush>()?.singleOrNull()
    val key = web?.vapidPublicKey ?: return null
    if (key.type != null && key.type != "p256ecdsa") return null
    return Target(url, topic, key.key?.takeIf(::validKey) ?: return null)
}

internal fun parseHint(bytes: ByteArray): PushMessage? {
    if (bytes.size !in 1..4096) return null
    return runCatching {
        val text = bytes.decodeToString(throwOnInvalidSequence = true)
        if ("<!" in text) return null
        val xml = XmlUtils.newPullParser()
        xml.setInput(StringReader(text))
        xml.nextTag()
        if (xml.propertyName() != WebDAVPush.PushMessage) return null
        val message = PushMessage.Factory.create(xml)
        if (message.contentUpdate == null || message.topic?.topic.isNullOrBlank()) return null
        if (xml.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) return null
        message
    }.getOrNull()
}

internal fun expiresAt(header: String?): Long? {
    if (header == null) return null
    // Nextcloud dav_push 1.0.3 formats the zone as "+0000+".
    if (header.endsWith('+')) {
        return runCatching {
            OffsetDateTime.parse(header, DateTimeFormatter.ofPattern(
                "EEE, dd MMM uuuu HH:mm:ss xx'+'", Locale.US
            )).toInstant().toEpochMilli()
        }.getOrNull()
    }
    return HttpUtils.parseDate(header)?.toEpochMilliseconds()
}

internal fun subscriptionUrl(collection: String, location: String): String? {
    val resolved = runCatching { URI(collection).resolve(location).normalize() }.getOrNull() ?: return null
    // Never send authenticated DELETE to a DAV collection, an arbitrary origin or a redirect.
    if (!sameOrigin(collection, resolved.toString()) || resolved.query != null ||
        !resolved.rawPath.matches(Regex(".*/apps/dav_push/subscriptions/[0-9]+")) ||
        resolved.rawPath == URI(collection).rawPath) return null
    return resolved.toString()
}

internal class RegistrationFailure(val status: Int, val retryAfter: Long? = null) : Exception()

internal suspend fun HttpClient.subscribe(target: Target, endpoint: Endpoint, now: Long): Lease {
    require(endpoint.valid())
    val resource = endpoint.url.replace("&", "&amp;")
    val response = post(target.url) {
        timeout { requestTimeoutMillis = 15_000 }
        contentType(ContentType.Application.Xml)
        setBody("""
            <push-register xmlns="${WebDAVPush.NS_WEBDAV_PUSH}" xmlns:d="DAV:">
              <subscription><web-push-subscription>
                <push-resource>$resource</push-resource>
                <content-encoding>aes128gcm</content-encoding>
                <subscription-public-key type="p256dh">${endpoint.publicKey}</subscription-public-key>
                <auth-secret>${endpoint.auth}</auth-secret>
              </web-push-subscription></subscription>
              <trigger><content-update><d:depth>infinity</d:depth></content-update></trigger>
            </push-register>
        """.trimIndent())
    }
    if (response.status.value !in listOf(201, 204)) {
        throw response.failure(now)
    }
    val location = response.headers[HttpHeaders.Location]?.let { subscriptionUrl(target.url, it) }
        ?: throw RegistrationFailure(400)
    val expires = expiresAt(response.headers[HttpHeaders.Expires])
    if (expires == null || expires <= now) {
        unsubscribe(location)
        throw RegistrationFailure(400)
    }
    return Lease(target, location, expires, expires - minOf(43_200_000L, (expires - now) / 2))
}

internal suspend fun HttpClient.unsubscribe(location: String) {
    val response = delete(location) { timeout { requestTimeoutMillis = 10_000 } }
    if (response.status.value !in listOf(200, 204, 404, 410)) {
        throw response.failure(System.currentTimeMillis())
    }
}

private fun HttpResponse.failure(now: Long): RegistrationFailure {
    val retry = headers[HttpHeaders.RetryAfter]
    val deadline = retry?.toLongOrNull()?.takeIf { it in 0..604800 }?.let { now + it * 1000 }
        ?: expiresAt(retry)
    return RegistrationFailure(status.value, deadline)
}

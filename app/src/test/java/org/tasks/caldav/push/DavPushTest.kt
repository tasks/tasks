package org.tasks.caldav.push

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.HttpTimeout
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import org.tasks.data.entity.CaldavAccount
import java.time.Instant

class DavPushTest {
    private val home = "https://cloud.example/dav/alice/"
    private val endpoint = Endpoint("https://push.example/a?b=1&c=2", "BA" + "A".repeat(85), "a".repeat(22))
    private val target = Target(home + "tasks/", "calendar-3", endpoint.publicKey)
    private val path = "/apps/dav_push/subscriptions/1"
    private val url = "https://cloud.example$path"
    private val lease = Lease(target, url, 1000, 500)
    private val state = Registration("a", home, "alice", targets = listOf(target),
        endpoint = endpoint, leases = listOf(lease))

    @Test fun registrationSurvivesRestartAndIsScopedToOneIdentity() {
        val saved = Json.decodeFromString<Registration>(Json.encodeToString(state))
        assertEquals(state, saved)
        val account = CaldavAccount(uuid = "a", username = "alice", url = home)
        assertTrue(saved.matches(account))
        assertFalse(saved.matches(account.copy(uuid = "b")))
        assertFalse(saved.matches(account.copy(url = "https://other.example/")))
        assertFalse(saved.matches(account.copy(username = "bob")))
        assertFalse(saved.matches(account.copy(accountType = CaldavAccount.TYPE_TASKS)))
        assertFalse(saved.accepts("other", target.topic, 1))
        assertFalse(saved.accepts(saved.instance, "unknown", 1))
        assertFalse(saved.copy(enabled = false).accepts(saved.instance, target.topic, 1))
        assertFalse(saved.accepts(saved.instance, target.topic, 1000))
        assertTrue(saved.accepts(saved.instance, target.topic, 999))
    }

    @Test fun renewalsAndEndpointRotation() {
        assertTrue(state.due(499).isEmpty())
        assertEquals(listOf(target), state.due(500))
        assertEquals(state, state.replace(endpoint))
        val rotated = state.replace(endpoint.copy(auth = "b".repeat(22)))
        assertEquals(setOf(url), rotated.retired)
        assertTrue(rotated.leases.isEmpty())
        assertEquals(listOf(target), rotated.due(1))
        assertFalse(rotated.accepts(state.instance, target.topic, 1))
    }

    @Test fun collectionRemovalAndVapidChangeInvalidateOldDelivery() {
        val removed = state.discover(emptyList())
        val changed = state.discover(listOf(target.copy(vapid = "replacement")))
        for (next in listOf(removed, changed)) {
            assertNotEquals(state.instance, next.instance)
            assertNull(next.endpoint)
            assertEquals(setOf(url), next.retired)
            assertFalse(next.accepts(state.instance, target.topic, 1))
        }
        assertEquals(state, state.discover(listOf(target.copy(vapid = "other"), target, target)))
    }

    @Test fun optionalPushPreservesRetryDetailsAndPropagatesCancellation() = runBlocking {
        val throttled = RegistrationFailure(429, 300_000)
        assertSame(throttled, optionalPush { throw throttled })
        assertNull(optionalPush {})
        val cancelled = CancellationException("cancelled")
        assertSame(cancelled, runCatching { optionalPush { throw cancelled } }.exceptionOrNull())
    }

    @Test fun failuresBackOffAndRespectRetryAfter() {
        val once = state.failed(100, RegistrationFailure(503))
        assertEquals(60_100L, once.retryAt)
        assertEquals(120_100L, once.failed(100, RegistrationFailure(503)).retryAt)
        assertEquals(300_000L, state.failed(100, RegistrationFailure(429, 300_000)).retryAt)
        assertEquals(86_400_100L, state.failed(100, RegistrationFailure(403)).retryAt)
    }

    @Test fun duplicateWindowIsLocalToInstanceAndTopic() {
        val seen = RecentHints()
        seen.record("a", "topic", "2", 100)
        assertTrue(seen.duplicate("a", "topic", "2", 101))
        assertFalse(seen.duplicate("b", "topic", "2", 101))
        assertFalse(seen.duplicate("a", "another", "2", 101))
        assertFalse(seen.duplicate("a", "topic", "3", 101))
        assertFalse(seen.duplicate("a", "topic", null, 101))
        assertFalse(seen.duplicate("a", "topic", "2", 60_101))
    }

    @Test fun parseOnlyContentUpdates() {
        val xml = """<push-message xmlns="https://bitfire.at/webdav-push">
            <topic>calendar-3</topic><content-update><sync-token xmlns="DAV:">2</sync-token></content-update>
            </push-message>"""
        val hint = parseHint(xml.encodeToByteArray())
        assertEquals(target.topic, hint?.topic?.topic)
        assertEquals("2", hint?.contentUpdate?.syncToken?.token)
        for (bad in listOf("", "x".repeat(4097), "<!DOCTYPE x>$xml", xml + xml,
            xml.replace("content-update", "property-update"), xml.replace("topic", "unknown"),
            xml.replace("push-message", "other"), xml.dropLast(5))) {
            assertNull(parseHint(bad.encodeToByteArray()))
        }
    }

    @Test fun rejectUnsafeEndpointsAndDeleteLocations() {
        assertTrue(endpoint.valid())
        assertFalse(endpoint.copy(url = "http://push.example/").valid())
        assertFalse(endpoint.copy(auth = "missing").valid())
        assertFalse(endpoint.copy(publicKey = "not-a-key").valid())
        assertEquals(url, subscriptionUrl(home, path))
        for (bad in listOf("https://evil.example$path", "//cloud.example:444$path",
            "https://user@cloud.example$path", home, "/dav/alice/task.ics", "/dav/alice/subscriptions/1", "$path?x", "$path%2f..")) {
            assertNull(subscriptionUrl(home, bad))
        }
    }

    @Test fun nextcloudWireFormatAndIdempotentDelete() = runBlocking {
        val now = Instant.parse("2027-01-02T15:12:10Z").toEpochMilli()
        val engine = MockEngine { request ->
            when (request.method) {
                HttpMethod.Post -> {
                    assertEquals(target.url, request.url.toString())
                    val body = request.body.toByteArray().decodeToString()
                    assertTrue(body.contains("b=1&amp;c=2"))
                    assertTrue(body.contains("<content-encoding>aes128gcm</content-encoding>"))
                    assertTrue(body.contains("<d:depth>infinity</d:depth>"))
                    respond("", HttpStatusCode.Created, headersOf(
                        HttpHeaders.Location to listOf(path),
                        HttpHeaders.Expires to listOf("Sat, 02 Jan 2027 15:13:10 +0000+"),
                    ))
                }
                HttpMethod.Delete -> {
                    assertEquals(url, request.url.toString())
                    respond("", HttpStatusCode.NotFound)
                }
                else -> error("Unexpected method")
            }
        }
        HttpClient(engine) { install(HttpTimeout) }.use {
            val actual = it.subscribe(target, endpoint, now)
            assertEquals(now + 60_000, actual.expires)
            assertEquals(now + 30_000, actual.renewAt)
            assertEquals(expiresAt("Sat, 02 Jan 2027 15:13:10 GMT"), actual.expires)
            it.unsubscribe(actual.location)
        }
    }

    @Test fun serverThrottlingDoesNotCreateALease() = runBlocking {
        val engine = MockEngine {
            respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "300"))
        }
        HttpClient(engine) { install(HttpTimeout) }.use {
            val failure = runCatching { it.subscribe(target, endpoint, 500L) }.exceptionOrNull()
            assertEquals(300_500L, (failure as RegistrationFailure).retryAfter)
        }
    }
}

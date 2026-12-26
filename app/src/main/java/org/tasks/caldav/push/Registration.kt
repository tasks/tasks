package org.tasks.caldav.push

import kotlinx.serialization.Serializable
import org.tasks.data.entity.CaldavAccount
import java.util.UUID
import java.util.concurrent.TimeUnit.HOURS
import java.util.concurrent.TimeUnit.MINUTES

@Serializable
internal data class Registration(
    val account: String,
    val home: String,
    val username: String?,
    val instance: String = UUID.randomUUID().toString(),
    val enabled: Boolean = true,
    val targets: List<Target> = emptyList(),
    val endpoint: Endpoint? = null,
    val leases: List<Lease> = emptyList(),
    val retired: Set<String> = emptySet(),
    val retryAt: Long = 0,
    val failures: Int = 0,
) {
    fun matches(value: CaldavAccount) = value.isCaldavAccount && !value.isTasksOrg &&
        account == value.uuid && home == value.url && username == value.username

    fun discover(found: List<Target>): Registration {
        // One distributor instance per account and VAPID key. Never share across servers.
        val key = targets.firstOrNull()?.vapid?.takeIf { k -> found.any { it.vapid == k } }
            ?: found.firstOrNull()?.vapid
        val next = found.filter { it.vapid == key }.distinctBy { it.url }
        val changed = targets.firstOrNull()?.vapid != key && targets.isNotEmpty()
        val old = leases.filter { it.target !in next }
        return copy(
            instance = if (changed) UUID.randomUUID().toString() else instance,
            targets = next,
            endpoint = if (changed) null else endpoint,
            leases = leases - old.toSet(),
            retired = retired + old.map { it.location },
        )
    }

    fun replace(value: Endpoint?): Registration {
        if (endpoint == value) return this
        return copy(endpoint = value, leases = emptyList(), retired = retired + leases.map { it.location })
    }

    fun accepts(instance: String, topic: String, now: Long) =
        enabled && this.instance == instance && leases.any { it.target.topic == topic && it.expires > now }

    fun due(now: Long) = targets.filter { target ->
        leases.none { it.target == target && it.renewAt > now }
    }

    fun failed(now: Long, cause: Exception): Registration {
        val error = cause as? RegistrationFailure
        val delay = if (error != null && error.status in 400..499 && error.status != 429) {
            HOURS.toMillis(24)
        } else {
            MINUTES.toMillis(1L shl failures.coerceAtMost(8))
        }
        return copy(
            failures = failures + 1,
            retryAt = maxOf(now + delay, error?.retryAfter ?: 0),
        )
    }
}

/** Called with the manager lock held. Only DAV itself advances the stored sync token. */
internal class RecentHints {
    private val seen = mutableMapOf<Pair<String, String>, Pair<String, Long>>()

    fun duplicate(instance: String, topic: String, token: String?, now: Long): Boolean {
        seen.entries.removeAll { now - it.value.second !in 0..60_000 }
        return token != null && seen[instance to topic]?.first == token
    }

    fun record(instance: String, topic: String, token: String?, now: Long) {
        if (token != null) seen[instance to topic] = token to now
    }
}

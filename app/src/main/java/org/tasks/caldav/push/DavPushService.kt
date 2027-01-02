package org.tasks.caldav.push

import dagger.hilt.android.AndroidEntryPoint
import org.unifiedpush.android.connector.FailedReason
import org.unifiedpush.android.connector.PushService
import org.unifiedpush.android.connector.data.PushEndpoint
import org.unifiedpush.android.connector.data.PushMessage
import javax.inject.Inject

@AndroidEntryPoint
class DavPushService : PushService() {
    @Inject lateinit var manager: DavPushManager

    override fun onNewEndpoint(endpoint: PushEndpoint, instance: String) {
        if (endpoint.temporary) return
        val keys = endpoint.pubKeySet ?: return
        manager.dispatch { endpoint(instance, Endpoint(endpoint.url, keys.pubKey, keys.auth)) }
    }

    override fun onMessage(message: PushMessage, instance: String) {
        if (message.decrypted) manager.dispatch { message(instance, message.content) }
    }

    override fun onRegistrationFailed(reason: FailedReason, instance: String) {
        val removed = reason == FailedReason.ACTION_REQUIRED || reason == FailedReason.VAPID_REQUIRED
        manager.dispatch { unavailable(instance, removed) }
    }

    override fun onUnregistered(instance: String) {
        manager.dispatch { unavailable(instance, removed = true) }
    }
}

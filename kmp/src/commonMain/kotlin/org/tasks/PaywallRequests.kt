package org.tasks

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import org.tasks.compose.pricing.PricingMode
import org.tasks.data.UUIDHelper

class PaywallRequests {
    private val requests = Channel<PricingDestination>(Channel.BUFFERED)
    val openRequests: Flow<PricingDestination> = requests.receiveAsFlow()

    private val completions = Channel<Unit>(Channel.CONFLATED)
    val completed: Flow<Unit> = completions.receiveAsFlow()

    fun open(source: String, cloudOnly: Boolean = false) {
        requests.trySend(
            PricingDestination(
                source = source,
                mode = if (cloudOnly) PricingMode.CLOUD_ONLY else null,
                requestId = UUIDHelper.newUUID(),
            )
        )
    }

    fun complete(destination: PricingDestination) {
        if (destination.requestId != null) {
            completions.trySend(Unit)
        }
    }
}

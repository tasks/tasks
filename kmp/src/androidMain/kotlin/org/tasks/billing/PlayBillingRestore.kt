package org.tasks.billing

import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException

class PlayBillingRestore(
    private val billing: PlayBilling,
    private val purchases: PlayPurchases,
) : PlayRestore {
    private val logger = Logger.withTag("PlayBillingRestore")

    override suspend fun restore(): PlayRestoreOutcome {
        try {
            purchases.load()
            billing.queryPurchases()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.w(e) { "Failed to restore Play purchases" }
            return PlayRestoreOutcome.Failed
        }
        return if (purchases.hasPro) {
            PlayRestoreOutcome.Restored
        } else {
            PlayRestoreOutcome.NothingToRestore
        }
    }
}

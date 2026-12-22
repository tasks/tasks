package org.tasks.billing

interface PlayPurchaseStore {
    suspend fun load(): List<PlayPurchase>

    suspend fun save(purchases: List<PlayPurchase>)
}

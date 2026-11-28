package org.tasks.viewmodel

import org.tasks.billing.PurchaseState

internal class FakePurchaseState(
    override var hasPro: Boolean = false,
    override val hasTasksAccount: Boolean = false,
    override val hasTasksSubscription: Boolean = false,
) : PurchaseState

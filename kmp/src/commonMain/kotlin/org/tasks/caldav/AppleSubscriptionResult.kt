package org.tasks.caldav

sealed interface AppleSubscriptionResult {
    data object Claimed : AppleSubscriptionResult

    data object InvalidTransaction : AppleSubscriptionResult

    data object NoSubscription : AppleSubscriptionResult

    data object FamilyShared : AppleSubscriptionResult

    data object InsufficientSubscription : AppleSubscriptionResult

    data object Unauthorized : AppleSubscriptionResult

    data class TokenInUse(val existingAccount: String) : AppleSubscriptionResult

    data object Unavailable : AppleSubscriptionResult

    data object Failed : AppleSubscriptionResult
}

package org.tasks.compose

import kotlinx.serialization.Serializable

@Serializable
object HomeDestination

@Serializable
object BoardDestination

@Serializable
object SearchDestination

@Serializable
object WelcomeDestination

@Serializable
object AddAccountDestination

@Serializable
object SubscriptionOnboardingDestination

@Serializable
data class PurchaseDestination(
    val nameYourPrice: Boolean = true,
    val source: String = "",
)

package org.tasks

import androidx.navigation3.runtime.NavKey
import org.tasks.compose.accounts.Platform
import org.tasks.compose.pricing.PricingMode
import org.tasks.compose.pricing.unlocksFeature

internal sealed interface AfterPaywall {
    data object None : AfterPaywall

    data class Open(val destination: NavKey) : AfterPaywall

    data class SignIn(val platform: Platform) : AfterPaywall

    data object ResumeSignIn : AfterPaywall
}

internal val AfterPaywall.waitsForEntitlement: Boolean
    get() = this == AfterPaywall.ResumeSignIn

internal const val SOURCE_SIGN_IN_PAYMENT_REQUIRED = "sign_in_402"

internal fun afterPaywall(
    destination: PricingDestination,
    mode: PricingMode,
    hasTasksAccount: Boolean,
): AfterPaywall = when {
    mode == PricingMode.CLOUD_ONLY && !hasTasksAccount -> AfterPaywall.None
    destination.resumeSignIn -> AfterPaywall.ResumeSignIn
    else -> afterPaywall(destination.source)
}

internal fun PricingDestination.unlocksFeature(configuration: PlatformConfiguration): Boolean =
    !resumeSignIn && unlocksFeature(source, configuration)

internal fun afterPaywall(source: String): AfterPaywall = when (Platform.fromSource(source)) {
    Platform.CALDAV -> AfterPaywall.Open(CaldavSignInDestination)
    Platform.ETEBASE -> AfterPaywall.Open(EtebaseSignInDestination)
    Platform.GOOGLE_TASKS -> AfterPaywall.SignIn(Platform.GOOGLE_TASKS)
    Platform.MICROSOFT -> AfterPaywall.SignIn(Platform.MICROSOFT)
    Platform.DAVX5,
    Platform.TASKS_ORG,
    null -> AfterPaywall.None
}

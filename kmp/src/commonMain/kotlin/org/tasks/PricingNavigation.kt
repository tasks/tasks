package org.tasks

import androidx.navigation3.runtime.NavKey
import org.tasks.compose.accounts.Platform
import org.tasks.compose.pricing.PricingMode
import org.tasks.compose.pricing.unlocksFeature

internal sealed interface AfterPaywall {
    data object None : AfterPaywall

    data class Open(val destination: NavKey) : AfterPaywall

    data class OpenUrl(val platform: Platform) : AfterPaywall

    data class SignIn(val platform: Platform) : AfterPaywall

    data object ResumeSignIn : AfterPaywall
}

internal val AfterPaywall.waitsForEntitlement: Boolean
    get() = this == AfterPaywall.ResumeSignIn

internal const val SOURCE_SIGN_IN_PAYMENT_REQUIRED = "sign_in_402"

internal const val SOURCE_LINK_DESKTOP = "link_desktop"

internal fun afterPaywall(
    destination: PricingDestination,
    mode: PricingMode,
    hasTasksAccount: Boolean,
): AfterPaywall = when {
    mode == PricingMode.CLOUD_ONLY && !hasTasksAccount -> AfterPaywall.None
    destination.resumeSignIn -> AfterPaywall.ResumeSignIn
    else -> afterPaywall(destination.source)
}

internal fun List<NavKey>.cloudOnboardingEntries(): IntRange? {
    val end = indexOfLast { it is SubscriptionOnboardingDestination }.takeIf { it >= 0 }?.plus(1) ?: size
    val start = take(end)
        .dropLastWhile {
            it is SubscriptionOnboardingDestination || it is PricingDestination || it is AddAccountDestination
        }
        .size
    return when {
        getOrNull(start - 1) is WelcomeDestination -> null
        start == 0 && end == size -> null
        else -> start until end
    }
}

internal fun List<NavKey>.withoutCloudOnboarding(): List<NavKey> {
    val entries = cloudOnboardingEntries() ?: return emptyList()
    return filterIndexed { index, _ -> index !in entries }
}

internal fun PricingDestination.unlocksFeature(configuration: PlatformConfiguration): Boolean =
    !resumeSignIn && unlocksFeature(source, configuration)

internal fun afterPaywall(source: String): AfterPaywall = if (source == SOURCE_LINK_DESKTOP) {
    AfterPaywall.Open(LinkDesktopDestination)
} else when (Platform.fromSource(source)) {
    Platform.CALDAV -> AfterPaywall.Open(CaldavSignInDestination)
    Platform.ETEBASE -> AfterPaywall.Open(EtebaseSignInDestination)
    Platform.GOOGLE_TASKS -> AfterPaywall.SignIn(Platform.GOOGLE_TASKS)
    Platform.MICROSOFT -> AfterPaywall.SignIn(Platform.MICROSOFT)
    Platform.DAVX5 -> AfterPaywall.OpenUrl(Platform.DAVX5)
    Platform.TASKS_ORG,
    null -> AfterPaywall.None
}

internal val NavKey?.discardsDialogs: Boolean
    get() = this is SubscriptionOnboardingDestination

internal val NavKey?.hidesDialogs: Boolean
    get() = discardsDialogs || this is PricingDestination || this is RestorePurchasesDestination

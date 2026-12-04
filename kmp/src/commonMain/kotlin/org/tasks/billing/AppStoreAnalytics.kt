package org.tasks.billing

import org.tasks.analytics.Analytics
import org.tasks.analytics.AnalyticsEvents

val AppStoreRestoreOutcome.analyticsResult: String
    get() = when (this) {
        AppStoreRestoreOutcome.Restored -> AnalyticsEvents.Checkout.RESTORED
        AppStoreRestoreOutcome.Cancelled -> AnalyticsEvents.Checkout.CANCELLED
        AppStoreRestoreOutcome.NothingToRestore -> AnalyticsEvents.Checkout.NOTHING_TO_RESTORE
        AppStoreRestoreOutcome.NeedsUpgrade -> AnalyticsEvents.Checkout.NEEDS_UPGRADE
        is AppStoreRestoreOutcome.Failed -> AnalyticsEvents.Checkout.FAILED
    }

fun Analytics.logAppStoreRestore(outcome: AppStoreRestoreOutcome) = logEvent(
    when (outcome) {
        AppStoreRestoreOutcome.Restored -> AnalyticsEvents.RESTORE_SUCCESS
        AppStoreRestoreOutcome.Cancelled -> AnalyticsEvents.RESTORE_CANCELLED
        else -> AnalyticsEvents.RESTORE_ERROR
    },
    AnalyticsEvents.PARAM_SELECTION to AnalyticsEvents.SELECTION_APP_STORE,
    AnalyticsEvents.PARAM_RESULT to outcome.analyticsResult,
)

fun Analytics.logAppStoreRestoreAbandoned() = logEvent(
    AnalyticsEvents.RESTORE_CANCELLED,
    AnalyticsEvents.PARAM_SELECTION to AnalyticsEvents.SELECTION_APP_STORE,
    AnalyticsEvents.PARAM_RESULT to AnalyticsEvents.Checkout.ABANDONED,
)

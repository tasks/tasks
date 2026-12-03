package org.tasks.auth

import org.tasks.analytics.AnalyticsEvents

internal fun opensPaywall(source: String?): Boolean =
    source != AnalyticsEvents.SOURCE_PAYWALL

internal fun resumesAfterPaywall(purchased: Boolean, entitled: Boolean): Boolean =
    purchased || entitled

package org.tasks.billing

import org.tasks.PlatformConfiguration

fun restoreSources(configuration: PlatformConfiguration): List<UnlockSource> =
    UnlockSource.entries.filter {
        when (it) {
            UnlockSource.GOOGLE_PLAY -> configuration.supportsPlayLinkRestore ||
                configuration.billingProvider == BillingProvider.GOOGLE_PLAY
            UnlockSource.GITHUB -> true
            UnlockSource.STRIPE -> true
            UnlockSource.APP_STORE -> configuration.billingProvider == BillingProvider.APP_STORE
        }
    }

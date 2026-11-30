package org.tasks.auth

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.analytics.AnalyticsEvents

class SignInPaywallTest {
    @Test
    fun aSignInFromAddAccountOpensThePaywall() =
        assertTrue(opensPaywall(AnalyticsEvents.SOURCE_ADD_ACCOUNT))

    @Test
    fun aSignInFromThePaywallReturnsToItInsteadOfStackingAnother() =
        assertFalse(opensPaywall(AnalyticsEvents.SOURCE_PAYWALL))

    @Test
    fun aCloudSubscriptionResumes() =
        assertTrue(resumesAfterPaywall(purchased = false, entitled = true))

    @Test
    fun aCompletedPurchaseResumesBeforeTheInventoryCatchesUp() =
        assertTrue(resumesAfterPaywall(purchased = true, entitled = false))

    @Test
    fun backingOutWithoutACloudSubscriptionDoesNotResume() =
        assertFalse(resumesAfterPaywall(purchased = false, entitled = false))
}

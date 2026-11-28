package org.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.billing.BillingProvider
import org.tasks.compose.accounts.Platform
import org.tasks.compose.accounts.signInFollowsPaywall
import org.tasks.compose.pricing.PricingMode

class PricingNavigationTest {
    @Test
    fun payingForCaldavOpensTheCaldavForm() {
        assertEquals(
            AfterPaywall.Open(CaldavSignInDestination),
            afterPaywall(Platform.CALDAV.name),
        )
    }

    @Test
    fun payingForEtebaseOpensTheEtebaseForm() {
        assertEquals(
            AfterPaywall.Open(EtebaseSignInDestination),
            afterPaywall(Platform.ETEBASE.name),
        )
    }

    @Test
    fun payingForMicrosoftHandsTheSignInBackToTheAddAccountScreen() {
        assertEquals(
            AfterPaywall.SignIn(Platform.MICROSOFT),
            afterPaywall(Platform.MICROSOFT.name),
        )
    }

    @Test
    fun payingForGoogleTasksHandsTheSignInBackToTheAddAccountScreen() {
        assertEquals(
            AfterPaywall.SignIn(Platform.GOOGLE_TASKS),
            afterPaywall(Platform.GOOGLE_TASKS.name),
        )
    }

    @Test
    fun payingFromSettingsJustLeavesThePaywall() {
        assertEquals(AfterPaywall.None, afterPaywall("settings"))
    }

    @Test
    fun cloudOnboardingWaitsExactlyWhenASignInFollows() {
        Platform.entries.forEach {
            assertEquals(
                it.name,
                it.signInFollowsPaywall,
                afterPaywall(it.name) != AfterPaywall.None,
            )
        }
    }

    @Test
    fun aCloudPaywallWithoutATasksAccountLeavesTheCelebrationToThePurchase() {
        assertEquals(
            AfterPaywall.None,
            afterPaywall(PricingDestination(source = Platform.TASKS_ORG.name), PricingMode.CLOUD_ONLY, hasTasksAccount = false),
        )
    }

    @Test
    fun aCloudPaywallWithATasksAccountJustLeaves() {
        assertEquals(
            AfterPaywall.None,
            afterPaywall(PricingDestination(source = Platform.TASKS_ORG.name), PricingMode.CLOUD_ONLY, hasTasksAccount = true),
        )
    }

    @Test
    fun paymentRequiredWithoutATasksAccountDoesNotResumeTheSignIn() {
        assertEquals(
            AfterPaywall.None,
            afterPaywall(
                PricingDestination(source = SOURCE_SIGN_IN_PAYMENT_REQUIRED, resumeSignIn = true),
                PricingMode.CLOUD_ONLY,
                hasTasksAccount = false,
            ),
        )
    }

    @Test
    fun paymentRequiredForAnExistingTasksAccountResumesTheSignIn() {
        assertEquals(
            AfterPaywall.ResumeSignIn,
            afterPaywall(
                PricingDestination(source = "account_settings", resumeSignIn = true),
                PricingMode.CLOUD_ONLY,
                hasTasksAccount = true,
            ),
        )
    }

    @Test
    fun paymentRequiredForAnotherProviderResumesTheSignIn() {
        assertEquals(
            AfterPaywall.ResumeSignIn,
            afterPaywall(
                PricingDestination(source = Platform.GOOGLE_TASKS.name, resumeSignIn = true),
                PricingMode.SUPPORTER_FIRST,
                hasTasksAccount = false,
            ),
        )
    }

    @Test
    fun theSignInPaymentSourceAloneDoesNotResume() {
        assertEquals(
            AfterPaywall.None,
            afterPaywall(PricingDestination(source = SOURCE_SIGN_IN_PAYMENT_REQUIRED), PricingMode.CLOUD_FIRST, hasTasksAccount = true),
        )
    }

    @Test
    fun onlyAResumingPaywallWaitsForTheEntitlementAfterAStorePurchase() {
        assertTrue(AfterPaywall.ResumeSignIn.waitsForEntitlement)
        assertFalse(AfterPaywall.None.waitsForEntitlement)
        assertFalse(AfterPaywall.SignIn(Platform.GOOGLE_TASKS).waitsForEntitlement)
        assertFalse(AfterPaywall.Open(CaldavSignInDestination).waitsForEntitlement)
    }

    @Test
    fun aPaywallForAProFeatureIsSatisfiedByProAlreadyHeld() {
        assertTrue(PricingDestination(source = Platform.CALDAV.name).unlocksFeature(configuration))
    }

    @Test
    fun aResumingPaywallNeedsANewPurchaseEvenForAProFeature() {
        assertFalse(
            PricingDestination(source = Platform.CALDAV.name, resumeSignIn = true).unlocksFeature(configuration)
        )
    }

    private val configuration = PlatformConfiguration(billingProvider = BillingProvider.STRIPE)
}

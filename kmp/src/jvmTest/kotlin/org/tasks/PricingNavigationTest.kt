package org.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import androidx.navigation3.runtime.NavKey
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
    fun payingForDavx5OpensItsPage() {
        assertEquals(
            AfterPaywall.OpenUrl(Platform.DAVX5),
            afterPaywall(Platform.DAVX5.name),
        )
    }

    @Test
    fun payingToLinkDesktopOpensTheLinkScreen() {
        assertEquals(
            AfterPaywall.Open(LinkDesktopDestination),
            afterPaywall(SOURCE_LINK_DESKTOP),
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
                afterPaywall(it.name).let { next -> next is AfterPaywall.Open || next is AfterPaywall.SignIn },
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
    fun leavingTheCelebrationReturnsToWhereAddAccountWasOpened() {
        assertEquals(
            listOf(TaskListDestination, SettingsDestination),
            listOf(TaskListDestination, SettingsDestination, AddAccountDestination, SubscriptionOnboardingDestination)
                .withoutCloudOnboarding(),
        )
    }

    @Test
    fun leavingTheCelebrationAlsoLeavesAPaywallStillBelowIt() {
        assertEquals(
            listOf(TaskListDestination, SettingsDestination),
            listOf(
                TaskListDestination,
                SettingsDestination,
                AddAccountDestination,
                PricingDestination(source = Platform.TASKS_ORG.name, mode = PricingMode.CLOUD_ONLY),
                SubscriptionOnboardingDestination,
            ).withoutCloudOnboarding(),
        )
    }

    @Test
    fun leavingTheCelebrationReturnsToTheTaskBeingEdited() {
        val editor = TaskEditDestination(taskId = 1, remoteId = "task")
        assertEquals(
            listOf(TaskListDestination, editor),
            listOf(
                TaskListDestination,
                editor,
                PricingDestination(source = "icons"),
                SubscriptionOnboardingDestination,
            ).withoutCloudOnboarding(),
        )
    }

    @Test
    fun leavingTheCelebrationDuringFirstRunLeavesTheDestinationToOnboarding() {
        assertEquals(
            emptyList<NavKey>(),
            listOf(WelcomeDestination, AddAccountDestination, SubscriptionOnboardingDestination).withoutCloudOnboarding(),
        )
    }

    @Test
    fun leavingTheCelebrationKeepsAScreenOpenedAboveIt() {
        val editor = TaskEditDestination(taskId = 1, remoteId = "task")
        assertEquals(
            listOf(TaskListDestination, SettingsDestination, editor),
            listOf(
                TaskListDestination,
                SettingsDestination,
                AddAccountDestination,
                SubscriptionOnboardingDestination,
                editor,
            ).withoutCloudOnboarding(),
        )
    }

    @Test
    fun leavingTheCelebrationDuringFirstRunDiscardsAScreenOpenedAboveIt() {
        assertEquals(
            emptyList<NavKey>(),
            listOf(
                WelcomeDestination,
                AddAccountDestination,
                SubscriptionOnboardingDestination,
                TaskEditDestination(taskId = 1, remoteId = "task"),
            ).withoutCloudOnboarding(),
        )
    }

    @Test
    fun leavingTheCelebrationRemovesOnlyTheEntriesBelowAnEqualScreenAboveIt() {
        val paywall = PricingDestination(source = "icons")
        assertEquals(
            1..2,
            listOf(TaskListDestination, paywall, SubscriptionOnboardingDestination, paywall)
                .cloudOnboardingEntries(),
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

    @Test
    fun aPaywallHidesTheCreateDialogsAndKeepsThem() {
        val paywall = PricingDestination(source = "icons")
        assertTrue(paywall.hidesDialogs)
        assertFalse(paywall.discardsDialogs)
        assertTrue(RestorePurchasesDestination(source = "icons").hidesDialogs)
        assertFalse(RestorePurchasesDestination(source = "icons").discardsDialogs)
    }

    @Test
    fun theCelebrationDiscardsTheCreateDialogs() {
        assertTrue(SubscriptionOnboardingDestination.hidesDialogs)
        assertTrue(SubscriptionOnboardingDestination.discardsDialogs)
    }

    @Test
    fun otherScreensLeaveTheCreateDialogsAlone() {
        assertFalse(TaskListDestination.hidesDialogs)
        assertFalse(TaskListDestination.discardsDialogs)
    }

    private val configuration = PlatformConfiguration(billingProvider = BillingProvider.STRIPE)
}

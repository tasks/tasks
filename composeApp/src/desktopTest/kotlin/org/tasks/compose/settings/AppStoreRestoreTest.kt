package org.tasks.compose.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import org.junit.Assert.assertEquals
import kotlinx.coroutines.awaitCancellation
import org.junit.Test
import org.tasks.InMemoryDataStore
import org.tasks.analytics.Analytics
import org.tasks.analytics.AnalyticsEvents
import org.tasks.preferences.TasksPreferences
import org.tasks.billing.AppStoreRestoreOutcome
import org.tasks.billing.GitHubSponsorClient
import org.tasks.billing.StripeRestore
import org.tasks.billing.StripeRestoreOutcome
import org.tasks.billing.StripeRestoreRequest
import org.tasks.billing.UnlockSource

@OptIn(ExperimentalTestApi::class)
class AppStoreRestoreTest {

    @Test
    fun returningToAFinishedRestoreDoesNotAskTheAppStoreAgain() = runComposeUiTest {
        var restores = 0
        var showing by mutableStateOf(true)
        setContent {
            val holder = rememberSaveableStateHolder()
            if (showing) {
                holder.SaveableStateProvider("restore") {
                    RestorePurchasesScreen(
                        onBack = {},
                        sources = listOf(UnlockSource.APP_STORE, UnlockSource.STRIPE),
                        stripe = stripeCallbacks(),
                        appStore = {
                            restores++
                            AppStoreRestoreOutcome.NeedsUpgrade
                        },
                        onGitHubSignIn = { GitHubSponsorClient.VerifyResult.Failed },
                    )
                }
            }
        }
        awaitText("App Store subscription")
        onNodeWithText("App Store subscription").performClick()
        awaitText(UPGRADE_BANNER)

        showing = false
        waitForIdle()
        showing = true

        awaitText(UPGRADE_BANNER)
        waitForIdle()
        assertEquals(1, restores)
    }

    @Test
    fun retryingAfterNothingWasFoundAsksTheAppStoreAgain() = runComposeUiTest {
        var restores = 0
        setContent {
            RestorePurchasesScreen(
                onBack = {},
                sources = listOf(UnlockSource.APP_STORE, UnlockSource.STRIPE),
                stripe = stripeCallbacks(),
                appStore = {
                    restores++
                    AppStoreRestoreOutcome.NothingToRestore
                },
                onGitHubSignIn = { GitHubSponsorClient.VerifyResult.Failed },
            )
        }
        awaitText("App Store subscription")
        onNodeWithText("App Store subscription").performClick()
        awaitText(NOTHING_FOUND)

        onNodeWithText("Retry").performClick()

        waitUntil { restores == 2 }
        awaitText(NOTHING_FOUND)
    }

    @Test
    fun goingBackAndChoosingTheAppStoreAgainAsksTheAppStoreAgain() = runComposeUiTest {
        var restores = 0
        setContent {
            RestorePurchasesScreen(
                onBack = {},
                sources = listOf(UnlockSource.APP_STORE, UnlockSource.STRIPE),
                stripe = stripeCallbacks(),
                appStore = {
                    restores++
                    AppStoreRestoreOutcome.NothingToRestore
                },
                onGitHubSignIn = { GitHubSponsorClient.VerifyResult.Failed },
            )
        }
        awaitText("App Store subscription")
        onNodeWithText("App Store subscription").performClick()
        awaitText(NOTHING_FOUND)

        onNodeWithContentDescription("Back").performClick()
        awaitText("App Store subscription")
        onNodeWithText("App Store subscription").performClick()

        waitUntil { restores == 2 }
        awaitText(NOTHING_FOUND)
    }

    @Test
    fun returningFromAnUpgradeOffersTheSourcesAgain() = runComposeUiTest {
        var restores = 0
        var showing by mutableStateOf(true)
        setContent {
            val holder = rememberSaveableStateHolder()
            if (showing) {
                holder.SaveableStateProvider("restore") {
                    RestorePurchasesScreen(
                        onBack = {},
                        sources = listOf(UnlockSource.APP_STORE, UnlockSource.STRIPE),
                        stripe = stripeCallbacks(onUpgrade = { showing = false }),
                        appStore = {
                            restores++
                            AppStoreRestoreOutcome.NeedsUpgrade
                        },
                        onGitHubSignIn = { GitHubSponsorClient.VerifyResult.Failed },
                    )
                }
            }
        }
        awaitText("App Store subscription")
        onNodeWithText("App Store subscription").performClick()
        awaitText(UPGRADE_BANNER)

        onNodeWithText("Upgrade").performClick()
        waitForIdle()
        showing = true

        awaitText("App Store subscription")
        onNodeWithText(UPGRADE_BANNER).assertDoesNotExist()
        assertEquals(1, restores)
    }

    @Test
    fun aFailureWithNoMessageSaysBillingIsUnavailable() = runComposeUiTest {
        setContent {
            RestorePurchasesScreen(
                onBack = {},
                sources = listOf(UnlockSource.APP_STORE, UnlockSource.STRIPE),
                stripe = stripeCallbacks(),
                appStore = { AppStoreRestoreOutcome.Failed("") },
                onGitHubSignIn = { GitHubSponsorClient.VerifyResult.Failed },
            )
        }
        awaitText("App Store subscription")
        onNodeWithText("App Store subscription").performClick()

        awaitText("Billing isn't available right now. Please try again later.")
    }

    @Test
    fun leavingWhileTheAppStoreIsRestoringIsRecorded() = runComposeUiTest {
        val analytics = RecordingAnalytics()
        var started = false
        setContent {
            RestorePurchasesScreen(
                onBack = {},
                sources = listOf(UnlockSource.APP_STORE, UnlockSource.STRIPE),
                stripe = stripeCallbacks(),
                appStore = {
                    started = true
                    awaitCancellation()
                },
                onGitHubSignIn = { GitHubSponsorClient.VerifyResult.Failed },
                analytics = analytics,
            )
        }
        awaitText("App Store subscription")
        onNodeWithText("App Store subscription").performClick()
        waitUntil { started }

        onNodeWithContentDescription("Back").performClick()
        awaitText("App Store subscription")

        assertEquals(listOf(ABANDONED), analytics.restoreEvents())
    }

    @Test
    fun leavingAFinishedRestoreIsNotRecordedAsAbandoned() = runComposeUiTest {
        val analytics = RecordingAnalytics()
        setContent {
            RestorePurchasesScreen(
                onBack = {},
                sources = listOf(UnlockSource.APP_STORE, UnlockSource.STRIPE),
                stripe = stripeCallbacks(),
                appStore = { AppStoreRestoreOutcome.NothingToRestore },
                onGitHubSignIn = { GitHubSponsorClient.VerifyResult.Failed },
                analytics = analytics,
            )
        }
        awaitText("App Store subscription")
        onNodeWithText("App Store subscription").performClick()
        awaitText(NOTHING_FOUND)

        onNodeWithContentDescription("Back").performClick()
        awaitText("App Store subscription")

        assertEquals(
            listOf(AnalyticsEvents.RESTORE_ERROR to AnalyticsEvents.Checkout.NOTHING_TO_RESTORE),
            analytics.restoreEvents(),
        )
    }

    private class RecordingAnalytics : Analytics {
        override val tasksPreferences = TasksPreferences(InMemoryDataStore())
        override val analyticsEnabled = true
        val events = mutableListOf<Pair<String, Map<String, Any>>>()

        override fun logEvent(event: String, vararg params: Pair<String, Any>) {
            events.add(event to params.toMap())
        }

        override fun addTask(source: String) = Unit
        override fun completeTask(source: String) = Unit
        override fun setSku(sku: String?) = Unit

        fun restoreEvents() = events
            .filter { (_, params) ->
                params[AnalyticsEvents.PARAM_SELECTION] == AnalyticsEvents.SELECTION_APP_STORE &&
                    params.containsKey(AnalyticsEvents.PARAM_RESULT)
            }
            .map { (event, params) -> event to params[AnalyticsEvents.PARAM_RESULT] }
    }

    private fun stripeCallbacks(onUpgrade: () -> Unit = {}) = StripeRestoreCallbacks(
        onRequestCode = { StripeRestoreRequest.Sent },
        onVerifyCode = { _, _ -> StripeRestore.InvalidCode },
        onRestored = { _, _, _ -> StripeRestoreOutcome.Restored },
        onUpgrade = onUpgrade,
    )

    private fun ComposeUiTest.awaitText(text: String) =
        waitUntil { onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    private companion object {
        const val UPGRADE_BANNER =
            "Thanks for your support! Upgrade your subscription to enable Tasks.org Cloud Sync"
        val ABANDONED = AnalyticsEvents.RESTORE_CANCELLED to AnalyticsEvents.Checkout.ABANDONED
        const val NOTHING_FOUND =
            "We couldn't find an App Store subscription for this Apple Account."
    }
}

package org.tasks.billing

import android.app.Activity.RESULT_OK
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import org.tasks.PlatformConfiguration
import org.tasks.analytics.AnalyticsEvents
import org.tasks.analytics.Firebase
import org.tasks.analytics.rememberPaywallAnalytics
import org.tasks.auth.SignInActivity
import org.tasks.compose.accounts.Platform
import org.tasks.compose.pricing.PricingMode
import org.tasks.compose.pricing.PricingScreen
import org.tasks.compose.pricing.supporterFeatures
import org.tasks.compose.pricing.cardCheckout
import org.tasks.compose.pricing.rememberPaywallSatisfied
import org.tasks.compose.pricing.unlocksFeature
import org.tasks.compose.settings.RestorePurchasesScreen
import org.tasks.compose.settings.StripeRestoreCallbacks
import org.tasks.extensions.Context.openUri
import org.tasks.extensions.Context.toast
import org.tasks.preferences.TasksPreferences
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.add_platform_account
import tasks.kmp.generated.resources.caldav
import tasks.kmp.generated.resources.etesync
import tasks.kmp.generated.resources.gtasks_GPr_header

@Composable
fun Paywall(
    nameYourPrice: Boolean,
    source: String,
    configuration: PlatformConfiguration,
    inventory: Inventory,
    subscriptionProvider: SubscriptionProvider,
    stripePurchases: StripePurchases,
    storeBillingProvider: StoreBillingProvider?,
    gitHubSponsorClient: GitHubSponsorClient?,
    firebase: Firebase,
    completion: PaywallCompletion,
    tasksPreferences: TasksPreferences,
    onBack: () -> Unit,
    onPurchased: () -> Unit,
) {
    val context = LocalContext.current
    var showRestore by rememberSaveable { mutableStateOf(false) }
    val subscription by inventory.subscription.collectAsStateWithLifecycle()
    val hasTasksAccount by inventory.tasksAccount.collectAsStateWithLifecycle()
    val purchaseFinished by rememberUpdatedState(onPurchased)
    var finished by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { tasksPreferences.paywallOpened(source) }
    val supporterFeatures = configuration.supporterFeatures
    val mode = if (nameYourPrice) {
        PricingMode.forSource(source, supporterFeatures)
    } else {
        PricingMode.CLOUD_ONLY
    }
    val paywallAnalytics = rememberPaywallAnalytics(
        analytics = firebase,
        source = source,
        mode = mode,
        provider = configuration.billingProvider,
    )
    val finish = {
        if (!finished) {
            finished = true
            paywallAnalytics.completed()
            completion.updateTasksAccount()
            purchaseFinished()
        }
    }
    val openRestore = { showRestore = true }
    val signInLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            finish()
        } else {
            completion.updateTasksAccount()
            result.data
                ?.getStringExtra(SignInActivity.EXTRA_ERROR)
                ?.let { context.toast(it) }
        }
    }
    val suggestedPrice = subscription?.let { SubscriptionSkus.supporterPrice(it.sku) }
    val satisfied = rememberPaywallSatisfied(
        mode = mode,
        subscription = subscriptionProvider.subscription,
        unlocksFeature = unlocksFeature(source, configuration),
    )
    LaunchedEffect(satisfied, showRestore) {
        if (satisfied) {
            if (showRestore) paywallAnalytics.completed() else finish()
        }
    }
    if (showRestore) {
        RestorePurchasesScreen(
            onBack = { showRestore = false },
            sources = remember(configuration) { restoreSources(configuration) },
            stripe = StripeRestoreCallbacks(
                onRequestCode = { email -> stripePurchases.requestRestoreCode(email) },
                onVerifyCode = { email, code -> stripePurchases.verifyRestoreCode(email, code) },
                onRestored = { purchase, covered, terms ->
                    stripePurchases.restore(
                        purchase = purchase,
                        covered = covered,
                        terms = terms,
                        requireCloud = !nameYourPrice,
                    )
                },
                onUpgrade = { showRestore = false },
            ),
            onGitHubSignIn = {
                gitHubSponsorClient?.signIn { context.openUri(it) }
                    ?: GitHubSponsorClient.VerifyResult.Failed
            },
            analytics = firebase,
            successButtonText = when (Platform.fromSource(source)) {
                Platform.CALDAV ->
                    stringResource(Res.string.add_platform_account, stringResource(Res.string.caldav))
                Platform.ETEBASE ->
                    stringResource(Res.string.add_platform_account, stringResource(Res.string.etesync))
                Platform.GOOGLE_TASKS ->
                    stringResource(Res.string.add_platform_account, stringResource(Res.string.gtasks_GPr_header))
                Platform.MICROSOFT,
                Platform.DAVX5,
                Platform.TASKS_ORG,
                null -> null
            },
        )
        return
    }
    PricingScreen(
        mode = mode,
        onBack = onBack,
        onSignIn = {
            signInLauncher.launch(
                Intent(context, SignInActivity::class.java)
                    .putExtra(SignInActivity.EXTRA_SOURCE, AnalyticsEvents.SOURCE_PAYWALL)
            )
        },
        onRestorePurchases = openRestore,
        showSignIn = !hasTasksAccount,
        supporterFeatures = supporterFeatures,
        subscribedSku = subscription?.sku,
        store = when (configuration.billingProvider) {
            BillingProvider.STRIPE -> cardCheckout(
                viewModel = hiltViewModel<StripeCheckoutHiltViewModel>(),
                suggestedPrice = suggestedPrice,
                openUrl = { context.openUri(it) },
                onRestorePurchases = openRestore,
                onPlanChanged = finish,
                portalUrl = { stripePurchases.portalUrl() },
                browserCoversApp = true,
            )
            BillingProvider.GOOGLE_PLAY -> checkNotNull(storeBillingProvider).storeBilling(suggestedPrice, finish)
        },
        analytics = paywallAnalytics,
    )
}

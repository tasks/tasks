package org.tasks.compose.pricing

import org.tasks.TasksUrls
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.graphicsLayer
import org.tasks.themes.TasksIcons
import org.tasks.compose.components.SymbolIcon
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt
import org.tasks.analytics.AnalyticsEvents
import org.tasks.analytics.PaywallAnalytics
import org.tasks.PlatformConfiguration
import org.tasks.billing.BillingCatalog
import org.tasks.billing.BillingOption
import org.tasks.billing.BillingProvider
import org.tasks.billing.SubscriptionSkus
import org.tasks.billing.UnlockSource
import org.tasks.compose.accounts.Platform
import tasks.kmp.generated.resources.*

enum class PricingMode {
    CLOUD_ONLY,
    CLOUD_FIRST,
    SUPPORTER_FIRST;

    fun forFeatures(features: SupporterFeatures): PricingMode =
        if (this == CLOUD_FIRST && features == SupporterFeatures.ANDROID_CARD) {
            SUPPORTER_FIRST
        } else {
            this
        }

    companion object {
        fun forSource(source: String, features: SupporterFeatures): PricingMode =
            (if (source in UPGRADE_SOURCES) CLOUD_FIRST else SUPPORTER_FIRST)
                .forFeatures(features)
    }
}

const val SOURCE_MANAGE_SUBSCRIPTION = "manage_subscription"

private val UPGRADE_SOURCES = setOf(
    AnalyticsEvents.SOURCE_SETTINGS,
    SOURCE_MANAGE_SUBSCRIPTION,
    Platform.GOOGLE_TASKS.name,
    Platform.MICROSOFT.name,
)

internal fun isCloudSku(sku: String?, catalog: BillingCatalog?): Boolean =
    sku != null && (SubscriptionSkus.isTasksSubscription(sku) || catalog?.price(sku)?.entitles == true)

internal fun isSupporterSku(sku: String?, catalog: BillingCatalog?): Boolean =
    sku != null && !isCloudSku(sku, catalog) &&
            (catalog?.price(sku) != null || SubscriptionSkus.supporterPrice(sku) != null)

enum class PlanMove {
    SUBSCRIBE,
    UPGRADE,
    CHANGE,
}

enum class SupporterFeatures {
    APP_STORE,
    ANDROID_CARD,
    DESKTOP,
}

val PlatformConfiguration.supporterFeatures: SupporterFeatures
    get() = when {
        billingProvider != BillingProvider.STRIPE -> SupporterFeatures.APP_STORE
        isAndroid -> SupporterFeatures.ANDROID_CARD
        else -> SupporterFeatures.DESKTOP
    }

private val CardShape = RoundedCornerShape(12.dp)

private const val BADGE_FADE_MILLIS = 300

private const val PRICE_UNKNOWN = "\u2014"

data class StoreBilling(
    val catalog: BillingCatalog = BillingCatalog(),
    val loadingPrices: Boolean = false,
    val busySku: String? = null,
    val currentSku: String? = null,
    val sellsCurrentSku: Boolean = false,
    val loadingPlan: Boolean = false,
    val knownSku: String? = null,
    val scheduledSku: String? = null,
    val suggestedPrice: Int? = null,
    val knownCustomer: Boolean? = false,
    val coveredElsewhere: Boolean = false,
    val coveredBy: UnlockSource? = null,
    val onSelect: (BillingOption) -> Unit,
) {
    val busy: Boolean get() = busySku != null

    fun isBusy(price: BillingOption?): Boolean = price != null && busySku == price.sku

    fun unavailable(price: BillingOption?): Boolean = !loadingPrices && price == null

    private val ownedSku: String?
        get() = currentSku ?: knownSku.takeIf { loadingPlan }

    fun selectable(price: BillingOption?): Boolean =
        !busy && !schedules(price) && (price == null || price.sku != ownedSku || sellsCurrentSku)

    fun schedules(price: BillingOption?): Boolean = price != null && price.sku == scheduledSku

    fun keepsCurrent(price: BillingOption?): Boolean =
        price != null && scheduledSku != null && price.sku == currentSku

    fun move(price: BillingOption): PlanMove {
        val current = (currentSku ?: knownSku)?.takeIf { it != price.sku } ?: return PlanMove.SUBSCRIBE
        val currentIsCloud = isCloudSku(current, catalog)
        return when {
            price.entitles != currentIsCloud ->
                if (price.entitles) PlanMove.UPGRADE else PlanMove.CHANGE
            price.entitles -> PlanMove.CHANGE
            else -> {
                val tier = catalog.price(current)?.rungDollars
                    ?: SubscriptionSkus.subscriptionPrice(current)
                    ?: return PlanMove.SUBSCRIBE
                if (price.rungDollars > tier) PlanMove.UPGRADE else PlanMove.CHANGE
            }
        }
    }

    fun owns(price: BillingOption?): Boolean =
        price != null && price.sku == ownedSku && !sellsCurrentSku

    val supporterPrice: BillingOption?
        get() = ownedSku?.takeIf { isSupporterSku(it, catalog) }?.let { catalog.price(it) }

    val awaitingPlan: Boolean
        get() = loadingPlan && ownedSku == null

    fun unavailable(cloud: Boolean, supporter: Boolean): Boolean =
        !loadingPrices && (
                cloud && catalog.cloud.isEmpty() ||
                        supporter && catalog.supporterRungs.isEmpty()
                )

    fun warnCoveredElsewhere(cloud: Boolean, supporter: Boolean): Boolean =
        coveredElsewhere && (
                cloud && catalog.cloud.isNotEmpty() && (currentSku == null || !currentlyEntitled) ||
                        supporter && catalog.supporterRungs.isNotEmpty() && currentSku == null
                )

    private val currentlyEntitled: Boolean
        get() = SubscriptionSkus.isTasksSubscription(currentSku) ||
                catalog.price(currentSku)?.entitles == true
}

@Composable
private fun BillingOption?.trialFeature(store: StoreBilling): String? =
    if (store.knownCustomer == false && (this?.trialDays ?: 0) > 0) {
        stringResource(Res.string.pricing_feature_trial)
    } else {
        null
    }

@Composable
private fun BillingOption.actionLabel(store: StoreBilling): String = stringResource(
    when (store.move(this)) {
        PlanMove.UPGRADE -> Res.string.pricing_upgrade_to
        PlanMove.CHANGE -> Res.string.pricing_change_to
        else -> Res.string.pricing_subscribe_for
    },
    intervalPrice(formattedPrice, isMonthly),
)

@Composable
private fun BillingOption.ownedOr(store: StoreBilling, label: String): String = when {
    store.owns(this) -> stringResource(Res.string.pricing_subscribed)
    store.schedules(this) -> stringResource(Res.string.pricing_starts_at_renewal)
    store.keepsCurrent(this) -> stringResource(Res.string.pricing_keep_plan)
    else -> label
}

@Composable
private fun LegalFooter(onRestorePurchases: (() -> Unit)?) {
    val uriHandler = LocalUriHandler.current
    Column(
        modifier = Modifier
            .widthIn(max = 480.dp)
            .padding(top = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(Res.string.pricing_renewal_disclosure),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        FlowRow(
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(top = 8.dp),
        ) {
            if (onRestorePurchases != null) {
                TextButton(onClick = onRestorePurchases) {
                    Text(stringResource(Res.string.restore_purchases))
                }
            }
            TextButton(onClick = { uriHandler.openUri(TasksUrls.TOS) }) {
                Text(stringResource(Res.string.terms_of_service))
            }
            TextButton(onClick = { uriHandler.openUri(TasksUrls.PRIVACY_POLICY) }) {
                Text(stringResource(Res.string.privacy_policy))
            }
        }
    }
}

@Composable
private fun DeveloperNote() {
    Card(
        modifier = Modifier
            .widthIn(max = 600.dp)
            .fillMaxWidth()
            .padding(bottom = 24.dp),
        shape = CardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Row(modifier = Modifier.height(IntrinsicSize.Min)) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.primary),
            )
            Column(modifier = Modifier.padding(start = 16.dp, end = 20.dp, top = 12.dp, bottom = 16.dp)) {
                SymbolIcon(
                    name = TasksIcons.FORMAT_QUOTE,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    filled = true,
                    modifier = Modifier.size(28.dp),
                )
                Text(
                    text = stringResource(Res.string.upgrade_blurb_1),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(Res.string.upgrade_blurb_2),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PricingNotice(text: String) {
    Card(
        modifier = Modifier
            .widthIn(max = 600.dp)
            .fillMaxWidth()
            .padding(bottom = 16.dp),
        shape = CardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SymbolIcon(
                name = TasksIcons.WARNING,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PricingScreen(
    mode: PricingMode = PricingMode.CLOUD_FIRST,
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    onRestorePurchases: () -> Unit,
    showSignIn: Boolean = true,
    supporterFeatures: SupporterFeatures = SupporterFeatures.APP_STORE,
    subscribedSku: String? = null,
    store: StoreBilling,
    analytics: PaywallAnalytics? = null,
) {
    @Suppress("NAME_SHADOWING")
    val store = store.copy(knownSku = subscribedSku)
    @Suppress("NAME_SHADOWING")
    val mode = mode.forFeatures(supporterFeatures)
    val cloudOnly = mode == PricingMode.CLOUD_ONLY
    val signIn = {
        analytics?.signInClicked()
        onSignIn()
    }
    val currentSku = store.currentSku ?: subscribedSku
    val cloudIsCurrent = isCloudSku(currentSku, store.catalog)
    val supporterIsCurrent = isSupporterSku(currentSku, store.catalog)
    val signInFromMenu = showSignIn && cloudOnly && currentSku != null && !cloudIsCurrent
    val cloudAnnual = rememberSaveable { mutableStateOf(true) }
    val nypSelection = rememberSaveable(saver = NameYourPriceSelection.Saver) {
        NameYourPriceSelection()
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {},
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.background,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        SymbolIcon(
                            name = TasksIcons.ARROW_BACK,
                            contentDescription = stringResource(Res.string.back),
                        )
                    }
                },
                actions = {
                    if (!cloudOnly) {
                        TextButton(onClick = onRestorePurchases) {
                            Text(stringResource(Res.string.restore_purchases))
                        }
                    }
                    if (signInFromMenu) {
                        var expanded by remember { mutableStateOf(false) }
                        IconButton(onClick = { expanded = true }) {
                            SymbolIcon(
                                name = TasksIcons.MORE_VERT,
                                contentDescription = stringResource(Res.string.more_options),
                            )
                        }
                        DropdownMenu(
                            expanded = expanded,
                            onDismissRequest = { expanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.sign_in)) },
                                onClick = {
                                    expanded = false
                                    signIn()
                                },
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            val isWide = !cloudOnly && maxWidth >= 840.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                DeveloperNote()

                if (store.unavailable(cloud = true, supporter = !cloudOnly)) {
                    PricingNotice(stringResource(Res.string.error_billing_unavailable))
                }
                if (store.warnCoveredElsewhere(cloud = true, supporter = !cloudOnly)) {
                    PricingNotice(coveredElsewhereMessage(store.coveredBy))
                }

                val cloudCard: @Composable (Modifier) -> Unit = { cardModifier ->
                    CloudTierCard(
                        modifier = cardModifier,
                        isCurrent = cloudIsCurrent,
                        isRecommended = mode == PricingMode.CLOUD_FIRST && !supporterIsCurrent,
                        onCtaClick = {
                            analytics?.subscribeClicked(cloud = true)
                        },
                        onSignIn = signIn.takeIf { showSignIn && cloudOnly && !signInFromMenu },
                        onBillingToggle = { analytics?.billingToggled(it) },
                        store = store,
                        annual = cloudAnnual,
                    )
                }
                val nameYourPriceCard: @Composable (Modifier) -> Unit = { cardModifier ->
                    NameYourPriceTierCard(
                        modifier = cardModifier,
                        onCtaClick = { price, monthly, defaultPrice ->
                            analytics?.subscribeClicked(
                                cloud = false,
                                price = price,
                                monthly = monthly,
                                defaultPrice = defaultPrice,
                            )
                        },
                        onSelect = { selection, price, defaultPrice ->
                            analytics?.nameYourPriceSelected(selection, price, defaultPrice)
                        },
                        isCurrent = supporterIsCurrent,
                        features = supporterFeatures,
                        store = store,
                        selection = nypSelection,
                    )
                }

                val cards = listOfNotNull(
                    cloudCard,
                    nameYourPriceCard.takeIf { !cloudOnly },
                ).let {
                    if (mode == PricingMode.SUPPORTER_FIRST) {
                        it.reversed()
                    } else {
                        it
                    }
                }

                if (isWide) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        cards.forEach { card -> card(Modifier.weight(1f).fillMaxHeight()) }
                    }
                } else {
                    Column(
                        modifier = Modifier.widthIn(max = 480.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        cards.forEach { card -> card(Modifier.fillMaxWidth()) }
                    }
                }

                LegalFooter(onRestorePurchases.takeIf { cloudOnly })

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun CloudTierCard(
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    isRecommended: Boolean = true,
    onCtaClick: () -> Unit,
    onSignIn: (() -> Unit)?,
    onBillingToggle: (Boolean) -> Unit = {},
    store: StoreBilling,
    annual: MutableState<Boolean> = remember { mutableStateOf(true) },
) {
    var isAnnual by annual
    val price = if (isAnnual) store.catalog.cloudAnnual else store.catalog.cloudMonthly

    TierCard(
        modifier = modifier,
        badge = when {
            isCurrent -> stringResource(Res.string.pricing_current_subscription)
            isRecommended -> stringResource(Res.string.pricing_recommended)
            else -> null
        },
        title = stringResource(Res.string.tasks_org_account),
        price = price?.formattedPrice,
        loading = store.loadingPrices,
        priceSuffix = stringResource(
            if (isAnnual) Res.string.price_per_year_with_currency
            else Res.string.price_per_month_with_currency,
            "",
        ).trim(),
        hasBillingNote = true,
        reserveBillingNote = true,
        billingNote = if (isAnnual) {
            price?.formattedMonthlyPrice?.let { stringResource(Res.string.pricing_cloud_annual_per_month, it) }
        } else {
            stringResource(Res.string.pricing_cloud_monthly_note)
        },
        description = stringResource(Res.string.pricing_cloud_description),
        features = listOf(
            stringResource(Res.string.pricing_cloud_feature_1_v2),
            stringResource(Res.string.pricing_cloud_feature_2),
            stringResource(Res.string.pricing_cloud_feature_3),
        ) + listOfNotNull(price.trialFeature(store)),
        cta = {
            when {
                store.unavailable(price) -> Unit
                price == null -> LoadingPurchaseButton()
                else -> PurchaseButton(
                    label = price.ownedOr(store, price.actionLabel(store)),
                    busy = store.loadingPrices || store.isBusy(price),
                    enabled = store.selectable(price),
                    onClick = {
                        onCtaClick()
                        store.onSelect(price)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        billingToggle = {
            BillingPeriodToggle(
                isAnnual = isAnnual,
                onToggle = {
                    if (it != isAnnual) {
                        isAnnual = it
                        onBillingToggle(it)
                    }
                },
            )
        },
        footerDescription = stringResource(Res.string.sign_in_subtitle)
            .takeIf { onSignIn != null },
        footerLabel = stringResource(Res.string.sign_in).takeIf { onSignIn != null },
        onFooterClick = onSignIn,
    )
}

@Composable
private fun NameYourPriceTierCard(
    modifier: Modifier = Modifier,
    onCtaClick: (price: Int, monthly: Boolean, defaultPrice: Int?) -> Unit,
    onSelect: (selection: String, price: Int?, defaultPrice: Int?) -> Unit = { _, _, _ -> },
    isCurrent: Boolean = false,
    features: SupporterFeatures = SupporterFeatures.APP_STORE,
    store: StoreBilling,
    selection: NameYourPriceSelection = remember { NameYourPriceSelection() },
) {
    val rungs = store.catalog.supporterRungs
    val cheapestRung = rungs.firstOrNull()
    val chosenSku = selection.sku
    val shown = chosenSku?.let { store.catalog.price(it) }
        ?: store.supporterPrice
        ?: store.catalog.supporterRungAt(store.catalog.supporterRungFor(store.suggestedPrice).toFloat())
    val picker = if (rungs.isNotEmpty()) rememberNameYourPricePicker(store, rungs, selection) else null

    TierCard(
        modifier = modifier,
        badge = stringResource(Res.string.pricing_current_subscription).takeIf { isCurrent },
        title = stringResource(Res.string.supporter),
        price = shown?.formattedPrice,
        loading = store.loadingPrices || chosenSku == null && store.awaitingPlan,
        priceSuffix = stringResource(
            if (shown?.isMonthly == true) {
                Res.string.price_per_month_with_currency
            } else {
                Res.string.price_per_year_with_currency
            },
            "",
        ).trim(),
        reserveBillingNote = true,
        billingNote = when {
            shown == null -> null
            shown.isMonthly -> stringResource(Res.string.pricing_cloud_monthly_note)
            else -> shown.formattedMonthlyPrice?.let { stringResource(Res.string.pricing_cloud_annual_per_month, it) }
        },
        description = stringResource(Res.string.pricing_nyp_description)
            .takeIf { features != SupporterFeatures.ANDROID_CARD },
        features = when (features) {
            SupporterFeatures.APP_STORE -> listOf(
                stringResource(Res.string.pricing_nyp_feature_all_platforms),
                stringResource(Res.string.pricing_nyp_feature_1),
                stringResource(Res.string.pricing_nyp_feature_2),
                stringResource(Res.string.pricing_nyp_feature_3),
            )
            SupporterFeatures.ANDROID_CARD -> listOf(
                stringResource(Res.string.pricing_nyp_feature_desktop_and_ios),
                stringResource(Res.string.pricing_nyp_feature_no_donation_reminders),
                stringResource(Res.string.pricing_nyp_feature_3),
            )
            SupporterFeatures.DESKTOP -> listOf(
                stringResource(Res.string.pricing_nyp_feature_all_platforms),
                stringResource(Res.string.pricing_nyp_feature_1),
                stringResource(Res.string.pricing_nyp_feature_third_party_sync),
                stringResource(Res.string.pricing_nyp_feature_3),
            )
        } + listOfNotNull(
            cheapestRung.trialFeature(store).takeIf { features != SupporterFeatures.ANDROID_CARD }
        ),
        billingToggle = picker?.let { state ->
            {
                NameYourPriceSelector(state, store) { selection, price ->
                    onSelect(selection, price, state.defaultPrice)
                }
            }
        },
        priceAccessory = picker?.takeIf { it.custom }?.let { state ->
            {
                AboveAverage(visible = state.card.aboveAverage || state.monthly?.aboveAverage == true)
            }
        },
        cta = {
            when {
                picker != null -> NameYourPriceButtons(picker, store) { option ->
                    onCtaClick(option.rungDollars, option.isMonthly, picker.defaultPrice)
                }
                store.unavailable(cheapestRung) -> Unit
                else -> LoadingPurchaseButton()
            }
        },
    )
}

@Stable
internal class NameYourPriceSelection(
    sku: String? = null,
    custom: Boolean? = null,
) {
    var sku by mutableStateOf(sku)
    var custom by mutableStateOf(custom)

    companion object {
        val Saver: Saver<NameYourPriceSelection, Any> = listSaver(
            save = { listOf(it.sku, it.custom) },
            restore = {
                NameYourPriceSelection(
                    sku = it[0] as String?,
                    custom = it[1] as Boolean?,
                )
            },
        )
    }
}

internal val PRESET_TIERS = listOf(6, 12, 18)

internal fun presetRungs(rungs: List<BillingOption>): List<Int> =
    PRESET_TIERS.mapNotNull { tier ->
        rungs.indexOfFirst { it.rungDollars == tier }.takeIf { it >= 0 }
    }

@Stable
private class NameYourPricePickerState(
    val catalog: BillingCatalog,
    val rungs: List<BillingOption>,
    val selection: NameYourPriceSelection,
    initialPosition: Float,
    val defaultPrice: Int?,
) {
    var sliderPosition by mutableFloatStateOf(initialPosition)
    var dragStart by mutableStateOf<Int?>(null)
    val presets = presetRungs(rungs)

    val rung: Int get() = sliderPosition.roundToInt()
    val custom: Boolean get() = selection.custom ?: (rung !in presets)
    val card: BillingOption get() = catalog.supporterRungAt(sliderPosition)!!
    val monthly: BillingOption? get() = catalog.supporterMonthlyFor(card)

    fun choose(option: BillingOption) {
        selection.sku = option.sku
    }
}

@Composable
private fun rememberNameYourPricePicker(
    store: StoreBilling,
    rungs: List<BillingOption>,
    selection: NameYourPriceSelection,
): NameYourPricePickerState {
    val state = remember(store.catalog, rungs) {
        NameYourPricePickerState(
            catalog = store.catalog,
            rungs = rungs,
            selection = selection,
            initialPosition = (rungs.indexOfFirst { it.sku == selection.sku }.takeIf { it >= 0 }
                ?: store.catalog.supporterRungFor(store.suggestedPrice)).toFloat(),
            defaultPrice = rungs[store.catalog.supporterRungFor(store.suggestedPrice)].rungDollars,
        )
    }
    return state
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NameYourPriceSelector(
    state: NameYourPricePickerState,
    store: StoreBilling,
    onSelect: (selection: String, price: Int?) -> Unit,
) {
    val rungs = state.rungs
    if (state.custom) {
        Slider(
            value = state.sliderPosition,
            onValueChange = {
                if (state.dragStart == null) state.dragStart = state.rung
                state.sliderPosition = it
                state.selection.custom = true
                store.catalog.supporterRungAt(it)?.let(state::choose)
            },
            onValueChangeFinished = {
                val start = state.dragStart
                state.dragStart = null
                if (start != null && start != state.rung) {
                    onSelect(
                        AnalyticsEvents.SELECTION_SLIDER,
                        store.catalog.supporterRungAt(state.sliderPosition)?.rungDollars,
                    )
                }
            },
            valueRange = 0f..rungs.lastIndex.toFloat().coerceAtLeast(0f),
            steps = (rungs.size - 2).coerceAtLeast(0),
            enabled = !store.busy && rungs.size > 1,
            modifier = Modifier.fillMaxWidth(),
        )
    } else {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            state.presets.forEach { index ->
                FilterChip(
                    selected = state.rung == index,
                    onClick = {
                        val changed = state.rung != index
                        state.sliderPosition = index.toFloat()
                        state.choose(rungs[index])
                        if (changed) {
                            onSelect(AnalyticsEvents.SELECTION_PRESET, rungs[index].rungDollars)
                        }
                    },
                    label = { Text(rungs[index].formattedPrice) },
                    enabled = !store.busy,
                )
            }
            FilterChip(
                selected = false,
                onClick = {
                    state.selection.custom = true
                    onSelect(AnalyticsEvents.SELECTION_CUSTOM, null)
                },
                label = { Text(stringResource(Res.string.pricing_custom)) },
                enabled = !store.busy,
            )
        }
    }
}

@Composable
private fun NameYourPriceButtons(
    state: NameYourPricePickerState,
    store: StoreBilling,
    onCtaClick: (BillingOption) -> Unit,
) {
    val card = state.card
    val monthly = state.monthly
    val annual = stringResource(Res.string.price_per_year_with_currency, card.formattedPrice)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PurchaseButton(
                label = card.ownedOr(
                    store,
                    if (monthly == null) card.actionLabel(store) else annual,
                ),
                busy = store.isBusy(card),
                enabled = store.selectable(card),
                onClick = {
                    onCtaClick(card)
                    store.onSelect(card)
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (monthly != null) {
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PurchaseButton(
                    label = monthly.ownedOr(
                        store,
                        stringResource(
                            Res.string.price_per_month_with_currency,
                            monthly.formattedPrice,
                        ),
                    ),
                    busy = store.isBusy(monthly),
                    enabled = store.selectable(monthly),
                    onClick = {
                        onCtaClick(monthly)
                        store.onSelect(monthly)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

internal const val ABOVE_AVERAGE_DOLLARS = 7

internal val BillingOption.aboveAverage: Boolean
    get() = (if (isMonthly) rungDollars * 12 else rungDollars) >= ABOVE_AVERAGE_DOLLARS

@Composable
private fun AboveAverage(
    visible: Boolean,
) {
    val alpha by animateFloatAsState(if (visible) 1f else 0f)
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier
            .graphicsLayer { this.alpha = alpha }
            .then(if (visible) Modifier else Modifier.clearAndSetSemantics {}),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
        ) {
            SymbolIcon(
                name = TasksIcons.CELEBRATION,
                contentDescription = null,
                modifier = Modifier
                    .size(14.dp)
                    .then(
                        if (LocalLayoutDirection.current == LayoutDirection.Rtl) {
                            Modifier.graphicsLayer(scaleX = -1f)
                        } else {
                            Modifier
                        }
                    ),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = stringResource(Res.string.above_average),
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun PurchaseButton(
    label: String,
    busy: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled && !busy,
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
    ) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier
                    .size(18.dp)
                    .semantics { contentDescription = label },
                strokeWidth = 2.dp,
            )
        } else {
            Text(label)
        }
    }
}

@Composable
private fun LoadingPurchaseButton() {
    PurchaseButton(
        label = stringResource(Res.string.upgrade),
        busy = true,
        onClick = {},
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun TierCard(
    title: String,
    price: String?,
    priceSuffix: String,
    loading: Boolean = false,
    description: String?,
    features: List<String>,
    cta: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
    billingNote: String? = null,
    hasBillingNote: Boolean = false,
    reserveBillingNote: Boolean = false,
    billingToggle: @Composable (() -> Unit)? = null,
    priceAccessory: @Composable (() -> Unit)? = null,
    footerDescription: String? = null,
    footerLabel: String? = null,
    onFooterClick: (() -> Unit)? = null,
) {
    val content: @Composable () -> Unit = {
        TierCardContent(
            title = title,
            price = price,
            priceSuffix = priceSuffix,
            loading = loading,
            billingNote = billingNote,
            hasBillingNote = hasBillingNote,
            reserveBillingNote = reserveBillingNote,
            billingToggle = billingToggle,
            priceAccessory = priceAccessory,
            description = description,
            features = features,
            cta = cta,
            footerDescription = footerDescription,
            footerLabel = footerLabel,
            onFooterClick = onFooterClick,
        )
    }
    val highlighted = badge != null
    val borderColor by animateColorAsState(
        if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        animationSpec = tween(BADGE_FADE_MILLIS),
    )
    val borderWidth by animateDpAsState(
        if (highlighted) 2.dp else 1.dp,
        animationSpec = tween(BADGE_FADE_MILLIS),
    )
    val elevation by animateDpAsState(
        if (highlighted) 4.dp else 0.dp,
        animationSpec = tween(BADGE_FADE_MILLIS),
    )
    Box(modifier = modifier.fillMaxHeight()) {
        Card(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 12.dp),
            shape = CardShape,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            ),
            border = BorderStroke(borderWidth, borderColor),
            elevation = CardDefaults.cardElevation(defaultElevation = elevation),
        ) {
            content()
        }
        Crossfade(
            targetState = badge,
            animationSpec = tween(BADGE_FADE_MILLIS),
            modifier = Modifier.align(Alignment.TopCenter),
            label = "badge",
        ) { text ->
            if (text != null) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primary,
                    shadowElevation = 4.dp,
                ) {
                    Text(
                        text = text.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        letterSpacing = MaterialTheme.typography.labelSmall.letterSpacing * 1.5,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TierCardContent(
    title: String,
    price: String?,
    priceSuffix: String,
    loading: Boolean,
    billingNote: String?,
    hasBillingNote: Boolean,
    reserveBillingNote: Boolean,
    billingToggle: @Composable (() -> Unit)?,
    priceAccessory: @Composable (() -> Unit)?,
    description: String?,
    features: List<String>,
    cta: @Composable () -> Unit,
    footerDescription: String?,
    footerLabel: String?,
    onFooterClick: (() -> Unit)?,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, top = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(12.dp))

        if (billingToggle != null) {
            billingToggle()
            Spacer(modifier = Modifier.height(12.dp))
        }

        Row(
            horizontalArrangement = Arrangement.Center,
        ) {
            when {
                price != null -> Text(
                    text = price,
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.alignByBaseline(),
                )
                loading -> PriceShimmer(
                    sample = PRICE_SAMPLE,
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.alignByBaseline(),
                )
                else -> Text(
                    text = PRICE_UNKNOWN,
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.alignByBaseline(),
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = priceSuffix,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.alignByBaseline(),
            )
        }

        if (billingNote != null) {
            Text(
                text = billingNote,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        } else if (loading && hasBillingNote) {
            PriceShimmer(
                sample = PRICE_NOTE_SAMPLE,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp),
            )
        } else if (reserveBillingNote) {
            Text(
                text = PRICE_NOTE_SAMPLE,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp).alpha(0f).clearAndSetSemantics {},
            )
        }

        if (priceAccessory != null) {
            Spacer(modifier = Modifier.height(8.dp))
            priceAccessory()
        }

        if (description != null) {
            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
        ) {
            features.forEachIndexed { index, feature ->
                FeatureRow(
                    text = feature,
                    showDivider = index < features.lastIndex,
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f).height(24.dp))

        cta()

        if (footerLabel != null && onFooterClick != null) {
            HorizontalDivider(
                modifier = Modifier.padding(top = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            if (footerDescription != null) {
                Text(
                    text = footerDescription,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
            Button(
                onClick = onFooterClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp, bottom = 16.dp),
                shape = RoundedCornerShape(8.dp),
            ) {
                Text(footerLabel)
            }
        } else {
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun FeatureRow(
    text: String,
    showDivider: Boolean,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            SymbolIcon(
                name = TasksIcons.CHECK,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (showDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            )
        }
    }
}

@Composable
private fun BillingPeriodToggle(
    isAnnual: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    Surface(
        modifier = Modifier.minimumInteractiveComponentSize(),
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
        ) {
            TogglePill(
                text = stringResource(Res.string.annual),
                selected = isAnnual,
                onClick = { onToggle(true) },
            )
            TogglePill(
                text = stringResource(Res.string.monthly),
                selected = !isAnnual,
                onClick = { onToggle(false) },
            )
        }
    }
}

@Composable
private fun TogglePill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.surfaceContainerLowest
        else Color.Transparent,
        shadowElevation = if (selected) 1.dp else 0.dp,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

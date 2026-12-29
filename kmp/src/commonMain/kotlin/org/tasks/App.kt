package org.tasks

import androidx.compose.runtime.CompositionLocalProvider
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.ViewModelStoreProvider
import org.tasks.preferences.QueryPreferences
import org.tasks.compose.showBoardButton
import org.tasks.compose.edit.FloatingToolbarBottomMargin
import org.tasks.compose.FloatingToolbar
import org.tasks.compose.LocalMarkdownEnabled
import org.tasks.data.dao.tasksOrgAccount
import org.tasks.themes.TasksIcons
import org.tasks.viewmodel.rememberAccountViewModelStoreOwner
import org.tasks.compose.resolvePersistedWidth
import org.koin.core.parameter.parametersOf
import org.tasks.board.boardOpened
import org.tasks.compose.LoadingPane
import org.tasks.compose.NoTaskSelected
import org.tasks.compose.AppPlatform
import org.tasks.compose.TaskListPaneActions
import org.tasks.compose.components.SymbolIcon
import org.tasks.compose.components.TooltipIconButton
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.DrawerDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDragHandle
import androidx.compose.material3.VerticalDragHandleDefaults
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.PaneExpansionState
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.rememberPaneExpansionState
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.currentWindowDpSize
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import org.tasks.compose.settings.SettingsListTap
import org.tasks.compose.settings.settingsListTap
import org.tasks.compose.edit.DiscardChangesDialog
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.flow.StateFlow
import org.tasks.compose.settings.ListSettingsState
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.zIndex
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.savedstate.serialization.SavedStateConfiguration
import androidx.window.core.layout.WindowSizeClass
import co.touchlab.kermit.Logger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import com.todoroo.astrid.alarms.AlarmService
import org.tasks.compose.pickers.DueDatePickerSheet
import org.tasks.compose.pickers.SnoozeDialog
import org.tasks.compose.pickers.alarmFromSelection
import org.tasks.compose.pickers.alarmToSelection
import org.tasks.preferences.AppPreferences
import org.tasks.preferences.DatePickerPreferences
import org.tasks.preferences.LookAndFeelSettings
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.getKoin
import org.koin.compose.koinInject
import org.tasks.data.SubtaskTreeRegistry
import org.tasks.data.deletions
import org.koin.compose.viewmodel.koinViewModel
import org.tasks.analytics.AnalyticsEvents
import org.tasks.analytics.Constants
import org.tasks.analytics.Reporting
import org.tasks.analytics.rememberPaywallAnalytics
import org.tasks.auth.TasksServerEnvironment
import org.tasks.billing.BillingProvider
import org.tasks.billing.DesktopLinkClient
import org.tasks.billing.GitHubSponsorClient
import org.tasks.billing.EntitlementProvider
import org.tasks.billing.modifySubscription
import org.tasks.billing.paywallOpened
import org.tasks.billing.restoreSources
import org.tasks.billing.AppStorePurchases
import org.tasks.billing.StoreBillingProvider
import org.tasks.billing.StripePurchases
import org.tasks.billing.SubscriptionProvider
import org.tasks.billing.SubscriptionSkus
import org.tasks.broadcast.RefreshBroadcaster
import org.tasks.caldav.TasksAccountDataRepository
import org.tasks.compose.components.AnimatedBanner
import org.tasks.compose.APP_STORE_SIGN_IN_PROVIDERS
import org.tasks.compose.DEFAULT_SIGN_IN_PROVIDERS
import org.tasks.compose.NavigationBarScrim
import org.tasks.compose.PlatformBackHandler
import org.tasks.compose.rememberPlatformBackPress
import org.tasks.compose.SignInProvider
import org.tasks.compose.SignInProviderDialog
import org.tasks.compose.StatusBarScrim
import org.tasks.compose.UpgradingScreen
import org.tasks.compose.WelcomeScreenLayout
import org.tasks.compose.accounts.AddAccountScreen
import org.tasks.compose.accounts.LocalSignInSession
import org.tasks.compose.accounts.SignInSessionViewModel
import org.tasks.compose.accounts.Platform
import org.tasks.compose.accounts.requiresPro
import org.tasks.compose.chips.ChipDataProvider
import org.tasks.compose.tasklist.TaskList
import org.tasks.compose.CollapsingHeader
import org.tasks.compose.drawer.DrawerItem
import org.tasks.compose.drawer.DrawerItemInset
import org.tasks.compose.drawer.SearchButtonSize
import org.tasks.compose.drawer.TaskListDrawer
import org.tasks.compose.search.SearchScreen
import org.tasks.viewmodel.SearchViewModel
import org.tasks.compose.horizontalResizeCursor
import org.tasks.compose.ResizeHandleTargetWidth
import org.tasks.compose.sharedHorizontalDrag
import org.tasks.compose.platformNavigationBarsPadding
import org.tasks.compose.platformSidebarInsets
import org.tasks.compose.platformStatusBarInsets
import org.tasks.compose.pricing.PricingMode
import org.tasks.compose.SubscriptionOnboardingScreen
import org.tasks.compose.TasksAlertDialog
import org.tasks.compose.TasksBasicAlertDialog
import org.tasks.compose.TasksModalBottomSheet
import org.tasks.compose.pricing.PricingScreen
import org.tasks.compose.pricing.SOURCE_MANAGE_SUBSCRIPTION
import org.tasks.compose.pricing.supporterFeatures
import org.tasks.compose.pricing.cardCheckout
import org.tasks.compose.pricing.cardPortalLauncher
import org.tasks.compose.pricing.rememberPaywallSatisfied
import org.tasks.compose.settings.rememberRestoreCallbacks
import org.tasks.compose.settings.rememberSettingsBackStack
import org.tasks.compose.settings.restoreSuccessButtonText
import org.tasks.compose.settings.CaldavAccountSettingsDetail
import org.tasks.compose.accounts.SignInErrorDialog
import org.tasks.compose.accounts.SignInProgressDialog
import org.tasks.compose.settings.CaldavAccountSettingsPane
import org.tasks.compose.settings.DesktopLinkCallbacks
import org.tasks.compose.settings.RestorePurchasesScreen
import org.tasks.compose.settings.SettingsHome
import org.tasks.compose.settings.EtebaseAccountSettingsDetail
import org.tasks.compose.settings.EtebaseAccountSettingsPane
import org.tasks.compose.settings.GoogleTasksAccountSettingsDetail
import org.tasks.compose.settings.GoogleTasksAccountSettingsPane
import org.tasks.compose.settings.MicrosoftAccountSettingsDetail
import org.tasks.compose.settings.MicrosoftAccountSettingsPane
import org.tasks.compose.settings.HelpAndFeedbackDetail
import org.tasks.compose.settings.NavigationDrawerDetail
import org.tasks.compose.settings.NotificationsDetail
import org.tasks.compose.settings.TaskDefaultsDetail
import org.tasks.compose.settings.LinkDesktopScreen
import org.tasks.compose.settings.ListSettingsScreen
import org.tasks.compose.settings.TagSettingsScreen
import org.tasks.compose.settings.LocalAccountSettingsDetail
import org.tasks.compose.settings.LocalAccountSettingsPane
import org.tasks.compose.settings.LookAndFeelDetail
import org.tasks.compose.settings.MainSettingsScreen
import org.tasks.compose.settings.ManageSubscriptionSheetContent
import org.tasks.compose.settings.OpenTaskAccountSettingsDetail
import org.tasks.compose.settings.OpenTaskAccountSettingsPane
import org.tasks.compose.settings.ProCardState
import org.tasks.compose.settings.ListMenuButton
import org.tasks.compose.settings.SettingsNavDisplay
import org.tasks.compose.settings.SettingsPane
import org.tasks.compose.settings.TasksAccountSettingsDetail
import org.tasks.compose.settings.settingsPaneDirective
import org.tasks.compose.settings.TasksAccountSettingsPane
import org.tasks.compose.settings.WorksWithDetail
import org.tasks.compose.sort.SortSheetHost
import org.tasks.data.UUIDHelper
import org.tasks.data.dao.CaldavDao
import org.tasks.data.dao.TagDataDao
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar
import org.tasks.data.entity.TagData
import org.tasks.data.getOrCreateAccountForNewList
import org.tasks.data.NewListAccounts
import org.tasks.data.NewListAction
import org.tasks.data.newListAction
import org.tasks.newTaskDestination
import org.tasks.compose.GuestCreateListDialog
import org.tasks.extensions.guarded
import org.tasks.filters.CaldavFilter
import org.tasks.filters.CustomFilter
import org.tasks.filters.EmptyFilter
import org.tasks.filters.Filter
import org.tasks.filters.FilterProvider.Companion.REQUEST_NEW_TAGS
import org.tasks.filters.key
import org.tasks.board.BoardPane
import org.tasks.compose.SaveFailureSnackbar
import org.tasks.board.BoardViewModel
import org.tasks.board.rememberBoardEditorState
import org.tasks.xr.LocalSpatialControls
import org.tasks.filters.FilterPreferenceCodec
import org.tasks.filters.MyTasksFilter
import org.tasks.filters.PlaceFilter
import org.tasks.filters.SearchFilter
import org.tasks.preferences.TasksPreferences
import org.tasks.filters.TagFilter
import org.tasks.service.UpgradeState
import org.tasks.tasklist.TasksResults
import org.tasks.themes.BaseTheme
import org.tasks.themes.FilterTheme
import org.tasks.themes.ThemeColorSpring
import org.tasks.themes.rememberThemeColor
import org.tasks.themes.isDarkTheme
import org.tasks.themes.TasksTheme
import org.tasks.time.DateTimeUtils2.currentTimeMillis
import org.tasks.reminders.SNOOZE_PICKER_OFFSET
import org.tasks.viewmodel.AddAccountViewModel
import org.tasks.viewmodel.AppViewModel
import org.tasks.viewmodel.CaldavCalendarSettingsViewModel
import org.tasks.viewmodel.DrawerViewModel
import org.tasks.viewmodel.EtebaseCalendarSettingsViewModel
import org.tasks.viewmodel.LocalListSettingsViewModel
import org.tasks.viewmodel.TagSettingsViewModel
import org.tasks.viewmodel.FilterPickerViewModel
import org.tasks.viewmodel.ListSettingsViewModel
import org.tasks.viewmodel.GoogleTaskListSettingsViewModel
import org.tasks.viewmodel.MicrosoftListSettingsViewModel
import org.tasks.viewmodel.MainSettingsViewModel
import org.tasks.viewmodel.PendingTaskSaves
import org.tasks.viewmodel.ProCardViewModel
import org.tasks.viewmodel.OnboardingNavigation
import org.tasks.viewmodel.OnboardingScreen
import org.tasks.viewmodel.OnboardingState
import org.tasks.viewmodel.routeOnboarding
import org.tasks.viewmodel.SubscriptionOnboardingViewModel
import org.tasks.viewmodel.SortSettingsViewModel
import org.tasks.viewmodel.TaskEditViewModel
import org.tasks.viewmodel.TaskListViewModel
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.cancel
import tasks.kmp.generated.resources.create_list_in_app
import tasks.kmp.generated.resources.open_app
import tasks.kmp.generated.resources.board
import tasks.kmp.generated.resources.add_account
import tasks.kmp.generated.resources.back
import tasks.kmp.generated.resources.dismiss
import tasks.kmp.generated.resources.local_list_description
import tasks.kmp.generated.resources.local_list_title
import tasks.kmp.generated.resources.not_available_desktop
import tasks.kmp.generated.resources.resize_panes
import tasks.kmp.generated.resources.settings
import tasks.kmp.generated.resources.url_sponsor
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun App(
    openUrl: (String) -> Unit = {},
    environments: List<TasksServerEnvironment.Environment> = emptyList(),
    currentEnvironment: String = TasksServerEnvironment.ENV_PRODUCTION,
    onSelectEnvironment: (String) -> Unit = {},
    searchShortcuts: Flow<Unit>? = null,
    onLaunchedTaskClosed: () -> Unit = {},
    onLaunchedTaskReplaced: () -> Unit = {},
    onReady: () -> Unit = {},
    onPaywallShowing: (Boolean) -> Unit = {},
    initialLookAndFeel: LookAndFeelSettings = LookAndFeelSettings(),
    resolveTheme: @Composable (LookAndFeelSettings) -> AppTheme = { it.appTheme() },
) {
    val uriHandler = remember(openUrl) {
        object : androidx.compose.ui.platform.UriHandler {
            override fun openUri(uri: String) {
                val normalized = when {
                    uri.contains("://") || uri.startsWith("mailto:") -> uri
                    else -> "https://$uri"
                }
                openUrl(normalized)
            }
        }
    }
    val tasksPreferences = koinInject<TasksPreferences>()
    val appPreferences = koinInject<AppPreferences>()
    val lookAndFeel by remember(appPreferences) { appPreferences.lookAndFeelChanges() }
        .collectAsState(initial = initialLookAndFeel)
    val appTheme = resolveTheme(lookAndFeel)
    TasksTheme(theme = appTheme.theme, primary = appTheme.primary) {
        val upgradeState = koinInject<UpgradeState>()
        val upgraded by produceState(upgradeState.isReady) {
            upgradeState.awaitReady("App")
            value = true
        }
        if (!upgraded) {
            UpgradingScreen()
            return@TasksTheme
        }
        val repeatRuleToString = koinInject<org.tasks.repeats.RepeatRuleToString>()
        val tagDataDao = koinInject<org.tasks.data.dao.TagDataDao>()
        val syncAdapters = koinInject<org.tasks.sync.SyncAdapters>()
        val is24Hour = org.tasks.time.is24HourFormat()
        val taskEditDependencies = remember(repeatRuleToString, tagDataDao, syncAdapters, is24Hour) {
            org.tasks.compose.edit.TaskEditDependencies(
                repeatRuleToString = repeatRuleToString,
                createTagPickerViewModel = { org.tasks.tags.TagPickerViewModel(tagDataDao, syncAdapters) },
                is24HourFormat = is24Hour,
            )
        }
        val signInSession = koinViewModel<SignInSessionViewModel>().session
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalUriHandler provides uriHandler,
            org.tasks.compose.edit.LocalTaskEditDependencies provides taskEditDependencies,
            LocalSignInSession provides signInSession,
            LocalMarkdownEnabled provides lookAndFeel.markdown,
        ) {
        Surface(modifier = Modifier.fillMaxSize()) {
            val appViewModel = koinViewModel<AppViewModel>()
            val configuration = koinInject<PlatformConfiguration>()
            val reporting = koinInject<Reporting>()
            val pendingSaves = koinInject<PendingTaskSaves>()
            val subtaskTrees = koinInject<SubtaskTreeRegistry>()
            val hasAccount by appViewModel.hasAccount.collectAsState()
            val subscriptionProvider = koinInject<SubscriptionProvider>()
            val stripePurchases = koinInject<StripePurchases>()
            val koin = getKoin()
            val storeBillingProvider = remember(koin) { koin.getOrNull<StoreBillingProvider>() }
            val appStorePurchases = remember(koin) { koin.getOrNull<AppStorePurchases>() }
            val subscriptionInfo by subscriptionProvider.subscription.collectAsState(initial = null)
            var cloudSignInSource by rememberSaveable { mutableStateOf<String?>(null) }
            val signInProviders = if (configuration.appStore == AppStore.APP_STORE) {
                APP_STORE_SIGN_IN_PROVIDERS
            } else {
                DEFAULT_SIGN_IN_PROVIDERS
            }
            fun showCloudSignIn(source: String) {
                reporting.logEvent(
                    AnalyticsEvents.PRICING_SIGN_IN_CLICK,
                    AnalyticsEvents.PARAM_SOURCE to source,
                )
                cloudSignInSource = source
            }
            fun signInToTasksOrg(provider: SignInProvider, source: String, owned: Boolean = true) {
                val oauthProvider = provider.oauthProvider
                reporting.logEvent(
                    AnalyticsEvents.SIGN_IN_PROVIDER_SELECTED,
                    AnalyticsEvents.PARAM_PROVIDER to oauthProvider.name,
                )
                signInSession.signIn(
                    platform = Platform.TASKS_ORG,
                    provider = oauthProvider,
                    source = source,
                    owned = owned,
                )
            }
            var wasInOnboarding by rememberSaveable { mutableStateOf(false) }
            var wasInCloudOnboarding by rememberSaveable { mutableStateOf(false) }

            // Layout geometry is read off the main thread; hold the first frame until it lands
            // rather than drawing defaults and animating to the stored values a frame later. Read
            // from AppViewModel, which is built either way - gating on a view model that also runs
            // the drawer's filter queries meant running those queries behind the welcome screen.
            //
            // It only ever goes from null to a value, so this gate cannot close again: everything
            // below - the back stack, and every view model hanging off it - lives inside this
            // branch, and re-entering the gate would dispose the lot.
            val layout = appViewModel.layout.collectAsState().value

            SnoozeRequests()

            if (hasAccount == null || layout == null) {
                return@Surface
            }

            val backStack = rememberNavBackStack(
                SavedStateConfiguration {
                    serializersModule = SerializersModule {
                        polymorphic(NavKey::class) {
                            subclass(WelcomeDestination::class, WelcomeDestination.serializer())
                            subclass(AddAccountDestination::class, AddAccountDestination.serializer())
                            subclass(CaldavSignInDestination::class, CaldavSignInDestination.serializer())
                            subclass(EtebaseSignInDestination::class, EtebaseSignInDestination.serializer())
                            subclass(TaskListDestination::class, TaskListDestination.serializer())
                            subclass(TaskEditDestination::class, TaskEditDestination.serializer())
                            subclass(SettingsDestination::class, SettingsDestination.serializer())
                            subclass(BoardDestination::class, BoardDestination.serializer())
                            subclass(SearchDestination::class, SearchDestination.serializer())
                            subclass(LinkDesktopDestination::class, LinkDesktopDestination.serializer())
                            subclass(RestorePurchasesDestination::class, RestorePurchasesDestination.serializer())
                            subclass(PricingDestination::class, PricingDestination.serializer())
                            subclass(
                                SubscriptionOnboardingDestination::class,
                                SubscriptionOnboardingDestination.serializer(),
                            )
                        }
                    }
                },
                if (hasAccount == true) TaskListDestination else WelcomeDestination,
            )

            val coveredByPaywall = backStack.lastOrNull().hidesDialogs
            val celebrating = backStack.lastOrNull().discardsDialogs
            val spatialControls = LocalSpatialControls.current
            val boardOnBackStack = backStack.any { it is BoardDestination }
            DisposableEffect(spatialControls, boardOnBackStack) {
                val hold = spatialControls?.takeIf { boardOnBackStack }?.holdFullSpace()
                onDispose { hold?.release() }
            }

            val appPlatform = koinInject<AppPlatform>()
            LaunchedEffect(Unit) {
                combine(
                    snapshotFlow { hasAccount },
                    snapshotFlow { backStack.isAddingAccount() },
                    tasksPreferences.flow(TasksPreferences.needsCloudOnboarding, false),
                    appPlatform.importing,
                ) { account, addingAccount, needsCloud, importing ->
                    OnboardingInputs(account, addingAccount, needsCloud, importing)
                }
                    .distinctUntilChanged()
                    .collect { (account, addingAccount, needsCloud, importing) ->
                        val routing = routeOnboarding(
                            state = OnboardingState(wasInOnboarding, wasInCloudOnboarding),
                            hasAccount = account,
                            needsCloudOnboarding = needsCloud,
                            isImporting = importing,
                            isAddingAccount = addingAccount,
                        )
                        val leftCloudOnboarding = wasInCloudOnboarding && !routing.state.wasInCloudOnboarding
                        wasInOnboarding = routing.state.wasInOnboarding
                        wasInCloudOnboarding = routing.state.wasInCloudOnboarding
                        when (val navigation = routing.navigation) {
                            is OnboardingNavigation.Push ->
                                backStack.push(navigation.screen.destination)
                            is OnboardingNavigation.ClearBackStack ->
                                if (
                                    !leftCloudOnboarding ||
                                    navigation.screen != OnboardingScreen.HOME ||
                                    !backStack.leaveCloudOnboarding()
                                ) {
                                    backStack.replaceAllWith(navigation.screen.destination)
                                }
                            null -> Unit
                        }
                    }
            }

            // Not built during onboarding. All three start querying the moment they are constructed
            // - the task list from its own state flow, the drawer and the picker from init - and
            // none of them has an account to query for yet, so building them unconditionally had
            // them running the task list, drawer and list-picker queries behind the welcome screen.
            val accountScope = rememberAccountViewModelStoreOwner(hasAccount == true)
            val taskListViewModel = if (hasAccount == true) {
                koinViewModel<TaskListViewModel>(viewModelStoreOwner = accountScope)
            } else {
                null
            }
            val drawerViewModel = if (hasAccount == true) {
                koinViewModel<DrawerViewModel>(viewModelStoreOwner = accountScope)
            } else {
                null
            }
            // Scoped to the app rather than to the task edit nav entry. Inside the entry it was
            // rebuilt on every task open, re-running listPickerItems() and allLists() each time.
            val listPickerViewModel = if (hasAccount == true) {
                koinViewModel<FilterPickerViewModel>(
                    viewModelStoreOwner = accountScope,
                    key = "list_picker",
                    parameters = { parametersOf(true) },
                )
            } else {
                null
            }

            val topDestination = backStack.lastOrNull()
            val showChrome = topDestination.isTaskListPane || topDestination is TaskEditDestination
            val hasDetailOpen = topDestination is TaskEditDestination
            val sheetExpected = hasDetailOpen && backStack.any { it !is TaskEditDestination }

            val density = LocalDensity.current
            val layoutDirection = LocalLayoutDirection.current
            val windowWidth = currentWindowDpSize().width
            val wideLayout = windowWidth >= 600.dp

            val storedSidebarWidth = layout.sidebarWidth
            val storedPaneWidth = layout.taskListPaneWidth
            val sidebarExpanded = layout.sidebarExpanded
            // The start edge, not the left one. The sidebar is laid out at the start, so in RTL it
            // has to reserve the right-hand inset - and this is no longer only padding: every width
            // decision below is computed from it, so taking the wrong side told the app it had space
            // it didn't and let it pick a two-pane layout that squeezed the editor under its minimum.
            val sidebarCutout = platformSidebarInsets().calculateStartPadding(layoutDirection)

            val mediumLayout = wideLayout && windowWidth < TwoPaneWindowMinWidth
            val sidebarNeeds = if (hasDetailOpen && !(mediumLayout && sheetExpected)) TwoPaneMinWidth else TaskListPaneMinWidth
            // Widths are clamped for display only. The stored preference is never overwritten by a
            // window too narrow to honour it, so it comes back when there's room again.
            val maxSidebarWidth =
                (windowWidth - sidebarCutout - PanelGutterWidth - sidebarNeeds)
                    .coerceAtLeast(SidebarMinWidth)
            // Non-null only while the user is dragging the sidebar handle.
            var draggedSidebarWidth by remember { mutableStateOf<Dp?>(null) }
            val sidebarWidth = (draggedSidebarWidth ?: storedSidebarWidth)
                .coerceIn(SidebarMinWidth, maxSidebarWidth)

            val expandedSidebarSpace = sidebarCutout + sidebarWidth + PanelGutterWidth
            val railSidebarSpace = sidebarCutout + SidebarRailWidth
            // The rail is the cheapest footprint there is, so if the panes don't fit beside it they
            // don't fit beside any sidebar. Both rungs have to be monotonic in the sidebar's own
            // state, or the menu button inverts: testing "does the *current* footprint fit" made
            // expanding hide the sidebar wherever the drawer didn't fit but the rail did. Which
            // rung applies never depends on sidebarExpanded, and - because maxSidebarWidth is
            // clamped against the same sidebarNeeds - never on the live drag width either.
            val showSidebar = wideLayout &&
                (!hasDetailOpen || !mediumLayout || sheetExpected) &&
                windowWidth - railSidebarSpace >= sidebarNeeds
            // maxSidebarWidth is clamped up to SidebarMinWidth, so there is a band of widths - with
            // a task open, roughly 840dp to 888dp - where the rail fits beside the panes but no
            // sidebar can ever expand beside them. Everything that offers to expand has to know,
            // or it offers something that cannot happen.
            val canExpandSidebar = showSidebar &&
                windowWidth - expandedSidebarSpace >= sidebarNeeds
            val sidebarShownExpanded = canExpandSidebar && sidebarExpanded
            // Stepping down to the rail is animated, but only the sidebar itself animates.
            val sidebarExpandProgress by key(showSidebar) {
                animateFloatAsState(
                    targetValue = if (sidebarShownExpanded) 1f else 0f,
                    label = "sidebarExpand",
                )
            }
            val currentSidebarWidth = lerp(SidebarRailWidth, sidebarWidth, sidebarExpandProgress)
            // Where the sidebar is going, never where it currently is. Everything below decides how
            // many panes there are, and the scene strategy tears the editor pane down and rebuilds
            // it whenever that answer changes - so an answer derived from a value that is mid-flight
            // flips twice per animation. Opening a task at ~850dp collapses the sidebar to a rail,
            // and reading the in-flight width there said "one pane" for the first half of the
            // collapse and "two panes" for the rest. The panes are laid out inside whatever the
            // animating sidebar leaves them either way; it is only the count that has to hold still.
            val sidebarSpace = if (showSidebar) {
                sidebarCutout +
                    if (sidebarShownExpanded) sidebarWidth + PanelGutterWidth else SidebarRailWidth
            } else {
                0.dp
            }
            val paneAreaWidth = windowWidth - sidebarSpace
            // The window size class decides whether two panes are wanted; the space actually left
            // over beside the sidebar decides whether they fit.
            val twoPaneLayout = isTwoPaneLayout(windowWidth, paneAreaWidth)
            val sideSheetDetail = wideLayout && !twoPaneLayout
            val maxListPaneWidth = (paneAreaWidth - PanelGutterWidth - TaskEditPaneMinWidth)
                .coerceAtLeast(TaskListPaneMinWidth)
            val listPaneWidth = storedPaneWidth.coerceIn(TaskListPaneMinWidth, maxListPaneWidth)
            val sideSheetWidth = (windowWidth * 0.65f).coerceAtLeast(TaskEditPaneMinWidth).coerceAtMost(windowWidth)
            val sideSheetHost = remember {
                SideSheetHostState(revealed = sheetExpected && appViewModel.isEditorReady(topDestination))
            }
            val hostLifecycle = LocalLifecycleOwner.current.lifecycle
            val sideSheetStrategy = remember(sideSheetDetail) {
                SideSheetSceneStrategy(
                    enabled = sideSheetDetail,
                    host = sideSheetHost,
                    expected = {
                        backStack.lastOrNull() is TaskEditDestination &&
                            backStack.any { it !is TaskEditDestination }
                    },
                )
            }

            val paneExpansionState = rememberPaneExpansionState()
            LaunchedEffect(paneExpansionState, listPaneWidth, density) {
                paneExpansionState.setFirstPaneWidth(with(density) { listPaneWidth.roundToPx() })
            }
            val windowAdaptiveInfo = currentWindowAdaptiveInfoV2()
            val paneDirective = remember(windowAdaptiveInfo, twoPaneLayout) {
                val directive = calculatePaneScaffoldDirective(windowAdaptiveInfo)
                    .copy(horizontalPartitionSpacerSize = PanelGutterWidth)
                directive.copy(maxHorizontalPartitions = if (twoPaneLayout) 2 else 1)
            }
            val listDetailStrategy = rememberListDetailSceneStrategy<NavKey>(
                directive = paneDirective,
                paneExpansionState = paneExpansionState,
                paneExpansionDragHandle = { state ->
                    TaskListPaneDragHandle(
                        paneExpansionState = state,
                        width = listPaneWidth,
                        maxWidth = maxListPaneWidth,
                        storedWidth = storedPaneWidth,
                        onWidthChanged = { appViewModel.setTaskListPaneWidth(it) },
                    )
                },
            )

            val taskListState = taskListViewModel?.state?.collectAsState()?.value
            val drawerState = drawerViewModel?.let { it.state.collectAsState().value }
                ?: EmptyDrawerState
            val materialDrawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
            val chromeScope = rememberCoroutineScope()
            val chromeCaldavDao = koinInject<CaldavDao>()
            val tasksAccountDataRepository = koinInject<TasksAccountDataRepository>()
            val isDarkChrome = isDarkTheme()
            var newListAccountId by rememberSaveable { mutableStateOf<Long?>(null) }
            var createTaskAfterList by rememberSaveable { mutableStateOf(false) }
            var taskAfterListSource by rememberSaveable { mutableStateOf("fab") }
            var taskAfterListTitle by rememberSaveable { mutableStateOf<String?>(null) }
            var listSettingsRequest by rememberSaveable(stateSaver = ListSettingsRequestSaver) {
                mutableStateOf<ListSettingsRequest?>(null)
            }
            var celebrations by rememberSaveable { mutableIntStateOf(0) }
            LaunchedEffect(celebrating) {
                if (celebrating) {
                    celebrations++
                    newListAccountId = null
                    createTaskAfterList = false
                }
            }
            val writableListFlow = remember(chromeCaldavDao) { chromeCaldavDao.watchHasWritableList() }
            val hasWritableList by writableListFlow.collectAsState(initial = true)

            // Seeded here rather than in the task list nav entry: that entry is disposed whenever a
            // task is opened in single-pane, and re-running this on back would undo the user's pick.
            val filterCodec = koinInject<FilterPreferenceCodec>()
            LaunchedEffect(taskListViewModel) {
                if (taskListViewModel != null &&
                    taskListViewModel.state.value.filter is EmptyFilter
                ) {
                    val startup = startupFilter(appPreferences, filterCodec)
                    if (taskListViewModel.state.value.filter is EmptyFilter) {
                        taskListViewModel.setFilter(startup)
                    }
                }
            }

            // The one place the drawer's selection is set. Everywhere that changes the filter -
            // the drawer itself, the list and tag dialogs, the seed above, a restored back stack -
            // goes through the task list view model, so mirroring it here rather than at each of
            // those call sites leaves nothing to keep in sync by hand.
            LaunchedEffect(taskListState?.filter) {
                taskListState?.filter?.let { filter ->
                    drawerViewModel?.setSelectedFilter(filter)
                    if (filter !is EmptyFilter && filter !is SearchFilter) {
                        filterCodec.encode(filter)?.let {
                            appPreferences.setLastViewedList(it)
                        }
                    }
                }
            }

            fun closeDetail() {
                if (backStack.lastOrNull() is TaskEditDestination) {
                    backStack.removeLastOrNull()
                }
            }

            fun closeSearch() {
                Snapshot.withMutableSnapshot {
                    val searchIndex = backStack.indexOfLast { it is SearchDestination }
                    if (searchIndex >= 0 && backStack.drop(searchIndex + 1).all { it is TaskEditDestination }) {
                        while (backStack.size > searchIndex) {
                            backStack.removeLastOrNull()
                        }
                    }
                }
            }

            fun openSearch() {
                if (backStack.none { it is SearchDestination }) {
                    reporting.logEvent(AnalyticsEvents.SEARCH)
                }
                Snapshot.withMutableSnapshot {
                    while (backStack.lastOrNull() is TaskEditDestination) {
                        backStack.removeLastOrNull()
                    }
                    backStack.push(SearchDestination)
                }
            }

            var searchFocusRequested by remember { mutableStateOf(false) }
            LaunchedEffect(showChrome, searchShortcuts) {
                if (showChrome) {
                    searchShortcuts?.collect {
                        if (materialDrawerState.isOpen) {
                            launch { materialDrawerState.close() }
                        }
                        openSearch()
                        searchFocusRequested = true
                    }
                }
            }

            fun openTask(destination: TaskEditDestination): Boolean {
                // The detail entry has to sit directly on the list entry: ListDetailSceneStrategy
                // walks back from the top and stops at the first entry belonging to another scene,
                // so anything wedged in between collapses the scene to the editor alone and leaves
                // back pointing at that screen instead of the list.
                return Snapshot.withMutableSnapshot {
                    val listIndex = backStack.indexOfLast { it.isTaskListPane }
                    // No task list on the stack at all means this request has outlived the screen it
                    // came from: the last account went away and onboarding replaced everything.
                    // Rebuilding the stack here destroyed that onboarding - or an in-flight sign-in
                    // - and dropped an accountless user onto a task list and editor that have no
                    // view models to render with.
                    if (listIndex < 0) {
                        return@withMutableSnapshot false
                    }
                    // Only ever displaces another editor. Callers can suspend on the way here - the
                    // FAB waits for a list to be created first - and the user can have opened
                    // settings in the meantime; popping that would clear its view models and saved
                    // state and drop them into an editor they never asked for. A request that stale
                    // is dropped instead.
                    if (backStack.drop(listIndex + 1).any { it !is TaskEditDestination }) {
                        return@withMutableSnapshot false
                    }
                    while (backStack.size > listIndex + 1) {
                        backStack.removeLastOrNull()
                    }
                    backStack.add(destination)
                    true
                }
            }

            //
            val taskRequests = koinInject<TaskRequests>()
            LaunchedEffect(taskRequests) {
                taskRequests.openRequests.collect { request ->
                    //
                    request.complete(
                        guarded(
                            tag = "App",
                            what = "Failed to open ${request.destination}",
                            fallback = false,
                        ) {
                            openTask(request.destination)
                        }
                    )
                }
            }

            val paywallRequests = koinInject<PaywallRequests>()
            LaunchedEffect(paywallRequests) {
                paywallRequests.openRequests.collect { backStack.push(it) }
            }
            val currentOnPaywallShowing by rememberUpdatedState(onPaywallShowing)
            LaunchedEffect(Unit) {
                snapshotFlow { backStack.any { it is PricingDestination } }
                    .collect { currentOnPaywallShowing(it) }
            }

            val listSettingsRequests = koinInject<ListSettingsRequests>()
            LaunchedEffect(listSettingsRequests) {
                listSettingsRequests.openRequests.collect { listSettingsRequest = it }
            }

            var launchedTask by rememberSaveable { mutableStateOf<String?>(null) }
            LaunchedEffect(taskRequests, taskListViewModel) {
                val viewModel = taskListViewModel ?: return@LaunchedEffect
                taskRequests.launchRequests.collectLatest { launch ->
                    val closeSearch = launch.filter != null
                    snapshotFlow { backStack.acceptsLaunch(closeSearch) }.first { it }
                    if (!taskRequests.consume(launch)) {
                        Logger.i("App") { "Superseded $launch" }
                        return@collectLatest
                    }
                    guarded(tag = "App", what = "Failed to launch", fallback = Unit) {
                        val popped = Snapshot.withMutableSnapshot {
                            backStack.popForLaunch(closeSearch)
                        }
                        if (!popped) {
                            Logger.i("App") { "Dropped $launch" }
                            launch.task?.let { taskRequests.takeDraft(it.remoteId) }
                            return@guarded
                        }
                        Logger.i("App") { "Opening $launch" }
                        launchedTask = null
                        chromeScope.launch { materialDrawerState.close() }
                        launch.filter?.let { viewModel.setFilter(it) }
                        launch.task?.let { destination ->
                            if (openTask(destination)) {
                                launchedTask = destination.remoteId
                            }
                        }
                        if (launch.addAccount) {
                            backStack.push(AddAccountDestination)
                        }
                        if (launch.openSettings) {
                            backStack.push(SettingsDestination)
                        }
                    }
                }
            }
            val currentOnLaunchedTaskClosed by rememberUpdatedState(onLaunchedTaskClosed)
            val currentOnLaunchedTaskReplaced by rememberUpdatedState(onLaunchedTaskReplaced)
            LaunchedEffect(launchedTask) {
                val remoteId = launchedTask ?: return@LaunchedEffect
                snapshotFlow { backStack.hasLaunchedTask(remoteId) }.first { !it }
                if (launchedTask != remoteId) {
                    return@LaunchedEffect
                }
                launchedTask = null
                currentOnLaunchedTaskReplaced()
            }

            fun closeEditor(destination: TaskEditDestination) {
                if (backStack.closeLaunchedTask(destination, launchedTask)) {
                    launchedTask = null
                    currentOnLaunchedTaskClosed()
                }
            }

            fun applyOpen(action: OpenTask, destination: TaskEditDestination) {
                when (action) {
                    is OpenTask.Ignore -> Unit
                    is OpenTask.Replace -> openTask(destination)
                    is OpenTask.Stack -> Snapshot.withMutableSnapshot {
                        backStack.add(destination)
                    }
                    is OpenTask.Resume -> Snapshot.withMutableSnapshot {
                        while (backStack.size > action.index + 1) {
                            backStack.removeLastOrNull()
                        }
                    }
                }
            }

            fun openSubtask(destination: TaskEditDestination) {
                applyOpen(openSubtask(backStack, destination), destination)
            }

            fun openTaskFromList(destination: TaskEditDestination) {
                applyOpen(
                    openTaskFromList(
                        backStack = backStack,
                        destination = destination,
                        heldByEditor = subtaskTrees.holds(
                            destination.taskId,
                            destination.remoteId,
                        ),
                        doomedByEditor = subtaskTrees.isDoomed(
                            destination.taskId,
                            destination.remoteId,
                        ),
                    ),
                    destination,
                )
            }

            // The filter is passed in rather than read from taskListState: a caller that just
            // called setFilter still sees the previous value here, because the collector that
            // publishes it hasn't been dispatched yet.
            // Read through these rather than closing over the values directly. NavDisplay builds
            // its entries inside a remember keyed on the back stack, so a callback an entry
            // captured keeps whatever these were at the last navigation - and window geometry, the
            // selected filter and "is there a writable list" all change without one.
            val currentTaskListState by rememberUpdatedState(taskListState)
            fun onFilterSaved(filter: Filter) {
                drawerViewModel?.updateFilters()
                if (currentTaskListState?.filter?.let(filter::areItemsTheSame) != true) closeDetail()
                taskListViewModel?.setFilter(filter)
                closeSearch()
            }
            fun onFilterDeleted() {
                drawerViewModel?.updateFilters()
                closeDetail()
                chromeScope.launch { taskListViewModel?.setFilter(MyTasksFilter.create()) }
            }
            val startDestinationReady = topDestination !is TaskListDestination ||
                taskListState?.filter?.let { it !is EmptyFilter } == true
            val currentOnReady by rememberUpdatedState(onReady)
            LaunchedEffect(startDestinationReady) {
                if (startDestinationReady) currentOnReady()
            }
            val currentHasWritableList by rememberUpdatedState(hasWritableList)
            val currentCanExpandSidebar by rememberUpdatedState(canExpandSidebar)
            val currentShowSidebar by rememberUpdatedState(showSidebar)
            val currentSidebarShownExpanded by rememberUpdatedState(sidebarShownExpanded)
            val currentDrawerState by rememberUpdatedState(drawerState)
            val currentCelebrations by rememberUpdatedState(celebrations)
            val currentCoveredByPaywall by rememberUpdatedState(coveredByPaywall)
            val currentListPickerViewModel by rememberUpdatedState(listPickerViewModel)
            val currentPaneDirective by rememberUpdatedState(paneDirective)

            fun closeEditorsUnderBoard() {
                Snapshot.withMutableSnapshot {
                    val boardIndex = backStack.indexOfLast { it is BoardDestination }
                    for (index in boardIndex - 1 downTo 0) {
                        if (backStack[index] is TaskEditDestination) {
                            backStack.removeAt(index)
                        }
                    }
                }
            }

            fun navigateToNewTask(
                filter: Filter? = currentTaskListState?.filter,
                source: String = "fab",
                title: String? = null,
            ) {
                reporting.addTask(source)
                val tappedOn = backStack.toList()
                chromeScope.launch {
                    val draft = appPlatform.createTask(filter, title)
                    val destination = draft?.let { taskRequests.destination(it, filter, title) }
                        ?: newTaskDestination(filter, title)
                    if (backStack.toList() != tappedOn || !openTask(destination)) {
                        taskRequests.takeDraft(destination.remoteId)
                    }
                }
            }

            fun createTask(
                createAfterList: Boolean,
                source: String = "fab",
                title: String? = null,
                open: () -> Unit,
            ) {
                chromeScope.launch {
                    if (currentHasWritableList) {
                        open()
                    } else {
                        val account = chromeCaldavDao.getOrCreateAccountForNewList(tasksAccountDataRepository)
                        createTaskAfterList = createAfterList
                        taskAfterListSource = source
                        taskAfterListTitle = title
                        newListAccountId = account.id
                    }
                }
            }

            val onCreateTask: () -> Unit = { createTask(createAfterList = true) { navigateToNewTask() } }

            val onMenuClick: () -> Unit = {
                if (currentCanExpandSidebar) {
                    // Toggles what is actually on screen, not the stored preference. Where the two
                    // disagree the preference is one this window can't honour, and writing the
                    // flipped value back inverts the button the next time it can.
                    appViewModel.setSidebarExpanded(!currentSidebarShownExpanded)
                } else {
                    // Either narrow, or wide with the sidebar pinned to the rail. A rail has
                    // nowhere to show list names, so the menu button opens the modal drawer.
                    chromeScope.launch {
                        if (materialDrawerState.isOpen) materialDrawerState.close()
                        else materialDrawerState.open()
                    }
                }
            }

            val onDrawerItemClick: (DrawerItem) -> Unit = { item ->
                when (item) {
                    is DrawerItem.Filter -> {
                        taskListViewModel?.setFilter(item.filter)
                        if (materialDrawerState.isOpen) {
                            chromeScope.launch { materialDrawerState.close() }
                        }
                        closeDetail()
                        closeSearch()
                    }
                    is DrawerItem.Header -> drawerViewModel?.toggleCollapsed(item.header)
                    is DrawerItem.SignIn -> {}
                }
            }

            val platformDrawerAdd = appPlatform.drawerAddHandler { filter ->
                drawerViewModel?.updateFilters()
                taskListViewModel?.setFilter(filter)
                if (materialDrawerState.isOpen) {
                    chromeScope.launch { materialDrawerState.close() }
                }
                closeDetail()
                closeSearch()
            }
            val onAddClick: (DrawerItem.Header) -> Unit = { header ->
                val requestCode = header.header.addIntentRc
                when {
                    requestCode == REQUEST_NEW_TAGS -> listSettingsRequest = ListSettingsRequest.NewTag
                    platformDrawerAdd?.invoke(requestCode) == true -> Unit
                    else -> header.header.id.toLongOrNull()?.let { newListAccountId = it }
                }
            }

            // Lives here, not inside TaskListChrome: the branches below are disposed whenever the
            // chrome is hidden or the window crosses the narrow/wide boundary, and this is no
            // longer inside a nav entry whose saveable state the decorator would preserve.
            val sidebarListState = rememberLazyListState()
            // The modal drawer needs its own. With the sidebar pinned to a rail both are composed
            // at once, and two lists can't share one LazyListState.
            val modalDrawerListState = rememberLazyListState()

            if (
                hasAccount == true &&
                (showChrome || topDestination is BoardDestination)
            ) {
                appPlatform.TermsOfServicePrompt(openUrl)
            }

            TaskListChrome(
                onCloudSignIn = { showCloudSignIn(AnalyticsEvents.SOURCE_DRAWER) },
                onSyncErrorClick = {
                    if (materialDrawerState.isOpen) {
                        chromeScope.launch { materialDrawerState.close() }
                    }
                    backStack.push(SettingsDestination)
                },
                onSettingsClick = {
                    if (materialDrawerState.isOpen) {
                        chromeScope.launch { materialDrawerState.close() }
                    }
                    backStack.push(SettingsDestination)
                },
                drawerViewModel = drawerViewModel,
                drawerState = drawerState,
                // The effective state, not the stored preference: when the window can't hold an
                // expanded sidebar alongside the panes it is rendered as a rail, and the drawer,
                // its resize handle and the collapse-on-back handler all have to agree with that.
                sidebarExpanded = sidebarShownExpanded,
                onSetSidebarExpanded = { appViewModel.setSidebarExpanded(it) },
                sidebarWidth = currentSidebarWidth,
                sidebarListState = sidebarListState,
                modalDrawerListState = modalDrawerListState,
                onSidebarWidthDelta = { delta ->
                    // Accumulate onto the live drag value: drag deltas are drained in batches with
                    // no recomposition between them, so anything read from the last composition
                    // would be stale by the second delta.
                    val base = draggedSidebarWidth ?: sidebarWidth
                    draggedSidebarWidth = (base + delta)
                        .coerceIn(SidebarMinWidth, maxSidebarWidth)
                },
                onSidebarResizeFinished = {
                    draggedSidebarWidth?.let {
                        appViewModel.setSidebarWidth(
                            resolvePersistedWidth(
                                dragged = it,
                                stored = storedSidebarWidth,
                                maxWidth = maxSidebarWidth,
                            )
                        )
                    }
                    draggedSidebarWidth = null
                },
                materialDrawerState = materialDrawerState,
                hasDetailOpen = hasDetailOpen,
                twoPaneLayout = twoPaneLayout,
                wideLayout = wideLayout,
                showSidebar = showSidebar,
                canExpandSidebar = canExpandSidebar,
                visible = showChrome,
                onToggleSidebar = onMenuClick,
                onDrawerItemClick = onDrawerItemClick,
                onAddClick = onAddClick,
            ) {
            NavDisplay(
                backStack = backStack,
                sceneStrategies = listOf(sideSheetStrategy, listDetailStrategy),
                transitionSpec = sceneTransitionSpec(),
                popTransitionSpec = scenePopTransitionSpec(),
                predictivePopTransitionSpec = scenePredictivePopTransitionSpec(),
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator(),
                ),
                entryProvider = entryProvider {
                    entry<WelcomeDestination> {
                        LaunchedEffect(Unit) {
                            reporting.logEvent(AnalyticsEvents.SCREEN_WELCOME)
                        }
                        val welcomeScope = rememberCoroutineScope()
                        val importBackup = appPlatform.importBackupLauncher()
                        WelcomeScreenLayout(
                            showLegalDisclosure = !configuration.isLibre,
                            showImportBackup = configuration.supportsBackupImport && importBackup != null,
                            onSignIn = {
                                welcomeScope.launch {
                                    appPlatform.acceptTermsOnWelcome()
                                    backStack.push(AddAccountDestination)
                                }
                            },
                            onContinueWithoutSync = {
                                welcomeScope.launch {
                                    appPlatform.acceptTermsOnWelcome()
                                    reporting.logEvent(
                                        AnalyticsEvents.ADD_ACCOUNT,
                                        AnalyticsEvents.PARAM_SOURCE to "onboarding",
                                        AnalyticsEvents.PARAM_SELECTION to "local",
                                    )
                                    reporting.logEvent(
                                        AnalyticsEvents.SYNC_ADD_ACCOUNT,
                                        AnalyticsEvents.PARAM_TYPE to Constants.SYNC_TYPE_LOCAL,
                                    )
                                    appViewModel.continueWithoutSync()
                                }
                            },
                            onImportBackup = {
                                welcomeScope.launch {
                                    appPlatform.acceptTermsOnWelcome()
                                    reporting.logEvent(
                                        AnalyticsEvents.ADD_ACCOUNT,
                                        AnalyticsEvents.PARAM_SOURCE to "onboarding",
                                        AnalyticsEvents.PARAM_SELECTION to "import_backup",
                                    )
                                    importBackup?.invoke()
                                }
                            },
                            openLegalUrl = openUrl,
                            environments = environments,
                            currentEnvironment = currentEnvironment,
                            onSelectEnvironment = onSelectEnvironment,
                        )
                    }
                    entry<AddAccountDestination> {
                        LaunchedEffect(Unit) {
                            reporting.logEvent(AnalyticsEvents.SCREEN_ADD_ACCOUNT)
                        }
                        val addAccountViewModel = koinViewModel<AddAccountViewModel>()
                        LaunchedEffect(Unit) {
                            addAccountViewModel.accountAdded.collect {
                                if (backStack.lastOrNull() is AddAccountDestination) {
                                    backStack.removeLastOrNull()
                                }
                            }
                        }
                        fun requirePurchase(platform: Platform) {
                            backStack.push(PricingDestination(source = platform.name))
                        }
                        AddAccountScreen(
                            configuration = configuration,
                            hasTasksAccount = addAccountViewModel.hasTasksAccount,
                            hasPro = addAccountViewModel.hasPro,
                            needsConsent = appPlatform.needsTermsConsent(),
                            onConsent = { appPlatform.acceptTerms() },
                            onBack = { backStack.removeLastOrNull() },
                            signIn = { platform ->
                                reporting.logEvent(
                                    AnalyticsEvents.ADD_ACCOUNT,
                                    AnalyticsEvents.PARAM_SOURCE to backStack.addAccountSource,
                                    AnalyticsEvents.PARAM_SELECTION to platform.name,
                                )
                                if (platform.requiresPro(configuration) && !addAccountViewModel.hasPro) {
                                    requirePurchase(platform)
                                    return@AddAccountScreen
                                }
                                when (platform) {
                                    Platform.TASKS_ORG -> if (
                                        subscriptionInfo?.isTasksSubscription == true
                                    ) {
                                        showCloudSignIn(platform.name)
                                    } else {
                                        backStack.push(
                                            PricingDestination(
                                                mode = PricingMode.CLOUD_ONLY,
                                                source = platform.name,
                                            )
                                        )
                                    }
                                    Platform.CALDAV -> backStack.push(CaldavSignInDestination)
                                    Platform.ETEBASE -> backStack.push(EtebaseSignInDestination)
                                    else -> signInSession.signIn(
                                        platform = platform,
                                        source = AnalyticsEvents.SOURCE_ADD_ACCOUNT,
                                    )
                                }
                            },
                            openUrl = { platform ->
                                reporting.logEvent(
                                    AnalyticsEvents.ADD_ACCOUNT,
                                    AnalyticsEvents.PARAM_SOURCE to backStack.addAccountSource,
                                    AnalyticsEvents.PARAM_SELECTION to platform.name,
                                )
                                if (platform.requiresPro(configuration) && !addAccountViewModel.hasPro) {
                                    requirePurchase(platform)
                                } else {
                                    appPlatform.platformUrl(platform)?.let(openUrl)
                                }
                            },
                            openLegalUrl = openUrl,
                            onNameYourPriceInfo = {
                                reporting.logEvent(AnalyticsEvents.ONBOARDING_NAME_YOUR_PRICE)
                            },
                        )
                    }
                    entry<CaldavSignInDestination> {
                        org.tasks.compose.settings.CaldavSignInScreen(
                            onNavigateBack = { backStack.removeLastOrNull() },
                            onAccountCreated = {
                                if (backStack.lastOrNull() is CaldavSignInDestination) {
                                    backStack.removeLastOrNull()
                                }
                            },
                        )
                    }
                    entry<EtebaseSignInDestination> {
                        org.tasks.compose.settings.EtebaseSignInScreen(
                            onNavigateBack = { backStack.removeLastOrNull() },
                            onAccountCreated = {
                                if (backStack.lastOrNull() is EtebaseSignInDestination) {
                                    backStack.removeLastOrNull()
                                }
                            },
                        )
                    }
                    entry<TaskListDestination>(
                        metadata = ListDetailSceneStrategy.listPane(
                            detailPlaceholder = { NoTaskSelected() },
                        ) + ListDetailSceneStrategy.preferredPaneSize(
                            width = listPaneWidth,
                        ),
                    ) {
                        // Null only in the frame between the last account going away and the
                        // effect above replacing this entry with onboarding. Rendering a
                        // placeholder rather than nothing at all: an empty pane with no chrome
                        // leaves the user nothing to press if that frame ever turns out to last.
                        val viewModel = taskListViewModel
                        val hostedList = remember { appPlatform.taskListPane() }
                        val hostedFilter = currentTaskListState?.filter?.takeIf { it !is EmptyFilter }
                        if (hostedList != null) {
                            if (viewModel != null && hostedFilter != null) {
                                hostedList.Content(
                                    filter = hostedFilter,
                                    actions = remember {
                                        TaskListPaneActions(
                                            onMenuClick = { onMenuClick() },
                                            onSelectFilter = {
                                                taskListViewModel?.setFilter(it)
                                                closeDetail()
                                            },
                                            onOpenTask = { applyOpen(showTask(backStack, it), it) },
                                            onBoardClick = { backStack.push(BoardDestination) },
                                            onSearchClick = { openSearch() },
                                        )
                                    },
                                    showMenuButton = !currentShowSidebar,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                LoadingPane()
                            }
                        } else if (viewModel != null && drawerViewModel != null) {
                            TaskListScreen(
                                viewModel = viewModel,
                                onTaskClick = { destination -> openTaskFromList(destination) },
                                onCreateTask = onCreateTask,
                                onMenuClick = onMenuClick,
                                showMenuButton = !currentShowSidebar,
                                onBoardClick = { backStack.push(BoardDestination) },
                                onSearchClick = { openSearch() },
                                onFilterSaved = { onFilterSaved(it) },
                                onFilterDeleted = { onFilterDeleted() },
                            )
                        } else {
                            LoadingPane()
                        }
                    }
                    entry<SearchDestination>(
                        metadata = ListDetailSceneStrategy.listPane(
                            detailPlaceholder = { NoTaskSelected() },
                        ) + ListDetailSceneStrategy.preferredPaneSize(
                            width = listPaneWidth,
                        ),
                    ) {
                        PlatformBackHandler(
                            enabled = !hasDetailOpen && currentPaneDirective.maxHorizontalPartitions > 1,
                            onBack = { closeSearch() },
                        )
                        FilterTheme(tint = currentTaskListState?.filter?.tint ?: 0) {
                            SearchEntry(
                                scope = currentTaskListState?.filter,
                                focusRequested = searchFocusRequested,
                                onFocusHandled = { searchFocusRequested = false },
                                onBack = { closeSearch() },
                                onTaskClick = { destination -> openTaskFromList(destination) },
                                onFilterClick = { filter ->
                                    taskListViewModel?.setFilter(filter)
                                    closeSearch()
                                },
                                onCreateTask = { filter, title ->
                                    createTask(createAfterList = true, source = "search", title = title) {
                                        navigateToNewTask(filter, source = "search", title = title)
                                    }
                                },
                            )
                        }
                    }
                    entry<TaskEditDestination>(
                        metadata = ListDetailSceneStrategy.detailPane() + sideSheet(),
                    ) { destination ->
                        val composed = remember(destination) { booleanArrayOf(true) }
                        DisposableEffect(destination) {
                            onDispose {
                                composed[0] = false
                                if (
                                    hostLifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) ||
                                    destination !in backStack
                                ) {
                                    appViewModel.forgetEditor(destination)
                                }
                            }
                        }
                        val hostsEditor = rememberSaveable(destination) {
                            appPlatform.hostsTaskEditor(destination)
                        }
                        val hostedEditor = remember(destination, hostsEditor) {
                            if (hostsEditor) appPlatform.taskEditPane(destination) else null
                        }
                        val filterPickerViewModel = listPickerViewModel
                        if (hostedEditor != null) {
                            hostedEditor.Content(
                                filter = currentTaskListState?.filter,
                                onClose = { closeEditor(destination) },
                                onOpenTask = { applyOpen(replaceTask(backStack, it), it) },
                                onReady = {
                                    if (composed[0]) {
                                        appViewModel.setEditorReady(destination)
                                    }
                                },
                                modifier = Modifier.fillMaxSize().imePadding(),
                                backHandlerEnabled = !materialDrawerState.isOpen && destination in backStack,
                            )
                        } else if (filterPickerViewModel != null) {
                            LaunchedEffect(destination) { appViewModel.setEditorReady(destination) }
                            TaskEditEntry(
                                destination = destination,
                                celebrations = celebrations,
                                coveredByPaywall = coveredByPaywall,
                                filterPickerViewModel = filterPickerViewModel,
                                filterTint = currentTaskListState?.filter?.tint ?: 0,
                                onOpenSubtask = { taskId, remoteId, isDraft ->
                                    openSubtask(
                                        TaskEditDestination(
                                            taskId = taskId,
                                            remoteId = remoteId,
                                            isSubtaskDraft = isDraft,
                                        )
                                    )
                                },
                                // The drawer's own handler is registered after this whole subtree
                                // and so takes precedence - see TaskListChrome. This stands the
                                // editor down as well, so a back press while the drawer is open
                                // cannot reach it even if that ordering ever changes.
                                backHandlerEnabled = !materialDrawerState.isOpen && destination in backStack,
                                onAddAccount = { backStack.push(AddAccountDestination) },
                                onSubscribe = { source ->
                                    backStack.push(PricingDestination(source = source))
                                },
                                onListsChanged = { drawerViewModel?.updateFilters() },
                                onClose = { closeEditor(destination) },
                                startInset = if (currentPaneDirective.maxHorizontalPartitions > 1) {
                                    0.dp
                                } else {
                                    TaskEditIslandInset
                                },
                            )
                        } else {
                            LoadingPane()
                        }
                    }
                    entry<BoardDestination> {
                        val filter = currentTaskListState?.filter
                        if (filter != null && filter !is EmptyFilter) {
                            val editors = rememberBoardEditorState(subtaskTrees)
                            LaunchedEffect(Unit) {
                                closeEditorsUnderBoard()
                            }
                            val sortViewModel = sortSettingsViewModel(AnalyticsEvents.SOURCE_BOARD, filter)
                            val sortState by sortViewModel.state.collectAsState()
                            var showSortSheet by remember { mutableStateOf(false) }
                            SortSheetHost(
                                showSortSheet = showSortSheet,
                                onDismiss = { showSortSheet = false },
                                sortState = sortState,
                                sortViewModel = sortViewModel,
                                completedAndHiddenEnabled = filter.supportsHiddenTasks(),
                            )
                            BoardPane(
                                onSort = { showSortSheet = true },
                                filter = filter,
                                createViewModel = { koin.get<BoardViewModel> { parametersOf(it) } },
                                editors = editors,
                                tasksPreferences = tasksPreferences,
                                drawerState = currentDrawerState,
                                onQueryChange = { drawerViewModel?.setMenuQuery(it) },
                                onToggleCollapsed = { drawerViewModel?.toggleCollapsed(it) },
                                onFilterChange = {
                                    closeEditorsUnderBoard()
                                    taskListViewModel?.setFilter(it)
                                },
                                onBack = {
                                    if (backStack.lastOrNull() is BoardDestination) {
                                        backStack.removeLastOrNull()
                                    }
                                },
                                onAddClick = onAddClick,
                                onSignIn = { showCloudSignIn(AnalyticsEvents.SOURCE_DRAWER) },
                                onNewTask = {
                                    createTask(createAfterList = false) {
                                        reporting.addTask("board")
                                        val tappedOn = editors.backStack.toList()
                                        chromeScope.launch {
                                            val draft = appPlatform.createTask(filter, null)
                                            val destination = draft?.let { taskRequests.destination(it, filter, null) }
                                            val stillOpen = backStack.lastOrNull() is BoardDestination &&
                                                currentTaskListState?.filter == filter &&
                                                editors.backStack.toList() == tappedOn
                                            when {
                                                !stillOpen -> destination?.let { taskRequests.takeDraft(it.remoteId) }
                                                destination != null -> editors.openDraft(destination)
                                                else -> editors.openNew(filter)
                                            }
                                        }
                                    }
                                },
                                editor = currentListPickerViewModel?.let { filterPickerViewModel ->
                                    { destination ->
                                        TaskEditEntry(
                                            destination = destination,
                                            celebrations = currentCelebrations,
                                            coveredByPaywall = currentCoveredByPaywall,
                                            filterPickerViewModel = filterPickerViewModel,
                                            filterTint = filter.tint,
                                            onOpenSubtask = editors::openSubtask,
                                            backHandlerEnabled = true,
                                            onAddAccount = { backStack.push(AddAccountDestination) },
                                            onSubscribe = { source ->
                                                backStack.push(PricingDestination(source = source))
                                            },
                                            onListsChanged = { drawerViewModel?.updateFilters() },
                                            onClose = { editors.close(destination) },
                                        )
                                    }
                                },
                            )
                        } else {
                            LoadingPane()
                        }
                    }
                    entry<SettingsDestination> {
                        val purchaseState = koinInject<org.tasks.billing.PurchaseState>()
                        // Saveable for the same reason as the pricing screen's dialog: a rotation
                        // recreates the activity, and this sheet was vanishing mid-flow.
                        var showManageSheet by rememberSaveable { mutableStateOf(false) }
                        val openCardPortal = cardPortalLauncher(
                            portalUrl = { stripePurchases.portalUrl() },
                            openUrl = openUrl,
                        )
                        SettingsScreen(
                            celebrations = celebrations,
                            coveredByPaywall = coveredByPaywall,
                            onBack = { backStack.removeLastOrNull() },
                            onAddAccountClick = { backStack.push(AddAccountDestination) },
                            onLinkDesktopClick = {
                                if (purchaseState.hasPro) {
                                    backStack.push(LinkDesktopDestination)
                                } else {
                                    backStack.push(PricingDestination(source = SOURCE_LINK_DESKTOP))
                                }
                            },
                            onUpgradeClick = { source ->
                                backStack.push(PricingDestination(source = source))
                            },
                            onCloudUpgradeClick = { source ->
                                backStack.push(PricingDestination(mode = PricingMode.CLOUD_ONLY, source = source))
                            },
                            onMigrateToCloud = {
                                backStack.push(
                                    PricingDestination(
                                        mode = PricingMode.CLOUD_ONLY,
                                        source = "local_account_migrate",
                                    )
                                )
                            },
                            onSignInClick = { source ->
                                showCloudSignIn(source)
                            },
                            onSubscribedClick = { showManageSheet = true },
                        )
                        if (showManageSheet) {
                            val provider = subscriptionInfo?.provider
                            val sponsorUrl = stringResource(Res.string.url_sponsor)
                            TasksModalBottomSheet(
                                onDismissRequest = { showManageSheet = false },
                                containerColor = MaterialTheme.colorScheme.surface,
                            ) {
                                ManageSubscriptionSheetContent(
                                    onUpgrade = {
                                        showManageSheet = false
                                        backStack.push(PricingDestination(mode = PricingMode.CLOUD_ONLY, source = "subscribed"))
                                    },
                                    onChangePlan = {
                                        showManageSheet = false
                                        backStack.push(
                                            PricingDestination(
                                                source = SOURCE_MANAGE_SUBSCRIPTION,
                                            )
                                        )
                                    },
                                    onOpenSponsorPage = {
                                        showManageSheet = false
                                        openUrl(sponsorUrl)
                                    },
                                    onCancel = {
                                        showManageSheet = false
                                        when (provider) {
                                            EntitlementProvider.STRIPE -> openCardPortal()
                                            EntitlementProvider.GITHUB_SPONSOR -> openUrl(sponsorUrl)
                                            EntitlementProvider.APP_STORE ->
                                                openUrl(TasksUrls.APP_STORE_SUBSCRIPTIONS)
                                            EntitlementProvider.PLAY, null -> openUrl(
                                                appPlatform.manageSubscriptionUrl()
                                                    ?: TasksUrls.GOOGLE_PLAY_SUBSCRIPTIONS
                                            )
                                        }
                                    },
                                    modifyAction = provider.modifySubscription(),
                                )
                            }
                        }
                    }
                    entry<LinkDesktopDestination> {
                        val qrScanner = koinInject<org.tasks.billing.QrScanner>()
                        val desktopLinkService = koinInject<org.tasks.billing.DesktopLinkService>()
                        LinkDesktopScreen(
                            onBack = { backStack.removeLastOrNull() },
                            onScan = { qrScanner.scan() },
                            onConfirm = { code -> desktopLinkService.confirmLink(code) },
                        )
                    }
                    entry<RestorePurchasesDestination> { destination ->
                        val desktopLinkClient = if (configuration.supportsPlayLinkRestore) {
                            koinInject<DesktopLinkClient>()
                        } else {
                            null
                        }
                        val gitHubSponsorClient = koinInject<GitHubSponsorClient>()
                        RestorePurchasesScreen(
                            onBack = { backStack.removeLastOrNull() },
                            sources = remember(configuration) { restoreSources(configuration) },
                            stripe = stripePurchases.rememberRestoreCallbacks(
                                requireCloud = destination.forCloud,
                                onUpgrade = {
                                    if (backStack.getOrNull(backStack.lastIndex - 1) is PricingDestination) {
                                        backStack.removeLastOrNull()
                                    } else {
                                        backStack.push(
                                            PricingDestination(
                                                mode = PricingMode.CLOUD_ONLY,
                                                source = "restore_upgrade",
                                            )
                                        )
                                    }
                                },
                            ),
                            desktopLink = desktopLinkClient?.let { client ->
                                DesktopLinkCallbacks(
                                    onCreateLink = { client.createLink() },
                                    onPollStatus = { code -> client.pollStatus(code) },
                                    onLinkSuccess = { jwt, refreshToken, sku, formattedPrice ->
                                        client.onLinkSuccess(jwt, refreshToken, sku, formattedPrice)
                                    },
                                )
                            },
                            appStore = remember(appStorePurchases, destination.forCloud) {
                                appStorePurchases?.let { purchases ->
                                    { purchases.restore(requireCloud = destination.forCloud) }
                                }
                            },
                            onGitHubSignIn = { gitHubSponsorClient.signIn(openUrl) },
                            analytics = reporting,
                            successButtonText = restoreSuccessButtonText(destination.source),
                        )
                    }
                    entry<SubscriptionOnboardingDestination> {
                        val onboardingViewModel = koinViewModel<SubscriptionOnboardingViewModel>()
                        val step by onboardingViewModel.step.collectAsState()
                        var onboardingListAccountId by rememberSaveable { mutableStateOf<Long?>(null) }
                        val caldavDao = koinInject<org.tasks.data.dao.CaldavDao>()
                        val scope = rememberCoroutineScope()
                        val currentStep = step
                        if (currentStep != null) {
                            SubscriptionOnboardingScreen(
                                step = currentStep,
                                showConfetti = true,
                                providers = signInProviders,
                                onSignIn = { provider ->
                                    onboardingViewModel.onSignInClicked()
                                    reporting.logEvent(
                                        AnalyticsEvents.PRICING_SIGN_IN_CLICK,
                                        AnalyticsEvents.PARAM_SOURCE to AnalyticsEvents.SOURCE_ONBOARDING,
                                    )
                                    signInToTasksOrg(provider, AnalyticsEvents.SOURCE_ONBOARDING)
                                },
                                onCreateList = {
                                    scope.launch {
                                        onboardingListAccountId = caldavDao.tasksOrgAccount()?.id
                                    }
                                },
                                onBack = { onboardingViewModel.dismiss() },
                            )
                        }
                        NewListDialogHost(
                            accountId = onboardingListAccountId,
                            checkGuest = false,
                            isDark = isDarkTheme(),
                            onDismiss = { created ->
                                onboardingListAccountId = null
                                drawerViewModel?.updateFilters()
                                if (created != null) {
                                    onboardingViewModel.onListCreated()
                                } else {
                                    onboardingViewModel.dismiss()
                                }
                            },
                            onSubscribe = {},
                            onAddAccount = {},
                        )
                    }
                    entry<PricingDestination> { destination ->
                        // Saveable: this is the payment flow, and the provider dialog was silently
                        // disappearing on rotation because the activity is recreated while the back
                        // stack and the entry's own saved state survive.
                        var showSignInDialog by rememberSaveable { mutableStateOf(false) }
                        val addAccountViewModel = koinViewModel<AddAccountViewModel>()
                        val hasTasksAccount by remember(chromeCaldavDao) {
                            chromeCaldavDao.watchAccounts().map { accounts -> accounts.any { it.isTasksOrg } }
                        }.collectAsState(initial = null)
                        // Signing in and the account landing are published by two independent
                        // queries on the same invalidation, so the onboarding redirect above can
                        // replace the whole stack before these collectors run. This entry is still
                        // composed for that frame, and popping blind from here empties the stack -
                        // which NavDisplay treats as fatal.
                        val supporterFeatures = configuration.supporterFeatures
                        val mode = destination.mode
                            ?: PricingMode.forSource(destination.source, supporterFeatures)
                        var openedWithTasksAccount by rememberSaveable { mutableStateOf<Boolean?>(null) }
                        LaunchedEffect(hasTasksAccount) {
                            if (openedWithTasksAccount == null) openedWithTasksAccount = hasTasksAccount
                        }
                        val next = openedWithTasksAccount?.let { afterPaywall(destination, mode, it) }
                        LaunchedEffect(Unit) { tasksPreferences.paywallOpened(destination.source) }
                        val paywallAnalytics = rememberPaywallAnalytics(
                            analytics = reporting,
                            source = destination.source,
                            mode = mode,
                            provider = configuration.billingProvider,
                        )
                        fun popPricing(): Boolean {
                            val index = backStack.lastIndexOf(destination)
                            if (index < 0) return false
                            if (backStack.drop(index + 1).any { it !is SubscriptionOnboardingDestination }) {
                                return false
                            }
                            paywallAnalytics.completed()
                            backStack.removeAt(index)
                            paywallRequests.complete(destination)
                            return true
                        }
                        LaunchedEffect(Unit) {
                            addAccountViewModel.accountAdded.collect {
                                popPricing()
                            }
                        }
                        val satisfied = rememberPaywallSatisfied(
                            mode = mode,
                            subscription = subscriptionProvider.subscription,
                            unlocksFeature = destination.unlocksFeature(configuration),
                        )
                        val openRestore = {
                            backStack.push(
                                RestorePurchasesDestination(
                                    source = destination.source,
                                    forCloud = mode == PricingMode.CLOUD_ONLY,
                                )
                            )
                        }
                        fun finishPaywall() {
                            if (next == null || !popPricing()) {
                                return
                            }
                            when (next) {
                                is AfterPaywall.Open -> backStack.push(next.destination)
                                is AfterPaywall.OpenUrl -> appPlatform.platformUrl(next.platform)?.let(openUrl)
                                is AfterPaywall.SignIn -> signInSession.signIn(
                                    platform = next.platform,
                                    source = AnalyticsEvents.SOURCE_ADD_ACCOUNT,
                                )
                                AfterPaywall.ResumeSignIn -> signInSession.resumeAfterPurchase()
                                AfterPaywall.None -> {}
                            }
                        }
                        LaunchedEffect(satisfied, backStack.lastOrNull(), next) {
                            if (satisfied) {
                                finishPaywall()
                            }
                        }
                        fun onStorePurchase() {
                            if (next?.waitsForEntitlement == false) {
                                finishPaywall()
                            }
                        }
                        val ownSubscription = subscriptionInfo?.takeUnless { it.familyShared }
                        val suggestedPrice = ownSubscription
                            ?.let { SubscriptionSkus.supporterPrice(it.sku) }
                        val store = when (configuration.billingProvider) {
                            BillingProvider.STRIPE -> cardCheckout(
                                viewModel = koinViewModel(),
                                suggestedPrice = suggestedPrice,
                                openUrl = openUrl,
                                onRestorePurchases = openRestore,
                                onPlanChanged = { onStorePurchase() },
                                portalUrl = { stripePurchases.portalUrl() },
                                browserCoversApp = configuration.isAndroid,
                            )
                            BillingProvider.GOOGLE_PLAY, BillingProvider.APP_STORE ->
                                checkNotNull(storeBillingProvider).storeBilling(suggestedPrice) { onStorePurchase() }
                        }
                        PricingScreen(
                            mode = mode,
                            onBack = { backStack.removeLastOrNull() },
                            onSignIn = { showSignInDialog = true },
                            onRestorePurchases = openRestore,
                            supporterFeatures = supporterFeatures,
                            subscribedSku = ownSubscription?.sku,
                            showSignIn = hasTasksAccount == false,
                            store = store,
                            analytics = paywallAnalytics,
                        )
                        if (showSignInDialog) {
                            TasksBasicAlertDialog(onDismissRequest = { showSignInDialog = false }) {
                                SignInProviderDialog(
                                    providers = signInProviders,
                                    onSelected = { provider ->
                                        showSignInDialog = false
                                        signInToTasksOrg(provider, AnalyticsEvents.SOURCE_ADD_ACCOUNT)
                                    },
                                    onHelp = {
                                        showSignInDialog = false
                                        openUrl("https://tasks.org/docs/sync")
                                    },
                                    onCancel = { showSignInDialog = false },
                                )
                            }
                        }
                    }
                },
            )
            }
            val backPress = rememberPlatformBackPress()
            SideSheetHost(
                state = sideSheetHost,
                width = sideSheetWidth,
                enabled = sideSheetDetail && (topDestination.isTaskListPane || hasDetailOpen),
                expected = sheetExpected,
                ready = { appViewModel.isEditorReady(backStack.lastOrNull()) },
                onDismiss = backPress,
            )

            NewListDialogHost(
                accountId = newListAccountId,
                isDark = isDarkChrome,
                onDismiss = { created ->
                    val shouldCreateTask = createTaskAfterList
                    newListAccountId = null
                    createTaskAfterList = false
                    drawerViewModel?.updateFilters()
                    created?.let { newFilter ->
                        taskListViewModel?.setFilter(newFilter)
                        closeSearch()
                        if (shouldCreateTask) {
                            navigateToNewTask(newFilter, taskAfterListSource, taskAfterListTitle)
                        }
                    }
                },
                onSubscribe = { source ->
                    backStack.push(PricingDestination(source = source))
                },
                onAddAccount = { backStack.push(AddAccountDestination) },
                visible = !coveredByPaywall,
            )

            cloudSignInSource?.let { source ->
                TasksBasicAlertDialog(onDismissRequest = { cloudSignInSource = null }) {
                    SignInProviderDialog(
                        providers = signInProviders,
                        onSelected = { provider ->
                            cloudSignInSource = null
                            signInToTasksOrg(provider, source, owned = false)
                        },
                        onHelp = { openUrl("https://tasks.org/docs/sync") },
                        onCancel = { cloudSignInSource = null },
                    )
                }
            }
            val signInState by signInSession.state.collectAsState()
            val signInAttempt by signInSession.attempts.collectAsState()
            LaunchedEffect(signInAttempt) {
                signInSession.claim(signInAttempt, backStack.toList())
            }
            LaunchedEffect(signInSession) {
                snapshotFlow { backStack.toList() }.collect { stack ->
                    signInSession.onBackStackChanged(stack)
                    if (stack.none { it is PricingDestination && it.resumeSignIn }) {
                        signInSession.onPaywallClosed()
                    }
                }
            }
            SignInProgressDialog(signInSession)
            SignInErrorDialog(
                signInState = signInState,
                onDismiss = { signInSession.dismissError() },
                onRetry = { signInSession.retry() },
                onPaymentRequired = if (backStack.lastOrNull() is PricingDestination || !signInSession.offersUpgrade) {
                    null
                } else {
                    {
                        signInSession.awaitPurchase()
                        val platform = signInSession.platform
                        backStack.push(
                            if (platform == null || platform == Platform.TASKS_ORG) {
                                PricingDestination(
                                    mode = PricingMode.CLOUD_ONLY,
                                    source = signInSession.paywallSource ?: SOURCE_SIGN_IN_PAYMENT_REQUIRED,
                                    resumeSignIn = true,
                                )
                            } else {
                                PricingDestination(
                                    source = signInSession.paywallSource ?: platform.name,
                                    resumeSignIn = true,
                                )
                            }
                        )
                    }
                },
            )

            listSettingsRequest?.let { request ->
                ListSettingsHost(
                    request = request,
                    isDark = isDarkChrome,
                    visible = !coveredByPaywall,
                    discardNew = celebrating,
                    onDismiss = { saved ->
                        listSettingsRequest = null
                        if (saved != null) onFilterSaved(saved) else drawerViewModel?.updateFilters()
                    },
                    onDeleted = {
                        listSettingsRequest = null
                        onFilterDeleted()
                    },
                    onSubscribe = { source ->
                        backStack.push(PricingDestination(source = source))
                    },
                    onAddAccount = { backStack.push(AddAccountDestination) },
                )
            }

            // A save started by a destroyed editor has no screen of its own left to report on, so
            // every save failure is reported here. The count is sticky rather than an event: on
            // Android the whole composition can be gone at the moment a teardown save fails, and
            // this collector with it, so a failure has to wait until something is back on screen.
            // showSnackbar suspends until the toast is gone, which keeps a second failure queued
            // behind the first rather than replacing it.
            // Keyed on Unit and driven off the flow, never off a Boolean derived from it. A
            // LaunchedEffect whose coroutine returns is not restarted until its key changes, and
            // the count dropping to 0 and back to 1 before the composition observes the 0 leaves
            // "count > 0" true throughout - so keying on that let the effect finish for good and
            // took save reporting down with it for the rest of the process.
            // Bottom-aligned, like every other snackbar in the app. Toaster centres its own host in
            // whatever it is given, which as a sibling of NavDisplay is the whole window - so a
            // failed save put a snackbar across the middle of the task list or the editor and, being
            // a Surface, ate every click behind it until it went away.
            Box(modifier = Modifier.fillMaxSize().platformNavigationBarsPadding()) {
                SaveFailureSnackbar(
                    pendingSaves = pendingSaves,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                )
            }
        }
    }
    } // CompositionLocalProvider
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class, ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TaskListChrome(
    /** Null during onboarding, where there is no drawer to show. */
    drawerViewModel: DrawerViewModel?,
    drawerState: org.tasks.viewmodel.DrawerViewModel.State,
    sidebarExpanded: Boolean,
    onSetSidebarExpanded: (Boolean) -> Unit,
    /** Already interpolated between the rail and the expanded width by the caller. */
    sidebarWidth: Dp,
    sidebarListState: LazyListState,
    modalDrawerListState: LazyListState,
    onSidebarWidthDelta: (Dp) -> Unit,
    onSidebarResizeFinished: () -> Unit,
    materialDrawerState: DrawerState,
    hasDetailOpen: Boolean,
    twoPaneLayout: Boolean,
    wideLayout: Boolean,
    showSidebar: Boolean,
    /** False where the window is too narrow to hold an expanded sidebar beside the panes. */
    canExpandSidebar: Boolean,
    visible: Boolean,
    /** The sidebar's own expand/collapse button; the same action as the toolbar's menu button. */
    onToggleSidebar: () -> Unit,
    onDrawerItemClick: (DrawerItem) -> Unit,
    onAddClick: (DrawerItem.Header) -> Unit,
    onCloudSignIn: () -> Unit,
    onSyncErrorClick: () -> Unit,
    onSettingsClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()

    // content() holds the whole NavDisplay, and the branches below move it between three call
    // sites. Without movableContentOf, every branch flip - navigating to settings, or dragging a
    // window across the narrow/wide boundary - would dispose and rebuild the navigation subtree,
    // clearing every nav entry's ViewModelStore and saved state along with it.
    val currentContent by rememberUpdatedState(content)
    val movableContent = remember { movableContentOf { currentContent() } }

    // Used wherever the permanent sidebar can't carry list names: narrow windows, and wide windows
    // where the panes leave room for the rail but never for an expanded sidebar.
    val modalDrawerSheet: @Composable () -> Unit = {
        ModalDrawerSheet(
            windowInsets = WindowInsets(0),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = platformSidebarInsets()
                            .calculateStartPadding(LocalLayoutDirection.current),
                    ),
            ) {
                TaskListDrawer(
                    drawerOpen = materialDrawerState.isOpen,
                    drawerState = drawerState,
                    onQueryChange = { drawerViewModel?.setMenuQuery(it) },
                    onClick = onDrawerItemClick,
                    onAddClick = onAddClick,
                    onErrorClick = onSyncErrorClick,
                    onSignIn = onCloudSignIn,
                    onSettingsClick = onSettingsClick,
                    onMenuClick = { scope.launch { materialDrawerState.close() } },
                    closeButton = true,
                    headerColor = DrawerDefaults.modalContainerColor,
                    // Hoisted for the same reason as the sidebar's: this sheet is disposed every
                    // time the drawer closes, and it is not inside a nav entry whose saveable
                    // state the decorator would preserve.
                    listState = modalDrawerListState,
                    searchButtonInset = SearchButtonInset,
                    showSearchButton = false,
                )
                val drawerScrimColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.8f)
                StatusBarScrim(
                    color = drawerScrimColor,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
                NavigationBarScrim(
                    color = drawerScrimColor,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }

    // A drawer left open by a layout that no longer shows one would come back the next time one was
    // shown. That is not only the window crossing the sidebar boundary: the sheet's own sign-in row
    // pushes a screen without closing the drawer, which hides the chrome entirely, and backing out
    // of that used to land on the task list under a fully open drawer and scrim nobody asked for.
    val showsModalDrawer = visible && !(wideLayout && canExpandSidebar)
    LaunchedEffect(showsModalDrawer) {
        if (!showsModalDrawer && materialDrawerState.isOpen) {
            materialDrawerState.close()
        }
    }

    val singlePaneDetail = hasDetailOpen && !twoPaneLayout

    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val isRtl = layoutDirection == LayoutDirection.Rtl
    // Start edge, matching the padding it is applied as and the width arithmetic in App().
    val cutoutPadding = platformSidebarInsets().calculateStartPadding(layoutDirection)
    val panes: @Composable () -> Unit = {
        Row(modifier = Modifier.fillMaxSize()) {
            if (showSidebar) {
                Box(
                    modifier = Modifier
                        .width(sidebarWidth + cutoutPadding)
                        .padding(start = cutoutPadding),
                ) {
                    TaskListDrawer(
                        drawerOpen = true,
                        drawerState = drawerState,
                        onQueryChange = { drawerViewModel?.setMenuQuery(it) },
                        onClick = onDrawerItemClick,
                        onAddClick = onAddClick,
                        onErrorClick = onSyncErrorClick,
                        onSignIn = onCloudSignIn,
                        onSettingsClick = onSettingsClick,
                        onMenuClick = onToggleSidebar,
                        expanded = sidebarExpanded,
                        endInset = if (sidebarExpanded) 0.dp else DrawerItemInset,
                        onExpandDrawer = {
                            if (canExpandSidebar) {
                                onSetSidebarExpanded(true)
                            } else {
                                scope.launch { materialDrawerState.open() }
                            }
                        },
                        listState = sidebarListState,
                        searchButtonInset = SearchButtonInset,
                        showSearchButton = false,
                    )
                    val sidebarScrimColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)
                    StatusBarScrim(
                        color = sidebarScrimColor,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                    NavigationBarScrim(
                        color = sidebarScrimColor,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
            if (showSidebar && sidebarExpanded) {
                // A window resize can tear the handle out of the composition mid-gesture, and a
                // detached draggable never reports onDragStopped - so commit on the way out too,
                // otherwise the drag is silently discarded.
                val currentResizeFinished by rememberUpdatedState(onSidebarResizeFinished)
                DisposableEffect(Unit) {
                    onDispose { currentResizeFinished() }
                }
                HorizontalResizeHandle(
                    onDelta = { delta ->
                        onSidebarWidthDelta(
                            with(density) { (if (isRtl) -delta else delta).toDp() }
                        )
                    },
                    onDragStopped = onSidebarResizeFinished,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
            }
            Box(modifier = Modifier.weight(1f)) { movableContent() }
        }
    }
    // Movable for the same reason as content(): the branches below call this from two places - bare,
    // and inside the modal drawer - and a plain lambda invoked from two call sites is two separate
    // groups, so every flip would forget everything the sidebar remembers. That includes
    // TaskListDrawer's own search field, and the flip is not only a window resize: canExpandSidebar
    // turns over when a task opens, because the panes then ask for more room. In the band where that
    // happens - roughly 840dp to 888dp, which includes the default desktop window - typing a search
    // in the sidebar and then tapping a task silently discarded it.
    val currentPanes by rememberUpdatedState(panes)
    val movablePanes = remember { movableContentOf { currentPanes() } }

    // Back handlers for the chrome, registered after the navigation subtree above rather than
    // before it. NavDisplay registers its own enabled handler on the way in to composing the scene,
    // and back resolves to the most recently registered handler - so anything armed above content()
    // loses to it and pops the back stack instead. That is how back closed the task being edited
    // while the drawer sat fully open on top of it.
    val chromeBackHandlers: @Composable () -> Unit = {
        PlatformBackHandler(enabled = materialDrawerState.isOpen) {
            scope.launch { materialDrawerState.close() }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when {
            !visible -> movableContent()
            showsModalDrawer -> ModalNavigationDrawer(
                drawerState = materialDrawerState,
                drawerContent = modalDrawerSheet,
                gesturesEnabled = materialDrawerState.isOpen || !singlePaneDetail,
            ) {
                // Narrow windows have no permanent sidebar at all; wide ones keep theirs as a rail
                // beside the drawer.
                if (wideLayout) movablePanes() else movableContent()
                chromeBackHandlers()
            }
            else -> {
                movablePanes()
                chromeBackHandlers()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class, ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

@Composable
private fun sortSettingsViewModel(source: String?, filter: Filter): SortSettingsViewModel {
    val perListSort = koinInject<QueryPreferences>().isPerListSortEnabled
    return koinViewModel(key = sortSettingsKey(source, filter.key(), perListSort)) {
        parametersOf(source, filter.key())
    }
}

internal fun sortSettingsKey(source: String?, filterKey: String, perListSort: Boolean): String? =
    if (perListSort) "$source-$filterKey" else source

@Composable
private fun TaskListScreen(
    viewModel: TaskListViewModel,
    onTaskClick: (TaskEditDestination) -> Unit,
    onCreateTask: () -> Unit,
    onMenuClick: () -> Unit,
    showMenuButton: Boolean,
    onBoardClick: () -> Unit,
    onSearchClick: () -> Unit,
    onFilterSaved: (Filter) -> Unit,
    onFilterDeleted: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val chipDataProvider = koinInject<ChipDataProvider>()
    val reporting = koinInject<Reporting>()
    val spatial = LocalSpatialControls.current
    val sortViewModel = sortSettingsViewModel(source = null, filter = state.filter)
    val sortState by sortViewModel.state.collectAsState()
    var showSortSheet by remember { mutableStateOf(false) }
    val listSettingsRequests = koinInject<ListSettingsRequests>()

    val filterTint = state.filter.tint
    val themeColor = rememberThemeColor(filterTint)

    val editOtherFilter = koinInject<AppPlatform>().filterSettingsLauncher(
        onSaved = onFilterSaved,
        onDeleted = onFilterDeleted,
    )
    val onEditClick: (() -> Unit)? = when (val filter = state.filter) {
        is CaldavFilter -> if (filter.account.isOpenTasks) {
            editOtherFilter?.let { edit -> { edit(filter) } }
        } else {
            { listSettingsRequests.open(ListSettingsRequest.EditList(filter.calendar.id)) }
        }
        is TagFilter -> {
            { listSettingsRequests.open(ListSettingsRequest.EditTag(filter.uuid)) }
        }
        is CustomFilter, is PlaceFilter -> editOtherFilter?.let { edit -> { edit(filter) } }
        else -> null
    }

    TaskListPane(
        state = state,
        chipDataProvider = chipDataProvider,
        reporting = reporting,
        viewModel = viewModel,
        themeColor = themeColor,
        onShowSortSheet = { showSortSheet = true },
        onTaskClick = onTaskClick,
        showMenuButton = showMenuButton,
        onMenuClick = onMenuClick,
        onEditClick = onEditClick,
        onCreateTask = onCreateTask,
        onBoardClick = {
            reporting.boardOpened(state.filter, AnalyticsEvents.SOURCE_TOOLBAR, xr = spatial != null)
            onBoardClick()
        },
        onSearchClick = onSearchClick,
        modifier = Modifier.fillMaxSize(),
    )

    SortSheetHost(
        showSortSheet = showSortSheet,
        onDismiss = { showSortSheet = false },
        sortState = sortState,
        sortViewModel = sortViewModel,
        completedAndHiddenEnabled = state.filter.supportsHiddenTasks(),
    )
}

@Composable
private fun SearchEntry(
    scope: Filter?,
    focusRequested: Boolean,
    onFocusHandled: () -> Unit,
    onBack: () -> Unit,
    onTaskClick: (TaskEditDestination) -> Unit,
    onFilterClick: (Filter) -> Unit,
    onCreateTask: (Filter?, String) -> Unit,
) {
    val viewModel = koinViewModel<SearchViewModel>()
    val query by viewModel.query.collectAsState()
    val results by viewModel.results.collectAsState()
    val searchScope by viewModel.scope.collectAsState()
    val searchEverything by viewModel.searchEverything.collectAsState()
    LaunchedEffect(viewModel, scope) {
        viewModel.setScope(scope)
    }
    val chipDataProvider = koinInject<ChipDataProvider>()
    val reporting = koinInject<Reporting>()
    val refreshBroadcaster = koinInject<RefreshBroadcaster>()
    val sortViewModel = viewModel(key = "search-sort") {
        SortSettingsViewModel(
            preferences = viewModel.queryPreferences,
            reporting = reporting,
            refreshBroadcaster = refreshBroadcaster,
            source = AnalyticsEvents.SOURCE_SEARCH,
        )
    }
    val sortState by sortViewModel.state.collectAsState()
    var showSortSheet by remember { mutableStateOf(false) }
    val subtaskTrees = koinInject<SubtaskTreeRegistry>()
    val deletions by remember(subtaskTrees) { subtaskTrees.deletions }
        .collectAsState(initial = emptyMap())
    val completionSnackbar = remember { SnackbarHostState() }
    koinInject<AppPlatform>().TaskCompletionUndo(completionSnackbar)
    Box(modifier = Modifier.fillMaxSize()) {
        SnackbarHost(
            hostState = completionSnackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .zIndex(1f)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 88.dp),
        )
        SearchScreen(
            query = query,
            results = results,
            scope = searchScope,
            searchEverything = searchEverything,
            onSearchEverythingChange = viewModel::setSearchEverything,
            chipDataProvider = chipDataProvider,
            deletions = deletions,
            onQueryChange = viewModel::setQuery,
            onBack = onBack,
            onTaskClick = { task -> onTaskClick(TaskEditDestination(task.id, task.uuid)) },
            onCompleteTask = { task, newState ->
                viewModel.onCompleteTask(task, newState)
                if (newState) {
                    reporting.completeTask("search")
                }
            },
            onToggleGroup = viewModel::toggleCollapsed,
            onToggleSubtasks = viewModel::toggleSubtasks,
            onFilterClick = onFilterClick,
            onCreateTask = onCreateTask,
            is24Hour = org.tasks.time.is24HourFormat(),
            focusRequested = focusRequested,
            onFocusHandled = onFocusHandled,
            onSortClick = { showSortSheet = true },
        )
        StatusBarScrim(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
    SortSheetHost(
        showSortSheet = showSortSheet,
        onDismiss = { showSortSheet = false },
        sortState = sortState,
        sortViewModel = sortViewModel,
        completedAndHiddenEnabled = true,
        searching = true,
    )
}

@Composable
private fun TaskEditEntry(
    destination: TaskEditDestination,
    celebrations: Int,
    coveredByPaywall: Boolean,
    filterPickerViewModel: FilterPickerViewModel,
    backHandlerEnabled: Boolean,
    onAddAccount: () -> Unit,
    onSubscribe: (String) -> Unit,
    onListsChanged: () -> Unit,
    filterTint: Int = 0,
    onOpenSubtask: (taskId: Long, remoteId: String, isDraft: Boolean) -> Unit,
    onClose: () -> Unit,
    viewModelStoreOwner: ViewModelStoreOwner? = null,
    startInset: Dp = TaskEditIslandInset,
) {
    val taskEditViewModel = if (viewModelStoreOwner != null) {
        koinViewModel<TaskEditViewModel>(viewModelStoreOwner = viewModelStoreOwner) {
            parametersOf(destination)
        }
    } else {
        koinViewModel<TaskEditViewModel> {
            parametersOf(destination)
        }
    }
    val isDark = isDarkTheme()
    TaskEditPane(
        viewModel = taskEditViewModel,
        filterPickerViewModel = filterPickerViewModel,
        onOpenSubtask = onOpenSubtask,
        onClose = onClose,
        onListsChanged = onListsChanged,
        newListDialog = { accountId, onDismiss ->
            NewListDialogHost(
                accountId = accountId,
                isDark = isDark,
                onDismiss = onDismiss,
                onSubscribe = onSubscribe,
                onAddAccount = onAddAccount,
                visible = !coveredByPaywall,
            )
        },
        onSignIn = onAddAccount,
        backHandlerEnabled = backHandlerEnabled,
        filterTint = filterTint,
        celebrations = celebrations,
        startInset = startInset,
    )
}

@Composable
internal fun NewListDialogHost(
    accountId: Long?,
    isDark: Boolean,
    onDismiss: (CaldavFilter?) -> Unit,
    onSubscribe: (String) -> Unit,
    onAddAccount: () -> Unit,
    visible: Boolean = true,
    checkGuest: Boolean = true,
) {
    accountId ?: return
    val newListAccounts = koinInject<NewListAccounts>()
    val scope = rememberCoroutineScope()
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    var action by remember(accountId) { mutableStateOf<NewListAction?>(null) }
    var localAccountId by rememberSaveable(accountId) { mutableStateOf<Long?>(null) }
    LaunchedEffect(accountId, localAccountId) {
        val account = newListAccounts.getAccount(localAccountId ?: accountId)
        if (account == null) {
            currentOnDismiss(null)
            return@LaunchedEffect
        }
        val next = newListAccounts.newListAction(account, checkGuest = checkGuest && localAccountId == null)
        if (next == NewListAction.Unavailable) {
            currentOnDismiss(null)
        } else {
            action = next
        }
    }
    val newCalendarUuid = rememberSaveable(accountId) { UUIDHelper.newUUID() }
    val newCalendar = remember(newCalendarUuid) { CaldavCalendar(uuid = newCalendarUuid) }
    when (val current = action) {
        null, NewListAction.Unavailable -> Unit
        is NewListAction.OpenInTaskApp -> if (visible) {
            val appPlatform = koinInject<AppPlatform>()
            TasksAlertDialog(
                onDismissRequest = { currentOnDismiss(null) },
                text = {
                    Text(
                        text = stringResource(Res.string.create_list_in_app, current.app.name),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                },
                dismissButton = {
                    TextButton(onClick = { currentOnDismiss(null) }) {
                        Text(stringResource(Res.string.cancel))
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        appPlatform.openApp(current.app.packageName)
                        currentOnDismiss(null)
                    }) {
                        Text(stringResource(Res.string.open_app, current.app.name))
                    }
                },
            )
        }
        is NewListAction.GuestUpgrade -> if (visible) {
            GuestCreateListDialog(
                onUpgrade = {
                    currentOnDismiss(null)
                    onSubscribe("guest_create_list")
                },
                onLocalLists = {
                    scope.launch {
                        localAccountId = newListAccounts.getOrCreateLocalAccount().id
                    }
                },
                onDismiss = { currentOnDismiss(null) },
            )
        }
        is NewListAction.ListSettings -> if (visible) {
            val account = current.account
            ListSettingsDialog(
                account = account,
                calendar = newCalendar,
                isDark = isDark,
                onDismiss = { created ->
                    currentOnDismiss(created?.let { CaldavFilter(calendar = it, account = account) })
                },
                onSubscribe = onSubscribe,
                onAddAccount = {
                    currentOnDismiss(null)
                    onAddAccount()
                },
            )
        }
    }
}

@Composable
fun ListSettingsHost(
    request: ListSettingsRequest,
    onDismiss: (Filter?) -> Unit,
    onDeleted: () -> Unit,
    onSubscribe: (String) -> Unit,
    onAddAccount: () -> Unit,
    isDark: Boolean = isDarkTheme(),
    visible: Boolean = true,
    discardNew: Boolean = false,
) {
    val instance = rememberSaveable(request) { UUIDHelper.newUUID() }
    val parentOwner = checkNotNull(LocalViewModelStoreOwner.current)
    val stores = remember(parentOwner) { ViewModelStoreProvider(parentOwner, parentKey = "list_settings") }
    val savedStateOwner = LocalSavedStateRegistryOwner.current
    val owner = remember(stores, instance) { stores.getOrCreateOwner(instance, savedStateOwner) }
    val currentOnDismiss by rememberUpdatedState<(Filter?) -> Unit> { filter ->
        stores.clearKey(instance)
        onDismiss(filter)
    }
    val currentOnDeleted by rememberUpdatedState {
        stores.clearKey(instance)
        onDeleted()
    }
    LaunchedEffect(discardNew) {
        if (discardNew && (request is ListSettingsRequest.NewList || request is ListSettingsRequest.NewTag)) {
            currentOnDismiss(null)
        }
    }
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
    when (request) {
        is ListSettingsRequest.EditList -> {
            val caldavDao = koinInject<CaldavDao>()
            val filter by produceState<CaldavFilter?>(null, request) {
                val calendar = caldavDao.getCalendarById(request.calendarId)
                val account = calendar?.account?.let { caldavDao.getAccountByUuid(it) }
                if (calendar == null || account == null) {
                    currentOnDismiss(null)
                } else {
                    value = CaldavFilter(calendar = calendar, account = account)
                }
            }
            when (val f = filter) {
                null -> Unit
                else -> if (visible) {
                    ListSettingsDialog(
                        account = f.account,
                        calendar = f.calendar,
                        isDark = isDark,
                        onDismiss = { updated ->
                            currentOnDismiss(updated?.let { CaldavFilter(calendar = it, account = f.account) })
                        },
                        onDeleted = currentOnDeleted,
                        onSubscribe = onSubscribe,
                        onAddAccount = onAddAccount,
                    )
                }
            }
        }
        is ListSettingsRequest.EditTag -> {
            val tagDataDao = koinInject<TagDataDao>()
            val tagData by produceState<TagData?>(null, request) {
                val tag = tagDataDao.getByUuid(request.uuid)
                if (tag == null) currentOnDismiss(null) else value = tag
            }
            tagData?.takeIf { visible }?.let { tag ->
                TagSettingsDialog(
                    tagData = tag,
                    isDark = isDark,
                    onDismiss = { updated -> currentOnDismiss(updated?.let(::TagFilter)) },
                    onDeleted = currentOnDeleted,
                    onSubscribe = onSubscribe,
                )
            }
        }
        is ListSettingsRequest.NewList -> NewListDialogHost(
            accountId = request.accountId,
            isDark = isDark,
            onDismiss = { created -> currentOnDismiss(created) },
            onSubscribe = onSubscribe,
            onAddAccount = onAddAccount,
            visible = visible,
            checkGuest = false,
        )
        ListSettingsRequest.NewTag -> {
            val newTag = remember(instance) { TagData(remoteId = instance) }
            if (visible) {
                TagSettingsDialog(
                    tagData = newTag,
                    isDark = isDark,
                    onDismiss = { created -> currentOnDismiss(created?.let(::TagFilter)) },
                    onSubscribe = onSubscribe,
                )
            }
        }
    }
    }
}

@Composable
private fun rememberColorWheel(
    color: Int,
    onColorSelected: (Int) -> Unit,
    onCancel: () -> Unit,
    onSubscribe: (String) -> Unit,
): () -> Unit {
    val supportsColorWheel = koinInject<PlatformConfiguration>().supportsColorWheel
    val appPlatform = koinInject<AppPlatform>()
    var show by rememberSaveable { mutableStateOf(false) }
    if (show) {
        appPlatform.ColorWheelDialog(
            initialColor = color,
            onColorSelected = onColorSelected,
            onCancel = {
                show = false
                onCancel()
            },
            onDismiss = { show = false },
        )
    }
    return {
        if (supportsColorWheel) {
            show = true
        } else {
            onSubscribe(AnalyticsEvents.SOURCE_COLORS)
        }
    }
}

private class HomeScreenActions(
    val addShortcut: (() -> Unit)?,
    val addWidget: (() -> Unit)?,
)

@Composable
private fun rememberListHomeScreenActions(
    state: StateFlow<ListSettingsState>,
    save: (onSaved: (CaldavCalendar) -> Unit) -> Unit,
    onSaved: (CaldavCalendar) -> Unit,
): HomeScreenActions {
    val pins = koinInject<AppPlatform>().homeScreenPins()
    val scope = rememberCoroutineScope()
    val primary = MaterialTheme.colorScheme.primary.toArgb()
    val currentOnSaved by rememberUpdatedState(onSaved)
    fun pin(add: suspend (ListSettingsState, CaldavFilter) -> Unit): () -> Unit = click@{
        val current = state.value
        val account = current.account ?: return@click
        save { calendar ->
            scope.launch {
                add(current, CaldavFilter(calendar = calendar, account = account))
                currentOnSaved(calendar)
            }
        }
    }
    return HomeScreenActions(
        addShortcut = pins?.takeIf { it.canPinShortcut }?.let { p ->
            pin { current, filter ->
                p.pinShortcut(
                    filter = filter,
                    title = current.name,
                    icon = current.icon,
                    color = current.color.takeIf { it != 0 } ?: primary,
                )
            }
        },
        addWidget = pins?.takeIf { it.canPinWidget }?.let { p ->
            pin { current, filter -> p.pinWidget(filter, current.color) }
        },
    )
}

@Composable
private fun rememberTagHomeScreenActions(
    persist: (onComplete: (TagData) -> Unit) -> Unit,
    onSaved: (TagData) -> Unit,
): HomeScreenActions {
    val pins = koinInject<AppPlatform>().homeScreenPins()
    val scope = rememberCoroutineScope()
    val primary = MaterialTheme.colorScheme.primary.toArgb()
    val currentOnSaved by rememberUpdatedState(onSaved)
    return HomeScreenActions(
        addShortcut = pins?.takeIf { it.canPinShortcut }?.let { p ->
            {
                persist { tag ->
                    scope.launch {
                        p.pinShortcut(
                            filter = TagFilter(tag),
                            title = tag.name ?: "",
                            icon = tag.icon,
                            color = (tag.color ?: 0).takeIf { it != 0 } ?: primary,
                        )
                        currentOnSaved(tag)
                    }
                }
            }
        },
        addWidget = pins?.takeIf { it.canPinWidget }?.let { p ->
            {
                persist { tag ->
                    p.pinWidget(TagFilter(tag), tag.color ?: 0)
                    currentOnSaved(tag)
                }
            }
        },
    )
}

/** Stands in for the drawer's state during onboarding, where there is no DrawerViewModel yet. */
private val EmptyDrawerState = DrawerViewModel.State()

/**
 * Whether the stack holds an in-progress attempt to add an account.
 *
 * The whole flow, not just its first screen: the sign-in screens are pushed on top of Add Account,
 * and an account vanishing is not a reason to take away the screen the user is signing in with.
 */
private fun List<NavKey>.isAddingAccount(): Boolean = any {
    it is AddAccountDestination ||
        it is CaldavSignInDestination ||
        it is EtebaseSignInDestination
}

private val TaskListPaneMinWidth = 280.dp
private val TaskEditPaneMinWidth = 360.dp
private val SidebarMinWidth = 200.dp
private val SidebarRailWidth = 72.dp

private val PanelGutterWidth = 16.dp

private val FloatingToolbarHeight = 64.dp


private val SearchButtonInset =
    FloatingToolbarBottomMargin + (FloatingToolbarHeight - SearchButtonSize) / 2

/** Narrowest pane area that can hold a task list and a task editor side by side. */
private val TwoPaneMinWidth = TaskListPaneMinWidth + PanelGutterWidth + TaskEditPaneMinWidth

/** Window width at which two panes become desirable, matching the Expanded window size class. */
private val TwoPaneWindowMinWidth = 840.dp

internal fun isTwoPaneLayout(windowWidth: Dp, paneAreaWidth: Dp): Boolean =
    windowWidth >= TwoPaneWindowMinWidth && paneAreaWidth >= TwoPaneMinWidth

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HorizontalResizeHandle(
    onDelta: (Float) -> Unit,
    onDragStopped: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val label = stringResource(Res.string.resize_panes)
    Box(
        modifier = modifier
            .width(PanelGutterWidth)
            .requiredWidth(maxOf(PanelGutterWidth, ResizeHandleTargetWidth))
            .fillMaxHeight()
            .horizontalResizeCursor()
            .sharedHorizontalDrag(
                interactionSource = interactionSource,
                onDelta = onDelta,
                onDragStopped = onDragStopped,
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        val restingSize = VerticalDragHandleDefaults.sizes().size
        VerticalDragHandle(
            sizes = VerticalDragHandleDefaults.sizes(
                size = restingSize,
                pressedSize = restingSize,
                draggedSize = restingSize,
            ),
            interactionSource = interactionSource,
        )
    }
}

@Composable
private fun TaskListPaneDragHandle(
    paneExpansionState: PaneExpansionState,
    width: Dp,
    maxWidth: Dp,
    storedWidth: Dp,
    onWidthChanged: (Dp) -> Unit,
) {
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val minWidthPx = with(density) { TaskListPaneMinWidth.toPx() }
    val maxWidthPx = with(density) { maxWidth.toPx() }
    var widthPx by remember { mutableFloatStateOf(with(density) { width.toPx() }) }
    LaunchedEffect(width, density) {
        widthPx = with(density) { width.toPx() }
    }
    // Only true between the first delta and the commit, so a handle that is disposed without ever
    // being dragged doesn't overwrite the stored width with the one it happens to be showing.
    var dragged by remember { mutableStateOf(false) }
    val commitWidth by rememberUpdatedState {
        if (dragged) {
            dragged = false
            onWidthChanged(
                resolvePersistedWidth(
                    dragged = with(density) { widthPx.toDp() },
                    stored = storedWidth,
                    maxWidth = maxWidth,
                )
            )
        }
    }
    // ListDetailSceneStrategy removes this handle the moment the layout stops being two-pane, and a
    // detached draggable never reports onDragStopped - so an OS window resize, a posture change or
    // the editor closing from elsewhere mid-gesture would drop the drag. Same guard the sidebar
    // handle carries.
    DisposableEffect(Unit) {
        onDispose { commitWidth() }
    }
    HorizontalResizeHandle(
        onDelta = { delta ->
            dragged = true
            widthPx = (widthPx + if (isRtl) -delta else delta).coerceIn(minWidthPx, maxWidthPx)
            paneExpansionState.setFirstPaneWidth(widthPx.roundToInt())
        },
        onDragStopped = { commitWidth() },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TaskListPane(
    state: TaskListViewModel.State,
    chipDataProvider: ChipDataProvider,
    reporting: org.tasks.analytics.Reporting,
    viewModel: TaskListViewModel,
    themeColor: org.tasks.kmp.org.tasks.themes.ThemeColor,
    showMenuButton: Boolean,
    onShowSortSheet: () -> Unit,
    onMenuClick: () -> Unit,
    onEditClick: (() -> Unit)? = null,
    onTaskClick: (TaskEditDestination) -> Unit,
    onCreateTask: () -> Unit,
    onBoardClick: () -> Unit,
    onSearchClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val subtaskTrees = koinInject<SubtaskTreeRegistry>()
    val deletions by remember(subtaskTrees) { subtaskTrees.deletions }
        .collectAsState(initial = emptyMap())
    val completionSnackbar = remember { SnackbarHostState() }
    koinInject<AppPlatform>().TaskCompletionUndo(completionSnackbar)
    val floatingToolbarScrollBehavior = FloatingToolbarDefaults.exitAlwaysScrollBehavior(
        exitDirection = androidx.compose.material3.FloatingToolbarExitDirection.Bottom,
    )
    val density = androidx.compose.ui.platform.LocalDensity.current

    // Custom scroll-to-hide for the overlaid TopAppBar. The TopAppBar is positioned as an
    // overlay via graphicsLayer (rather than in a Scaffold topBar slot) so the list content
    // draws underneath it as it scrolls off-screen. Built-in scroll behaviors require the
    // Scaffold slot, which reserves space and pushes content down instead of overlapping.
    val topBar = remember { CollapsingHeader() }

    // When switching to another list, reveal the overlay top bar and floating toolbar
    // again — otherwise a new list that doesn't fill the screen can leave them stuck
    // hidden from a prior scroll.
    // Only a real switch counts. This effect also runs on first composition, and opening a task in
    // single-pane disposes this pane while its key stays on the back stack, so treating that first
    // run as a switch threw away the scroll position the nav entry had just restored.
    // Saved rather than remembered, and by key rather than by value: listState survives that
    // disposal via the entry's SaveableStateHolder while a plain remember does not, so a list
    // switched from the drawer over an open task - the sheet is one edge-swipe away there - came
    // back as a different list wearing the old one's scroll offset, top bar and toolbar still
    // hidden. EmptyFilter is the placeholder held before the default list is seeded, not a list to
    // return to, so it is never recorded as the one being switched away from.
    var previousFilterKey by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(state.filter) {
        val filter = state.filter
        if (filter is EmptyFilter) {
            return@LaunchedEffect
        }
        val previous = previousFilterKey
        val current = filter.key()
        previousFilterKey = current
        if (previous == null || previous == current) {
            return@LaunchedEffect
        }
        topBar.expand()
        floatingToolbarScrollBehavior.state.offset = 0f
        floatingToolbarScrollBehavior.state.contentOffset = 0f
        listState.scrollToItem(0)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .nestedScroll(topBar)
            .nestedScroll(floatingToolbarScrollBehavior),
    ) {
        // During pane transitions the listPane can briefly be composed with a zero or
        // near-zero size. Skip rendering in that window to avoid negative layout
        // constraints from padded descendants (e.g. FloatingToolbar's 16.dp padding)
        // and from the ExitAlwaysFloatingToolbarScrollBehavior layout modifier.
        if (maxWidth < 48.dp || maxHeight < 48.dp) return@BoxWithConstraints
        when (val results = state.tasks) {
            is TasksResults.Loading -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }
            is TasksResults.Results -> TaskList(
                tasks = results.tasks,
                filter = state.filter,
                chipDataProvider = chipDataProvider,
                deletions = deletions,
                listState = listState,
                topPadding = with(density) { topBar.height.toDp() },
                onTaskClick = { task -> onTaskClick(TaskEditDestination(task.id, task.uuid)) },
                onCompleteTask = { task, newState ->
                    viewModel.onCompleteTask(task, newState)
                    if (newState) {
                        reporting.completeTask("task_list")
                    }
                },
                onToggleGroup = { viewModel.toggleCollapsed(it) },
                onToggleSubtasks = { id, collapsed ->
                    viewModel.toggleSubtasks(id, collapsed)
                },
                onFilterClick = { filter ->
                    viewModel.setFilter(filter)
                },
                is24Hour = org.tasks.time.is24HourFormat(),
            )
        }

        val statusBarTop = platformStatusBarInsets().calculateTopPadding()
        val titleColor by animateColorAsState(
            targetValue = Color(themeColor.primaryColor),
            animationSpec = ThemeColorSpring,
            label = "titleContentColor",
        )
        TopAppBar(
            modifier = Modifier
                .onSizeChanged { topBar.resize(it.height) }
                .graphicsLayer { translationY = topBar.offset },
            windowInsets = WindowInsets(top = statusBarTop),
            title = {
                Text(
                    text = state.filter.title.ifEmpty { "Tasks" },
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            actions = {
                val mediumWindow = currentWindowAdaptiveInfoV2().windowSizeClass.isAtLeastBreakpoint(
                    WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND,
                    WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND,
                )
                if (
                    showBoardButton(
                        spatial = LocalSpatialControls.current != null,
                        xr = koinInject<AppPlatform>().isXrSupported,
                        mediumWindow = mediumWindow,
                    )
                ) {
                    val board = stringResource(Res.string.board)
                    TooltipIconButton(tooltip = board, onClick = onBoardClick) {
                        SymbolIcon(TasksIcons.VIEW_KANBAN, contentDescription = board)
                    }
                }
                ListMenuButton(onEditClick = onEditClick)
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface,
                scrolledContainerColor = MaterialTheme.colorScheme.surface,
                titleContentColor = titleColor,
            ),
        )

        val scrimColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)
        StatusBarScrim(color = scrimColor, modifier = Modifier.align(Alignment.TopCenter))
        NavigationBarScrim(color = scrimColor, modifier = Modifier.align(Alignment.BottomCenter))

        FloatingToolbar(
            showMenuButton = showMenuButton,
            onMenuClick = onMenuClick,
            onSortClick = onShowSortSheet,
            onSearchClick = onSearchClick,
            onAddClick = onCreateTask,
            scrollBehavior = floatingToolbarScrollBehavior,
            fabContainerColor = Color(themeColor.primaryColor),
            fabContentColor = Color(themeColor.onPrimaryColor),
            filterTint = state.filter.tint,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .platformNavigationBarsPadding()
                .padding(16.dp),
        )

        SnackbarHost(
            hostState = completionSnackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .zIndex(1f)
                .platformNavigationBarsPadding()
                .padding(bottom = 88.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ListSettingsDialog(
    account: CaldavAccount,
    calendar: CaldavCalendar,
    isDark: Boolean,
    onDismiss: (CaldavCalendar?) -> Unit,
    onDeleted: () -> Unit = {},
    onSubscribe: (String) -> Unit,
    onAddAccount: () -> Unit = {},
    viewModelKey: String = "list_settings_${account.id}_${calendar.uuid}",
) {
    when {
        account.isGoogleTasks -> GoogleTaskListSettingsDialog(
            account = account,
            calendar = calendar,
            isDark = isDark,
            onDismiss = onDismiss,
            onDeleted = onDeleted,
            onSubscribe = onSubscribe,
            viewModelKey = viewModelKey,
        )
        account.isMicrosoft -> MicrosoftListSettingsDialog(
            account = account,
            calendar = calendar,
            isDark = isDark,
            onDismiss = onDismiss,
            onDeleted = onDeleted,
            onSubscribe = onSubscribe,
            viewModelKey = viewModelKey,
        )
        account.isEtebaseAccount -> EtebaseListSettingsDialog(
            account = account,
            calendar = calendar,
            isDark = isDark,
            onDismiss = onDismiss,
            onDeleted = onDeleted,
            onSubscribe = onSubscribe,
            viewModelKey = viewModelKey,
        )
        account.isLocalList -> LocalListSettingsDialog(
            account = account,
            calendar = calendar,
            isDark = isDark,
            onDismiss = onDismiss,
            onDeleted = onDeleted,
            onSubscribe = onSubscribe,
            onAddAccount = onAddAccount,
            viewModelKey = viewModelKey,
        )
        else -> CaldavListSettingsDialog(
            account = account,
            calendar = calendar,
            isDark = isDark,
            onDismiss = onDismiss,
            onDeleted = onDeleted,
            onSubscribe = onSubscribe,
            viewModelKey = viewModelKey,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CaldavListSettingsDialog(
    account: CaldavAccount,
    calendar: CaldavCalendar,
    isDark: Boolean,
    onDismiss: (CaldavCalendar?) -> Unit,
    onDeleted: () -> Unit = {},
    onSubscribe: (String) -> Unit,
    viewModelKey: String,
) {
    val viewModel = koinViewModel<CaldavCalendarSettingsViewModel>(
        key = viewModelKey,
        parameters = { parametersOf(isDark, account, calendar) },
    )
    val state by viewModel.state.collectAsState()

    val dismiss = { onDismiss(null) }

    TasksBasicAlertDialog(
        onDismissRequest = {
            if (state.hasChanges) {
                viewModel.showDiscardDialog()
            } else {
                dismiss()
            }
        },
    ) {
        val openColorWheel = rememberColorWheel(
            color = state.color,
            onColorSelected = viewModel::setColor,
            onCancel = viewModel::openColorPicker,
            onSubscribe = onSubscribe,
        )
        val homeScreen = rememberListHomeScreenActions(
            state = viewModel.state,
            save = { onSaved -> viewModel.save(onComplete = onSaved) },
            onSaved = { calendar -> onDismiss(calendar) },
        )
        ListSettingsScreen(
            viewModel = viewModel,
            onSave = { viewModel.save { calendar -> onDismiss(calendar) } },
            onDelete = { viewModel.delete { onDeleted() } },
            onNavigateBack = dismiss,
            onSelectColor = {
                viewModel.selectColor(it?.originalColor ?: 0)
            },
            onColorWheelSelected = {
                viewModel.closeColorPicker()
                openColorWheel()
            },
            onSubscribe = onSubscribe,
            onAddShortcut = homeScreen.addShortcut,
            onAddWidget = homeScreen.addWidget,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LocalListSettingsDialog(
    account: CaldavAccount,
    calendar: CaldavCalendar,
    isDark: Boolean,
    onDismiss: (CaldavCalendar?) -> Unit,
    onDeleted: () -> Unit = {},
    onSubscribe: (String) -> Unit,
    onAddAccount: () -> Unit = {},
    viewModelKey: String,
) {
    val viewModel = koinViewModel<LocalListSettingsViewModel>(
        key = viewModelKey,
        parameters = { parametersOf(isDark, account, calendar) },
    )
    val state by viewModel.state.collectAsState()
    val showBanner by viewModel.showBanner.collectAsState()

    val dismiss = { onDismiss(null) }

    TasksBasicAlertDialog(
        onDismissRequest = {
            if (state.hasChanges) {
                viewModel.showDiscardDialog()
            } else {
                dismiss()
            }
        },
    ) {
        val openColorWheel = rememberColorWheel(
            color = state.color,
            onColorSelected = viewModel::setColor,
            onCancel = viewModel::openColorPicker,
            onSubscribe = onSubscribe,
        )
        val homeScreen = rememberListHomeScreenActions(
            state = viewModel.state,
            save = { onSaved ->
                viewModel.save(
                    onDismiss = { viewModel.state.value.calendar?.let(onSaved) },
                    onComplete = { _, calendar -> onSaved(calendar) },
                )
            },
            onSaved = { calendar -> onDismiss(calendar) },
        )
        ListSettingsScreen(
            viewModel = viewModel,
            onSave = {
                viewModel.save(
                    onDismiss = { onDismiss(null) },
                    onComplete = { _, calendar -> onDismiss(calendar) },
                )
            },
            onDelete = { viewModel.delete { onDeleted() } },
            onNavigateBack = dismiss,
            onSelectColor = {
                viewModel.selectColor(it?.originalColor ?: 0)
            },
            onColorWheelSelected = {
                viewModel.closeColorPicker()
                openColorWheel()
            },
            onSubscribe = onSubscribe,
            onAddShortcut = homeScreen.addShortcut,
            onAddWidget = homeScreen.addWidget,
            headerContent = {
                AnimatedBanner(
                    visible = showBanner,
                    title = stringResource(Res.string.local_list_title),
                    body = stringResource(Res.string.local_list_description),
                    dismissText = stringResource(Res.string.dismiss),
                    onDismiss = { viewModel.dismissBanner() },
                    action = stringResource(Res.string.add_account),
                    onAction = {
                        onDismiss(null)
                        onAddAccount()
                    },
                )
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GoogleTaskListSettingsDialog(
    account: CaldavAccount,
    calendar: CaldavCalendar,
    isDark: Boolean,
    onDismiss: (CaldavCalendar?) -> Unit,
    onDeleted: () -> Unit = {},
    onSubscribe: (String) -> Unit,
    viewModelKey: String,
) {
    val viewModel = koinViewModel<GoogleTaskListSettingsViewModel>(
        key = viewModelKey,
        parameters = { parametersOf(isDark, account, calendar) },
    )
    CaldavListSettingsDialog(viewModel, onDismiss, onDeleted, onSubscribe)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MicrosoftListSettingsDialog(
    account: CaldavAccount,
    calendar: CaldavCalendar,
    isDark: Boolean,
    onDismiss: (CaldavCalendar?) -> Unit,
    onDeleted: () -> Unit = {},
    onSubscribe: (String) -> Unit,
    viewModelKey: String,
) {
    val viewModel = koinViewModel<MicrosoftListSettingsViewModel>(
        key = viewModelKey,
        parameters = { parametersOf(isDark, account, calendar) },
    )
    CaldavListSettingsDialog(viewModel, onDismiss, onDeleted, onSubscribe)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CaldavListSettingsDialog(
    viewModel: ListSettingsViewModel,
    onDismiss: (CaldavCalendar?) -> Unit,
    onDeleted: () -> Unit,
    onSubscribe: (String) -> Unit,
) {
    val state by viewModel.state.collectAsState()

    val dismiss = { onDismiss(null) }

    TasksBasicAlertDialog(
        onDismissRequest = {
            if (state.hasChanges) {
                viewModel.showDiscardDialog()
            } else {
                dismiss()
            }
        },
    ) {
        val openColorWheel = rememberColorWheel(
            color = state.color,
            onColorSelected = viewModel::setColor,
            onCancel = viewModel::openColorPicker,
            onSubscribe = onSubscribe,
        )
        val homeScreen = rememberListHomeScreenActions(
            state = viewModel.state,
            save = { onSaved ->
                viewModel.save(
                    onDismiss = { viewModel.state.value.calendar?.let(onSaved) },
                    onComplete = onSaved,
                )
            },
            onSaved = { calendar -> onDismiss(calendar) },
        )
        ListSettingsScreen(
            viewModel = viewModel,
            onSave = {
                viewModel.save(
                    onDismiss = { onDismiss(null) },
                    onComplete = { calendar -> onDismiss(calendar) },
                )
            },
            onDelete = { viewModel.delete { onDeleted() } },
            onNavigateBack = dismiss,
            onSelectColor = {
                viewModel.selectColor(it?.originalColor ?: 0)
            },
            onColorWheelSelected = {
                viewModel.closeColorPicker()
                openColorWheel()
            },
            onSubscribe = onSubscribe,
            onAddShortcut = homeScreen.addShortcut,
            onAddWidget = homeScreen.addWidget,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EtebaseListSettingsDialog(
    account: CaldavAccount,
    calendar: CaldavCalendar,
    isDark: Boolean,
    onDismiss: (CaldavCalendar?) -> Unit,
    onDeleted: () -> Unit = {},
    onSubscribe: (String) -> Unit,
    viewModelKey: String,
) {
    val viewModel = koinViewModel<EtebaseCalendarSettingsViewModel>(
        key = viewModelKey,
        parameters = { parametersOf(isDark, account, calendar) },
    )
    val state by viewModel.state.collectAsState()

    val dismiss = { onDismiss(null) }

    TasksBasicAlertDialog(
        onDismissRequest = {
            if (state.hasChanges) {
                viewModel.showDiscardDialog()
            } else {
                dismiss()
            }
        },
    ) {
        val openColorWheel = rememberColorWheel(
            color = state.color,
            onColorSelected = viewModel::setColor,
            onCancel = viewModel::openColorPicker,
            onSubscribe = onSubscribe,
        )
        val homeScreen = rememberListHomeScreenActions(
            state = viewModel.state,
            save = { onSaved -> viewModel.save(onComplete = onSaved) },
            onSaved = { calendar -> onDismiss(calendar) },
        )
        ListSettingsScreen(
            viewModel = viewModel,
            onSave = { viewModel.save { calendar -> onDismiss(calendar) } },
            onDelete = { viewModel.delete { onDeleted() } },
            onNavigateBack = dismiss,
            onSelectColor = {
                viewModel.selectColor(it?.originalColor ?: 0)
            },
            onColorWheelSelected = {
                viewModel.closeColorPicker()
                openColorWheel()
            },
            onSubscribe = onSubscribe,
            onAddShortcut = homeScreen.addShortcut,
            onAddWidget = homeScreen.addWidget,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TagSettingsDialog(
    tagData: TagData,
    isDark: Boolean,
    onDismiss: (TagData?) -> Unit,
    onDeleted: () -> Unit = {},
    onSubscribe: (String) -> Unit,
    viewModelKey: String = "tag_settings_${tagData.remoteId}",
) {
    val viewModel = koinViewModel<TagSettingsViewModel>(
        key = viewModelKey,
        parameters = { parametersOf(isDark, tagData) },
    )
    val state by viewModel.viewState.collectAsState()

    val dismiss = { onDismiss(null) }

    TasksBasicAlertDialog(
        onDismissRequest = {
            if (state.hasChanges) {
                viewModel.showDiscardDialog()
            } else {
                dismiss()
            }
        },
    ) {
        val openColorWheel = rememberColorWheel(
            color = state.color,
            onColorSelected = viewModel::setColor,
            onCancel = viewModel::openColorPicker,
            onSubscribe = onSubscribe,
        )
        val homeScreen = rememberTagHomeScreenActions(
            persist = viewModel::persist,
            onSaved = { tag -> onDismiss(tag) },
        )
        TagSettingsScreen(
            viewModel = viewModel,
            onSave = {
                viewModel.save(
                    onDismiss = { onDismiss(null) },
                    onComplete = { tag -> onDismiss(tag) },
                )
            },
            onDelete = { viewModel.delete { onDeleted() } },
            onNavigateBack = dismiss,
            onSubscribe = onSubscribe,
            onColorWheelSelected = {
                viewModel.closeColorPicker()
                openColorWheel()
            },
            onAddShortcut = homeScreen.addShortcut,
            onAddWidget = homeScreen.addWidget,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3AdaptiveApi::class)
@Composable
private fun SettingsScreen(
    celebrations: Int,
    coveredByPaywall: Boolean,
    onBack: () -> Unit,
    onAddAccountClick: () -> Unit,
    onLinkDesktopClick: () -> Unit = {},
    onUpgradeClick: (String) -> Unit,
    onCloudUpgradeClick: (String) -> Unit,
    onMigrateToCloud: () -> Unit = {},
    onSignInClick: (String) -> Unit = {},
    onSubscribedClick: () -> Unit = {},
) {
    val viewModel = koinViewModel<MainSettingsViewModel>()
    val proCardViewModel = koinViewModel<ProCardViewModel>()
    val appPlatform = koinInject<AppPlatform>()
    val settingsState by proCardViewModel.state.collectAsState()
    val environmentLabel by proCardViewModel.environmentLabel.collectAsState()
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val windowAdaptiveInfo = currentWindowAdaptiveInfoV2()
    val directive = remember(windowAdaptiveInfo) { settingsPaneDirective(windowAdaptiveInfo) }
    val bothPanesShown = directive.maxHorizontalPartitions > 1
    val backStack = rememberSettingsBackStack()

    val panesWithUnsavedChanges = remember { mutableStateMapOf<SettingsPane, Boolean>() }
    var paneAwaitingDiscard by remember { mutableStateOf<SettingsPane?>(null) }

    fun openFromList(pane: SettingsPane) {
        val open = backStack.openPane
        when (settingsListTap(open, pane, panesWithUnsavedChanges[open] == true)) {
            SettingsListTap.Ignore -> Unit
            SettingsListTap.Confirm -> paneAwaitingDiscard = pane
            SettingsListTap.Open -> backStack.open(pane)
        }
    }

    paneAwaitingDiscard?.let { pane ->
        DiscardChangesDialog(
            onDiscard = {
                paneAwaitingDiscard = null
                backStack.open(pane)
            },
            onDismiss = { paneAwaitingDiscard = null },
        )
    }

    SettingsNavDisplay(
        backStack = backStack,
        directive = directive,
        onExit = onBack,
        placeholder = { Box(Modifier.settingsPane(bothPanesShown, WindowInsetsSides.Start)) },
        list = {
            Scaffold(
                modifier = Modifier.settingsPane(bothPanesShown, WindowInsetsSides.End),
                containerColor = MaterialTheme.colorScheme.surface,
                contentWindowInsets = ScaffoldDefaults.contentWindowInsets.exceptBottom(),
                topBar = {
                    TopAppBar(
                        title = { Text(stringResource(Res.string.settings)) },
                        navigationIcon = {
                            IconButton(onClick = onBack) {
                                SymbolIcon(
                                    name = TasksIcons.ARROW_BACK,
                                    contentDescription = stringResource(Res.string.back),
                                )
                            }
                        },
                    )
                },
            ) { padding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    val configuration = koinInject<PlatformConfiguration>()
                    val purchaseState = koinInject<org.tasks.billing.PurchaseState>()
                    settingsState?.let { settings ->
                        MainSettingsScreen(
                            accounts = settings.accounts,
                            proCardState = settings.proCard,
                            environmentLabel = environmentLabel,
                            showBackupWarning = appPlatform.showBackupWarning(),
                            showWidgets = viewModel.supportsWidgets,
                            showNotifications = configuration.supportsNotifications,
                            showMcpServer = configuration.supportsMcpServer,
                            isDebug = viewModel.isDebug,
                            showDesktopLinking = configuration.supportsDesktopLinking
                                    && !purchaseState.hasTasksAccount,
                            onLinkDesktopClick = onLinkDesktopClick,
                            bottomContent = {
                                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
                            },
                            onAccountClick = { account ->
                                when {
                                    account.isLocalList -> {
                                        openFromList(LocalAccountSettingsPane(account.id))
                                    }
                                    account.isCaldavAccount -> {
                                        openFromList(CaldavAccountSettingsPane(account.id))
                                    }
                                    account.isEtebaseAccount -> {
                                        openFromList(EtebaseAccountSettingsPane(account.id))
                                    }
                                    account.isGoogleTasks -> {
                                        openFromList(GoogleTasksAccountSettingsPane(account.id))
                                    }
                                    account.isMicrosoft -> {
                                        openFromList(MicrosoftAccountSettingsPane(account.id))
                                    }
                                    account.isOpenTasks -> {
                                        openFromList(OpenTaskAccountSettingsPane(account.id))
                                    }
                                    else -> {
                                        Logger.w("App") { "Unhandled account click: ${account.accountType}" }
                                    }
                                }
                            },
                            onAddAccountClick = onAddAccountClick,
                            onSettingsClick = { destination ->
                                openFromList(destination)
                            },
                            onProCardClick = {
                                when (val card = settings.proCard) {
                                    is ProCardState.TasksOrgAccount -> {
                                        openFromList(TasksAccountSettingsPane(card.account.uuid!!))
                                    }
                                    is ProCardState.Upgrade -> {
                                        onUpgradeClick(AnalyticsEvents.SOURCE_SETTINGS)
                                    }
                                    is ProCardState.Subscribed -> {
                                        onSubscribedClick()
                                    }
                                    is ProCardState.SignIn -> {
                                        onSignInClick(AnalyticsEvents.SOURCE_SETTINGS)
                                    }
                                }
                            },
                        )
                    }
                }
            }
        },
        detail = { pane ->
            Surface(
                modifier = Modifier.settingsPane(bothPanesShown, WindowInsetsSides.Start),
                color = MaterialTheme.colorScheme.surface,
            ) {
                val platformPane = remember(pane) {
                    (pane as? org.tasks.compose.settings.SettingsDestination)
                        ?.let { appPlatform.settingsPane(it) }
                }
                if (platformPane != null) {
                    HostedSettingsDetail(
                        destination = pane as org.tasks.compose.settings.SettingsDestination,
                        pane = platformPane,
                        onNavigateBack = { backStack.back() },
                    )
                } else when (pane) {
                    is org.tasks.compose.settings.SettingsDestination.HelpAndFeedback -> {
                        HelpAndFeedbackDetail(
                            onNavigateBack = {
                                backStack.back()
                            },
                        )
                    }
                    is org.tasks.compose.settings.SettingsDestination.McpServer -> {
                        org.tasks.compose.settings.McpServerDetail(
                            onNavigateBack = {
                                backStack.back()
                            },
                        )
                    }
                    is org.tasks.compose.settings.SettingsDestination.Notifications -> {
                        NotificationsDetail(
                            onNavigateBack = {
                                backStack.back()
                            },
                        )
                    }
                    is org.tasks.compose.settings.SettingsDestination.TaskDefaults -> {
                        TaskDefaultsDetail(
                            celebrations = celebrations,
                            coveredByPaywall = coveredByPaywall,
                            onNavigateBack = {
                                backStack.back()
                            },
                            onSignIn = onAddAccountClick,
                            onSubscribe = onUpgradeClick,
                            onAddAccount = onAddAccountClick,
                        )
                    }
                    is org.tasks.compose.settings.SettingsDestination.LookAndFeel -> {
                        LookAndFeelDetail(
                            onNavigateBack = {
                                backStack.back()
                            },
                            onSubscribe = { onUpgradeClick(AnalyticsEvents.SOURCE_THEMES) },
                        )
                    }
                    is org.tasks.compose.settings.SettingsDestination.NavigationDrawer -> {
                        NavigationDrawerDetail(
                            onNavigateBack = {
                                backStack.back()
                            },
                        )
                    }
                    is org.tasks.compose.settings.SettingsDestination.WorksWith -> {
                        WorksWithDetail(
                            onNavigateBack = {
                                backStack.back()
                            },
                            onPricingClick = { onCloudUpgradeClick("works_with") },
                            onSignInClick = { onSignInClick("works_with") },
                            onMcpSettingsClick = {
                                backStack.push(org.tasks.compose.settings.SettingsDestination.McpServer)
                            },
                        )
                    }
                    is org.tasks.compose.settings.SettingsDestination.Debug -> {
                        org.tasks.compose.settings.DebugSettingsDetail(
                            onNavigateBack = {
                                backStack.back()
                            },
                        )
                    }
                    is org.tasks.compose.settings.SettingsDestination -> {
                        HostedSettingsDetail(
                            destination = pane,
                            pane = null,
                            onNavigateBack = { backStack.back() },
                        )
                    }
                    is LocalAccountSettingsPane -> {
                        LocalAccountSettingsDetail(
                            pane = pane,
                            onUnsavedChanges = { panesWithUnsavedChanges[pane] = it },
                            onNavigateBack = {
                                backStack.back()
                            },
                            onPurchase = onMigrateToCloud,
                            onSignIn = { onSignInClick(AnalyticsEvents.SOURCE_SETTINGS) },
                        )
                    }
                    is TasksAccountSettingsPane -> {
                        TasksAccountSettingsDetail(
                            pane = pane,
                            onNavigateBack = {
                                backStack.back()
                            },
                            onAddAccountClick = onAddAccountClick,
                            onModifySubscription = { onUpgradeClick("account_settings") },
                            onSubscribe = { onCloudUpgradeClick("account_settings") },
                        )
                    }
                    is CaldavAccountSettingsPane -> {
                        CaldavAccountSettingsDetail(
                            pane = pane,
                            onUnsavedChanges = { panesWithUnsavedChanges[pane] = it },
                            onNavigateBack = {
                                backStack.back()
                            },
                        )
                    }
                    is EtebaseAccountSettingsPane -> {
                        EtebaseAccountSettingsDetail(
                            pane = pane,
                            onUnsavedChanges = { panesWithUnsavedChanges[pane] = it },
                            onNavigateBack = {
                                backStack.back()
                            },
                        )
                    }
                    is GoogleTasksAccountSettingsPane -> {
                        GoogleTasksAccountSettingsDetail(
                            pane = pane,
                            onNavigateBack = {
                                backStack.back()
                            },
                        )
                    }
                    is MicrosoftAccountSettingsPane -> {
                        MicrosoftAccountSettingsDetail(
                            pane = pane,
                            onNavigateBack = {
                                backStack.back()
                            },
                        )
                    }
                    is OpenTaskAccountSettingsPane -> {
                        OpenTaskAccountSettingsDetail(
                            pane = pane,
                            onUnsavedChanges = { panesWithUnsavedChanges[pane] = it },
                            onNavigateBack = {
                                backStack.back()
                            },
                        )
                    }
                    SettingsHome -> {}
                }
            }
        },
    )
}

private fun MutableList<NavKey>.leaveCloudOnboarding(): Boolean {
    val entries = cloudOnboardingEntries() ?: return false
    Snapshot.withMutableSnapshot {
        repeat(entries.count()) { removeAt(entries.first) }
    }
    return true
}

private fun <T> MutableList<T>.replaceAllWith(item: T) {
    Snapshot.withMutableSnapshot {
        clear()
        add(item)
    }
}

private data class SnoozeRequest(val taskId: Long, val picking: Boolean = false)

@Composable
private fun Modifier.settingsPane(bothPanesShown: Boolean, innerEdge: WindowInsetsSides): Modifier =
    (if (bothPanesShown) consumeWindowInsets(WindowInsets.safeDrawing.only(innerEdge)) else this)
        .background(MaterialTheme.colorScheme.surface)
        .fillMaxSize()
        .wrapContentWidth()
        .widthIn(max = SettingsPaneMaxWidth)

private val SettingsPaneMaxWidth = 600.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HostedSettingsDetail(
    destination: org.tasks.compose.settings.SettingsDestination,
    pane: (@Composable (Modifier) -> Unit)?,
    onNavigateBack: () -> Unit,
) {
    Scaffold(
        contentWindowInsets = if (pane != null) {
            ScaffoldDefaults.contentWindowInsets.exceptBottom()
        } else {
            ScaffoldDefaults.contentWindowInsets
        },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(destination.titleRes)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        SymbolIcon(
                            name = TasksIcons.ARROW_BACK,
                            contentDescription = stringResource(Res.string.back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = androidx.compose.ui.Alignment.Center,
        ) {
            if (pane != null) {
                key(destination) {
                    pane(Modifier.fillMaxSize())
                }
            } else {
                Text(
                    text = stringResource(Res.string.not_available_desktop),
                    style = MaterialTheme.typography.headlineLarge,
                )
            }
        }
    }
}

@Composable
private fun SnoozeRequests() {
    val taskRequests = koinInject<TaskRequests>()
    val alarmService = koinInject<AlarmService>()
    val appPreferences = koinInject<AppPreferences>()
    val appScope = koinInject<CoroutineScope>()
    var request by remember { mutableStateOf<SnoozeRequest?>(null) }
    var datePrefs by remember { mutableStateOf(DatePickerPreferences()) }
    LaunchedEffect(taskRequests) {
        taskRequests.snoozeRequests.collect { taskId ->
            try {
                snapshotFlow { request }.first { it == null }
                request = SnoozeRequest(taskId)
            } catch (e: CancellationException) {
                taskRequests.snooze(taskId)
                throw e
            }
            datePrefs = guarded(
                tag = "App",
                what = "Failed to read date picker preferences",
                fallback = datePrefs,
                warnOnly = true,
            ) {
                appPreferences.datePickerPreferences()
            }
        }
    }
    DisposableEffect(taskRequests) {
        onDispose {
            request?.let { taskRequests.snooze(it.taskId) }
        }
    }
    val current = request ?: return
    fun snooze(timestamp: Long) {
        request = null
        appScope.launch {
            guarded(
                tag = "App",
                what = "Failed to snooze ${current.taskId}",
                fallback = Unit,
                onFailure = { taskRequests.snooze(current.taskId) },
            ) {
                alarmService.snooze(timestamp, listOf(current.taskId))
            }
        }
    }
    if (current.picking) {
        val (initialDay, initialTime) = remember(current) {
            alarmToSelection(currentTimeMillis() + SNOOZE_PICKER_OFFSET)
        }
        DueDatePickerSheet(
            initialDay = initialDay,
            initialTime = initialTime,
            is24Hour = org.tasks.time.is24HourFormat(),
            showNoDate = false,
            showNoTime = false,
            times = datePrefs.quickPickTimes,
            onSelected = { day, time ->
                val timestamp = alarmFromSelection(day, time)
                if (timestamp > 0) snooze(timestamp) else request = null
            },
            onDismiss = { request = null },
        )
    } else {
        SnoozeDialog(
            visible = true,
            loadTimes = { appPreferences.datePickerPreferences().quickPickTimes },
            is24Hour = org.tasks.time.is24HourFormat(),
            onSelected = { snooze(it) },
            onPickDateTime = { request = current.copy(picking = true) },
            onDismiss = { request = null },
        )
    }
}

/**
 * Adds [key] without ever leaving two equal keys on the stack.
 *
 * Navigation 3 uses the key as the content key for both the saveable state holder and the
 * ViewModel store, so a duplicate shares - and on pop destroys - the state of the entry it
 * duplicates. An existing entry is moved to the top instead, which keeps its state intact.
 */
private fun MutableList<NavKey>.push(key: NavKey) {
    if (lastOrNull() == key) return
    Snapshot.withMutableSnapshot {
        remove(key)
        add(key)
    }
}

private suspend fun startupFilter(
    appPreferences: AppPreferences,
    filterCodec: FilterPreferenceCodec,
): Filter {
    val lookAndFeel = appPreferences.lookAndFeelSettings()
    val stored = if (lookAndFeel.openLastViewedList) {
        appPreferences.lastViewedList()
    } else {
        lookAndFeel.defaultOpenFilter
    }
    return filterCodec.decode(stored?.takeIf { it.isNotBlank() }) ?: MyTasksFilter.create()
}

private val OnboardingScreen.destination: NavKey
    get() = when (this) {
        OnboardingScreen.CLOUD_ONBOARDING -> SubscriptionOnboardingDestination
        OnboardingScreen.WELCOME -> WelcomeDestination
        OnboardingScreen.HOME -> TaskListDestination
    }

private fun WindowInsets.exceptBottom() =
    only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)

private data class OnboardingInputs(
    val hasAccount: Boolean?,
    val addingAccount: Boolean,
    val needsCloudOnboarding: Boolean,
    val importing: Boolean,
)

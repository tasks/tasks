/*
 * Copyright (c) 2012 Todoroo Inc
 *
 * See the file "LICENSE" for the full license governing this code.
 */
package com.todoroo.astrid.activity

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.tasks.analytics.AnalyticsEvents
import org.tasks.board.BoardEditViewModelFactory
import org.tasks.board.BoardRoute
import org.tasks.board.BoardViewModelFactory
import org.tasks.compose.LocalMarkdownEnabled
import org.tasks.compose.BoardDestination
import org.tasks.compose.SearchDestination
import org.tasks.compose.chips.ChipDataProvider
import org.tasks.search.SearchRoute
import org.tasks.compose.edit.TaskEditDependencies
import org.tasks.compose.home.rememberDrawerAddHandler
import org.tasks.compose.home.rememberTaskPaneNavigator
import org.tasks.data.SubtaskTreeRegistry
import org.tasks.data.dao.tasksOrgAccount
import android.app.ActivityOptions
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.view.ActionMode
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.core.content.IntentCompat.getParcelableExtra
import androidx.core.splashscreen.SplashScreen
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.todoroo.astrid.adapter.SubheaderClickHandler
import com.todoroo.astrid.gtasks.auth.GtasksLoginActivity
import com.todoroo.astrid.service.TaskCreator
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.tasks.BuildConfig
import org.tasks.PlatformConfiguration
import org.tasks.R
import org.tasks.TasksApplication.Companion.IS_GOOGLE_PLAY
import org.tasks.analytics.Constants
import org.tasks.analytics.Firebase
import org.tasks.auth.SignInActivity
import org.tasks.auth.TasksServerEnvironment
import org.tasks.billing.GitHubSponsorClient
import org.tasks.billing.Inventory
import org.tasks.billing.Paywall
import org.tasks.billing.PaywallCompletion
import org.tasks.billing.PurchaseActivity
import org.tasks.billing.StoreBillingProvider
import org.tasks.billing.StripePurchases
import org.tasks.billing.SubscriptionProvider
import org.tasks.caldav.BaseCaldavCalendarSettingsActivity
import org.tasks.caldav.CaldavSignInActivity
import org.tasks.compose.AddAccountDestination
import org.tasks.compose.HomeDestination
import org.tasks.compose.ImportTasksViewModel
import org.tasks.compose.PurchaseDestination
import org.tasks.compose.SubscriptionOnboardingDestination
import org.tasks.compose.DEFAULT_SIGN_IN_PROVIDERS
import org.tasks.compose.SubscriptionOnboardingScreen
import org.tasks.compose.TosUpdateDialog
import org.tasks.compose.UPGRADING_SCREEN_DELAY_MS
import org.tasks.compose.UpgradingScreen
import org.tasks.compose.WelcomeDestination
import org.tasks.compose.WelcomeScreen
import org.tasks.compose.accounts.AddAccountScreenWrapper
import org.tasks.compose.accounts.AddAccountViewModel
import org.tasks.compose.accounts.Platform
import org.tasks.compose.accounts.openUrl
import org.tasks.compose.home.HomeScreen
import org.tasks.compose.navigateClearingBackStack
import org.tasks.compose.popBackStackIfCurrent
import org.tasks.preferences.MainPreferences
import org.tasks.viewmodel.OnboardingNavigation
import org.tasks.viewmodel.OnboardingScreen
import org.tasks.data.dao.AlarmDao
import org.tasks.data.dao.CaldavDao
import org.tasks.data.dao.LocationDao
import org.tasks.data.dao.TagDataDao
import org.tasks.data.listSettingsClass
import org.tasks.data.newLocalAccount
import org.tasks.dialogs.NewFilterDialog
import org.tasks.etebase.EtebaseSignInActivity
import org.tasks.extensions.Context.nightMode
import org.tasks.extensions.Context.openUri
import org.tasks.extensions.Context.toast
import org.tasks.extensions.broughtToFront
import org.tasks.extensions.flagsToString
import org.tasks.extensions.isFromHistory
import org.tasks.files.FileHelper
import org.tasks.filters.Filter
import org.tasks.filters.FilterProvider.Companion.REQUEST_NEW_LIST
import org.tasks.injection.upgradeState
import org.tasks.jobs.WorkManager
import org.tasks.preferences.DefaultFilterProvider
import org.tasks.preferences.Preferences
import org.tasks.preferences.TasksPreferences
import org.tasks.sync.SyncSource
import org.tasks.sync.microsoft.MicrosoftSignInDialogs
import org.tasks.sync.microsoft.MicrosoftSignInViewModel
import org.tasks.themes.ColorProvider
import org.tasks.themes.TasksTheme
import org.tasks.themes.Theme
import org.tasks.viewmodel.PendingTaskSaves
import org.tasks.viewmodel.SubscriptionOnboardingHiltViewModel
import org.tasks.xr.XrContent
import timber.log.Timber
import javax.inject.Inject

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    @Inject lateinit var preferences: Preferences
    @Inject lateinit var defaultFilterProvider: DefaultFilterProvider
    @Inject lateinit var theme: Theme
    @Inject lateinit var taskCreator: TaskCreator
    @Inject lateinit var inventory: Inventory
    @Inject lateinit var colorProvider: ColorProvider
    @Inject lateinit var locationDao: LocationDao
    @Inject lateinit var tagDataDao: TagDataDao
    @Inject lateinit var alarmDao: AlarmDao
    @Inject lateinit var firebase: Firebase
    @Inject lateinit var caldavDao: CaldavDao
    @Inject lateinit var workManager: WorkManager
    @Inject lateinit var tasksPreferences: TasksPreferences
    @Inject lateinit var serverEnvironment: TasksServerEnvironment
    @Inject lateinit var configuration: PlatformConfiguration
    @Inject lateinit var stripePurchases: Lazy<StripePurchases>
    @Inject lateinit var subscriptionProvider: SubscriptionProvider
    @Inject lateinit var paywallCompletion: PaywallCompletion
    @Inject lateinit var boardViewModelFactory: BoardViewModelFactory
    @Inject lateinit var boardEditViewModelFactory: BoardEditViewModelFactory
    @Inject lateinit var taskEditDependencies: TaskEditDependencies
    @Inject lateinit var pendingSaves: PendingTaskSaves
    @Inject lateinit var subtaskTrees: SubtaskTreeRegistry
    @Inject lateinit var chipDataProvider: ChipDataProvider
    @Inject lateinit var mainIntents: MainIntents
    @JvmField @Inject var gitHubSponsorClient: GitHubSponsorClient? = null
    @JvmField @Inject var storeBillingProvider: StoreBillingProvider? = null

    private val viewModel: MainActivityViewModel by viewModels()
    private var currentNightMode = 0
    private var currentPro = false
    private var actionMode: ActionMode? = null
    private var navController: NavController? = null
    private var isReady = false
    private var upgrading = false
    private val newFilter =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                result.data
                    ?.let { getParcelableExtra(it, OPEN_FILTER, Filter::class.java) }
                    ?.let { viewModel.setFilter(it) }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        intent?.removeUntrustedExtras(this)
        upgrading = applicationContext.upgradeState.isUpgrading
        super.onCreate(if (upgrading) null else savedInstanceState)
        supportFragmentManager.setFragmentResultListener(NewFilterDialog.REQUEST_KEY, this) { _, result ->
            NewFilterDialog.filterSettingsIntent(result)?.let(newFilter::launch)
        }
        theme.themeBase.set(this)
        val splashScreen = installSplashScreen()
        if (upgrading) {
            showUpgrading(splashScreen)
        } else {
            splashScreen.setKeepOnScreenCondition { !isReady }
            setUpContent()
        }
    }

    private fun setUpContent() {
        currentNightMode = nightMode
        currentPro = inventory.hasPro

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                lightScrim = Color.TRANSPARENT,
                darkScrim = Color.TRANSPARENT
            ),
            navigationBarStyle = if (theme.themeBase.isDarkTheme(this)) {
                SystemBarStyle.dark(Color.TRANSPARENT)
            } else {
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            }
        )

        setContent {
            val markdownEnabled by remember { preferences.lookAndFeelChanges().map { it.markdown } }
                .collectAsStateWithLifecycle(preferences.markdown)
            CompositionLocalProvider(LocalMarkdownEnabled provides markdownEnabled) {
                XrContent {
                    TasksTheme(
                        theme = theme.themeBase.index,
                        primary = theme.themeColor.primaryColor,
                    ) {
                        val navController = rememberNavController()
                            .also { this@MainActivity.navController = it }
                        LaunchedEffect(navController) {
                            viewModel.openBoard.collect {
                                navController.navigate(BoardDestination) { launchSingleTop = true }
                            }
                        }
                        LaunchedEffect(navController) {
                            viewModel.openSearch.collect {
                                firebase.logEvent(AnalyticsEvents.SEARCH)
                                finishActionMode()
                                navController.navigate(SearchDestination) { launchSingleTop = true }
                            }
                        }
                        val hasAccount = viewModel
                            .accountExists
                            .collectAsStateWithLifecycle(null)
                            .value
                        val currentTosVersion = firebase.getTosVersion()
                        val acceptedTosVersion by tasksPreferences
                            .flow(TasksPreferences.acceptedTosVersion, 0)
                            .collectAsStateWithLifecycle(0)
                        val needsTosAcceptance = acceptedTosVersion < currentTosVersion &&
                                (IS_GOOGLE_PLAY || inventory.hasTasksAccount)
                        suspend fun setAcceptedTosVersion(version: Int) {
                            tasksPreferences.set(TasksPreferences.acceptedTosVersion, version)
                        }
                        val tosUpdateDialog: @Composable () -> Unit = {
                            if (needsTosAcceptance) {
                                TosUpdateDialog(
                                    isUpdate = acceptedTosVersion > 0,
                                    onAccept = {
                                        lifecycleScope.launch {
                                            firebase.logEvent(R.string.event_accept_tos_update)
                                            setAcceptedTosVersion(currentTosVersion)
                                            workManager.sync(SyncSource.ACCOUNT_ADDED)
                                        }
                                    },
                                    onExit = { finish() },
                                    openUrl = { openUri(it) }
                                )
                            }
                        }

                        val currentEnv by tasksPreferences
                            .flow(TasksPreferences.serverEnvironment, TasksServerEnvironment.ENV_PRODUCTION)
                            .collectAsStateWithLifecycle(TasksServerEnvironment.ENV_PRODUCTION)

                        val needsCloudOnboarding by viewModel.needsCloudOnboarding
                            .collectAsStateWithLifecycle(null)
                        val importViewModel: ImportTasksViewModel = hiltViewModel()
                        val importState by importViewModel.state.collectAsStateWithLifecycle()
                        val isImporting = importState !is ImportTasksViewModel.ImportState.Idle
                        LaunchedEffect(needsCloudOnboarding, hasAccount, isImporting) {
                            Timber.d("hasAccount=$hasAccount isImporting=$isImporting needsCloudOnboarding=$needsCloudOnboarding")
                            val routing =
                                viewModel.routeOnboarding(hasAccount, needsCloudOnboarding, isImporting)
                            when (val navigation = routing.navigation) {
                                is OnboardingNavigation.Push ->
                                    navController.navigate(navigation.screen.destination)
                                is OnboardingNavigation.ClearBackStack ->
                                    navController.navigateClearingBackStack(navigation.screen.destination)
                                null -> Unit
                            }
                            if (routing.logOnboardingComplete) {
                                viewModel.logOnboardingComplete()
                            }
                            routing.ready?.let {
                                if (it && !isReady) {
                                    Timber.d("Releasing splash screen")
                                }
                                isReady = it
                            }
                        }

                        LifecycleResumeEffect(Unit) {
                            if (mainIntents.addAccount(intent)) {
                                navController.navigate(AddAccountDestination)
                            }
                            onPauseOrDispose {}
                        }

                        NavHost(
                            navController = navController,
                            startDestination = HomeDestination,
                        ) {
                            composable<BoardDestination> { backStackEntry ->
                                if (hasAccount != true) {
                                    return@composable
                                }
                                tosUpdateDialog()
                                val state = viewModel.state.collectAsStateWithLifecycle().value
                                val addToDrawer = rememberDrawerAddHandler(
                                    viewModel = viewModel,
                                    showNewFilterDialog = ::showNewFilterDialog,
                                )
                                BoardRoute(
                                    filter = state.filter,
                                    drawerViewModel = viewModel.drawerViewModel,
                                    openTask = state.task,
                                    onFilterChange = { viewModel.setFilter(it) },
                                    onTaskOpened = {
                                        intent.removeExtra(REMOVE_TASK)
                                        intent.removeExtra(FINISH_AFFINITY)
                                        viewModel.setTask(null)
                                    },
                                    onBack = { navController.popBackStackIfCurrent(backStackEntry) },
                                    onAddClick = addToDrawer,
                                    onSignIn = {
                                        startActivity(
                                            Intent(this@MainActivity, SignInActivity::class.java)
                                                .putExtra(SignInActivity.EXTRA_SOURCE, AnalyticsEvents.SOURCE_DRAWER)
                                        )
                                    },
                                    onErrorClick = {
                                        startActivity(Intent(this@MainActivity, MainPreferences::class.java))
                                    },
                                    onNewTask = { firebase.addTask("board") },
                                    accountForNewList = viewModel::accountForNewList,
                                    boardViewModelFactory = boardViewModelFactory,
                                    editViewModelFactory = boardEditViewModelFactory,
                                    editDependencies = taskEditDependencies,
                                    tasksPreferences = tasksPreferences,
                                    pendingSaves = pendingSaves,
                                    treeRegistry = subtaskTrees,
                                    caldavDao = caldavDao,
                                    newListAccounts = viewModel,
                                )
                            }
                            composable<SearchDestination> { backStackEntry ->
                                if (hasAccount != true) {
                                    return@composable
                                }
                                val state = viewModel.state.collectAsStateWithLifecycle().value
                                SearchRoute(
                                    scope = state.filter,
                                    task = state.task,
                                    chipDataProvider = chipDataProvider,
                                    subtaskTrees = subtaskTrees,
                                    onTaskClick = {
                                        intent.removeExtra(REMOVE_TASK)
                                        intent.removeExtra(FINISH_AFFINITY)
                                        viewModel.setTask(it)
                                    },
                                    onCompleteTask = { firebase.completeTask("search") },
                                    onFilterClick = { filter ->
                                        lifecycleScope.launch {
                                            closeTask()
                                            viewModel.setFilter(filter)
                                            navController.popBackStackIfCurrent(backStackEntry)
                                        }
                                    },
                                    onBack = {
                                        lifecycleScope.launch {
                                            closeTask()
                                            navController.popBackStackIfCurrent(backStackEntry)
                                        }
                                    },
                                    onCreateTask = ::createTaskFromSearch,
                                )
                            }
                            composable<WelcomeDestination> {
                                LaunchedEffect(Unit) {
                                    firebase.logEvent(R.string.event_screen_welcome)
                                }
                                WelcomeScreen(
                                    importViewModel = importViewModel,
                                    filePickerIntent = FileHelper.newFilePickerIntent(
                                        this@MainActivity,
                                        preferences.backupDirectory
                                    ),
                                    onBack = { finish() },
                                    onSignIn = {
                                        lifecycleScope.launch {
                                            if (IS_GOOGLE_PLAY) {
                                                firebase.logEvent(R.string.event_accept_tos)
                                                setAcceptedTosVersion(currentTosVersion)
                                            }
                                            navController.navigate(AddAccountDestination)
                                        }
                                    },
                                    onContinueWithoutSync = {
                                        lifecycleScope.launch {
                                            if (IS_GOOGLE_PLAY) {
                                                firebase.logEvent(R.string.event_accept_tos)
                                                setAcceptedTosVersion(currentTosVersion)
                                            }
                                            firebase.logEvent(R.string.event_add_account, R.string.param_source to "onboarding", R.string.param_selection to "local")
                                            firebase.logEvent(R.string.event_sync_add_account, R.string.param_type to Constants.SYNC_TYPE_LOCAL)
                                            caldavDao.newLocalAccount()
                                        }
                                    },
                                    onImportBackup = {
                                        lifecycleScope.launch {
                                            if (IS_GOOGLE_PLAY) {
                                                firebase.logEvent(R.string.event_accept_tos)
                                                setAcceptedTosVersion(currentTosVersion)
                                            }
                                            firebase.logEvent(
                                                R.string.event_add_account,
                                                R.string.param_source to "onboarding",
                                                R.string.param_selection to "import_backup"
                                            )
                                        }
                                    },
                                    openLegalUrl = { url -> openUri(url) },
                                    environments = serverEnvironment.environments,
                                    currentEnvironment = currentEnv,
                                    onSelectEnvironment = { env ->
                                        lifecycleScope.launch {
                                            serverEnvironment.setEnvironment(env)
                                        }
                                    },
                                )
                            }
                            composable<AddAccountDestination> { backStackEntry ->
                                LaunchedEffect(Unit) {
                                    firebase.logEvent(R.string.event_screen_add_account)
                                }
                                val addAccountViewModel: AddAccountViewModel = hiltViewModel()
                                val microsoftVM: MicrosoftSignInViewModel = hiltViewModel()
                                LaunchedEffect(Unit) {
                                    addAccountViewModel.accountAdded.collect {
                                        navController.popBackStackIfCurrent(backStackEntry)
                                    }
                                }
                                val syncLauncher =
                                    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                                        if (result.resultCode != RESULT_OK) {
                                            result.data
                                                ?.getStringExtra(GtasksLoginActivity.EXTRA_ERROR)
                                                ?.let { toast(it) }
                                        }
                                    }
                                var pendingPlatform by rememberSaveable { mutableStateOf<String?>(null) }
                                val purchased by backStackEntry.savedStateHandle
                                    .getStateFlow("purchased", false)
                                    .collectAsStateWithLifecycle()
                                fun doSignIn(platform: Platform) {
                                    when (platform) {
                                        Platform.TASKS_ORG ->
                                            syncLauncher.launch(
                                                Intent(this@MainActivity, SignInActivity::class.java)
                                                    .putExtra(SignInActivity.EXTRA_SOURCE, AnalyticsEvents.SOURCE_ADD_ACCOUNT)
                                            )

                                        Platform.GOOGLE_TASKS ->
                                            syncLauncher.launch(
                                                Intent(this@MainActivity, GtasksLoginActivity::class.java)
                                            )

                                        Platform.MICROSOFT ->
                                            microsoftVM.signIn(this@MainActivity)

                                        Platform.CALDAV ->
                                            syncLauncher.launch(
                                                Intent(this@MainActivity, CaldavSignInActivity::class.java)
                                            )

                                        Platform.ETEBASE ->
                                            syncLauncher.launch(
                                                Intent(this@MainActivity, EtebaseSignInActivity::class.java)
                                            )

                                        else -> throw IllegalArgumentException()
                                    }
                                }
                                fun doOpenUrl(platform: Platform) = openUrl(platform)
                                fun requirePurchase(platform: Platform, nameYourPrice: Boolean = true) {
                                    pendingPlatform = platform.name
                                    navController.navigate(
                                        PurchaseDestination(
                                            nameYourPrice = nameYourPrice,
                                            source = platform.name,
                                        )
                                    )
                                }
                                LaunchedEffect(purchased) {
                                    if (purchased) {
                                        backStackEntry.savedStateHandle["purchased"] = false
                                        pendingPlatform?.let { name ->
                                            pendingPlatform = null
                                            val platform = Platform.valueOf(name)
                                            when (platform) {
                                                Platform.CALDAV,
                                                Platform.ETEBASE -> doSignIn(platform)
                                                Platform.DAVX5 -> doOpenUrl(platform)
                                                Platform.TASKS_ORG,
                                                Platform.GOOGLE_TASKS,
                                                Platform.MICROSOFT -> {}
                                            }
                                        }
                                    }
                                }
                                MicrosoftSignInDialogs(microsoftVM)
                                AddAccountScreenWrapper(
                                    configuration = configuration,
                                    hasTasksAccount = addAccountViewModel.hasTasksAccount,
                                    hasPro = addAccountViewModel.hasPro,
                                    needsConsent = acceptedTosVersion < currentTosVersion,
                                    onBack = { navController.popBackStack() },
                                    signIn = { platform ->
                                        firebase.logEvent(R.string.event_add_account, R.string.param_source to "onboarding", R.string.param_selection to platform)
                                        when (platform) {
                                            Platform.TASKS_ORG -> {
                                                if (inventory.hasTasksSubscription) {
                                                    doSignIn(platform)
                                                } else {
                                                    syncLauncher.launch(
                                                        Intent(this@MainActivity, PurchaseActivity::class.java)
                                                            .putExtra(PurchaseActivity.EXTRA_NAME_YOUR_PRICE, false)
                                                            .putExtra(PurchaseActivity.EXTRA_SOURCE, Platform.TASKS_ORG.name)
                                                    )
                                                }
                                            }
                                            Platform.CALDAV, Platform.ETEBASE -> {
                                                if (inventory.hasPro) {
                                                    doSignIn(platform)
                                                } else {
                                                    requirePurchase(platform)
                                                }
                                            }
                                            else -> doSignIn(platform)
                                        }
                                    },
                                    openUrl = { platform ->
                                        firebase.logEvent(R.string.event_add_account, R.string.param_source to "onboarding", R.string.param_selection to platform.name)
                                        when (platform) {
                                            Platform.DAVX5 -> {
                                                if (inventory.hasPro) {
                                                    doOpenUrl(platform)
                                                } else {
                                                    requirePurchase(platform)
                                                }
                                            }
                                            else -> doOpenUrl(platform)
                                        }
                                    },
                                    openLegalUrl = { openUri(it) },
                                    onConsent = { setAcceptedTosVersion(currentTosVersion) },
                                    onNameYourPriceInfo = {
                                        firebase.logEvent(R.string.event_onboarding_name_your_price)
                                    },
                                )
                            }
                            composable<PurchaseDestination> { entry ->
                                val destination = entry.toRoute<PurchaseDestination>()
                                Paywall(
                                    nameYourPrice = destination.nameYourPrice,
                                    source = destination.source,
                                    configuration = configuration,
                                    inventory = inventory,
                                    subscriptionProvider = subscriptionProvider,
                                    stripePurchases = stripePurchases.get(),
                                    storeBillingProvider = storeBillingProvider,
                                    gitHubSponsorClient = gitHubSponsorClient,
                                    firebase = firebase,
                                    completion = paywallCompletion,
                                    tasksPreferences = tasksPreferences,
                                    onBack = { navController.popBackStack() },
                                    onPurchased = {
                                        navController.previousBackStackEntry
                                            ?.savedStateHandle
                                            ?.set("purchased", true)
                                        navController.popBackStack()
                                    },
                                )
                            }
                            composable<SubscriptionOnboardingDestination> {
                                LaunchedEffect(Unit) {
                                    Timber.d("CloudOnboarding: SubscriptionOnboardingDestination entered")
                                }
                                val onboardingViewModel: SubscriptionOnboardingHiltViewModel = hiltViewModel()
                                val step by onboardingViewModel.step.collectAsStateWithLifecycle()
                                LaunchedEffect(step) {
                                    Timber.d("CloudOnboarding: step=$step")
                                }
                                val currentStep = step ?: return@composable
                                val createListLauncher = rememberLauncherForActivityResult(
                                    ActivityResultContracts.StartActivityForResult()
                                ) { result ->
                                    Timber.d("CloudOnboarding: create-list resultCode=${result.resultCode}")
                                    if (result.resultCode == RESULT_OK) {
                                        onboardingViewModel.onListCreated()
                                        result.data
                                            ?.let { getParcelableExtra(it, OPEN_FILTER, Filter::class.java) }
                                            ?.let { filter ->
                                                Timber.d("CloudOnboarding: list created, opening $filter")
                                                viewModel.setFilter(filter)
                                            }
                                    } else {
                                        onboardingViewModel.dismiss()
                                    }
                                }
                                SubscriptionOnboardingScreen(
                                    step = currentStep,
                                    showConfetti = true,
                                    providers = DEFAULT_SIGN_IN_PROVIDERS,
                                    onSignIn = { provider ->
                                        Timber.d("CloudOnboarding: launching SignInActivity with $provider")
                                        onboardingViewModel.onSignInClicked()
                                        startActivity(
                                            Intent(this@MainActivity, SignInActivity::class.java)
                                                .putExtra(SignInActivity.EXTRA_PROVIDER, provider.name)
                                                .putExtra(SignInActivity.EXTRA_SOURCE, AnalyticsEvents.SOURCE_ONBOARDING)
                                        )
                                    },
                                    onCreateList = {
                                        Timber.d("CloudOnboarding: onCreateList -> new Tasks.org list")
                                        lifecycleScope.launch {
                                            val tasksAccount = caldavDao.tasksOrgAccount()
                                            if (tasksAccount == null) {
                                                Timber.w("CloudOnboarding: onCreateList but no tasks.org account found")
                                                return@launch
                                            }
                                            createListLauncher.launch(
                                                Intent(
                                                    this@MainActivity,
                                                    tasksAccount.listSettingsClass(),
                                                ).putExtra(
                                                    BaseCaldavCalendarSettingsActivity.EXTRA_CALDAV_ACCOUNT,
                                                    tasksAccount,
                                                )
                                            )
                                        }
                                    },
                                    onBack = {
                                        Timber.d("CloudOnboarding: onBack -> dismissing")
                                        onboardingViewModel.dismiss()
                                    },
                                )
                            }
                            composable<HomeDestination> {
                                if (hasAccount != true) {
                                    return@composable
                                }
                                // Show ToS update dialog for existing users that need re-acceptance
                                tosUpdateDialog()
                                val scope = rememberCoroutineScope()
                                val state = viewModel.state.collectAsStateWithLifecycle().value
                                val drawerState = rememberDrawerState(
                                    initialValue = DrawerValue.Closed,
                                )
                                val navigator = rememberTaskPaneNavigator(state.task)
                                val keyboard = LocalSoftwareKeyboardController.current

                                val isDetailVisible =
                                    navigator.scaffoldValue[ListDetailPaneScaffoldRole.Detail] == PaneAdaptedValue.Expanded
                                BackHandler(enabled = state.task == null) {
                                    Timber.d("onBackPressed")
                                    if (isDetailVisible && navigator.canNavigateBack()) {
                                        scope.launch {
                                            navigator.navigateBack()
                                        }
                                    } else {
                                        finish()
                                        if (!preferences.getBoolean(R.string.p_open_last_viewed_list, true)) {
                                            runBlocking {
                                                viewModel.resetFilter()
                                            }
                                        }
                                    }
                                }
                                LaunchedEffect(state.filter, state.task) {
                                    finishActionMode()
                                    if (state.task == null) {
                                        keyboard?.hide()
                                    }
                                    drawerState.close()
                                }
                                HomeScreen(
                                    state = state,
                                    drawerState = drawerState,
                                    navigator = navigator,
                                    showNewFilterDialog = ::showNewFilterDialog,
                                )
                            }
                        }
                    }
                }
            }
        }
        logIntent("onCreate")
        handleIntent()
    }

    private fun showNewFilterDialog() {
        NewFilterDialog.newFilterDialog().show(
            supportFragmentManager,
            SubheaderClickHandler.FRAG_TAG_NEW_FILTER
        )
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQUEST_NEW_LIST) {
            if (resultCode == RESULT_OK) {
                data
                    ?.let { getParcelableExtra(it, OPEN_FILTER, Filter::class.java) }
                    ?.let { viewModel.setFilter(it) }
            }
        } else {
            super.onActivityResult(requestCode, resultCode, data)
        }
    }

    override fun onNewIntent(intent: Intent) {
        intent.removeUntrustedExtras(this)
        super.onNewIntent(intent)
        setIntent(intent)
        logIntent("onNewIntent")
        if (upgrading) {
            return
        }
        handleIntent(newIntent = true)
    }

    private fun showUpgrading(splashScreen: SplashScreen) {
        Timber.i("Upgrade in progress")
        val upgradeState = applicationContext.upgradeState
        val revealAt = SystemClock.uptimeMillis() + UPGRADING_SCREEN_DELAY_MS
        splashScreen.setKeepOnScreenCondition {
            if (upgrading) SystemClock.uptimeMillis() < revealAt else !isReady
        }
        setContent {
            TasksTheme(
                theme = theme.themeBase.index,
                primary = theme.themeColor.primaryColor,
            ) {
                UpgradingScreen(revealAfterMs = 0)
            }
        }
        lifecycleScope.launch {
            upgradeState.awaitReady("MainActivity")
            Timber.i("Upgrade complete, showing task list")
            upgrading = false
            setUpContent()
        }
    }

    private fun createTaskFromSearch(filter: Filter?, title: String) {
        lifecycleScope.launch {
            if (caldavDao.watchHasWritableList().first()) {
                intent.removeExtra(REMOVE_TASK)
                intent.removeExtra(FINISH_AFFINITY)
                viewModel.setTask(
                    taskCreator.createWithValues(
                        filter = filter ?: defaultFilterProvider.getDefaultList(),
                        title = title,
                        parseTitle = false,
                    )
                )
                firebase.addTask("search")
            } else {
                val account = viewModel.accountForNewList()
                startActivity(
                    Intent(this@MainActivity, account.listSettingsClass())
                        .putExtra(BaseCaldavCalendarSettingsActivity.EXTRA_CALDAV_ACCOUNT, account)
                )
            }
        }
    }

    private fun logIntent(caller: String) {
        if (BuildConfig.DEBUG) {
            Timber.d("""
                |$caller
                |**********
                |broughtToFront: ${intent.broughtToFront}
                |isFromHistory: ${intent.isFromHistory}
                |flags: ${intent.flagsToString}
                ${intent?.extras?.keySet()?.joinToString("\n") { "|$it: ${intent.extras?.get(it)}" } ?: "|NO EXTRAS"}
                |**********""".trimMargin()
            )
        }
    }

    private suspend fun closeTask() {
        supportFragmentManager.fragments
            .filterIsInstance<TaskEditFragment>()
            .firstOrNull()
            ?.save(remove = false)
        viewModel.setTask(null)
    }

    private suspend fun closeSearch() {
        val navController = navController ?: return
        if (navController.currentDestination?.hasRoute<SearchDestination>() == true) {
            closeTask()
            navController.popBackStack<SearchDestination>(inclusive = true)
        }
    }

    private fun handleIntent(newIntent: Boolean = false) {
        lifecycleScope.launch {
            val filter = mainIntents.filter(intent)
            if (newIntent && filter != null) {
                closeSearch()
            }
            val task = mainIntents.task(intent, filter)
            viewModel.setFilter(
                filter = filter ?: viewModel.state.value.filter,
                task = task
            )
        }
    }

    override fun onResume() {
        super.onResume()
        Timber.d("onResume")
        if (upgrading) {
            return
        }
        if (currentNightMode != nightMode || currentPro != inventory.hasPro) {
            restartActivity()
            return
        }
    }

    override fun onPause() {
        super.onPause()
        Timber.d("onPause")
    }

    override fun onSupportActionModeStarted(mode: ActionMode) {
        super.onSupportActionModeStarted(mode)
        actionMode = mode
    }

    fun finishActionMode() {
        actionMode?.finish()
        actionMode = null
    }

    fun restartActivity() {
        finish()
        startActivity(
            Intent(this, MainActivity::class.java),
            ActivityOptions.makeCustomAnimation(
                this@MainActivity,
                android.R.anim.fade_in, android.R.anim.fade_out
            ).toBundle()
        )
    }

    companion object {
        /** For indicating the new list screen should be launched at fragment setup time  */
        const val OPEN_FILTER = "open_filter" // $NON-NLS-1$
        const val LOAD_FILTER = "load_filter"
        const val CREATE_TASK = "open_task" // $NON-NLS-1$
        const val CREATE_SOURCE = "create_source"
        const val OPEN_TASK = "open_new_task" // $NON-NLS-1$
        const val REMOVE_TASK = "remove_task"
        const val FINISH_AFFINITY = "finish_affinity"
        const val OPEN_ADD_ACCOUNT = "open_add_account"
    }
}

private val OnboardingScreen.destination: Any
    get() = when (this) {
        OnboardingScreen.CLOUD_ONBOARDING -> SubscriptionOnboardingDestination
        OnboardingScreen.WELCOME -> WelcomeDestination
        OnboardingScreen.HOME -> HomeDestination
    }

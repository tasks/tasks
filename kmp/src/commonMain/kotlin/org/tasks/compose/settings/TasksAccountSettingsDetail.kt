package org.tasks.compose.settings

import org.tasks.themes.TasksIcons
import org.tasks.compose.components.SymbolIcon
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.tasks.auth.OAuthProvider
import org.tasks.auth.tasksOrgProvider
import org.tasks.billing.EntitlementProvider
import org.tasks.billing.StripePurchases
import org.tasks.compose.pricing.cardPortalLauncher
import org.tasks.compose.accounts.Platform
import org.tasks.compose.accounts.LocalSignInSession
import org.tasks.TasksUrls
import org.tasks.analytics.AnalyticsEvents
import org.tasks.viewmodel.TasksAccountViewModel
import org.tasks.viewmodel.TasksAccountViewModel.Companion.DEFAULT_TOS_VERSION
import org.tasks.viewmodel.canDeleteAccount
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.back
import tasks.kmp.generated.resources.tasks_org
import tasks.kmp.generated.resources.url_app_passwords
import tasks.kmp.generated.resources.url_sponsor
import org.tasks.sync.SyncAdapters
import org.tasks.sync.SyncSource
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.MaterialTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksAccountSettingsDetail(
    pane: TasksAccountSettingsPane,
    onNavigateBack: () -> Unit,
    onAddAccountClick: () -> Unit,
    onModifySubscription: () -> Unit,
    onSubscribe: () -> Unit,
) {
    val viewModel = koinViewModel<TasksAccountViewModel>()
    val signInSession = LocalSignInSession.current
    val syncAdapters = koinInject<SyncAdapters>()
    val stripePurchases = koinInject<StripePurchases>()
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    val openCardPortal = cardPortalLauncher(
        portalUrl = { stripePurchases.portalUrl() },
        openUrl = { uriHandler.openUri(it) },
    )
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current

    LaunchedEffect(pane.uuid) {
        viewModel.setAccountUuid(pane.uuid)
    }

    val state by viewModel.state.collectAsState()
    var showDeleteAccountDialog by rememberSaveable(pane.uuid) { mutableStateOf(false) }
    val account = state.account?.takeIf { it.uuid == pane.uuid }
    LaunchedEffect(account?.uuid, account?.password) {
        if (account != null) {
            viewModel.refreshAccount()
        }
    }
    if (!state.loaded) return
    val sponsorUrl = stringResource(Res.string.url_sponsor)
    val appPasswordsUrl = stringResource(Res.string.url_app_passwords)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets
            .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        state.account?.name?.takeIf { it.isNotBlank() }
                            ?: stringResource(Res.string.tasks_org)
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        SymbolIcon(
                            name = TasksIcons.ARROW_BACK,
                            contentDescription = stringResource(Res.string.back),
                        )
                    }
                },
                actions = {
                    if (state.canDeleteAccount) {
                        AccountOverflowMenu(onDeleteAccount = { showDeleteAccountDialog = true })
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
            TasksAccountScreen(
                state = state,
                onSignIn = {
                    signInSession.signIn(
                        platform = Platform.TASKS_ORG,
                        provider = state.account?.tasksOrgProvider ?: OAuthProvider.GOOGLE,
                        loginHint = state.account?.name,
                        source = AnalyticsEvents.SOURCE_SIGN_IN_AGAIN,
                        paywallSource = "account_settings",
                        afterSignIn = { syncAdapters.sync(SyncSource.USER_INITIATED) },
                    )
                },
                onSubscribe = onSubscribe,
                onOpenSponsor = {
                    uriHandler.openUri(sponsorUrl)
                },
                onCopyEmail = {
                    state.inboundEmail?.let {
                        clipboardManager.setText(AnnotatedString(it))
                    }
                },
                onRegenerateEmail = {
                    viewModel.regenerateInboundEmail()
                },
                onSelectCalendar = { calendarUri ->
                    viewModel.setInboundCalendar(calendarUri)
                },
                onDeletePassword = { id, _ ->
                    viewModel.deletePassword(id)
                },
                onGeneratePassword = { description ->
                    viewModel.requestNewPassword(description)
                },
                onOpenAppPasswordsInfo = {
                    uriHandler.openUri(appPasswordsUrl)
                },
                onCopyField = { _, value ->
                    clipboardManager.setText(AnnotatedString(value))
                },
                onClearNewPassword = {
                    viewModel.clearNewPassword()
                },
                onRefreshPasswords = {
                    viewModel.refreshAccount()
                },
                onOpenHelp = {
                    uriHandler.openUri(appPasswordsUrl)
                },
                onAddAccount = onAddAccountClick,
                onModifySubscription = onModifySubscription,
                onCancelSubscription = {
                    when (state.subscriptionProvider) {
                        EntitlementProvider.STRIPE -> openCardPortal()
                        EntitlementProvider.GITHUB_SPONSOR -> uriHandler.openUri(sponsorUrl)
                        EntitlementProvider.APP_STORE ->
                            uriHandler.openUri(TasksUrls.APP_STORE_SUBSCRIPTIONS)
                        EntitlementProvider.PLAY, null ->
                            uriHandler.openUri(TasksUrls.GOOGLE_PLAY_SUBSCRIPTIONS)
                    }
                },
                onLogout = {
                    scope.launch {
                        withContext(NonCancellable) {
                            viewModel.logout()
                        }
                        onNavigateBack()
                    }
                },
                onDeleteAccount = {
                    scope.launch {
                        withContext(NonCancellable) {
                            viewModel.deleteAccount()
                        }
                    }
                },
                showDeleteAccountDialog = showDeleteAccountDialog,
                onDismissDeleteAccount = {
                    showDeleteAccountDialog = false
                    viewModel.dismissDeleteAccount()
                },
                onAccountDeleted = {
                    showDeleteAccountDialog = false
                    onNavigateBack()
                },
                onAcceptTos = { viewModel.acceptTos(DEFAULT_TOS_VERSION) },
                onViewTos = {
                    uriHandler.openUri(TasksUrls.TOS)
                },
                onDismissTos = { viewModel.dismissTos() },
            )
        }
    }
}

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.tasks.viewmodel.OpenTaskAccountViewModel
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.back
import tasks.kmp.generated.resources.settings
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.MaterialTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OpenTaskAccountSettingsDetail(
    pane: OpenTaskAccountSettingsPane,
    onNavigateBack: () -> Unit,
    onUnsavedChanges: (Boolean) -> Unit = {},
) {
    val viewModel = koinViewModel<OpenTaskAccountViewModel>()
    LaunchedEffect(pane.accountId) { viewModel.setAccountId(pane.accountId) }
    val loaded by viewModel.loaded.collectAsState()
    if (!loaded) return
    val displayName by viewModel.displayName.collectAsState()
    val nameError by viewModel.nameError.collectAsState()
    val serverType by viewModel.serverType.collectAsState()
    val showServerType by viewModel.showServerType.collectAsState()
    val account by viewModel.account.collectAsState()
    val hasChanges by viewModel.hasChanges.collectAsState()
    ReportUnsavedChanges(hasChanges, onUnsavedChanges)
    var showDiscardDialog by rememberSaveable { mutableStateOf(false) }
    val accountName = account?.name?.takeIf { it.isNotBlank() }
        ?: stringResource(Res.string.settings)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets
            .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        topBar = {
            TopAppBar(
                title = { Text(accountName) },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (hasChanges) {
                                showDiscardDialog = true
                            } else {
                                onNavigateBack()
                            }
                        }
                    ) {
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
            OpenTaskAccountScreen(
                displayName = displayName,
                nameError = nameError,
                serverType = serverType,
                showServerType = showServerType,
                hasChanges = hasChanges,
                showDiscardDialog = showDiscardDialog,
                accountError = account?.error,
                onNameChange = viewModel::setDisplayName,
                onServerTypeChange = viewModel::setServerType,
                onSave = { viewModel.save(onNavigateBack) },
                onNavigateBack = onNavigateBack,
                onDiscardDialogChange = { showDiscardDialog = it },
            )
        }
    }
}

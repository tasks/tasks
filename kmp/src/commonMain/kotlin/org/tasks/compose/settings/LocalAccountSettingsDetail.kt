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
import org.tasks.viewmodel.LocalAccountViewModel
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.back
import tasks.kmp.generated.resources.local_lists
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.MaterialTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalAccountSettingsDetail(
    pane: LocalAccountSettingsPane,
    onNavigateBack: () -> Unit,
    onUnsavedChanges: (Boolean) -> Unit = {},
    onPurchase: () -> Unit,
    onSignIn: () -> Unit,
) {
    val viewModel = koinViewModel<LocalAccountViewModel>()
    LaunchedEffect(pane.accountId) { viewModel.setAccountId(pane.accountId) }
    val loaded by viewModel.loaded.collectAsState()
    if (!loaded) return
    val displayName by viewModel.displayName.collectAsState()
    val nameError by viewModel.nameError.collectAsState()
    val taskCount by viewModel.taskCount.collectAsState()
    val account by viewModel.account.collectAsState()
    val hasChanges by viewModel.hasChanges.collectAsState()
    ReportUnsavedChanges(hasChanges, onUnsavedChanges)
    var showDiscardDialog by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets
            .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        account?.name?.takeIf { it.isNotBlank() }
                            ?: stringResource(Res.string.local_lists)
                    )
                },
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
            LocalAccountScreen(
                displayName = displayName,
                nameError = nameError,
                taskCount = taskCount,
                accountName = account?.name?.takeIf { it.isNotBlank() }
                    ?: stringResource(Res.string.local_lists),
                hasChanges = hasChanges,
                showDiscardDialog = showDiscardDialog,
                onNameChange = viewModel::setDisplayName,
                onSave = { viewModel.save(onNavigateBack) },
                onDelete = {
                    viewModel.delete(onNavigateBack)
                },
                onCanMigrate = {
                    viewModel.canMigrate(
                        onPurchaseRequired = onPurchase,
                        onSignInRequired = onSignIn,
                    )
                },
                onMigrateConfirm = { viewModel.confirmMigration(onNavigateBack) },
                onNavigateBack = onNavigateBack,
                onDiscardDialogChange = { showDiscardDialog = it },
            )
        }
    }
}

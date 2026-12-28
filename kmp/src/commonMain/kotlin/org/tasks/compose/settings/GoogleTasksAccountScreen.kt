package org.tasks.compose.settings

import org.tasks.themes.TasksIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.tasks.compose.TasksAlertDialog
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.authentication_required
import tasks.kmp.generated.resources.cancel
import tasks.kmp.generated.resources.logout
import tasks.kmp.generated.resources.logout_confirmation
import tasks.kmp.generated.resources.logout_warning
import tasks.kmp.generated.resources.reinitialize_account
import tasks.kmp.generated.resources.sign_in_with_google
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding

@Composable
fun GoogleTasksAccountScreen(
    error: String?,
    isUnauthorized: Boolean,
    accountName: String,
    onSignIn: (() -> Unit)?,
    onDelete: () -> Unit,
    signInTitle: StringResource = Res.string.sign_in_with_google,
) {
    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
    ) {
        Spacer(modifier = Modifier.height(SettingsContentPadding))

        if (error != null) {
            if (isUnauthorized && onSignIn != null) {
                Column(
                    modifier = Modifier.padding(horizontal = SettingsContentPadding),
                ) {
                    SettingsItemCard {
                        PreferenceRow(
                            title = stringResource(signInTitle),
                            summary = stringResource(Res.string.authentication_required),
                            icon = TasksIcons.LOGIN,
                            onClick = onSignIn,
                        )
                    }
                }
            } else {
                AccountErrorBanner(
                    error = error,
                    modifier = Modifier.padding(horizontal = SettingsContentPadding),
                )
            }
            Spacer(modifier = Modifier.height(SettingsContentPadding))
        }

        if (onSignIn != null) {
            Column(
                modifier = Modifier.padding(horizontal = SettingsContentPadding),
            ) {
                SettingsItemCard {
                    PreferenceRow(
                        title = stringResource(Res.string.reinitialize_account),
                        icon = TasksIcons.REFRESH,
                        onClick = onSignIn,
                    )
                }
            }

            Spacer(modifier = Modifier.height(SettingsContentPadding))
        }

        Column(
            modifier = Modifier.padding(horizontal = SettingsContentPadding),
        ) {
            DangerCard(
                icon = TasksIcons.LOGOUT,
                title = stringResource(Res.string.logout),
                tint = MaterialTheme.colorScheme.error,
                onClick = { showDeleteDialog = true },
            )
        }

        Spacer(modifier = Modifier.height(SettingsContentPadding))
    }

    if (showDeleteDialog) {
        TasksAlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = {
                Text(
                    text = stringResource(Res.string.logout_confirmation, accountName),
                    style = MaterialTheme.typography.headlineSmall,
                )
            },
            text = {
                Text(
                    text = stringResource(Res.string.logout_warning),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    onDelete()
                }) {
                    Text(text = stringResource(Res.string.logout))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(text = stringResource(Res.string.cancel))
                }
            },
        )
    }
}

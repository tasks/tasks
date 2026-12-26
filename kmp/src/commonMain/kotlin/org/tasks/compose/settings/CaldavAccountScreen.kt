package org.tasks.compose.settings

import org.tasks.themes.TasksIcons
import org.tasks.compose.components.SymbolIcon
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.stringResource
import org.tasks.compose.PlatformBackHandler
import org.tasks.compose.TasksAlertDialog
import org.koin.compose.koinInject
import org.tasks.compose.AppPlatform
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavAccount.Companion.SERVER_MAILBOX_ORG
import org.tasks.data.entity.CaldavAccount.Companion.SERVER_NEXTCLOUD
import org.tasks.data.entity.CaldavAccount.Companion.SERVER_OPEN_XCHANGE
import org.tasks.data.entity.CaldavAccount.Companion.SERVER_OTHER
import org.tasks.data.entity.CaldavAccount.Companion.SERVER_OWNCLOUD
import org.tasks.data.entity.CaldavAccount.Companion.SERVER_SABREDAV
import org.tasks.data.entity.CaldavAccount.Companion.SERVER_SYNOLOGY_CALENDAR
import org.tasks.data.entity.CaldavAccount.Companion.SERVER_UNKNOWN
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.caldav_server_mailbox_org
import tasks.kmp.generated.resources.caldav_server_nextcloud
import tasks.kmp.generated.resources.caldav_server_openxchange
import tasks.kmp.generated.resources.caldav_server_other
import tasks.kmp.generated.resources.caldav_server_owncloud
import tasks.kmp.generated.resources.caldav_server_sabredav
import tasks.kmp.generated.resources.caldav_server_synology_calendar
import tasks.kmp.generated.resources.caldav_server_type
import tasks.kmp.generated.resources.caldav_server_unknown
import tasks.kmp.generated.resources.cancel
import tasks.kmp.generated.resources.discard
import tasks.kmp.generated.resources.discard_changes
import tasks.kmp.generated.resources.display_name
import tasks.kmp.generated.resources.logout
import tasks.kmp.generated.resources.logout_confirmation
import tasks.kmp.generated.resources.logout_warning
import tasks.kmp.generated.resources.metadata_move
import tasks.kmp.generated.resources.metadata_move_message
import tasks.kmp.generated.resources.password
import tasks.kmp.generated.resources.save
import tasks.kmp.generated.resources.sign_in
import tasks.kmp.generated.resources.sync_metadata
import tasks.kmp.generated.resources.url
import tasks.kmp.generated.resources.user
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding

data class CaldavAccountState(
    val url: String = "",
    val username: String = "",
    val password: String = "",
    val displayName: String = "",
    val serverType: Int = SERVER_UNKNOWN,
    val urlError: String? = null,
    val usernameError: String? = null,
    val passwordError: String? = null,
    val isLoading: Boolean = false,
    val snackbar: String? = null,
    val account: CaldavAccount? = null,
    val loaded: Boolean = false,
    val metadataVisible: Boolean = false,
    val metadataChecked: Boolean = false,
    val metadataInteractable: Boolean = true,
    val metadataProbing: Boolean = false,
    val metadataSubtitle: String? = null,
    val metadataSwitchFrom: String? = null,
) {
    val hasChanges: Boolean
        get() = if (account == null) {
            url.isNotBlank() || username.isNotBlank() || password.isNotBlank() ||
                    serverType != SERVER_UNKNOWN
        } else {
            url.trim() != (account.url ?: "") ||
                    username.trim() != (account.username ?: "") ||
                    password.isNotEmpty() ||
                    displayName.trim() != (account.name ?: "") ||
                    serverType != account.serverType
        }
}

@Composable
fun CaldavAccountScreen(
    state: CaldavAccountState,
    isNewAccount: Boolean,
    accountName: String,
    showDiscardDialog: Boolean,
    onUrlChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onNameChange: (String) -> Unit,
    onServerTypeChange: (Int) -> Unit,
    onMetadataToggle: (Boolean) -> Unit,
    onConfirmMetadataSwitch: () -> Unit,
    onCancelMetadataSwitch: () -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onNavigateBack: () -> Unit,
    onDiscardDialogChange: (Boolean) -> Unit,
    onDismissSnackbar: () -> Unit,
) {
    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    PlatformBackHandler(enabled = state.hasChanges) {
        onDiscardDialogChange(true)
    }

    LaunchedEffect(state.snackbar) {
        val message = state.snackbar ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        onDismissSnackbar()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
        ) {
            if (state.isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Spacer(modifier = Modifier.height(SettingsContentPadding))

            if (!isNewAccount) {
                state.account?.error?.takeIf { it.isNotBlank() }?.let { error ->
                    AccountErrorBanner(
                        error = error,
                        modifier = Modifier.padding(horizontal = SettingsContentPadding),
                    )
                    Spacer(modifier = Modifier.height(SettingsContentPadding))
                }
            }

            Column(
                modifier = Modifier.padding(horizontal = SettingsContentPadding),
                verticalArrangement = Arrangement.spacedBy(SettingsCardGap),
            ) {
                TextInputCard(
                    value = state.url,
                    onValueChange = onUrlChange,
                    label = stringResource(Res.string.url),
                    placeholder = "https://example.com/dav",
                    error = state.urlError,
                    position = CardPosition.First,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        capitalization = KeyboardCapitalization.None,
                    ),
                )
                TextInputCard(
                    value = state.username,
                    onValueChange = onUsernameChange,
                    label = stringResource(Res.string.user),
                    error = state.usernameError,
                    position = CardPosition.Middle,
                    contentType = ContentType.Username,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                    ),
                )
                TextInputCard(
                    value = state.password,
                    onValueChange = onPasswordChange,
                    label = stringResource(Res.string.password),
                    placeholder = if (!isNewAccount) "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022" else null,
                    error = state.passwordError,
                    position = CardPosition.Last,
                    contentType = ContentType.Password,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        capitalization = KeyboardCapitalization.None,
                    ),
                    visualTransformation = PasswordVisualTransformation(),
                )
            }

            Spacer(modifier = Modifier.height(SettingsContentPadding))

            if (!isNewAccount) {
                Column(
                    modifier = Modifier.padding(horizontal = SettingsContentPadding),
                ) {
                    TextInputCard(
                        value = state.displayName,
                        onValueChange = onNameChange,
                        label = stringResource(Res.string.display_name),
                        placeholder = state.username.trim().ifEmpty { null },
                    )
                }

                Spacer(modifier = Modifier.height(SettingsContentPadding))
            }

            Column(
                modifier = Modifier.padding(horizontal = SettingsContentPadding),
            ) {
                ServerTypeSelector(
                    selected = state.serverType,
                    onSelected = onServerTypeChange,
                )
            }

            state.account?.takeIf { it.isCaldavAccount && !it.isTasksOrg }?.let {
                koinInject<AppPlatform>().DavPushPreference(it)
            }

            if (state.metadataVisible) {
                Spacer(modifier = Modifier.height(SettingsContentPadding))
                Column(
                    modifier = Modifier.padding(horizontal = SettingsContentPadding),
                ) {
                    SettingsItemCard {
                        SwitchPreferenceRow(
                            title = stringResource(Res.string.sync_metadata),
                            summary = state.metadataSubtitle,
                            checked = state.metadataChecked,
                            onCheckedChange = onMetadataToggle,
                            enabled = state.metadataInteractable && !state.metadataProbing,
                            indent = false,
                        )
                    }
                    if (state.metadataProbing) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            Spacer(modifier = Modifier.height(SettingsContentPadding))

            Column(
                modifier = Modifier.padding(horizontal = SettingsContentPadding),
            ) {
                SettingsItemCard {
                    PreferenceRow(
                        title = stringResource(
                            if (isNewAccount) Res.string.sign_in else Res.string.save
                        ),
                        icon = if (isNewAccount) TasksIcons.LOGIN else TasksIcons.SAVE,
                        enabled = state.hasChanges && !state.isLoading && !state.metadataProbing,
                        onClick = onSave,
                    )
                }
            }

            if (!isNewAccount) {
                Spacer(modifier = Modifier.height(SettingsContentPadding))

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
            }

            Spacer(modifier = Modifier.height(SettingsContentPadding))
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                .padding(SettingsContentPadding),
        )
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

    if (showDiscardDialog) {
        TasksAlertDialog(
            onDismissRequest = { onDiscardDialogChange(false) },
            title = {
                Text(
                    text = stringResource(Res.string.discard_changes),
                    style = MaterialTheme.typography.headlineSmall,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onDiscardDialogChange(false)
                    onNavigateBack()
                }) {
                    Text(text = stringResource(Res.string.discard))
                }
            },
            dismissButton = {
                TextButton(onClick = { onDiscardDialogChange(false) }) {
                    Text(text = stringResource(Res.string.cancel))
                }
            },
        )
    }

    if (state.metadataSwitchFrom != null) {
        TasksAlertDialog(
            onDismissRequest = onCancelMetadataSwitch,
            title = {
                Text(
                    text = stringResource(Res.string.sync_metadata),
                    style = MaterialTheme.typography.headlineSmall,
                )
            },
            text = {
                Text(text = stringResource(Res.string.metadata_move_message, state.metadataSwitchFrom))
            },
            confirmButton = {
                TextButton(onClick = onConfirmMetadataSwitch) {
                    Text(text = stringResource(Res.string.metadata_move))
                }
            },
            dismissButton = {
                TextButton(onClick = onCancelMetadataSwitch) {
                    Text(text = stringResource(Res.string.cancel))
                }
            },
        )
    }
}

val serverTypes = listOf(
    SERVER_MAILBOX_ORG to Res.string.caldav_server_mailbox_org,
    SERVER_NEXTCLOUD to Res.string.caldav_server_nextcloud,
    SERVER_OPEN_XCHANGE to Res.string.caldav_server_openxchange,
    SERVER_OWNCLOUD to Res.string.caldav_server_owncloud,
    SERVER_SABREDAV to Res.string.caldav_server_sabredav,
    SERVER_SYNOLOGY_CALENDAR to Res.string.caldav_server_synology_calendar,
    SERVER_OTHER to Res.string.caldav_server_other,
    SERVER_UNKNOWN to Res.string.caldav_server_unknown,
)

@Composable
internal fun ServerTypeSelector(
    selected: Int,
    onSelected: (Int) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val selectedLabel = serverTypes
        .firstOrNull { it.first == selected }
        ?.second
        ?: Res.string.caldav_server_unknown

    SettingsItemCard {
        Column(
            modifier = Modifier
                .clickable { expanded = !expanded }
                .padding(
                    horizontal = SettingsContentPadding,
                    vertical = SettingsRowPadding,
                ),
        ) {
            Text(
                text = stringResource(Res.string.caldav_server_type).uppercase(),
                style = MaterialTheme.typography.labelMedium.copy(
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.8.sp,
                ),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(selectedLabel),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                SymbolIcon(
                    name = TasksIcons.ARROW_DROP_DOWN,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                serverTypes.forEach { (value, labelRes) ->
                    DropdownMenuItem(
                        text = { Text(stringResource(labelRes)) },
                        onClick = {
                            expanded = false
                            onSelected(value)
                        },
                    )
                }
            }
        }
    }
}

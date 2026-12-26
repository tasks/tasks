package org.tasks.compose.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.tasks.compose.pickers.RadioRow
import org.tasks.filters.AccountListGroups
import org.tasks.filters.ListGroupStore
import org.tasks.themes.TasksIcons
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.cancel
import tasks.kmp.generated.resources.list_group
import tasks.kmp.generated.resources.list_group_move_down
import tasks.kmp.generated.resources.list_group_move_up
import tasks.kmp.generated.resources.list_group_name
import tasks.kmp.generated.resources.list_group_new
import tasks.kmp.generated.resources.list_group_place
import tasks.kmp.generated.resources.list_group_this_device
import tasks.kmp.generated.resources.none
import tasks.kmp.generated.resources.ok

/**
 * The drawer group of one list. Takes effect at once, without Save: groups are kept in the app
 * preferences (for EteSync accounts also synced, see [org.tasks.filters.DrawerLayoutSync]).
 */
@Composable
fun ListGroupCard(
    store: ListGroupStore,
    accountUuid: String,
    calendarUuid: String,
) {
    val groups by remember(accountUuid) { store.flow(accountUuid) }
        .collectAsState(initial = AccountListGroups())
    val scope = rememberCoroutineScope()
    var showPicker by rememberSaveable { mutableStateOf(false) }
    var showNew by rememberSaveable { mutableStateOf(false) }
    val current = groups.groupOf(calendarUuid)

    Column(modifier = Modifier.padding(horizontal = SettingsContentPadding)) {
        SettingsItemCard {
            PreferenceRow(
                title = stringResource(Res.string.list_group),
                icon = TasksIcons.FOLDER,
                summary = current?.name ?: stringResource(Res.string.none),
                onClick = { showPicker = true },
            )
            // Without a group the list is a block of its own among the account's groups; with no
            // groups at all the usual drawer order applies and there is nothing to move here.
            if (current == null && groups.groups.isNotEmpty()) {
                val (canMoveUp, canMoveDown) = groups.canMoveList(calendarUuid)
                Text(
                    text = stringResource(Res.string.list_group_place),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = SettingsContentPadding, end = SettingsContentPadding, top = 4.dp),
                )
                Row(modifier = Modifier.padding(horizontal = 8.dp)) {
                    TextButton(
                        enabled = canMoveUp,
                        onClick = { scope.launch { store.moveList(accountUuid, calendarUuid, -1) } },
                    ) { Text(stringResource(Res.string.list_group_move_up)) }
                    TextButton(
                        enabled = canMoveDown,
                        onClick = { scope.launch { store.moveList(accountUuid, calendarUuid, 1) } },
                    ) { Text(stringResource(Res.string.list_group_move_down)) }
                }
            }
        }
    }

    if (showPicker) {
        AlertDialog(
            onDismissRequest = { showPicker = false },
            title = { Text(stringResource(Res.string.list_group)) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    RadioRow(
                        selected = current == null,
                        onClick = {
                            scope.launch { store.setGroup(accountUuid, calendarUuid, null) }
                            showPicker = false
                        },
                    ) { Text(stringResource(Res.string.none)) }
                    groups.groups.forEach { group ->
                        RadioRow(
                            selected = current?.id == group.id,
                            onClick = {
                                scope.launch { store.setGroup(accountUuid, calendarUuid, group.id) }
                                showPicker = false
                            },
                        ) { Text(group.name) }
                    }
                    RadioRow(
                        selected = false,
                        onClick = {
                            showPicker = false
                            showNew = true
                        },
                    ) { Text(stringResource(Res.string.list_group_new)) }
                    Text(
                        text = stringResource(Res.string.list_group_this_device),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = SettingsContentPadding),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showPicker = false }) {
                    Text(stringResource(Res.string.cancel))
                }
            },
        )
    }

    if (showNew) {
        var name by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNew = false },
            title = { Text(stringResource(Res.string.list_group_new)) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(Res.string.list_group_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        scope.launch { store.createGroup(accountUuid, name, calendarUuid) }
                        showNew = false
                    },
                ) { Text(stringResource(Res.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showNew = false }) {
                    Text(stringResource(Res.string.cancel))
                }
            },
        )
    }
}

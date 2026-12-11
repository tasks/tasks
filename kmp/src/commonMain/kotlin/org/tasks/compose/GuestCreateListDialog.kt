package org.tasks.compose

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.stringResource
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.guest_create_list_message
import tasks.kmp.generated.resources.local_lists
import tasks.kmp.generated.resources.upgrade

@Composable
fun GuestCreateListDialog(
    onUpgrade: () -> Unit,
    onLocalLists: () -> Unit,
    onDismiss: () -> Unit,
) {
    TasksAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.upgrade)) },
        text = { Text(stringResource(Res.string.guest_create_list_message)) },
        dismissButton = {
            TextButton(onClick = onLocalLists) { Text(stringResource(Res.string.local_lists)) }
        },
        confirmButton = {
            TextButton(onClick = onUpgrade) { Text(stringResource(Res.string.upgrade)) }
        },
    )
}

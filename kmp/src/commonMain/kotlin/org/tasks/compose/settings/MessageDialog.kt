package org.tasks.compose.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.stringResource
import org.tasks.compose.TasksAlertDialog
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.ok

@Composable
fun MessageDialog(message: String, onDismiss: () -> Unit) {
    TasksAlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(text = message, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.ok))
            }
        },
    )
}

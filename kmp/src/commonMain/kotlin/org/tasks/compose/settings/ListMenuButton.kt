package org.tasks.compose.settings

import org.tasks.themes.TasksIcons
import org.tasks.compose.components.SymbolIcon
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import org.jetbrains.compose.resources.stringResource
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.list_settings
import tasks.kmp.generated.resources.more_options
import tasks.kmp.generated.resources.tag_settings

@Composable
fun ListMenuButton(
    showListSettings: Boolean,
    showTagSettings: Boolean,
    onListSettingsClick: () -> Unit,
    onTagSettingsClick: () -> Unit,
) {
    if (!showListSettings && !showTagSettings) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            SymbolIcon(
                name = TasksIcons.MORE_VERT,
                contentDescription = stringResource(Res.string.more_options),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            if (showListSettings) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.list_settings)) },
                    onClick = {
                        expanded = false
                        onListSettingsClick()
                    },
                )
            }
            if (showTagSettings) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.tag_settings)) },
                    onClick = {
                        expanded = false
                        onTagSettingsClick()
                    },
                )
            }
        }
    }
}

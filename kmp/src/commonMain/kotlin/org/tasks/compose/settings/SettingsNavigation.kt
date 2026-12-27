package org.tasks.compose.settings

import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.material3.adaptive.navigation.BackNavigationBehavior
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import org.tasks.compose.PlatformBackHandler

class SettingsBackStack(
    val entries: SnapshotStateList<SettingsPane> = mutableStateListOf(SettingsHome),
) {
    val openPane: SettingsPane?
        get() = entries.last().takeIf { it != SettingsHome }

    val canGoBack: Boolean
        get() = entries.size > 1

    fun open(pane: SettingsPane) {
        Snapshot.withMutableSnapshot {
            if (entries.last() == pane) return@withMutableSnapshot
            while (entries.size > 1) entries.removeAt(entries.lastIndex)
            entries.add(pane)
        }
    }

    fun push(pane: SettingsPane) {
        if (pane !in entries) entries.add(pane)
    }

    fun back() {
        if (canGoBack) entries.removeAt(entries.lastIndex)
    }

    companion object {
        val Saver = listSaver<SettingsBackStack, SettingsPane>(
            save = { it.entries.toList() },
            restore = { SettingsBackStack(it.toMutableStateList()) },
        )
    }
}

@Composable
fun rememberSettingsBackStack(): SettingsBackStack =
    rememberSaveable(saver = SettingsBackStack.Saver) { SettingsBackStack() }

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun SettingsNavDisplay(
    backStack: SettingsBackStack,
    directive: PaneScaffoldDirective,
    onExit: () -> Unit,
    placeholder: @Composable () -> Unit,
    list: @Composable () -> Unit,
    detail: @Composable (SettingsPane) -> Unit,
    modifier: Modifier = Modifier,
) {
    PlatformBackHandler(enabled = backStack.canGoBack) { backStack.back() }
    NavDisplay(
        backStack = backStack.entries,
        modifier = modifier.fillMaxSize(),
        onBack = { if (backStack.canGoBack) backStack.back() else onExit() },
        sceneStrategies = listOf(
            rememberListDetailSceneStrategy(
                backNavigationBehavior = BackNavigationBehavior.PopLatest,
                directive = directive,
            ),
        ),
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = { pane ->
            if (pane == SettingsHome) {
                NavEntry(
                    key = pane,
                    metadata = ListDetailSceneStrategy.listPane(detailPlaceholder = { placeholder() }),
                ) { list() }
            } else {
                NavEntry(key = pane, metadata = ListDetailSceneStrategy.detailPane()) { detail(pane) }
            }
        },
    )
}

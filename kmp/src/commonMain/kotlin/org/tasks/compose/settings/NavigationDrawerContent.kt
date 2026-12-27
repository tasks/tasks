package org.tasks.compose.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch
import org.tasks.preferences.TasksPreferences
import org.tasks.viewmodel.NavigationDrawerViewModel

@Composable
fun NavigationDrawerContent(
    viewModel: NavigationDrawerViewModel,
    onCustomizeDrawer: (() -> Unit)? = null,
    /** Given: the switch to sync list groups with EteSync is shown. */
    preferences: TasksPreferences? = null,
) {
    val scope = rememberCoroutineScope()
    val syncListGroups = preferences?.let {
        remember(it) { it.flow(TasksPreferences.syncListGroups, true) }.collectAsState(initial = null).value
    }
    if (!viewModel.loaded) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }
        return
    }
    val settings = viewModel.settings
    NavigationDrawerScreen(
        filtersEnabled = settings.filtersEnabled,
        showToday = settings.todayFilter,
        showRecentlyModified = settings.recentlyModifiedFilter,
        tagsEnabled = settings.tagsEnabled,
        hideUnusedTags = settings.hideUnusedTags,
        placesEnabled = settings.placesEnabled,
        hideUnusedPlaces = settings.hideUnusedPlaces,
        onCustomizeDrawer = onCustomizeDrawer,
        onFiltersEnabled = { viewModel.updateFiltersEnabled(it) },
        onShowToday = { viewModel.updateShowToday(it) },
        onShowRecentlyModified = { viewModel.updateShowRecentlyModified(it) },
        onTagsEnabled = { viewModel.updateTagsEnabled(it) },
        onHideUnusedTags = { viewModel.updateHideUnusedTags(it) },
        onPlacesEnabled = { viewModel.updatePlacesEnabled(it) },
        onHideUnusedPlaces = { viewModel.updateHideUnusedPlaces(it) },
        syncListGroups = syncListGroups,
        onSyncListGroups = { enabled ->
            preferences?.let { scope.launch { it.set(TasksPreferences.syncListGroups, enabled) } }
        },
    )
}

package org.tasks.compose.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.customize_drawer
import tasks.kmp.generated.resources.customize_drawer_summary
import tasks.kmp.generated.resources.drawer_filters
import tasks.kmp.generated.resources.drawer_list_groups
import tasks.kmp.generated.resources.drawer_places
import tasks.kmp.generated.resources.drawer_tags
import tasks.kmp.generated.resources.enabled
import tasks.kmp.generated.resources.filter_recently_modified
import tasks.kmp.generated.resources.hide_unused_places
import tasks.kmp.generated.resources.hide_unused_tags
import tasks.kmp.generated.resources.sync_list_groups
import tasks.kmp.generated.resources.sync_list_groups_summary
import tasks.kmp.generated.resources.today
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding

@Composable
fun NavigationDrawerScreen(
    filtersEnabled: Boolean,
    showToday: Boolean,
    showRecentlyModified: Boolean,
    tagsEnabled: Boolean,
    hideUnusedTags: Boolean,
    placesEnabled: Boolean,
    hideUnusedPlaces: Boolean,
    onCustomizeDrawer: (() -> Unit)? = null,
    onFiltersEnabled: (Boolean) -> Unit,
    onShowToday: (Boolean) -> Unit,
    onShowRecentlyModified: (Boolean) -> Unit,
    onTagsEnabled: (Boolean) -> Unit,
    onHideUnusedTags: (Boolean) -> Unit,
    onPlacesEnabled: (Boolean) -> Unit,
    onHideUnusedPlaces: (Boolean) -> Unit,
    /** Null: not shown. */
    syncListGroups: Boolean? = null,
    onSyncListGroups: (Boolean) -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
    ) {
        Spacer(modifier = Modifier.height(SettingsContentPadding))

        if (onCustomizeDrawer != null) {
            // Customize drawer
            SettingsItemCard(modifier = Modifier.padding(horizontal = SettingsContentPadding)) {
                PreferenceRow(
                    title = stringResource(Res.string.customize_drawer),
                    summary = stringResource(Res.string.customize_drawer_summary),
                    showChevron = true,
                    onClick = onCustomizeDrawer,
                )
            }
        }

        // Filters section
        SectionHeader(
            stringResource(Res.string.drawer_filters),
            modifier = Modifier.padding(horizontal = SettingsContentPadding),
        )
        Column(
            modifier = Modifier.padding(horizontal = SettingsContentPadding),
            verticalArrangement = Arrangement.spacedBy(SettingsCardGap),
        ) {
            SettingsItemCard(position = CardPosition.First) {
                SwitchPreferenceRow(
                    title = stringResource(Res.string.enabled),
                    checked = filtersEnabled,
                    onCheckedChange = onFiltersEnabled,
                )
            }
            SettingsItemCard(position = CardPosition.Middle) {
                SwitchPreferenceRow(
                    title = stringResource(Res.string.today),
                    checked = showToday,
                    enabled = filtersEnabled,
                    onCheckedChange = onShowToday,
                )
            }
            SettingsItemCard(position = CardPosition.Last) {
                SwitchPreferenceRow(
                    title = stringResource(Res.string.filter_recently_modified),
                    checked = showRecentlyModified,
                    enabled = filtersEnabled,
                    onCheckedChange = onShowRecentlyModified,
                )
            }
        }

        // Tags section
        SectionHeader(
            stringResource(Res.string.drawer_tags),
            modifier = Modifier.padding(horizontal = SettingsContentPadding),
        )
        Column(
            modifier = Modifier.padding(horizontal = SettingsContentPadding),
            verticalArrangement = Arrangement.spacedBy(SettingsCardGap),
        ) {
            SettingsItemCard(position = CardPosition.First) {
                SwitchPreferenceRow(
                    title = stringResource(Res.string.enabled),
                    checked = tagsEnabled,
                    onCheckedChange = onTagsEnabled,
                )
            }
            SettingsItemCard(position = CardPosition.Last) {
                SwitchPreferenceRow(
                    title = stringResource(Res.string.hide_unused_tags),
                    checked = hideUnusedTags,
                    enabled = tagsEnabled,
                    onCheckedChange = onHideUnusedTags,
                )
            }
        }

        // Places section
        SectionHeader(
            stringResource(Res.string.drawer_places),
            modifier = Modifier.padding(horizontal = SettingsContentPadding),
        )
        Column(
            modifier = Modifier.padding(horizontal = SettingsContentPadding),
            verticalArrangement = Arrangement.spacedBy(SettingsCardGap),
        ) {
            SettingsItemCard(position = CardPosition.First) {
                SwitchPreferenceRow(
                    title = stringResource(Res.string.enabled),
                    checked = placesEnabled,
                    onCheckedChange = onPlacesEnabled,
                )
            }
            SettingsItemCard(position = CardPosition.Last) {
                SwitchPreferenceRow(
                    title = stringResource(Res.string.hide_unused_places),
                    checked = hideUnusedPlaces,
                    enabled = placesEnabled,
                    onCheckedChange = onHideUnusedPlaces,
                )
            }
        }

        if (syncListGroups != null) {
            SectionHeader(
                stringResource(Res.string.drawer_list_groups),
                modifier = Modifier.padding(horizontal = SettingsContentPadding),
            )
            SettingsItemCard(modifier = Modifier.padding(horizontal = SettingsContentPadding)) {
                SwitchPreferenceRow(
                    title = stringResource(Res.string.sync_list_groups),
                    summary = stringResource(Res.string.sync_list_groups_summary),
                    checked = syncListGroups,
                    onCheckedChange = onSyncListGroups,
                )
            }
        }

        Spacer(modifier = Modifier.height(SettingsContentPadding))
        Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

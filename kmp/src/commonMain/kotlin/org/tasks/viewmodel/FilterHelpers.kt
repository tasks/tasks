package org.tasks.viewmodel

import androidx.datastore.preferences.core.booleanPreferencesKey
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import org.tasks.billing.PurchaseState
import org.tasks.compose.drawer.DrawerItem
import org.tasks.data.NO_COUNT
import org.tasks.data.count
import org.tasks.data.dao.CaldavDao
import org.tasks.data.dao.TaskDao
import org.tasks.filters.CaldavFilter
import org.tasks.filters.Filter
import org.tasks.filters.NavigationDrawerSubheader
import org.tasks.filters.getIcon
import org.tasks.kmp.org.tasks.themes.ColorProvider
import org.tasks.preferences.TasksPreferences

suspend fun toggleCollapsed(
    subheader: NavigationDrawerSubheader,
    caldavDao: CaldavDao,
    tasksPreferences: TasksPreferences,
) {
    val collapsed = !subheader.isCollapsed
    when (subheader.subheaderType) {
        NavigationDrawerSubheader.SubheaderType.PREFERENCE ->
            tasksPreferences.set(booleanPreferencesKey(subheader.id), collapsed)
        NavigationDrawerSubheader.SubheaderType.CALDAV,
        NavigationDrawerSubheader.SubheaderType.TASKS ->
            caldavDao.setCollapsed(subheader.id, collapsed)
    }
}

fun Filter.resolveIcon(purchaseState: PurchaseState): String? =
    getIcon(purchaseState)

fun resolveColor(tint: Int, isDark: Boolean, purchaseState: PurchaseState): Int? {
    if (tint == 0) return null
    if (!ColorProvider.isFreeColor(tint) && !purchaseState.purchasedThemes()) return null
    return ColorProvider.getColor(tint, isDark, adjust = true)
}

internal suspend fun Filter.toDrawerItem(
    purchaseState: PurchaseState,
    taskDao: TaskDao,
    selectedFilter: Filter? = null,
) = DrawerItem.Filter(
    title = title,
    icon = resolveIcon(purchaseState),
    color = if (purchaseState.purchasedThemes() || ColorProvider.isFreeColor(tint)) tint else 0,
    adjustColor = tint != 0,
    count = drawerCount(taskDao),
    selected = selectedFilter?.let { areItemsTheSame(it) } ?: false,
    shareCount = if (this is CaldavFilter) principals else 0,
    filter = this,
)

internal suspend fun Filter.drawerCount(taskDao: TaskDao): Int =
    count.takeIf { it != NO_COUNT } ?: try {
        taskDao.count(this)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Logger.e(e, tag = "FilterHelpers") { "Failed to count tasks" }
        0
    }

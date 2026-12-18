package org.tasks.board

import org.tasks.analytics.Analytics
import org.tasks.analytics.AnalyticsEvents
import org.tasks.data.entity.CaldavAccount
import org.tasks.filters.CaldavFilter
import org.tasks.filters.CustomFilter
import org.tasks.filters.Filter
import org.tasks.filters.PlaceFilter
import org.tasks.filters.TagFilter

fun Analytics.boardOpened(filter: Filter, source: String, xr: Boolean) =
    logEvent(
        AnalyticsEvents.BOARD_OPEN,
        AnalyticsEvents.PARAM_SOURCE to source,
        AnalyticsEvents.PARAM_TYPE to filter.boardType(),
        AnalyticsEvents.PARAM_XR to xr,
    )

fun Analytics.boardFullSpace(enter: Boolean) =
    logEvent(
        AnalyticsEvents.BOARD_FULL_SPACE,
        AnalyticsEvents.PARAM_STATE to if (enter) AnalyticsEvents.STATE_ENTER else AnalyticsEvents.STATE_EXIT,
    )

internal fun Filter.boardType(): String = when (this) {
    is CaldavFilter -> when {
        account.isTasksOrg -> "tasks_org"
        else -> when (account.accountType) {
            CaldavAccount.TYPE_CALDAV -> "caldav"
            CaldavAccount.TYPE_LOCAL -> "local"
            CaldavAccount.TYPE_OPENTASKS -> "opentasks"
            CaldavAccount.TYPE_ETEBASE -> "etebase"
            CaldavAccount.TYPE_MICROSOFT -> "microsoft"
            CaldavAccount.TYPE_GOOGLE_TASKS -> "google_tasks"
            else -> "unknown"
        }
    }
    is TagFilter -> "tag"
    is CustomFilter -> "custom"
    is PlaceFilter -> "place"
    else -> "builtin"
}

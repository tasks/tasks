package org.tasks.filters

import org.tasks.preferences.QueryPreferences

/** Manual (or astrid) order: the list shows no group headers. */
fun Filter.usesManualOrder(preferences: QueryPreferences): Boolean =
    (supportsManualSort() && preferences.isManualSort) ||
        (this is AstridOrderingFilter && preferences.isAstridSort)

fun Filter.showsSortGroups(preferences: QueryPreferences): Boolean =
    !disableHeaders() && !usesManualOrder(preferences)

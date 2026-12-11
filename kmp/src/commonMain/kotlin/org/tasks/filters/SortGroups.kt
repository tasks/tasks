package org.tasks.filters

import org.tasks.preferences.QueryPreferences

fun Filter.showsSortGroups(preferences: QueryPreferences): Boolean =
    !disableHeaders() &&
        !(supportsManualSort() && preferences.isManualSort) &&
        !(this is AstridOrderingFilter && preferences.isAstridSort)

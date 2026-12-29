package org.tasks.preferences

import androidx.datastore.preferences.core.booleanPreferencesKey
import com.todoroo.astrid.core.SortHelper
import kotlinx.coroutines.runBlocking

class SearchPreferences(
    globalPreferences: QueryPreferences,
    private val tasksPreferences: TasksPreferences,
) : QueryPreferences by FilterPreferences(
    globalPreferences = object : QueryPreferences by globalPreferences {
        override var sortMode: Int
            get() = SortHelper.SORT_BEST_MATCH
            set(_) {}
    },
    tasksPreferences = tasksPreferences,
    filterKey = KEY,
) {
    override var groupMode: Int
        get() = SortHelper.GROUP_NONE
        set(_) {}

    override var isManualSort: Boolean
        get() = false
        set(_) {}

    override var isAstridSort: Boolean
        get() = false
        set(_) {}

    override var subtaskMode: Int
        get() = SortHelper.SORT_MANUAL
        set(_) {}

    override var subtaskAscending: Boolean
        get() = true
        set(_) {}

    override var showCompletedSubtasks: Boolean
        get() = true
        set(_) {}

    override var completedMode: Int
        get() = SortHelper.SORT_COMPLETED
        set(_) {}

    override var completedAscending: Boolean
        get() = false
        set(_) {}

    override var completedTasksAtBottom: Boolean
        get() = if (bestMatch) {
            getBoolean(KEY_COMPLETED_AT_BOTTOM_BEST_MATCH, default = false)
        } else {
            getBoolean(KEY_COMPLETED_AT_BOTTOM, default = true)
        }
        set(value) = setBoolean(if (bestMatch) KEY_COMPLETED_AT_BOTTOM_BEST_MATCH else KEY_COMPLETED_AT_BOTTOM, value)

    private val bestMatch: Boolean
        get() = sortMode == SortHelper.SORT_BEST_MATCH

    override var showHidden: Boolean
        get() = getBoolean(KEY_SHOW_HIDDEN, default = true)
        set(value) = setBoolean(KEY_SHOW_HIDDEN, value)

    override var showCompleted: Boolean
        get() = getBoolean(KEY_SHOW_COMPLETED, default = true)
        set(value) = setBoolean(KEY_SHOW_COMPLETED, value)

    private fun getBoolean(key: String, default: Boolean): Boolean =
        runBlocking { tasksPreferences.get(booleanPreferencesKey(key), default) }

    private fun setBoolean(key: String, value: Boolean) {
        runBlocking { tasksPreferences.set(booleanPreferencesKey(key), value) }
    }

    companion object {
        const val KEY = "search"
        private const val KEY_SHOW_HIDDEN = "search_show_hidden"
        private const val KEY_SHOW_COMPLETED = "search_show_completed"
        private const val KEY_COMPLETED_AT_BOTTOM = "search_completed_at_bottom"
        private const val KEY_COMPLETED_AT_BOTTOM_BEST_MATCH = "search_completed_at_bottom_best_match"
    }
}

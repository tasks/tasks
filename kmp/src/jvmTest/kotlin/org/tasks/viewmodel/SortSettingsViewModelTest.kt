package org.tasks.viewmodel

import com.todoroo.astrid.core.SortHelper
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.mock
import org.tasks.analytics.AnalyticsEvents
import org.tasks.analytics.Reporting
import org.tasks.preferences.DefaultQueryPreferences
import org.tasks.preferences.TasksPreferences

class SortSettingsViewModelTest {
    private val events = mutableListOf<Pair<String, Map<String, Any>>>()
    private val reporting = object : Reporting {
        override val tasksPreferences: TasksPreferences get() = throw UnsupportedOperationException()
        override val analyticsEnabled = true
        override fun logEvent(event: String, vararg params: Pair<String, Any>) {
            events.add(event to params.toMap())
        }
        override fun addTask(source: String) = Unit
        override fun completeTask(source: String) = Unit
        override fun setSku(sku: String?) = Unit
        override fun reportException(t: Throwable, fatal: Boolean) = Unit
    }

    private fun viewModel(source: String? = null) = SortSettingsViewModel(
        preferences = DefaultQueryPreferences(),
        reporting = reporting,
        refreshBroadcaster = mock(),
        source = source,
    )

    @Test
    fun sortChangesFromTheBoardIncludeTheSource() {
        viewModel(source = AnalyticsEvents.SOURCE_BOARD).setSortMode(SortHelper.SORT_DUE)

        assertEquals(
            listOf(
                AnalyticsEvents.SORT_CHANGE to mapOf<String, Any>(
                    AnalyticsEvents.PARAM_TYPE to "sort",
                    "value" to "due",
                    AnalyticsEvents.PARAM_SOURCE to AnalyticsEvents.SOURCE_BOARD,
                ),
            ),
            events,
        )
    }

    @Test
    fun sortChangesWithoutASourceOmitIt() {
        viewModel().setSortMode(SortHelper.SORT_DUE)

        assertEquals(
            listOf(
                AnalyticsEvents.SORT_CHANGE to mapOf<String, Any>(
                    AnalyticsEvents.PARAM_TYPE to "sort",
                    "value" to "due",
                ),
            ),
            events,
        )
    }
}

package com.todoroo.astrid.activity

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.todoroo.astrid.activity.MainActivity.Companion.LOAD_FILTER
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner
import org.tasks.MainDispatcherRule
import org.tasks.R
import org.tasks.data.dao.CaldavDao
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar
import org.tasks.filters.CaldavFilter
import org.tasks.filters.FilterPreferenceCodec
import org.tasks.preferences.DefaultFilterProvider
import org.tasks.preferences.Preferences
import org.tasks.preferences.TasksPreferences

@RunWith(RobolectricTestRunner::class)
class MainActivityViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val account = CaldavAccount(uuid = "account")
    private val lastViewed = CaldavCalendar(id = 1, account = "account", uuid = "last-viewed", name = "Last viewed")
    private val groceries = CaldavCalendar(id = 2, account = "account", uuid = "groceries", name = "Groceries")

    private val caldavDao = mock<CaldavDao> {
        onBlocking { getAccountByUuid("account") } doReturn account
        onBlocking { getCalendarByUuid("last-viewed") } doReturn lastViewed
        onBlocking { getCalendarByUuid("groceries") } doReturn groceries
        on { watchAccountExists() } doReturn flowOf(true)
    }
    private val preferences = mock<Preferences> {
        on { getBoolean(R.string.p_open_last_viewed_list, true) } doReturn true
        on { getStringValue(R.string.p_last_viewed_list) } doReturn list("last-viewed")
    }
    private val tasksPreferences = mock<TasksPreferences> {
        on { flow(any<androidx.datastore.preferences.core.Preferences.Key<Boolean>>(), any()) } doReturn flowOf(false)
    }

    @Test
    fun shortcutOpensItsList() {
        assertEquals(CaldavFilter(groceries, account), openShortcut("groceries"))
    }

    @Test
    fun shortcutToDeletedListOpensTheStartupFilter() {
        assertEquals(CaldavFilter(lastViewed, account), openShortcut("deleted"))
    }

    private fun openShortcut(uuid: String) = MainActivityViewModel(
        savedStateHandle = SavedStateHandle(mapOf(LOAD_FILTER to list(uuid))),
        defaultFilterProvider = DefaultFilterProvider(
            preferences,
            caldavDao,
            FilterPreferenceCodec(mock(), mock(), caldavDao, mock()),
        ),
        applicationContext = ApplicationProvider.getApplicationContext(),
        caldavDao = caldavDao,
        accountDataRepository = mock(),
        firebase = mock(),
        tasksPreferences = tasksPreferences,
        drawerViewModel = mock(),
        newListAccounts = mock(),
    ).state.value.filter

    private fun list(uuid: String) = "${FilterPreferenceCodec.TYPE_CALDAV}:$uuid"
}

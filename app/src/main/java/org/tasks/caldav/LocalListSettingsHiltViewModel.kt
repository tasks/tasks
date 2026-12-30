package org.tasks.caldav

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.tasks.R
import org.tasks.analytics.Reporting
import org.tasks.billing.PurchaseState
import org.tasks.caldav.BaseCaldavCalendarSettingsActivity.Companion.EXTRA_CALDAV_ACCOUNT
import org.tasks.caldav.BaseCaldavCalendarSettingsActivity.Companion.EXTRA_CALDAV_CALENDAR
import org.tasks.data.dao.CaldavDao
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar
import org.tasks.preferences.Preferences
import org.tasks.preferences.TasksPreferences
import org.tasks.service.TaskDeleter
import org.tasks.viewmodel.LocalListSettingsViewModel
import javax.inject.Inject

@HiltViewModel
class LocalListSettingsHiltViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val preferences: Preferences,
    caldavDao: CaldavDao,
    taskDeleter: TaskDeleter,
    reporting: Reporting,
    purchaseState: PurchaseState,
    @ApplicationContext context: Context,
) : LocalListSettingsViewModel(
    caldavDao = caldavDao,
    taskDeleter = taskDeleter,
    reporting = reporting,
    appPreferences = preferences,
    purchaseState = purchaseState,
    isDark = context.resources.getBoolean(R.bool.is_dark),
    account = savedStateHandle.get<CaldavAccount>(EXTRA_CALDAV_ACCOUNT)!!,
    calendar = savedStateHandle[EXTRA_CALDAV_CALENDAR]
        ?: CaldavCalendar(uuid = org.tasks.data.UUIDHelper.newUUID()),
    hasColorWheel = true,
    savedStateHandle = savedStateHandle,
)

package org.tasks.preferences.fragments

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import org.tasks.R
import org.tasks.analytics.Reporting
import org.tasks.billing.PurchaseState
import org.tasks.caldav.BaseCaldavCalendarSettingsActivity
import org.tasks.caldav.CaldavClientProvider
import org.tasks.data.dao.CaldavDao
import org.tasks.data.dao.PrincipalDao
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar
import org.tasks.service.TaskDeleter
import org.tasks.sync.SyncAdapters
import org.tasks.viewmodel.CaldavCalendarSettingsViewModel
import javax.inject.Inject

@HiltViewModel
class CaldavCalendarSettingsHiltViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    caldavDao: CaldavDao,
    caldavClientProvider: CaldavClientProvider,
    principalDao: PrincipalDao,
    taskDeleter: TaskDeleter,
    syncAdapters: SyncAdapters,
    reporting: Reporting,
    purchaseState: PurchaseState,
    @ApplicationContext context: Context,
) : CaldavCalendarSettingsViewModel(
    caldavDao = caldavDao,
    caldavClientProvider = caldavClientProvider,
    principalDao = principalDao,
    taskDeleter = taskDeleter,
    syncAdapters = syncAdapters,
    reporting = reporting,
    purchaseState = purchaseState,
    isDark = context.resources.getBoolean(R.bool.is_dark),
    account = savedStateHandle.get<CaldavAccount>(BaseCaldavCalendarSettingsActivity.EXTRA_CALDAV_ACCOUNT)!!,
    calendar = savedStateHandle[BaseCaldavCalendarSettingsActivity.EXTRA_CALDAV_CALENDAR]
        ?: CaldavCalendar(uuid = org.tasks.data.UUIDHelper.newUUID()),
    hasColorWheel = true,
    savedStateHandle = savedStateHandle,
)

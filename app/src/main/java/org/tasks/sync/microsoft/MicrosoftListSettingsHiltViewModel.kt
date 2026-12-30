package org.tasks.sync.microsoft

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import org.tasks.R
import org.tasks.analytics.Reporting
import org.tasks.billing.PurchaseState
import org.tasks.caldav.BaseCaldavCalendarSettingsActivity.Companion.EXTRA_CALDAV_ACCOUNT
import org.tasks.caldav.BaseCaldavCalendarSettingsActivity.Companion.EXTRA_CALDAV_CALENDAR
import org.tasks.data.dao.CaldavDao
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar
import org.tasks.service.TaskDeleter
import org.tasks.viewmodel.MicrosoftListSettingsViewModel
import javax.inject.Inject

@HiltViewModel
class MicrosoftListSettingsHiltViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    caldavDao: CaldavDao,
    taskDeleter: TaskDeleter,
    reporting: Reporting,
    purchaseState: PurchaseState,
    clientProvider: MicrosoftClientProvider,
    @ApplicationContext context: Context,
) : MicrosoftListSettingsViewModel(
    caldavDao = caldavDao,
    taskDeleter = taskDeleter,
    reporting = reporting,
    clientProvider = clientProvider,
    purchaseState = purchaseState,
    isDark = context.resources.getBoolean(R.bool.is_dark),
    account = savedStateHandle.get<CaldavAccount>(EXTRA_CALDAV_ACCOUNT)!!,
    calendar = savedStateHandle[EXTRA_CALDAV_CALENDAR]
        ?: CaldavCalendar(uuid = org.tasks.data.UUIDHelper.newUUID()),
    hasColorWheel = true,
    savedStateHandle = savedStateHandle,
)

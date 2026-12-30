package org.tasks.viewmodel

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.tasks.billing.PurchaseState
import org.tasks.compose.settings.ListSettingsState
import org.tasks.compose.settings.buildPickerColors
import org.tasks.data.PrincipalWithAccess
import org.tasks.data.dao.CaldavDao
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar
import org.tasks.themes.TasksIcons

class ListSettingsStateManager(
    isDark: Boolean,
    private val purchaseState: PurchaseState,
    account: CaldavAccount,
    calendar: CaldavCalendar,
    hasColorWheel: Boolean = false,
    savedState: SavedStateHandle? = null,
) : ListSettingsCallbacks {

    private val pickerColors = buildPickerColors(isDark)
    private val unsaved = UnsavedAppearance(
        handle = savedState,
        originalName = calendar.name ?: "",
        originalColor = calendar.color,
        originalIcon = calendar.icon ?: TasksIcons.LIST,
    )

    private val _state = MutableStateFlow(
        ListSettingsState(
            name = unsaved.name,
            color = unsaved.color,
            icon = unsaved.icon,
            calendar = calendar,
            account = account,
            pickerColors = pickerColors,
            hasPro = purchaseState.purchasedThemes(),
            hasColorWheel = hasColorWheel,
        )
    )
    override val state: StateFlow<ListSettingsState> = _state

    fun update(transform: (ListSettingsState) -> ListSettingsState) {
        _state.update(transform)
        val current = _state.value
        unsaved.save(current.name, current.color, current.icon)
    }

    override fun setName(value: String) {
        update { it.copy(name = value, nameError = null) }
    }

    override fun setColor(value: Int) {
        update { it.copy(color = value) }
    }

    override fun setIcon(value: String) {
        update { it.copy(icon = value) }
    }

    override fun refreshPro() {
        update { it.copy(hasPro = purchaseState.purchasedThemes()) }
    }

    override fun openColorPicker() {
        update { it.copy(showColorPicker = true, hasPro = purchaseState.purchasedThemes()) }
    }

    override fun closeColorPicker() {
        update { it.copy(showColorPicker = false) }
    }

    override fun selectColor(color: Int) {
        update { it.copy(color = color, showColorPicker = false) }
    }

    override fun openIconPicker() {
        update { it.copy(showIconPicker = true, hasPro = purchaseState.purchasedThemes()) }
    }

    override fun closeIconPicker() {
        update { it.copy(showIconPicker = false) }
    }

    override fun selectIcon(name: String) {
        update { it.copy(icon = name, showIconPicker = false) }
    }

    override fun dismissSnackbar() {
        update { it.copy(snackbar = null) }
    }

    override fun showDiscardDialog() {
        update { it.copy(showDiscardDialog = true) }
    }

    override fun dismissDiscardDialog() {
        update { it.copy(showDiscardDialog = false) }
    }
}

fun ListSettingsStateManager.observeTaskCount(scope: CoroutineScope, caldavDao: CaldavDao) {
    val uuid = state.value.calendar?.uuid ?: return
    scope.launch {
        caldavDao.watchTaskCountForCalendar(uuid).collect { count ->
            update { it.copy(taskCount = count) }
        }
    }
}

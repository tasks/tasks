package org.tasks.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.tasks.analytics.AnalyticsEvents
import org.tasks.analytics.Reporting
import org.tasks.billing.PurchaseState
import org.tasks.broadcast.RefreshBroadcaster
import org.tasks.caldav.metadata.TagMetadataEditor
import org.tasks.compose.settings.PickerColor
import org.tasks.resources.getString
import org.tasks.sync.SyncAdapters
import org.tasks.sync.SyncSource
import org.tasks.compose.settings.buildPickerColors
import org.tasks.data.dao.TagDataDao
import org.tasks.data.entity.TagData
import org.tasks.themes.TasksIcons
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.name_cannot_be_empty
import tasks.kmp.generated.resources.tag_already_exists

open class TagSettingsViewModel(
    private val tagDataDao: TagDataDao,
    private val refreshBroadcaster: RefreshBroadcaster,
    private val reporting: Reporting,
    private val purchaseState: PurchaseState,
    private val tagMetadataSync: TagMetadataEditor,
    private val syncAdapters: SyncAdapters,
    isDark: Boolean,
    hasColorWheel: Boolean = false,
    tagData: TagData,
    savedStateHandle: SavedStateHandle? = null,
) : ViewModel() {

    data class ViewState(
        val tag: TagData = TagData(),
        val name: String = "",
        val color: Int = 0,
        val icon: String = TasksIcons.LABEL,
        val nameError: String? = null,
        val isLoading: Boolean = false,
        val showColorPicker: Boolean = false,
        val showIconPicker: Boolean = false,
        val pickerColors: List<PickerColor> = emptyList(),
        val hasPro: Boolean = false,
        val hasColorWheel: Boolean = false,
        val showDiscardDialog: Boolean = false,
    ) {
        val isNew: Boolean
            get() = tag.id == null

        val hasChanges: Boolean
            get() = if (isNew) {
                name.isNotBlank() || color != 0 || icon != TasksIcons.LABEL
            } else {
                name.trim() != tag.name ||
                        color != (tag.color ?: 0) ||
                        icon != (tag.icon ?: TasksIcons.LABEL)
            }
    }

    private val unsaved = UnsavedAppearance(
        handle = savedStateHandle,
        originalName = tagData.name ?: "",
        originalColor = tagData.color ?: 0,
        originalIcon = tagData.icon ?: TasksIcons.LABEL,
    )

    private val _viewState = MutableStateFlow(
        ViewState(
            tag = tagData,
            name = unsaved.name,
            color = unsaved.color,
            icon = unsaved.icon,
            pickerColors = buildPickerColors(isDark),
            hasPro = purchaseState.purchasedThemes(),
            hasColorWheel = hasColorWheel,
        )
    )
    val viewState: StateFlow<ViewState> = _viewState.asStateFlow()

    private inline fun updateState(transform: (ViewState) -> ViewState) {
        _viewState.update(transform)
        val current = _viewState.value
        unsaved.save(current.name, current.color, current.icon)
    }

    fun setName(value: String) = updateState { it.copy(name = value, nameError = null) }

    fun refreshPro() = updateState { it.copy(hasPro = purchaseState.purchasedThemes()) }

    fun openColorPicker() = updateState {
        it.copy(showColorPicker = true, hasPro = purchaseState.purchasedThemes())
    }

    fun closeColorPicker() = updateState { it.copy(showColorPicker = false) }

    fun selectColor(color: Int) = updateState { it.copy(color = color, showColorPicker = false) }

    fun setColor(color: Int) = updateState { it.copy(color = color) }

    fun openIconPicker() = updateState {
        it.copy(showIconPicker = true, hasPro = purchaseState.purchasedThemes())
    }

    fun closeIconPicker() = updateState { it.copy(showIconPicker = false) }

    fun selectIcon(name: String) = updateState { it.copy(icon = name, showIconPicker = false) }

    fun showDiscardDialog() = updateState { it.copy(showDiscardDialog = true) }

    fun dismissDiscardDialog() = updateState { it.copy(showDiscardDialog = false) }


    fun save(onDismiss: () -> Unit = {}, onComplete: (TagData) -> Unit) = withLoading {
        val s = _viewState.value
        val name = s.name.trim()
        if (!validate(name)) return@withLoading
        when {
            s.isNew -> create(name)?.let(onComplete)
            s.hasChanges -> update(name)?.let(onComplete)
            else -> onDismiss()
        }
    }

    fun persist(onComplete: (TagData) -> Unit) =
        save(onDismiss = { onComplete(_viewState.value.tag) }, onComplete = onComplete)

    private fun withLoading(block: suspend () -> Unit) {
        if (_viewState.value.isLoading) return
        updateState { it.copy(isLoading = true) }
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                Logger.e(e) { "tag settings save failed" }
            } finally {
                updateState { it.copy(isLoading = false) }
            }
        }
    }

    private suspend fun validate(name: String): Boolean {
        if (name.isEmpty()) {
            updateState { it.copy(nameError = getString(Res.string.name_cannot_be_empty)) }
            return false
        }
        if (clashes(name)) {
            updateState { it.copy(nameError = getString(Res.string.tag_already_exists)) }
            return false
        }
        return true
    }

    private suspend fun clashes(newName: String): Boolean {
        val s = _viewState.value
        return (s.isNew || !newName.equals(s.tag.name, ignoreCase = true)) &&
                tagDataDao.getTagByName(newName) != null
    }

    private suspend fun create(name: String): TagData? = withContext(NonCancellable) {
        val s = _viewState.value
        val created = tagDataDao.createDirty(
            TagData(name = name, color = s.color, icon = s.icon)
        ) ?: run {
            updateState { it.copy(nameError = getString(Res.string.tag_already_exists)) }
            return@withContext null
        }
        updateState { it.copy(tag = created) }
        reporting.logEvent(AnalyticsEvents.CREATE_TAG)
        refreshBroadcaster.broadcastRefresh()
        syncAdapters.sync(SyncSource.METADATA_CHANGE)
        created
    }

    private suspend fun update(name: String): TagData? = withContext(NonCancellable) {
        val s = _viewState.value
        val tag = s.tag
        val isRename = TagData.normalize(name) != tag.normalizedName
        val nameChanged = name != tag.name
        val colorChanged = s.color != (tag.color ?: 0)
        val iconChanged = s.icon != (tag.icon ?: TasksIcons.LABEL)
        val remoteId = tag.remoteId!!
        if (isRename) {
            val row = tagMetadataSync.renameTag(remoteId, name, s.color, s.icon, colorChanged, iconChanged, tag.order)
            if (row == null) {
                updateState { it.copy(nameError = getString(Res.string.tag_already_exists)) }
                null
            } else {
                updateState { it.copy(tag = row) }
                refreshBroadcaster.broadcastRefresh()
                syncAdapters.sync(SyncSource.METADATA_CHANGE)
                row
            }
        } else {
            if (!tagDataDao.editTag(remoteId, name, s.color, s.icon, nameChanged, colorChanged, iconChanged, tag.order)) {
                updateState { it.copy(nameError = getString(Res.string.tag_already_exists)) }
                return@withContext null
            }
            refreshBroadcaster.broadcastRefresh()
            syncAdapters.sync(SyncSource.METADATA_CHANGE)
            tagDataDao.getByUuid(remoteId)?.also { updated -> updateState { it.copy(tag = updated) } }
        }
    }

    fun delete(onComplete: (String?) -> Unit) = withLoading {
        withContext(NonCancellable) {
            reporting.logEvent(
                AnalyticsEvents.SETTINGS_CLICK,
                AnalyticsEvents.PARAM_TYPE to AnalyticsEvents.SettingsClick.DELETE_TAG,
            )
            val tag = _viewState.value.tag
            val uuid = tag.remoteId
            tagMetadataSync.deleteTag(tag)
            refreshBroadcaster.broadcastRefresh()
            syncAdapters.sync(SyncSource.METADATA_CHANGE)
            onComplete(uuid)
        }
    }
}

package org.tasks.ui

import android.content.Context
import android.net.Uri
import androidx.annotation.MainThread
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.todoroo.astrid.activity.BeastModePreferences
import com.todoroo.astrid.activity.TaskEditFragment
import com.todoroo.astrid.alarms.AlarmService
import com.todoroo.astrid.files.FilesControlSet
import com.todoroo.astrid.gcal.GCalHelper
import com.todoroo.astrid.repeats.RepeatControlSet
import com.todoroo.astrid.tags.TagsControlSet
import com.todoroo.astrid.timers.TimerControlSet
import com.todoroo.astrid.timers.TimerPlugin
import com.todoroo.astrid.ui.ReminderControlSet
import com.todoroo.astrid.ui.StartDateControlSet
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.collections.immutable.toPersistentSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.tasks.R
import org.tasks.Strings
import org.tasks.analytics.Firebase
import org.tasks.calendars.CalendarEventProvider
import org.tasks.data.Location
import org.tasks.data.TaskMover
import org.tasks.data.TaskSaver
import org.tasks.data.createDueDate
import org.tasks.data.dao.AlarmDao
import org.tasks.data.dao.CaldavDao
import org.tasks.data.dao.GoogleTaskDao
import org.tasks.data.dao.LocationDao
import org.tasks.data.dao.TagDao
import org.tasks.data.dao.TagDataDao
import org.tasks.data.dao.TaskAttachmentDao
import org.tasks.data.dao.TaskDao
import org.tasks.data.dao.UserActivityDao
import org.tasks.data.entity.Alarm
import org.tasks.data.entity.Alarm.Companion.TYPE_REL_END
import org.tasks.data.entity.Alarm.Companion.TYPE_REL_START
import org.tasks.data.entity.Attachment
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar
import org.tasks.data.entity.CaldavTask
import org.tasks.data.entity.SYNC_ALARMS
import org.tasks.data.entity.SYNC_LOCATION
import org.tasks.data.entity.SYNC_TAGS
import org.tasks.data.entity.TagData
import org.tasks.data.entity.Task
import org.tasks.data.entity.Task.Companion.NOTIFY_MODE_FIVE
import org.tasks.data.entity.Task.Companion.NOTIFY_MODE_NONSTOP
import org.tasks.data.entity.Task.Companion.hasDueTime
import org.tasks.data.entity.TaskAttachment
import org.tasks.data.entity.UserActivity
import org.tasks.data.getDefaultAlarms
import org.tasks.data.getLocation
import org.tasks.data.setPicture
import org.tasks.date.DateTimeUtils.toDateTime
import org.tasks.files.FileHelper
import org.tasks.filters.CaldavFilter
import org.tasks.kmp.org.tasks.taskedit.TaskEditViewState
import org.tasks.location.LocationService
import org.tasks.preferences.DefaultFilterProvider
import org.tasks.preferences.PermissionChecker
import org.tasks.preferences.Preferences
import org.tasks.repeats.anchoredToDueDate
import org.tasks.resources.getString
import org.tasks.service.TaskCompleter
import org.tasks.service.TaskDeleter
import org.tasks.time.DateTime
import org.tasks.time.DateTimeUtils2.currentTimeMillis
import org.tasks.time.startOfDay
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.no_title
import timber.log.Timber
import javax.inject.Inject

@HiltViewModel
class TaskEditViewModel
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val savedStateHandle: SavedStateHandle,
        private val taskDao: TaskDao,
        private val taskSaver: TaskSaver,
        private val taskDeleter: TaskDeleter,
        private val timerPlugin: TimerPlugin,
        private val permissionChecker: PermissionChecker,
        private val calendarEventProvider: CalendarEventProvider,
        private val gCalHelper: GCalHelper,
        private val taskMover: TaskMover,
        private val locationDao: LocationDao,
        private val locationService: LocationService,
        private val tagDao: TagDao,
        private val tagDataDao: TagDataDao,
        private val preferences: Preferences,
        private val googleTaskDao: GoogleTaskDao,
        private val caldavDao: CaldavDao,
        private val taskCompleter: TaskCompleter,
        private val alarmService: AlarmService,
        private val taskListEvents: TaskListEventBus,
        private val firebase: Firebase? = null,
        private val userActivityDao: UserActivityDao,
        private val alarmDao: AlarmDao,
        private val taskAttachmentDao: TaskAttachmentDao,
        private val defaultFilterProvider: DefaultFilterProvider,
    ) : ViewModel() {
        private val resources = context.resources
        private var cleared = false

        private val task: Task =
            run {
                val argTask =
                    savedStateHandle.get<Task>(TaskEditFragment.EXTRA_TASK)
                        ?: throw IllegalArgumentException("task is null")

                val wasRecreated =
                    savedStateHandle
                        .contains(EXTRA_WAS_INIT)
                        .also { savedStateHandle[EXTRA_WAS_INIT] = true }
                if (wasRecreated) {
                    runBlocking {
                        if (argTask.isNew) {
                            taskDao.fetch(argTask.uuid)
                        } else {
                            taskDao.fetch(argTask.id)
                        }
                    } ?: argTask
                } else {
                    argTask
                }
            }.apply { notes = notes?.stripCarriageReturns() } // copying here broke tests 🙄

        private val _originalState =
            MutableStateFlow(
                TaskEditViewState(
                    task = task,
                    showBeastModeHint = !preferences.shownBeastModeHint,
                    showComments = preferences.getBoolean(R.string.p_show_task_edit_comments, false),
                    showKeyboard = task.isNew && task.title.isNullOrBlank(),
                    backButtonSavesTask = preferences.backButtonSavesTask(),
                    isReadOnly = task.readOnly,
                    linkify = preferences.linkify,
                    alwaysDisplayFullDate = preferences.alwaysDisplayFullDate,
                    showEditScreenWithoutUnlock = preferences.showEditScreenWithoutUnlock,
                    calendar =
                        if (task.isNew && permissionChecker.canAccessCalendars()) {
                            preferences.defaultCalendar
                        } else {
                            null
                        },
                    displayOrder =
                        TASK_EDIT_CONTROL_SET_FRAGMENTS
                            .associateBy(context::getString) { it }
                            .let { controlSetStrings ->
                                BeastModePreferences
                                    .constructOrderedControlList(preferences, context)
                                    .let { items ->
                                        items
                                            .subList(
                                                0,
                                                items.indexOf(context.getString(R.string.TEA_ctrl_hide_section_pref)),
                                            ).also { it.add(0, context.getString(R.string.TEA_ctrl_title)) }
                                    }.mapNotNull { controlSetStrings[it] }
                                    .toPersistentList()
                            },
                    alarms =
                        if (task.isNew) {
                            task.getDefaultAlarms(runBlocking { preferences.isDefaultDueTimeEnabled() })
                        } else {
                            emptyList()
                        }.toPersistentSet(),
                    multilineTitle = preferences.multilineTitle,
                    location = null,
                    tags = persistentSetOf(),
                    list = CaldavFilter(calendar = CaldavCalendar(), account = CaldavAccount()),
                ),
            )
        val originalState: StateFlow<TaskEditViewState> = _originalState

        private val _viewState = MutableStateFlow(originalState.value)
        val viewState: StateFlow<TaskEditViewState> = _viewState

        init {
            if (!preferences.shownBeastModeHint) {
                firebase?.logEvent(
                    R.string.event_banner,
                    R.string.param_type to "beast_mode",
                    R.string.param_action to "shown",
                )
            }
        }

        var eventUri = MutableStateFlow(task.calendarURI)
        val timerStarted = MutableStateFlow(task.timerStart)
        val estimatedSeconds = MutableStateFlow(task.estimatedSeconds)
        val elapsedSeconds = MutableStateFlow(task.elapsedSeconds)

        val dueDate = MutableStateFlow(task.dueDate)

        fun setDueDate(value: Long) {
            val hadDueDate = dueDate.value > 0
            val hadDueTime = hasDueTime(dueDate.value)
            dueDate.value =
                when {
                    value == 0L -> 0
                    hasDueTime(value) -> createDueDate(Task.URGENCY_SPECIFIC_DAY_TIME, value)
                    else -> createDueDate(Task.URGENCY_SPECIFIC_DAY, value)
                }
            val hasDueTimeNow = hasDueTime(dueDate.value)
            val addedDueDate = !hadDueDate && dueDate.value > 0
            val addedDueTime = hadDueDate && !hadDueTime && hasDueTimeNow
            val isDefaultDueTimeEnabled = runBlocking { preferences.isDefaultDueTimeEnabled() }
            val shouldAddReminders =
                when {
                    addedDueDate -> hasDueTimeNow || isDefaultDueTimeEnabled
                    addedDueTime -> !isDefaultDueTimeEnabled
                    else -> false
                }
            if (shouldAddReminders) {
                runBlocking { preferences.defaultAlarms() }
                    .filter { it.type == TYPE_REL_END }
                    .forEach { alarm ->
                        _viewState.update { state ->
                            state.copy(alarms = state.alarms.plusAlarm(alarm.copy(task = task.id)))
                        }
                    }
            }
        }

        val startDate = MutableStateFlow(task.hideUntil)

        fun setStartDate(value: Long) {
            val hadStartDate = startDate.value > 0
            val hadStartTime = hasDueTime(startDate.value)
            startDate.value =
                when {
                    value == 0L -> {
                        0
                    }

                    hasDueTime(value) -> {
                        value
                            .toDateTime()
                            .withSecondOfMinute(1)
                            .withMillisOfSecond(0)
                            .millis
                    }

                    else -> {
                        value.startOfDay()
                    }
                }
            val hasStartTimeNow = hasDueTime(startDate.value)
            val addedStartDate = !hadStartDate && startDate.value > 0
            val addedStartTime = hadStartDate && !hadStartTime && hasStartTimeNow
            val isDefaultDueTimeEnabled = runBlocking { preferences.isDefaultDueTimeEnabled() }
            val shouldAddReminders =
                when {
                    addedStartDate -> hasStartTimeNow || isDefaultDueTimeEnabled
                    addedStartTime -> !isDefaultDueTimeEnabled
                    else -> false
                }
            if (shouldAddReminders) {
                runBlocking { preferences.defaultAlarms() }
                    .filter { it.type == TYPE_REL_START }
                    .forEach { alarm ->
                        _viewState.update { state ->
                            state.copy(alarms = state.alarms.plusAlarm(alarm.copy(task = task.id)))
                        }
                    }
            }
        }

        var ringNonstop: Boolean = task.isNotifyModeNonstop
            set(value) {
                field = value
                if (value) {
                    ringFiveTimes = false
                }
            }

        var ringFiveTimes: Boolean = task.isNotifyModeFive
            set(value) {
                field = value
                if (value) {
                    ringNonstop = false
                }
            }

        fun hasChanges(): Boolean {
            val viewState = _viewState.value
            return originalState.value != viewState ||
                (viewState.isNew && viewState.task.title?.isNotBlank() == true) || // text shared to tasks
                task.dueDate != dueDate.value ||
                task.hideUntil != startDate.value ||
                if (task.calendarURI.isNullOrBlank()) {
                    !eventUri.value.isNullOrBlank()
                } else {
                    task.calendarURI != eventUri.value
                } ||
                task.elapsedSeconds != elapsedSeconds.value ||
                task.estimatedSeconds != estimatedSeconds.value ||
                getRingFlags() !=
                when {
                    task.isNotifyModeFive -> NOTIFY_MODE_FIVE
                    task.isNotifyModeNonstop -> NOTIFY_MODE_NONSTOP
                    else -> 0
                }
        }

        @MainThread
        suspend fun save(): Boolean =
            withContext(Dispatchers.IO) {
                if (cleared) {
                    return@withContext false
                }
                if (!hasChanges() || viewState.value.isReadOnly) {
                    discard()
                    return@withContext false
                }
                if (!task.isNew && taskDeleter.isDeleted(task.id)) {
                    discard()
                    return@withContext false
                }
                clear()
                val viewState = _viewState.value
                val isNew = viewState.isNew
                val original = if (isNew) null else task.copy()
                task.title = if (viewState.task.title.isNullOrBlank()) getString(Res.string.no_title) else viewState.task.title
                task.dueDate = dueDate.value
                task.priority = viewState.task.priority
                task.notes = viewState.task.notes
                task.hideUntil = startDate.value
                task.recurrence = viewState.task.recurrence
                task.repeatFrom = viewState.task.repeatFrom
                task.elapsedSeconds = elapsedSeconds.value
                task.estimatedSeconds = estimatedSeconds.value
                task.ringFlags = getRingFlags()

                applyCalendarChanges()
                if (isNew) {
                    taskDao.createNew(task)
                }
                val selectedLocation = _viewState.value.location
                if ((isNew && selectedLocation != null) || originalState.value.location != selectedLocation) {
                    originalState.value.location?.let { location ->
                        if (location.geofence.id > 0) {
                            locationDao.delete(location.geofence)
                            locationService.updateGeofences(location.place)
                        }
                    }
                    selectedLocation?.let { location ->
                        val place = location.place
                        locationDao.insert(
                            location.geofence.copy(
                                task = task.id,
                                place = place.uid,
                            ),
                        )
                        locationService.updateGeofences(place)
                    }
                    task.putTransitory(SYNC_LOCATION, true)
                }
                val selectedTags = _viewState.value.tags
                if ((isNew && selectedTags.isNotEmpty()) || originalState.value.tags.toHashSet() != selectedTags.toHashSet()) {
                    tagDao.applyTags(task, selectedTags)
                    task.putTransitory(SYNC_TAGS, true)
                }

                if (!task.hasStartDate()) {
                    _viewState.update { state ->
                        state.copy(
                            alarms = state.alarms.filterNot { it.type == TYPE_REL_START }.toPersistentSet(),
                        )
                    }
                }
                if (!task.hasDueDate()) {
                    _viewState.update { state ->
                        state.copy(
                            alarms = state.alarms.filterNot { it.type == TYPE_REL_END }.toPersistentSet(),
                        )
                    }
                }

                if (
                    (isNew && _viewState.value.alarms.isNotEmpty()) ||
                    originalState.value.alarms != _viewState.value.alarms
                ) {
                    alarmService.synchronizeAlarms(task.id, _viewState.value.alarms.toMutableSet())
                    task.putTransitory(SYNC_ALARMS, true)
                }

                taskSaver.save(task, original)
                val selectedList = _viewState.value.list
                if (isNew || originalState.value.list != selectedList) {
                    task.parent = 0
                    taskMover.move(listOf(task.id), selectedList)
                }

                for (subtask in viewState.newSubtasks) {
                    if (Strings.isNullOrEmpty(subtask.title)) {
                        continue
                    }
                    if (!subtask.isCompleted) {
                        subtask.completionDate = task.completionDate
                    }
                    taskDao.createNew(subtask)
                    alarmDao.insert(subtask.getDefaultAlarms(preferences.isDefaultDueTimeEnabled()))
                    firebase?.addTask("subtasks")
                    when {
                        selectedList.isGoogleTasks -> {
                            val googleTask =
                                CaldavTask(
                                    task = subtask.id,
                                    calendar = selectedList.uuid,
                                    remoteId = null,
                                )
                            subtask.parent = task.id
                            googleTask.isMoved = true
                            googleTaskDao.insertAndShift(
                                task = subtask,
                                caldavTask = googleTask,
                                top = if (isNew) false else preferences.addTasksToTop(),
                            )
                        }

                        else -> {
                            val caldavTask =
                                CaldavTask(
                                    task = subtask.id,
                                    calendar = selectedList.uuid,
                                )
                            subtask.parent = task.id
                            if (selectedList.account.pushesRemoteParent) {
                                caldavTask.remoteParent = caldavDao.getRemoteIdForTask(task.id)
                            }
                            taskSaver.save(subtask, null)
                            caldavDao.insert(
                                task = subtask,
                                caldavTask = caldavTask,
                                addToTop = if (isNew) false else preferences.addTasksToTop(),
                            )
                        }
                    }
                }

                if (originalState.value.attachments != _viewState.value.attachments) {
                    originalState.value.attachments
                        .minus(_viewState.value.attachments)
                        .map { it.remoteId }
                        .let { taskAttachmentDao.delete(task.id, it) }
                    _viewState.value.attachments
                        .minus(originalState.value.attachments)
                        .map {
                            Attachment(
                                task = task.id,
                                fileId = it.id!!,
                                attachmentUid = it.remoteId,
                            )
                        }.let { taskAttachmentDao.insert(it) }
                }

                if (task.isCompleted != _viewState.value.isCompleted) {
                    taskCompleter.setComplete(task, _viewState.value.isCompleted)
                    if (_viewState.value.isCompleted) {
                        firebase?.completeTask("edit_screen_v2")
                    }
                }

                if (isNew) {
                    val model = task
                    taskListEvents.emit(TaskListEvent.TaskCreated(model.uuid))
                    model.calendarURI?.takeIf { it.isNotBlank() }?.let {
                        taskListEvents.emit(TaskListEvent.CalendarEventCreated(model.title, it))
                    }
                }
                true
            }

        private suspend fun applyCalendarChanges() {
            if (!permissionChecker.canAccessCalendars()) {
                return
            }
            if (eventUri.value == null) {
                calendarEventProvider.deleteEvent(task)
            }
            if (!task.hasDueDate()) {
                return
            }
            _viewState.value.calendar?.let {
                try {
                    task.calendarURI = gCalHelper.createTaskEvent(task, it)?.toString()
                } catch (e: Exception) {
                    Timber.e(e)
                }
            }
        }

        private fun getRingFlags() =
            when {
                ringNonstop -> NOTIFY_MODE_NONSTOP
                ringFiveTimes -> NOTIFY_MODE_FIVE
                else -> 0
            }

        suspend fun delete() {
            taskDeleter.markDeleted(task)
            discard()
        }

        suspend fun discard() {
            if (_viewState.value.isNew) {
                timerPlugin.stopTimer(task)
                (originalState.value.attachments + _viewState.value.attachments)
                    .onEach { attachment -> FileHelper.delete(context, attachment.uri.toUri()) }
                    .let { taskAttachmentDao.delete(it.toList()) }
            }
            clear()
        }

        @MainThread
        fun clear() {
            if (cleared) {
                return
            }
            cleared = true
        }

        override fun onCleared() {
            if (!cleared) {
                runBlocking {
                    save()
                }
            }
        }

        fun removeAlarm(alarm: Alarm) {
            _viewState.update { state ->
                state.copy(alarms = state.alarms.minus(alarm).toPersistentSet())
            }
        }

        fun addAlarm(alarm: Alarm) {
            _viewState.update { state ->
                state.copy(alarms = state.alarms.plusAlarm(alarm))
            }
        }

        fun addComment(
            message: String?,
            picture: Uri?,
        ) = viewModelScope.launch(Dispatchers.IO) {
            val userActivity = UserActivity()
            if (picture != null) {
                val output = FileHelper.copyToUri(context, preferences.attachmentsDirectory!!, picture)
                userActivity.setPicture(output)
            }
            userActivity.message = message
            userActivity.targetId = task.uuid
            userActivity.created = currentTimeMillis()
            userActivityDao.createNew(userActivity)
        }

        fun hideBeastModeHint(click: Boolean) {
            _viewState.update {
                it.copy(showBeastModeHint = false)
            }
            preferences.shownBeastModeHint = true
            firebase?.logEvent(
                R.string.event_banner,
                R.string.param_type to "beast_mode",
                R.string.param_action to if (click) "positive" else "negative",
                R.string.param_label to
                    resources.getResourceEntryName(
                        if (click) R.string.TLA_menu_settings else R.string.dismiss,
                    ),
            )
        }

        fun setPriority(priority: Int) {
            _viewState.update { state -> state.copy(task = state.task.copy(priority = priority)) }
        }

        fun setTitle(title: String) {
            _viewState.update { state -> state.copy(task = state.task.copy(title = title)) }
        }

        fun setRecurrence(recurrence: String?) {
            _viewState.update { state ->
                state.copy(
                    task =
                        state.task.copy(
                            recurrence = recurrence,
                            dueDate =
                                if (recurrence?.isNotBlank() == true && task.dueDate == 0L) {
                                    createDueDate(Task.URGENCY_TODAY, 0)
                                } else {
                                    task.dueDate
                                },
                        ),
                )
            }
        }

        fun setDescription(description: String) {
            _viewState.update { state -> state.copy(task = state.task.copy(notes = description)) }
        }

        fun setList(list: CaldavFilter) {
            _viewState.update { it.copy(list = list) }
        }

        fun setTags(tags: Set<TagData>) {
            _viewState.update { it.copy(tags = tags.toPersistentSet()) }
        }

        fun setLocation(location: Location?) {
            _viewState.update { it.copy(location = location) }
        }

        fun setCalendar(calendar: String?) {
            _viewState.update { it.copy(calendar = calendar) }
        }

        fun setAttachments(attachments: Set<TaskAttachment>) {
            _viewState.update { it.copy(attachments = attachments.toPersistentSet()) }
        }

        fun setSubtasks(subtasks: List<Task>) {
            _viewState.update { it.copy(newSubtasks = subtasks.toPersistentList()) }
        }

        fun setComplete(completed: Boolean) {
            _viewState.update { state ->
                state.copy(
                    task =
                        state.task.copy(
                            completionDate =
                                when {
                                    !completed -> 0
                                    task.isCompleted -> task.completionDate
                                    else -> currentTimeMillis()
                                },
                        ),
                )
            }
        }

        fun setRepeatFrom(repeatFrom: @Task.RepeatFrom Int) {
            _viewState.update { state ->
                state.copy(task = state.task.copy(repeatFrom = repeatFrom))
            }
        }

        fun onDueDateChanged() {
            _viewState.value.task.recurrence?.takeIf { it.isNotBlank() }?.let { recurrence ->
                val anchored = recurrence.anchoredToDueDate(dueDate.value)
                if (anchored != recurrence) {
                    setRecurrence(anchored)
                }
            }
        }

        init {
            runBlocking {
                val attachments =
                    async {
                        taskAttachmentDao
                            .getAttachments(task.id)
                            .filter { FileHelper.fileExists(context, it.uri.toUri()) }
                            .toPersistentSet()
                    }
                val alarms =
                    async {
                        if (task.isNew) {
                            originalState.value.alarms
                        } else {
                            alarmDao.getAlarms(task.id)
                        }.toPersistentSet()
                    }
                val list = async { defaultFilterProvider.getList(task) }
                val location = async { locationDao.getLocation(task, preferences) }
                val tags = async { tagDataDao.getTags(task).toPersistentSet() }
                _originalState.update {
                    it.copy(
                        attachments = attachments.await(),
                        alarms = alarms.await(),
                        list = list.await(),
                        location = location.await(),
                        tags = tags.await(),
                    )
                }
                _viewState.update {
                    it.copy(
                        attachments = originalState.value.attachments,
                        alarms = originalState.value.alarms,
                        list = originalState.value.list,
                        location = originalState.value.location,
                        tags = originalState.value.tags,
                    )
                }
            }
        }

        companion object {
            private const val EXTRA_WAS_INIT = "extra_was_init"

            // one spark tasks for windows adds these
            fun String?.stripCarriageReturns(): String? = this?.replace("\\r\\n?".toRegex(), "\n")

            private fun ImmutableSet<Alarm>.plusAlarm(alarm: Alarm): ImmutableSet<Alarm> =
                if (any { it.same(alarm) }) this else this.plus(alarm).toPersistentSet()

            val TAG_TITLE = R.string.TEA_ctrl_title
            val TAG_DESCRIPTION = R.string.TEA_ctrl_notes_pref
            val TAG_CREATION = R.string.TEA_ctrl_creation_date
            val TAG_LIST = R.string.TEA_ctrl_google_task_list
            val TAG_PRIORITY = R.string.TEA_ctrl_importance_pref
            val TAG_DUE_DATE = R.string.TEA_ctrl_when_pref

            val TASK_EDIT_CONTROL_SET_FRAGMENTS =
                intArrayOf(
                    TAG_TITLE,
                    TAG_DUE_DATE,
                    TimerControlSet.TAG,
                    TAG_DESCRIPTION,
                    CalendarControlSet.TAG,
                    TAG_PRIORITY,
                    StartDateControlSet.TAG,
                    ReminderControlSet.TAG,
                    LocationControlSet.TAG,
                    FilesControlSet.TAG,
                    TagsControlSet.TAG,
                    RepeatControlSet.TAG,
                    TAG_CREATION,
                    TAG_LIST,
                    SubtaskControlSet.TAG,
                )
        }
    }

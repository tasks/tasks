@file:OptIn(ExperimentalAtomicApi::class)

package org.tasks.board

import org.tasks.analytics.AnalyticsEvents
import org.tasks.analytics.Reporting
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import com.todoroo.astrid.core.SortHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.tasks.billing.PurchaseState
import org.tasks.broadcast.RefreshBroadcaster
import org.tasks.compose.throttleLatest
import org.tasks.data.TaskContainer
import org.tasks.data.TaskSaver
import org.tasks.data.dao.CaldavDao
import org.tasks.data.dao.GoogleTaskDao
import org.tasks.data.dao.TaskDao
import org.tasks.data.entity.Task
import org.tasks.kmp.org.tasks.themes.ColorProvider
import org.tasks.time.DateTimeUtils2.currentTimeMillis
import org.tasks.data.TaskListQuery
import org.tasks.filters.CaldavFilter
import org.tasks.filters.Filter
import org.tasks.filters.key
import org.tasks.filters.showsSortGroups
import org.tasks.preferences.QueryPreferences
import org.tasks.service.TaskCompleter
import org.tasks.tasklist.SectionedDataSource
import org.tasks.time.startOfDay
import org.tasks.viewmodel.showingEveryCompletedTask
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.decrementAndFetch
import kotlin.concurrent.atomics.incrementAndFetch

enum class BoardColumn { TODO, IN_PROGRESS, DONE }

data class BoardCard(
    val task: TaskContainer,
    val color: Int,
    val subtasks: List<BoardCard> = emptyList(),
    val level: Int = 0,
    val subtaskCount: Int = 0,
    val pileColors: List<Int> = emptyList(),
) {
    val id: Long get() = task.id
    val isSubtask: Boolean get() = task.parent > 0
    val subtasksExpanded: Boolean get() = subtaskCount > 0 && !task.isCollapsed
}

internal fun Task.sortGroup(groupMode: Int): Long? = when (groupMode) {
    SortHelper.SORT_DUE -> dueDate
    SortHelper.SORT_START -> hideUntil
    SortHelper.SORT_IMPORTANCE -> priority.toLong()
    SortHelper.SORT_MODIFIED -> modificationDate
    SortHelper.SORT_CREATED -> creationDate
    else -> null
}

private fun groupOrder(header: Long, groupMode: Int): Long = when {
    header == SectionedDataSource.HEADER_OVERDUE -> Long.MIN_VALUE
    header == 0L && (groupMode == SortHelper.SORT_DUE || groupMode == SortHelper.SORT_START) -> Long.MAX_VALUE
    else -> header
}

data class BoardDrop(
    val card: BoardCard,
    val column: BoardColumn,
    val previous: BoardCard?,
    val next: BoardCard?,
    val carried: List<BoardCard> = emptyList(),
    val subtaskSlot: SubtaskSlot? = null,
)

data class SubtaskSlot(val next: Long?)

fun List<BoardCard>.siblingsAround(id: Long): Pair<List<Long>, List<Long>>? {
    for (root in this) {
        val index = root.subtasks.indexOfFirst { it.id == id }
        if (index < 0) continue
        val level = root.subtasks[index].level
        fun List<BoardCard>.siblings() = takeWhile { it.level >= level }.filter { it.level == level }.map { it.id }
        return root.subtasks.subList(0, index).asReversed().siblings() to
            root.subtasks.subList(index + 1, root.subtasks.size).siblings()
    }
    return null
}

internal fun googlePosition(current: Long, previous: Long?, next: Long?): Long? = when {
    previous != null && previous > current -> previous
    previous != null -> previous + 1
    next != null && next > current -> next - 1
    next != null -> next
    else -> null
}?.takeIf { it != current }

fun List<BoardCard>.carriedBy(index: Int): List<BoardCard> {
    val level = get(index).level
    return drop(index + 1).takeWhile { it.level > level }
}

fun Task.boardColumn(): BoardColumn = when {
    isCompleted -> BoardColumn.DONE
    status == Task.Status.IN_PROCESS -> BoardColumn.IN_PROGRESS
    else -> BoardColumn.TODO
}

class BoardViewModel(
    private val filter: Filter,
    private val taskDao: TaskDao,
    private val taskSaver: TaskSaver,
    private val taskCompleter: TaskCompleter,
    private val caldavDao: CaldavDao,
    private val googleTaskDao: GoogleTaskDao,
    private val queryPreferences: QueryPreferences,
    private val refreshBroadcaster: RefreshBroadcaster,
    private val purchaseState: PurchaseState,
    private val reporting: Reporting,
    private val formatHeaders: suspend (values: Set<Long>, groupMode: Int) -> Map<Long, String>,
    refreshFlow: Flow<Unit> = emptyFlow(),
) : ViewModel() {

    data class State(
        val title: String,
        val tint: Int = 0,
        val key: String = "",
        val columns: Map<BoardColumn, List<BoardCard>> = emptyMap(),
        val canReorder: Boolean = false,
        val canReorderSubtasks: Boolean = false,
        val order: Map<Long, Int> = emptyMap(),
        val loading: Boolean = true,
        val groupMode: Int? = null,
        val groupAscending: Boolean = true,
        val groupOverdue: Boolean = true,
        val startOfToday: Long = 0L,
        val headers: Map<Long, String> = emptyMap(),
        val headerColors: Map<Long, Int> = emptyMap(),
        val collapsed: Set<Pair<BoardColumn, Long>> = emptySet(),
    ) {
        fun cards(column: BoardColumn): List<BoardCard> = columns[column].orEmpty()

        fun header(card: BoardCard, column: BoardColumn): Long? {
            val mode = groupMode?.takeIf { column != BoardColumn.DONE } ?: return null
            val sortGroup = card.task.task.takeIf { card.isSubtask }?.sortGroup(mode)
                ?: card.task.sortGroup
                ?: return null
            return SectionedDataSource.sectionHeader(sortGroup, mode, startOfToday, groupOverdue)
        }

        fun groups(column: BoardColumn, cards: List<BoardCard> = cards(column)): List<Pair<Long?, List<BoardCard>>> {
            val mode = groupMode?.takeIf { column != BoardColumn.DONE } ?: return listOf(null to cards)
            val groups = cards
                .groupBy { header(it, column) }
                .map { (header, group) ->
                    val (lifted, nested) = group.partition { it.isSubtask }
                    header to nested + lifted
                }
            if (mode == SortHelper.SORT_LIST) return groups
            val order = if (groupAscending) naturalOrder<Long>() else reverseOrder()
            return groups.sortedWith(compareBy(nullsLast(order)) { (header, _) -> header?.let { groupOrder(it, mode) } })
        }

        fun isCollapsed(column: BoardColumn, header: Long): Boolean = column to header in collapsed

        fun ignores(drop: BoardDrop): Boolean = when {
            drop.card.task.task.boardColumn() != drop.column -> false
            drop.column == BoardColumn.DONE -> true
            drop.card.isSubtask -> drop.subtaskSlot == null || !canReorderSubtasks
            else -> !canReorder
        }

        fun afterDrop(drop: BoardDrop): Map<BoardColumn, List<BoardCard>> =
            if (ignores(drop)) columns else columns.withDrop(drop, order)

        fun canDrag(card: BoardCard): Boolean =
            !card.task.task.readOnly &&
                !(card.isSubtask && card.task.isCompleted && cards(BoardColumn.DONE).none { it.id == card.id })
    }

    private val _state = MutableStateFlow(
        State(
            title = filter.title,
            tint = filter.tint.takeIf { ColorProvider.isFreeColor(it) || purchaseState.purchasedThemes() } ?: 0,
            key = filter.key(),
        )
    )
    val state = _state.asStateFlow()
    private val mutex = Mutex()
    private val pendingDrops = AtomicInt(0)

    init {
        refreshFlow
            .throttleLatest(REFRESH_THROTTLE_MS)
            .onEach { load() }
            .launchIn(viewModelScope)
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        try {
            mutex.withLock { loadLocked() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.e(e, tag = TAG) { "Failed to load board" }
            _state.update { it.copy(loading = false) }
        }
    }

    private suspend fun loadLocked() {
        val preferences = queryPreferences.showingEveryCompletedTask()
        val calendars = caldavDao.getCalendars()
        val colors = calendars.associate { it.uuid to it.color }
        val groupMode = preferences.groupMode
            .takeIf { it != SortHelper.GROUP_NONE && filter.showsSortGroups(preferences) }
        val hasPro = purchaseState.purchasedThemes()
        val byPriority = !hasPro || filter is CaldavFilter || groupMode == SortHelper.SORT_LIST
        class Group(val column: BoardColumn, val root: BoardCard, val rootIndent: Int) {
            val subtasks = mutableListOf<BoardCard>()
        }
        class Entry(val indent: Int, val id: Long, val group: Group, val hidesChildren: Boolean)
        val groups = mutableListOf<Group>()
        val stack = ArrayDeque<Entry>()
        val descendants = mutableMapOf<Long, MutableList<Long>>()
        val cardsById = mutableMapOf<Long, BoardCard>()
        val tasks = fetchTasks(preferences)
        tasks.forEach { container ->
            while (stack.isNotEmpty() && stack.last().indent >= container.indent) {
                stack.removeLast()
            }
            val column = container.task.boardColumn()
            val color = if (byPriority) {
                ColorProvider.prioritySeedColor(container.task.priority)
            } else {
                colors[container.caldav] ?: 0
            }
            val card = BoardCard(task = container, color = color)
            cardsById[container.id] = card
            val enclosing = stack.lastOrNull()
            val group = enclosing?.group?.takeIf { it.column == column }
            if (group != null) {
                for (ancestor in stack.reversed()) {
                    if (ancestor.group !== group) break
                    descendants.getOrPut(ancestor.id) { mutableListOf() }.add(container.id)
                }
                if (!enclosing.hidesChildren) {
                    group.subtasks.add(card.copy(level = container.indent - group.rootIndent))
                }
                stack.addLast(
                    Entry(container.indent, container.id, group, enclosing.hidesChildren || container.isCollapsed)
                )
            } else {
                val root = Group(column, card, container.indent).also { groups.add(it) }
                stack.addLast(Entry(container.indent, container.id, root, container.isCollapsed))
            }
        }
        fun BoardCard.counted(): BoardCard {
            val hidden = descendants[id].orEmpty().mapNotNull { cardsById[it] }
            return copy(
                subtaskCount = hidden.size,
                pileColors = hidden.sortedBy { it.task.task.priority }.map { it.color }.distinct().take(MAX_PILE_LAYERS),
            )
        }
        val columns = groups
            .map { group -> group.column to group.root.counted().copy(subtasks = group.subtasks.map { it.counted() }) }
            .groupBy({ it.first }, { it.second })
            .mapValues { (column, cards) ->
                if (column == BoardColumn.DONE) cards.sortedByDescending { it.task.task.completionDate } else cards
            }
        val startOfToday = currentTimeMillis().startOfDay()
        val headers = groupMode
            ?.let { mode ->
                formatHeaders(
                    tasks
                        .flatMap { listOfNotNull(it.sortGroup, it.task.sortGroup(mode)) }
                        .mapTo(LinkedHashSet()) { SectionedDataSource.sectionHeader(it, mode, startOfToday, preferences.groupOverdue) },
                    mode,
                )
            }
            .orEmpty()
        _state.update {
            if (pendingDrops.load() > 0) {
                it
            } else {
                it.copy(
                    columns = columns,
                    canReorder = filter.supportsManualSort() && preferences.isManualSort,
                    canReorderSubtasks = filter.supportsManualSort() &&
                        (preferences.isManualSort || preferences.subtaskMode == SortHelper.SORT_MANUAL),
                    order = tasks.withIndex().associate { (index, task) -> task.id to index },
                    loading = false,
                    groupMode = groupMode,
                    groupAscending = preferences.groupAscending,
                    groupOverdue = preferences.groupOverdue,
                    startOfToday = startOfToday,
                    headers = headers,
                    headerColors = if (groupMode == SortHelper.SORT_LIST) {
                        calendars
                            .filter { it.color != 0 && (hasPro || ColorProvider.isFreeColor(it.color)) }
                            .associate { it.id to it.color }
                    } else {
                        emptyMap()
                    },
                    collapsed = if (it.groupMode == groupMode) it.collapsed else emptySet(),
                )
            }
        }
    }


    private suspend fun fetchTasks(preferences: QueryPreferences = queryPreferences.showingEveryCompletedTask()) =
        taskDao.fetchTasks(TaskListQuery.getQuery(preferences, filter, showCollapsed = true))

    fun onDrop(drop: BoardDrop) {
        val current = _state.value
        val card = drop.card
        if (!current.canDrag(card)) {
            return
        }
        val sameColumn = card.task.task.boardColumn() == drop.column
        if (current.ignores(drop)) {
            return
        }
        pendingDrops.incrementAndFetch()
        val target = _state.updateAndGet { it.copy(columns = it.afterDrop(drop)) }.columns
            .getValue(drop.column)
        val index = target.indexOfFirst { it.id == card.id }
        val neighbors = when {
            drop.subtaskSlot != null -> target.siblingsAround(card.id)
            index >= 0 && current.canReorder && !card.isSubtask && drop.column != BoardColumn.DONE ->
                target.subList(0, index).asReversed().map { it.id } to target.subList(index + 1, target.size).map { it.id }
            else -> null
        }
        viewModelScope.launch {
            withContext(NonCancellable) {
                try {
                    val refresh = mutex.withLock {
                        val moved = !sameColumn &&
                            attempt("move ${card.id} to ${drop.column}") { moveToColumn(card.id, drop.column) } == true
                        val reordered = neighbors != null &&
                            attempt("reorder ${card.id}") { reorder(card.id, neighbors.first, neighbors.second) } == true
                        moved || reordered
                    }
                    if (refresh) {
                        refreshBroadcaster.broadcastRefresh()
                    }
                } finally {
                    pendingDrops.decrementAndFetch()
                }
            }
            load()
        }
    }

    fun onFullSpaceRequested(enter: Boolean) {
        reporting.boardFullSpace(enter)
    }

    fun toggleGroup(column: BoardColumn, header: Long) {
        _state.update {
            val group = column to header
            it.copy(collapsed = if (group in it.collapsed) it.collapsed - group else it.collapsed + group)
        }
    }

    fun toggleSubtasks(card: BoardCard) {
        viewModelScope.launch {
            try {
                taskSaver.setCollapsed(card.id, card.subtasksExpanded)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e(e, tag = TAG) { "Failed to toggle subtasks for ${card.id}" }
            }
            load()
        }
    }

    private suspend fun reorder(taskId: Long, before: List<Long>, after: List<Long>): Boolean {
        val rows = fetchTasks().associateBy { it.id }
        val task = rows[taskId] ?: return false
        fun List<Long>.nearestSibling() = firstNotNullOfOrNull { id -> rows[id]?.takeIf { it.parent == task.parent } }
        val previous = before.nearestSibling()
        val next = after.nearestSibling()
        if (previous == null && next == null) {
            return false
        }
        return when {
            task.isGoogleTask -> {
                val list = task.caldav ?: return false
                val current = task.task.order ?: return false
                val position = googlePosition(current, previous?.task?.order, next?.task?.order) ?: return false
                googleTaskDao.move(task.task, list, task.parent, position)
                true
            }
            task.isCaldavTask() -> caldavDao.move(task, newParent = task.parent, after = previous?.id, before = next?.id)
            else -> false
        }
    }

    private suspend fun <T> attempt(description: String, block: suspend () -> T): T? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.e(e, tag = TAG) { "Failed to $description" }
            null
        }

    private suspend fun moveToColumn(taskId: Long, column: BoardColumn): Boolean {
        setColumn(taskId, column)
        if (column == BoardColumn.DONE) {
            return false
        }
        var saved = false
        taskDao.fetch(taskDao.getChildren(taskId)).filterNot { it.isCompleted }.map { it.id }.forEach { id ->
            attempt("move descendant $id to $column") { setColumn(id, column, suppressRefresh = true) }
                ?.let { saved = saved || it }
        }
        return saved
    }

    private suspend fun setColumn(taskId: Long, column: BoardColumn, suppressRefresh: Boolean = false): Boolean {
        val task = taskDao.fetch(taskId) ?: return false
        if (task.readOnly || task.boardColumn() == column) {
            return false
        }
        val status = when (column) {
            BoardColumn.TODO -> Task.Status.NEEDS_ACTION
            BoardColumn.IN_PROGRESS -> Task.Status.IN_PROCESS
            BoardColumn.DONE -> task.status
        }
        val saved = status != task.status
        if (saved) {
            taskSaver.save(task.copy(status = status).apply { if (suppressRefresh) suppressRefresh() }, task)
        }
        val updated = taskDao.fetch(taskId) ?: return saved
        val completed = column == BoardColumn.DONE
        if (updated.isCompleted != completed) {
            taskCompleter.setComplete(updated, completed)
            if (completed) {
                reporting.completeTask(AnalyticsEvents.SOURCE_BOARD)
            }
        }
        return saved && suppressRefresh
    }

    companion object {
        private const val TAG = "BoardViewModel"
        private const val REFRESH_THROTTLE_MS = 333L
    }
}

internal const val MAX_PILE_LAYERS = 2

internal fun BoardCard.without(moved: BoardCard, movedIds: Set<Long>): BoardCard {
    fun removedFrom(cards: List<BoardCard>) =
        if (cards.any { it.id == moved.id }) 1 + moved.subtaskCount else 0
    val remaining = subtasks.mapIndexedNotNull { i, subtask ->
        if (subtask.id in movedIds) {
            null
        } else {
            subtask.copy(subtaskCount = subtask.subtaskCount - removedFrom(subtasks.carriedBy(i)))
        }
    }
    return copy(subtasks = remaining, subtaskCount = subtaskCount - removedFrom(subtasks))
}

internal fun List<BoardCard>.nested(
    group: BoardCard,
    order: Map<Long, Int>,
    slot: SubtaskSlot? = null,
): List<BoardCard>? {
    val parentId = group.task.parent
    if (parentId <= 0) return null
    for ((rootIndex, root) in withIndex()) {
        val parentIndex = if (root.id == parentId) -1 else root.subtasks.indexOfFirst { it.id == parentId }
        if (parentIndex < 0 && root.id != parentId) continue
        val parent = if (parentIndex < 0) root else root.subtasks[parentIndex]
        if (parent.task.isCollapsed) return null
        val level = parent.level + 1
        val start = parentIndex + 1
        val end = if (parentIndex < 0) root.subtasks.size else start + root.subtasks.carriedBy(parentIndex).size
        val position = order[group.id]
        val index = if (slot != null) {
            slot.next?.let { next -> (start until end).firstOrNull { root.subtasks[it].id == next } } ?: end
        } else position?.let { p ->
            (start until end).firstOrNull { i ->
                root.subtasks[i].level == level && (order[root.subtasks[i].id] ?: Int.MAX_VALUE) > p
            }
        } ?: end
        val added = 1 + group.subtaskCount
        val ancestors = mutableSetOf<Int>()
        var ancestorLevel = level
        for (i in parentIndex downTo 0) {
            if (root.subtasks[i].level < ancestorLevel) {
                ancestors.add(i)
                ancestorLevel = root.subtasks[i].level
            }
        }
        val inserted = listOf(group.copy(level = level, subtasks = emptyList())) +
            group.subtasks.map { it.copy(level = it.level + level) }
        val subtasks = root.subtasks
            .mapIndexed { i, subtask -> if (i in ancestors) subtask.copy(subtaskCount = subtask.subtaskCount + added) else subtask }
            .toMutableList()
            .apply { addAll(index, inserted) }
        return toMutableList().apply {
            set(rootIndex, root.copy(subtasks = subtasks, subtaskCount = root.subtaskCount + added))
        }
    }
    return null
}

internal fun Map<BoardColumn, List<BoardCard>>.withDrop(
    drop: BoardDrop,
    order: Map<Long, Int> = emptyMap(),
): Map<BoardColumn, List<BoardCard>> {
    fun BoardCard.moved(): BoardCard {
        val task = task.task
        return copy(
            task = this.task.copy(
                task = when (drop.column) {
                    BoardColumn.TODO -> task.copy(status = Task.Status.NEEDS_ACTION, completionDate = 0)
                    BoardColumn.IN_PROGRESS -> task.copy(status = Task.Status.IN_PROCESS, completionDate = 0)
                    BoardColumn.DONE -> if (task.isCompleted) task else task.copy(completionDate = currentTimeMillis())
                }
            )
        )
    }
    val movedIds = (listOf(drop.card) + drop.carried).map { it.id }.toSet()
    val base = drop.card.level
    val moved = drop.card.moved().copy(
        level = 0,
        subtasks = drop.carried.map { it.moved().copy(level = it.level - base) },
    )
    val result = BoardColumn.entries.associateWith { column ->
        get(column).orEmpty()
            .filterNot { it.id in movedIds }
            .map { it.without(drop.card, movedIds) }
    }.toMutableMap()
    result.getValue(drop.column).nested(moved, order, drop.subtaskSlot)?.let {
        result[drop.column] = it
        return result
    }
    val target = result.getValue(drop.column).toMutableList()
    val index = if (drop.column == BoardColumn.DONE) 0 else drop.previous?.let { previous -> target.indexOfFirst { it.id == previous.id }.takeIf { it >= 0 }?.plus(1) }
        ?: drop.next?.let { next -> target.indexOfFirst { it.id == next.id }.takeIf { it >= 0 } }
        ?: target.size
    target.add(index, moved)
    result[drop.column] = target
    return result
}

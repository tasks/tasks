package org.tasks.tasklist

import com.todoroo.astrid.core.SortHelper
import org.tasks.data.TaskContainer
import org.tasks.time.DateTimeUtils2.currentTimeMillis
import org.tasks.time.startOfDay

class SectionedDataSource(
    tasks: List<TaskContainer> = emptyList(),
    disableHeaders: Boolean = false,
    val groupMode: Int = SortHelper.GROUP_NONE,
    val subtaskMode: Int = SortHelper.SORT_MANUAL,
    private val collapsed: Set<Long> = emptySet(),
    private val completedAtBottom: Boolean = true,
    private val tags: List<org.tasks.data.entity.TagData> = emptyList(),
    private val groupAscending: Boolean = true,
): List<UiItem> {
    private val tasks = tasks.toMutableList()

    private val tagParentTitles = mutableMapOf<Pair<Long, Long>, String>()
    private val sections = if (disableHeaders || groupMode == SortHelper.GROUP_NONE) {
        mutableMapOf<Int, AdapterSection>()
    } else if (SortHelper.isTagGroup(groupMode)) {
        getTagSections()
    } else {
        getSections()
    }

    fun getItem(position: Int): TaskContainer = tasks[sectionedPositionToPosition(position)]

    fun rowKey(position: Int): String = if (isHeader(position)) {
        "header_${getHeaderValue(position)}"
    } else if (SortHelper.isTagGroup(groupMode)) {
        "task_${getNearestHeader(position)}_${getItem(position).id}"
    } else {
        getItem(position).id.toString()
    }

    fun displayTitle(position: Int): String? {
        val task = getItem(position)
        if (!SortHelper.isTagGroup(groupMode)) return task.title
        val parent = tagParentTitles[getNearestHeader(position) to task.id]
        return if (parent == null) task.title else "${task.title.orEmpty()} · ↳ $parent"
    }

    fun getHeaderValue(position: Int): Long = getSection(position).value

    val groupsEnabled: Boolean
        get() = sections.isNotEmpty()

    fun isHeader(position: Int) = sections[position] != null

    private fun sectionedPositionToPosition(sectionedPosition: Int): Int {
        if (isHeader(sectionedPosition)) {
            return getSection(sectionedPosition).firstPosition
        }

        return sectionedPosition - sections.count { (_, section) ->
            section.sectionedPosition <= sectionedPosition
        }
    }

    val taskCount: Int
        get() = tasks.size

    override val size: Int
        get() = tasks.size + sections.size

    override fun get(index: Int) =
        sections[index]
            ?.let { UiItem.Header(it.value, it.collapsed) }
            ?: UiItem.Task(getItem(index))

    override fun isEmpty() = size == 0

    override fun iterator(): Iterator<UiItem> {
        return object : Iterator<UiItem> {
            private var index = 0
            override fun hasNext() = index < size
            override fun next(): UiItem = get(index++)
        }
    }

    override fun listIterator(): ListIterator<UiItem> {
        TODO("Not yet implemented")
    }

    override fun listIterator(index: Int): ListIterator<UiItem> {
        TODO("Not yet implemented")
    }

    override fun subList(fromIndex: Int, toIndex: Int): List<UiItem> {
        return iterator().asSequence().drop(fromIndex).take(toIndex - fromIndex).toList()
    }

    override fun lastIndexOf(element: UiItem): Int {
        TODO("Not yet implemented")
    }

    override fun indexOf(element: UiItem): Int {
        TODO("Not yet implemented")
    }

    override fun containsAll(elements: Collection<UiItem>): Boolean {
        TODO("Not yet implemented")
    }

    override fun contains(element: UiItem): Boolean {
        TODO("Not yet implemented")
    }

    fun getSection(position: Int): AdapterSection = sections[position]!!

    fun add(position: Int, task: TaskContainer) = tasks.add(sectionedPositionToPosition(position), task)

    fun removeAt(position: Int): TaskContainer = tasks.removeAt(sectionedPositionToPosition(position))

    private fun getTagSections(): MutableMap<Int, AdapterSection> {
        val groups = TagGrouping.group(tasks, tags, groupMode, groupAscending, completedAtBottom)
        val tagColors = tags.associate { it.id to it.color }
        tasks.clear()
        val headers = groups.map { group ->
            val section = AdapterSection(tasks.size, group.id, 0, group.id in collapsed, group.title, tagColors[group.id]?.takeIf { it != 0 })
            if (!section.collapsed) {
                group.rows.forEach { row ->
                    tasks.add(row.task)
                    row.parentTitle?.let { tagParentTitles[group.id to row.task.id] = it }
                }
            }
            section
        }
        return setSections(headers)
    }

    private fun getSections(): MutableMap<Int, AdapterSection> {
        val sections = ArrayList<AdapterSection>()
        val startOfToday = currentTimeMillis().startOfDay()
        for (i in tasks.indices) {
            val task = tasks[i]
            val sortGroup = task.sortGroup
            val header = if (completedAtBottom && task.parentComplete) {
                HEADER_COMPLETED
            } else if (sortGroup == null) {
                continue
            } else {
                sectionHeader(sortGroup, groupMode, startOfToday)
            }
            val isCollapsed = collapsed.contains(header)
            if (i == 0) {
                sections.add(AdapterSection(i, header, 0, isCollapsed))
            } else {
                val previousTask = tasks[i - 1]
                val previous = previousTask.sortGroup ?: 0L
                when {
                    completedAtBottom && task.parentComplete -> {
                        if (!previousTask.parentComplete) {
                            sections.add(AdapterSection(i, header, 0, isCollapsed))
                        }
                    }
                    groupMode == SortHelper.SORT_LIST ||
                    groupMode == SortHelper.SORT_IMPORTANCE ->
                        if (header != previous) {
                            sections.add(AdapterSection(i, header, 0, isCollapsed))
                        }
                    groupMode == SortHelper.SORT_DUE -> {
                        val previousOverdue = previous in 1..<startOfToday
                        val currentOverdue = header == HEADER_OVERDUE
                        if (
                            ((currentOverdue != previousOverdue) ||
                                    (!currentOverdue && header != previous.startOfDay()))
                        ) {
                            sections.add(AdapterSection(i, header, 0, isCollapsed))
                        }
                    }
                    groupMode == SortHelper.SORT_START -> {
                        if (
                            previous == 0L && header != 0L ||
                            header != previous.startOfDay()
                        ) {
                            sections.add(AdapterSection(i, header, 0, isCollapsed))
                        }
                    }
                    else -> if (previous > 0 && header != previous.startOfDay()) {
                        sections.add(AdapterSection(i, header, 0, isCollapsed))
                    }
                }
            }
        }

        var adjustment = 0
        for (i in sections.indices) {
            val section = sections[i]
            section.firstPosition -= adjustment
            if (section.collapsed) {
                val next = sections.getOrNull(i + 1)?.firstPosition?.minus(adjustment) ?: tasks.size
                tasks.subList(section.firstPosition, next).clear()
                adjustment += next - section.firstPosition
            }
        }

        return setSections(sections)
    }

    private fun setSections(newSections: List<AdapterSection>): MutableMap<Int, AdapterSection> {
        val sections = mutableMapOf<Int, AdapterSection>()
        newSections.forEachIndexed { index, section ->
            section.sectionedPosition = section.firstPosition + index
            sections[section.sectionedPosition] = section
        }
        return sections
    }

    fun moveSection(toPosition: Int, offset: Int) {
        val old = sections.remove(toPosition)!!
        val newSectionedPosition = old.sectionedPosition + offset
        val previousSection = if (isHeader(newSectionedPosition - 1)) sections[newSectionedPosition - 1] else null
        val newFirstPosition = previousSection?.firstPosition ?: (old.firstPosition + offset)
        val new = AdapterSection(newFirstPosition, old.value, newSectionedPosition, old.collapsed, old.header, old.tagColor)
        sections[new.sectionedPosition] = new
    }

    tailrec fun getNearestHeader(sectionedPosition: Int): Long =
        if (sectionedPosition < 0) {
            -1
        } else if (isHeader(sectionedPosition)) {
            getHeaderValue(sectionedPosition)
        } else {
            getNearestHeader(sectionedPosition - 1)
        }

    fun getSectionValues(): List<Long> = sections.entries.sortedBy { it.key }.map { it.value.value }

    suspend fun formatHeaders(format: suspend (Long) -> String?) {
        sections.values.forEach { if (!SortHelper.isTagGroup(groupMode) || it.header == null) it.header = format(it.value) }
    }

    companion object {
        const val HEADER_OVERDUE = -1L
        const val HEADER_COMPLETED = -2L

        fun sectionHeader(sortGroup: Long, groupMode: Int, startOfToday: Long): Long = when {
            groupMode == SortHelper.SORT_LIST || groupMode == SortHelper.SORT_IMPORTANCE || sortGroup == 0L ->
                sortGroup
            groupMode == SortHelper.SORT_DUE && sortGroup < startOfToday -> HEADER_OVERDUE
            else -> sortGroup.startOfDay()
        }
    }
}
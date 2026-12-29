package org.tasks.widget

import android.content.Context
import androidx.core.content.ContextCompat
import android.content.Intent
import android.text.format.Formatter
import android.view.View
import android.widget.RemoteViews
import androidx.core.widget.RemoteViewsCompat.RemoteCollectionItems
import com.todoroo.andlib.utility.AndroidUtilities.atLeastAndroid16
import com.todoroo.astrid.core.SortHelper
import com.todoroo.astrid.subtasks.SubtasksHelper
import org.tasks.BuildConfig
import org.tasks.R
import org.tasks.data.TaskContainer
import org.tasks.data.TaskListQuery.getQuery
import org.tasks.data.dao.TaskDao
import org.tasks.data.hasNotes
import org.tasks.data.isHidden
import org.tasks.data.isOverdue
import org.tasks.extensions.Context.is24HourFormat
import org.tasks.extensions.estimateParcelSize
import org.tasks.extensions.setBackgroundResource
import org.tasks.extensions.setColorFilter
import org.tasks.extensions.setMaxLines
import org.tasks.extensions.setTextSize
import org.tasks.extensions.strikethrough
import org.tasks.filters.AstridOrderingFilter
import org.tasks.filters.Filter
import org.tasks.kmp.org.tasks.themes.ColorProvider.priorityColor
import org.tasks.kmp.org.tasks.time.DateStyle
import org.tasks.kmp.org.tasks.time.DateFormatter
import org.tasks.kmp.formatTime
import org.tasks.markdown.Markdown
import org.tasks.tasklist.AdapterSection
import org.tasks.tasklist.HeaderFormatter
import org.tasks.tasklist.SectionedDataSource
import org.tasks.tasklist.headerColor
import org.tasks.time.DateTimeUtils2.currentTimeMillis
import org.tasks.time.startOfDay
import org.tasks.ui.CheckBoxProvider.Companion.getCheckboxRes
import timber.log.Timber
import kotlin.math.max

internal class TasksWidgetBuilder(
    private val subtasksHelper: SubtasksHelper,
    private val widgetPreferences: WidgetPreferences,
    private val filter: Filter,
    private val context: Context,
    private val widgetId: Int,
    private val taskDao: TaskDao,
    private val chipProvider: WidgetChipProvider,
    private val markdown: Markdown,
    private val headerFormatter: HeaderFormatter,
) {
    private val indentPadding = (20 * context.resources.displayMetrics.density).toInt()
    private val settings = widgetPreferences.getWidgetListSettings()
    private val hPad = context.resources.getDimension(R.dimen.widget_padding).toInt()
    private val disableGroups = !filter.supportsSorting()
            || (filter.supportsManualSort() && widgetPreferences.isManualSort)
            || (filter is AstridOrderingFilter && widgetPreferences.isAstridSort)
    private val onSurface = context.getColor(if (settings.isDark) R.color.white_87 else R.color.black_87)
    private val onSurfaceVariant = context.getColor(if (settings.isDark) R.color.white_60 else R.color.black_60)

    init {
        chipProvider.isDark = settings.isDark
    }

    private fun buildFooter(): RemoteViews {
        return RemoteViews(BuildConfig.APPLICATION_ID, R.layout.widget_footer).apply {
            setTextSize(R.id.widget_view_more, settings.textSize)
            setTextColor(R.id.widget_view_more, onSurface)
            setOnClickFillInIntent(
                R.id.widget_view_more,
                Intent(WidgetClickActivity.OPEN_TASK_LIST)
                    .putExtra(WidgetClickActivity.EXTRA_WIDGET, widgetId)
            )
        }
    }

    private fun buildHeader(section: AdapterSection): RemoteViews {
        val sortGroup = section.value
        val header: String? = if (filter.supportsSorting()) section.header else null
        return RemoteViews(BuildConfig.APPLICATION_ID, R.layout.widget_header).apply {
            setTextViewText(R.id.header, header)
            setImageViewResource(
                R.id.arrow, if (section.collapsed) {
                    R.drawable.ic_keyboard_arrow_down_black_18dp
                } else {
                    R.drawable.ic_keyboard_arrow_up_black_18dp
                }
            )
            setColorFilter(R.id.arrow, onSurfaceVariant)
            setTextColor(
                R.id.header,
                section.headerColor(
                    context,
                    settings.groupMode,
                    ContextCompat.getColor(context, if (settings.isDark) R.color.white_60 else R.color.black_60)
                )
            )
            if (!settings.showDividers) {
                setViewVisibility(R.id.divider, View.GONE)
            }
            setOnClickFillInIntent(
                R.id.row,
                Intent(WidgetClickActivity.TOGGLE_GROUP)
                    .putExtra(WidgetClickActivity.EXTRA_WIDGET, widgetId)
                    .putExtra(WidgetClickActivity.EXTRA_GROUP, sortGroup)
                    .putExtra(WidgetClickActivity.EXTRA_COLLAPSED, !section.collapsed)
            )
        }
    }

    private fun buildUpdate(
        taskContainer: TaskContainer,
        dateFormatter: DateFormatter,
    ): RemoteViews? {
        return try {
            val task = taskContainer.task
            val textColorTitle = when {
                task.isHidden -> onSurfaceVariant
                task.isCompleted -> onSurfaceVariant
                !settings.showDueDates && task.isOverdue -> context.getColor(R.color.overdue)
                else -> onSurface
            }
            RemoteViews(BuildConfig.APPLICATION_ID, R.layout.widget_row).apply {
                strikethrough(R.id.widget_text, task.isCompleted)
                setTextSize(R.id.widget_text, settings.textSize)
                if (settings.showDueDates) {
                    formatDueDate(this, taskContainer, dateFormatter)
                } else {
                    setViewVisibility(R.id.widget_due_bottom, View.GONE)
                    setViewVisibility(R.id.widget_due_end, View.GONE)
                }
                if (settings.showFullTaskTitle) {
                    setMaxLines(R.id.widget_text, Int.MAX_VALUE)
                }
                setTextViewText(
                    R.id.widget_text,
                    markdown.toMarkdown(task.title)
                )
                setTextColor(R.id.widget_text, textColorTitle)
                if (settings.showDescription && task.hasNotes()) {
                    setTextSize(R.id.widget_description, settings.textSize)
                    setTextColor(R.id.widget_description, onSurfaceVariant)
                    setTextViewText(
                        R.id.widget_description,
                        markdown.toMarkdown(task.notes)
                    )
                    setViewVisibility(R.id.widget_description, View.VISIBLE)
                    if (settings.showFullDescription) {
                        setMaxLines(R.id.widget_description, Int.MAX_VALUE)
                    }
                } else {
                    setViewVisibility(R.id.widget_description, View.GONE)
                }
                setOnClickFillInIntent(
                    R.id.widget_row,
                    Intent(WidgetClickActivity.EDIT_TASK)
                        .putExtra(WidgetClickActivity.EXTRA_TASK_ID, task.id)
                        .putExtra(WidgetClickActivity.EXTRA_WIDGET, widgetId)
                )
                if (settings.showCheckboxes) {
                    setViewPadding(
                        R.id.widget_complete_box,
                        hPad,
                        settings.vPad,
                        hPad,
                        settings.vPad
                    )
                    setImageViewResource(R.id.widget_complete_box, task.getCheckboxRes())
                    setColorFilter(R.id.widget_complete_box, priorityColor(task.priority))
                    setOnClickFillInIntent(
                        R.id.widget_complete_box,
                        Intent(WidgetClickActivity.COMPLETE_TASK)
                            .putExtra(WidgetClickActivity.EXTRA_TASK_ID, task.id)
                            .putExtra(WidgetClickActivity.EXTRA_COMPLETED, !task.isCompleted)
                            .putExtra(WidgetClickActivity.EXTRA_WIDGET, widgetId)
                    )
                } else {
                    setViewPadding(R.id.widget_complete_box, hPad, 0, 0, 0)
                    setBackgroundResource(R.id.widget_complete_box, 0)
                    setImageViewResource(R.id.widget_complete_box, 0)
                }
                setViewPadding(R.id.top_padding, 0, settings.vPad, 0, 0)
                setViewPadding(R.id.bottom_padding, 0, settings.vPad, 0, 0)
                if (!settings.showDividers) {
                    setViewVisibility(R.id.divider, View.GONE)
                }
                removeAllViews(R.id.chips)
                if (settings.showSubtaskChips && taskContainer.hasChildren()) {
                    val chip = chipProvider.getSubtaskChip(taskContainer)
                    addView(R.id.chips, chip)
                    setOnClickFillInIntent(
                        R.id.chip,
                        Intent(WidgetClickActivity.TOGGLE_SUBTASKS)
                            .putExtra(WidgetClickActivity.EXTRA_TASK_ID, task.id)
                            .putExtra(
                                WidgetClickActivity.EXTRA_COLLAPSED,
                                !taskContainer.isCollapsed
                            )
                            .putExtra(WidgetClickActivity.EXTRA_WIDGET, widgetId)
                    )
                }
                if (taskContainer.task.isHidden && settings.showStartChips) {
                    val sortByDate = settings.groupMode == SortHelper.SORT_START && !disableGroups
                    chipProvider
                        .getStartDateChip(taskContainer, settings.showFullDate, sortByDate, dateFormatter)
                        ?.let { addView(R.id.chips, it) }
                }
                if (taskContainer.hasLocation() && settings.showPlaceChips) {
                    chipProvider
                        .getPlaceChip(filter, taskContainer)
                        ?.let { addView(R.id.chips, it) }
                }
                if (!taskContainer.hasParent() && settings.showListChips) {
                    chipProvider
                        .getListChip(filter, taskContainer)
                        ?.let { addView(R.id.chips, it) }
                }
                if (settings.showTagChips && taskContainer.tagsString?.isNotBlank() == true) {
                    chipProvider
                        .getTagChips(filter, taskContainer)
                        .forEach { addView(R.id.chips, it) }
                }
                val startPad = taskContainer.indent * indentPadding
                setViewPadding(R.id.widget_row, startPad, 0, 0, 0)
            }
        } catch (e: Exception) {
            Timber.e(e)
            null
        }
    }

    private suspend fun getQuery(filter: Filter): String {
        subtasksHelper.applySubtasksToWidgetFilter(filter, widgetPreferences)
        return getQuery(widgetPreferences, filter, MAX_ITEMS)
    }

    private fun formatDueDate(
        row: RemoteViews,
        task: TaskContainer,
        dateFormatter: DateFormatter,
    ) = with(row) {
        val dueDateRes = if (settings.endDueDate) R.id.widget_due_end else R.id.widget_due_bottom
        setViewVisibility(
            if (settings.endDueDate) R.id.widget_due_bottom else R.id.widget_due_end,
            View.GONE
        )
        val hasDueDate = task.hasDueDate()
        val endPad = if (hasDueDate && settings.endDueDate) 0 else hPad
        setViewPadding(R.id.widget_text, 0, 0, endPad, 0)
        if (hasDueDate) {
            if (settings.endDueDate) {
                setViewPadding(R.id.widget_due_end, hPad, settings.vPad, hPad, settings.vPad)
            }
            setViewVisibility(dueDateRes, View.VISIBLE)
            val text = if (
                settings.groupMode == SortHelper.SORT_DUE &&
                (task.sortGroup ?: 0L) >= currentTimeMillis().startOfDay() &&
                !disableGroups
            ) {
                task.takeIf { it.hasDueTime() }?.let {
                    dateFormatter.time(task.dueDate)
                }
            } else {
                dateFormatter.relativeDateTime(
                    task.dueDate,
                    alwaysDisplayFullDate = settings.showFullDate
                )
            }
            setTextViewText(dueDateRes, text)
            setTextColor(
                dueDateRes,
                if (task.task.isOverdue) context.getColor(R.color.overdue) else onSurfaceVariant
            )
            setTextSize(dueDateRes, max(10f, settings.textSize - 2))
            setOnClickFillInIntent(
                dueDateRes,
                Intent(WidgetClickActivity.RESCHEDULE_TASK)
                    .putExtra(WidgetClickActivity.EXTRA_TASK_ID, task.id)
                    .putExtra(WidgetClickActivity.EXTRA_WIDGET, widgetId)
            )
        } else {
            setViewVisibility(dueDateRes, View.GONE)
        }
    }

    suspend fun buildItems(): RemoteCollectionItems {
        var totalParcelSize = 0
        val dateFormatter = DateFormatter.create(context.is24HourFormat)
        val collapsed = widgetPreferences.collapsed
        val tasks = SectionedDataSource(
            taskDao.fetchTasks(getQuery(filter)),
            disableGroups,
            settings.groupMode,
            widgetPreferences.subtaskMode,
            collapsed,
            widgetPreferences.completedTasksAtBottom,
            widgetPreferences.groupOverdue,
        )
        if (filter.supportsSorting()) {
            tasks.formatHeaders {
                headerFormatter.headerString(
                    value = it,
                    dateFormatter = dateFormatter,
                    groupMode = settings.groupMode,
                    alwaysDisplayFullDate = settings.showFullDate,
                    style = DateStyle.MEDIUM,
                    compact = settings.compact,
                )
            }
        }
        collapsed.toMutableSet().let {
            if (it.retainAll(tasks.getSectionValues().toSet())) {
                widgetPreferences.collapsed = it
            }
        }
        val hasMoreItems = tasks.taskCount >= MAX_ITEMS
        Timber.d("buildItems loaded ${tasks.size} items for widget $widgetId")

        data class WidgetItem(val id: Long, val view: RemoteViews, val isHeader: Boolean)
        val items = mutableListOf<WidgetItem>()
        var truncated = false
        val maxToDisplay = if (hasMoreItems) tasks.size - 1 else tasks.size

        for (position in 0 until tasks.size) {
            if (items.size >= maxToDisplay) {
                truncated = true
                break
            }
            val isHeader = tasks.isHeader(position)
            val id = if (isHeader) {
                tasks.getSection(position).value
            } else {
                tasks.getItem(position).id
            }
            val view = if (isHeader) {
                buildHeader(tasks.getSection(position))
            } else {
                buildUpdate(tasks.getItem(position), dateFormatter)
            } ?: continue

            val viewSize = view.estimateParcelSize()
            if (totalParcelSize + viewSize > MAX_PARCEL_SIZE) {
                Timber.d("Stopping at position $position due to size limit")
                truncated = true
                break
            }

            items.add(WidgetItem(id, view, isHeader))
            totalParcelSize += viewSize
        }

        val builder = RemoteCollectionItems.Builder()
            .setHasStableIds(true)
            .setViewTypeCount(VIEW_TYPE_COUNT)

        items.forEach { builder.addItem(it.id, it.view) }

        if (truncated) {
            builder.addItem(FOOTER_ID, buildFooter())
        }

        Timber.d("Built ${items.size} items, totalSize=${Formatter.formatShortFileSize(context, totalParcelSize.toLong())}, truncated=$truncated")

        return builder.build()
    }

    companion object {
        const val VIEW_TYPE_COUNT = 3
        const val MAX_ITEMS = 100
        val MAX_PARCEL_SIZE = if (atLeastAndroid16()) 200_000 else Int.MAX_VALUE
        const val FOOTER_ID = 0L
    }
}

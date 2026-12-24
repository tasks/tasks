package org.tasks.tasklist

import android.app.Activity
import android.graphics.Paint
import android.util.DisplayMetrics
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.MarginLayoutParams
import android.widget.TextView
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.recyclerview.widget.RecyclerView
import com.todoroo.astrid.core.SortHelper.SORT_DUE
import com.todoroo.astrid.core.SortHelper.SORT_LIST
import com.todoroo.astrid.core.SortHelper.SORT_START
import com.todoroo.astrid.ui.CheckableImageView
import androidx.core.graphics.ColorUtils
import com.google.android.material.color.MaterialColors
import org.tasks.R
import org.tasks.compose.chips.ChipGroup
import org.tasks.compose.chips.FilterChip
import org.tasks.compose.StartDateChip
import org.tasks.compose.chips.SubtaskChip
import org.tasks.data.INDENT_STEP_DP
import org.tasks.data.TaskContainer
import org.tasks.data.hasNotes
import org.tasks.data.isHidden
import org.tasks.data.isOverdue
import org.tasks.databinding.TaskAdapterRowBinding
import org.tasks.dialogs.Linkify
import org.tasks.extensions.Context.is24HourFormat
import org.tasks.filters.CaldavFilter
import org.tasks.filters.Filter
import org.tasks.filters.PlaceFilter
import org.tasks.filters.TagFilter
import org.tasks.kmp.org.tasks.time.DateFormatter
import org.tasks.kmp.formatTime
import org.tasks.markdown.Markdown
import org.tasks.preferences.Preferences
import org.tasks.themes.TasksIcons
import org.tasks.themes.TasksTheme
import org.tasks.themes.Theme
import org.tasks.time.DateTimeUtils2.currentTimeMillis
import org.tasks.time.startOfDay
import org.tasks.ui.CheckBoxProvider
import org.tasks.ui.ChipProvider
import kotlin.math.max
import kotlin.math.roundToInt

class TaskViewHolder internal constructor(
    private val context: Activity,
    binding: TaskAdapterRowBinding,
    private val preferences: Preferences,
    fontSize: Int,
    private val chipProvider: ChipProvider,
    private val checkBoxProvider: CheckBoxProvider,
    private val textColorOverdue: Int,
    private val callback: ViewHolderCallbacks,
    private val metrics: DisplayMetrics,
    private val background: Int,
    private val selectedColor: Int,
    private val rowPaddingDp: Int,
    private val rowPaddingPx: Int,
    private val linkify: Linkify,
    private val markdown: Markdown,
    private val theme: Theme,
    private val dateFormatter: DateFormatter,
) : RecyclerView.ViewHolder(binding.root) {
    private val row: ViewGroup = binding.row
    private val dueDate: TextView = binding.dueDate.apply {
        setOnClickListener { changeDueDate() }
    }
    private val rowBody: ViewGroup = binding.rowBody.apply {
        setOnClickListener { callback.onClick(this@TaskViewHolder) }
        setOnLongClickListener { callback.onLongPress(this@TaskViewHolder) }
    }
    private val nameView: TextView = binding.title
    private val description: TextView = binding.description
    private val completeBox: CheckableImageView = binding.completeBox.apply {
        setOnClickListener { onCompleteBoxClick() }
    }
    private val chipGroup: ComposeView = binding.chipGroup
    private val debugDirty: View = binding.debugDirty
    private val alwaysDisplayFullDate: Boolean = preferences.alwaysDisplayFullDate

    lateinit var task: TaskContainer

    var indent = 0
        set(value) {
            field = value
            val indentSize = getIndentSize(value)
            val layoutParams = row.layoutParams as MarginLayoutParams
            layoutParams.marginStart = indentSize
            row.layoutParams = layoutParams
        }

    var selected = false
        set(value) {
            field = value
            updateBackground()
        }

    var moving = false
        set(value) {
            field = value
            updateBackground()
        }

    var minIndent = 0
        set(value) {
            field = value
            if (task.targetIndent < value) {
                task.targetIndent = value
            }
        }

    var maxIndent = 0
        set(value) {
            field = value
            if (task.targetIndent > value) {
                task.targetIndent = value
            }
        }

    private fun setTopPadding(padding: Int, vararg views: View) {
        for (v in views) {
            v.setPaddingRelative(v.paddingStart, padding, v.paddingEnd, v.paddingBottom)
        }
    }

    private fun setBottomPadding(padding: Int, vararg views: View) {
        for (v in views) {
            v.setPaddingRelative(v.paddingStart, v.paddingTop, v.paddingEnd, padding)
        }
    }
    
    private fun updateBackground() {
        if (selected || moving) {
            rowBody.setBackgroundColor(selectedColor)
        } else {
            rowBody.setBackgroundResource(background)
            rowBody.background?.jumpToCurrentState()
        }
    }

    val shiftSize: Float
        get() = INDENT_STEP_DP * metrics.density

    private fun getIndentSize(indent: Int) = (indent * shiftSize).roundToInt()

    fun bindView(task: TaskContainer, filter: Filter, sortMode: Int, isDirty: Boolean = false, dirtyColor: Int = 0, displayTitle: String? = task.title) {
        this.task = task
        if (isDirty) {
            debugDirty.setBackgroundColor(dirtyColor)
            debugDirty.visibility = View.VISIBLE
        } else {
            debugDirty.visibility = View.GONE
        }
        indent = task.indent
        markdown.setMarkdown(nameView, displayTitle)
        setupTitleAndCheckbox()
        setupDueDate(sortMode == SORT_DUE)
        setupChips(
            filter = filter,
            sortByStartDate = sortMode == SORT_START,
            sortByList = sortMode == SORT_LIST
        )
        if (preferences.getBoolean(R.string.p_show_description, true)) {
            markdown.setMarkdown(description, task.notes)
            description.visibility = if (task.task.hasNotes()) View.VISIBLE else View.GONE
        }
        if (markdown.enabled || preferences.getBoolean(R.string.p_linkify_task_list, false)) {
            if (!markdown.enabled) {
                Linkify.safeLinkify(nameView)
                Linkify.safeLinkify(description)
            }
            linkify.setMovementMethod(
                nameView,
                linkClickHandler = { url -> callback.onLinkClicked(this, url) },
                rowClickHandler = { callback.onClick(this) }
            )
            linkify.setMovementMethod(
                description,
                linkClickHandler = { url -> callback.onLinkClicked(this, url) },
                rowClickHandler = { callback.onClick(this) }
            )
            nameView.setOnLongClickListener { callback.onLongPress(this) }
            description.setOnLongClickListener { callback.onLongPress(this) }
        }
        when {
            chipGroup.visibility == View.VISIBLE -> {
                setBottomPadding(0, description, nameView)
            }
            description.visibility == View.VISIBLE -> {
                setBottomPadding(rowPaddingPx, description)
                setBottomPadding(0, nameView)
            }
            else -> {
                setBottomPadding(rowPaddingPx, nameView)
            }
        }
    }

    private fun setupTitleAndCheckbox() {
        val onSurface = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, 0)
        val onSurfaceDim = ColorUtils.setAlphaComponent(onSurface, 0x61)
        if (task.isCompleted) {
            nameView.setTextColor(onSurfaceDim)
            nameView.paintFlags = nameView.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        } else {
            nameView.setTextColor(if (task.task.isHidden) onSurfaceDim else onSurface)
            nameView.paintFlags = nameView.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
        }
        completeBox.isChecked = task.isCompleted
        completeBox.setImageDrawable(checkBoxProvider.getCheckBox(task.task))
        completeBox.invalidate()
    }

    private fun setupDueDate(sortByDueDate: Boolean) {
        if (task.hasDueDate()) {
            if (task.task.isOverdue) {
                dueDate.setTextColor(textColorOverdue)
            } else {
                dueDate.setTextColor(MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0))
            }
            val dateValue: String? = if (sortByDueDate
                    && (task.sortGroup ?: 0) >= currentTimeMillis().startOfDay()
            ) {
                task.takeIf { it.hasDueTime() }?.let {
                    dateFormatter.time(task.dueDate)
                }
            } else {
                dateFormatter.relativeDateTime(
                    task.dueDate,
                    alwaysDisplayFullDate = alwaysDisplayFullDate
                )
            }
            dueDate.text = dateValue
            dueDate.visibility = View.VISIBLE
        } else {
            dueDate.visibility = View.GONE
        }
    }

    private fun setupChips(filter: Filter, sortByStartDate: Boolean, sortByList: Boolean) {
        val id = task.id
        val children = task.children
        val chipCount = task.chipCount
        val collapsed = task.isCollapsed
        val isHidden = task.task.isHidden
        val sortGroup = task.sortGroup
        val startDate = task.task.hideUntil
        val place = task.location?.place
        val list = task.caldav
        val tagsString = task.tagsString
        val appearance = preferences.getIntegerFromString(R.string.p_chip_appearance, 0)
        val showText = appearance != 2
        val showIcon = appearance != 1
        val toggleSubtasks = { task: Long, collapsed: Boolean -> callback.toggleSubtasks(task, collapsed) }
        val onClick = { it: Filter -> callback.onClick(it) }
        chipGroup.setContent {
            TasksTheme(
                theme = theme.themeBase.index,
                primary = theme.themeColor.primaryColor,
            ) {
                ChipGroup(
                    modifier = Modifier.padding(
                        end = 16.dp,
                        bottom = rowPaddingDp.dp
                    )
                ) {
                    if (children > 0 && remember { preferences.showSubtaskChip }) {
                        SubtaskChip(
                            collapsed = collapsed,
                            children = chipCount,
                            onClick = { toggleSubtasks(id, !collapsed) }
                        )
                    }
                    if (
                        isHidden &&
                        remember { preferences.showStartDateChip } &&
                        startDate != task.dueDate &&
                        startDate != task.dueDate.startOfDay()
                    ) {
                        StartDateChip(
                            sortGroup = sortGroup,
                            startDate = startDate,
                            compact = !showText,
                            timeOnly = sortByStartDate,
                            colorProvider = { chipProvider.getColor(it) },
                            dateFormatter = dateFormatter,
                        )
                    }
                    if (place != null && filter !is PlaceFilter && remember { preferences.showPlaceChip }) {
                        FilterChip(
                            filter = PlaceFilter(place),
                            defaultIcon = TasksIcons.PLACE,
                            onClick = onClick,
                            showText = showText,
                            showIcon = showIcon,
                            colorProvider = { chipProvider.getColor(it) },
                        )
                    }

                    if (
                        indent == 0 &&
                        !sortByList &&
                        preferences.showListChip &&
                        filter !is CaldavFilter
                    ) {
                        remember(list, chipProvider.lists.listsCount) {
                            chipProvider.lists.getCaldavList(list)
                        }?.let {
                            FilterChip(
                                filter = it,
                                defaultIcon = TasksIcons.LIST,
                                onClick = onClick,
                                showText = showText,
                                showIcon = showIcon,
                                colorProvider = { chipProvider.getColor(it) },
                            )
                        }
                    }
                    if (!tagsString.isNullOrBlank() && remember { preferences.showTagChip }) {
                        remember(tagsString, filter, chipProvider.lists.tagsVersion) {
                            val tags = tagsString.split(",").toHashSet()
                            if (filter is TagFilter) {
                                tags.remove(filter.uuid)
                            }
                            tags.mapNotNull { chipProvider.lists.getTag(it) }
                                .sortedBy(TagFilter::title)
                        }
                            .forEach {
                                FilterChip(
                                    filter = it,
                                    defaultIcon = TasksIcons.LABEL,
                                    onClick = onClick,
                                    showText = showText,
                                    showIcon = showIcon,
                                    colorProvider = { chipProvider.getColor(it) },
                                )
                            }
                    }
                }
            }
        }
    }

    private fun onCompleteBoxClick() {
        val newState = completeBox.isChecked
        if (newState != task.isCompleted) {
            callback.onCompletedTask(task, newState)
        }

        // set check box to actual action item state
        setupTitleAndCheckbox()
    }

    private fun changeDueDate() {
        callback.onChangeDueDate(task)
    }

    interface ViewHolderCallbacks {
        fun onCompletedTask(task: TaskContainer, newState: Boolean)
        fun onLinkClicked(vh: TaskViewHolder, url: String): Boolean
        fun onClick(taskViewHolder: TaskViewHolder)
        fun onClick(filter: Filter)
        fun toggleSubtasks(task: Long, collapsed: Boolean)
        fun onLongPress(taskViewHolder: TaskViewHolder): Boolean
        fun onChangeDueDate(task: TaskContainer)
    }

    init {
        if (preferences.getBoolean(R.string.p_fullTaskTitle, false)) {
            nameView.maxLines = Int.MAX_VALUE
            nameView.isSingleLine = false
            nameView.ellipsize = null
        }
        if (preferences.getBoolean(R.string.p_show_full_description, false)) {
            description.maxLines = Int.MAX_VALUE
            description.isSingleLine = false
            description.ellipsize = null
        }
        setTopPadding(rowPaddingPx, nameView, completeBox, dueDate)
        setBottomPadding(rowPaddingPx, completeBox, dueDate)
        nameView.textSize = fontSize.toFloat()
        description.textSize = fontSize.toFloat()
        val fontSizeDetails = max(10, fontSize - 2)
        dueDate.textSize = fontSizeDetails.toFloat()
        with(binding.root) {
            tag = this@TaskViewHolder
            for (i in 0 until childCount) {
                getChildAt(i).tag = this@TaskViewHolder
            }
        }
    }
}
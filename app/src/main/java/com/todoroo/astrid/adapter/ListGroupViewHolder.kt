package com.todoroo.astrid.adapter

import android.view.View
import androidx.compose.material3.MaterialTheme
import androidx.recyclerview.widget.RecyclerView
import org.tasks.compose.components.TasksIcon
import org.tasks.databinding.FilterAdapterRowBinding
import org.tasks.filters.ListGroupHeader
import org.tasks.themes.TasksIcons

/** A list group row in Customize drawer: folder icon and name; its lists follow, indented. */
class ListGroupViewHolder internal constructor(itemView: View) : RecyclerView.ViewHolder(itemView) {

    private val binding = FilterAdapterRowBinding.bind(itemView)

    lateinit var group: ListGroupHeader
        private set

    init {
        binding.icon.setContent {
            TasksIcon(label = TasksIcons.FOLDER, tint = MaterialTheme.colorScheme.onSurface)
        }
        binding.text.checkMarkDrawable = null
        binding.size.visibility = View.INVISIBLE
        binding.shareIndicator.visibility = View.GONE
    }

    fun bind(group: ListGroupHeader) {
        this.group = group
        binding.text.text = group.group.name
    }

    fun setMoving(moving: Boolean) {
        itemView.isSelected = moving
    }
}

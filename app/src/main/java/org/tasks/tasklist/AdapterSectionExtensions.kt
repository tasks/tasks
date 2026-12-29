package org.tasks.tasklist

import android.content.Context
import androidx.core.content.ContextCompat
import com.google.android.material.color.MaterialColors
import com.todoroo.astrid.core.SortHelper.SORT_DUE
import com.todoroo.astrid.core.SortHelper.SORT_START
import org.tasks.R
import org.tasks.date.DateTimeUtils.toDateTime
import org.tasks.tasklist.SectionedDataSource.Companion.HEADER_OVERDUE

fun AdapterSection.headerColor(
    context: Context,
    groupMode: Int,
    textColor: Int = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0)
) =
    if ((groupMode == SORT_DUE || groupMode == SORT_START)
        && (value == HEADER_OVERDUE || value > 0 && value.toDateTime().plusDays(1).startOfDay().isBeforeNow)
    ) {
        ContextCompat.getColor(context, R.color.overdue)
    } else {
        textColor
    }

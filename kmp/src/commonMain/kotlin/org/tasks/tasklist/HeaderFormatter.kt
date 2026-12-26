package org.tasks.tasklist

import co.touchlab.kermit.Logger
import com.todoroo.astrid.core.SortHelper
import jakarta.inject.Inject
import jakarta.inject.Singleton
import kotlinx.coroutines.CancellationException
import org.tasks.filters.CaldavListCache
import org.tasks.data.dao.TagDataDao
import org.tasks.data.entity.TagData
import tasks.kmp.generated.resources.group_tags_untagged
import org.tasks.kmp.org.tasks.time.DateFormatter
import org.tasks.kmp.org.tasks.time.DateStyle
import org.tasks.resources.getString
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.completed
import tasks.kmp.generated.resources.filter_high_priority
import tasks.kmp.generated.resources.filter_low_priority
import tasks.kmp.generated.resources.filter_medium_priority
import tasks.kmp.generated.resources.filter_no_priority
import tasks.kmp.generated.resources.filter_overdue
import tasks.kmp.generated.resources.no_date
import tasks.kmp.generated.resources.no_due_date
import tasks.kmp.generated.resources.no_start_date
import tasks.kmp.generated.resources.sort_created_group
import tasks.kmp.generated.resources.sort_due_group
import tasks.kmp.generated.resources.sort_modified_group
import tasks.kmp.generated.resources.sort_start_group

@Singleton
class HeaderFormatter @Inject constructor(
    private val caldavLists: CaldavListCache,
    private val tagDataDao: TagDataDao,
) {
    suspend fun tagGroups(mode: Int): List<TagData> = if (SortHelper.isTagGroup(mode)) tagDataDao.getAll() else emptyList()

    suspend fun headerString(
        value: Long,
        groupMode: Int,
        dateFormatter: DateFormatter,
        alwaysDisplayFullDate: Boolean = false,
        style: DateStyle = DateStyle.FULL,
        compact: Boolean = false,
    ): String =
        when {
            value == SectionedDataSource.HEADER_COMPLETED ->
                getString(Res.string.completed)
            SortHelper.isTagGroup(groupMode) ->
                if (value == TagGrouping.UNTAGGED) getString(Res.string.group_tags_untagged)
                else tagDataDao.getAll().firstOrNull { it.id == value }?.name ?: getString(Res.string.group_tags_untagged)
            groupMode == SortHelper.SORT_IMPORTANCE ->
                getString(priorityToString(value))
            groupMode == SortHelper.SORT_LIST ->
                caldavLists.getListTitle(value) ?: "list: $value"
            value == SectionedDataSource.HEADER_OVERDUE ->
                getString(Res.string.filter_overdue)
            value == 0L -> getString(
                when (groupMode) {
                    SortHelper.SORT_DUE -> Res.string.no_due_date
                    SortHelper.SORT_START -> Res.string.no_start_date
                    else -> Res.string.no_date
                }
            )
            else -> {
                val dateString = dateFormatter.relativeDay(
                    value,
                    style,
                    alwaysDisplayFullDate = alwaysDisplayFullDate,
                    lowercase = !compact,
                )
                when {
                    compact -> dateString
                    groupMode == SortHelper.SORT_DUE ->
                        getString(Res.string.sort_due_group, dateString)
                    groupMode == SortHelper.SORT_START ->
                        getString(Res.string.sort_start_group, dateString)
                    groupMode == SortHelper.SORT_CREATED ->
                        getString(Res.string.sort_created_group, dateString)
                    groupMode == SortHelper.SORT_MODIFIED ->
                        getString(Res.string.sort_modified_group, dateString)
                    else -> throw IllegalArgumentException()
                }
            }
        }

    private fun priorityToString(value: Long) = when (value) {
        0L -> Res.string.filter_high_priority
        1L -> Res.string.filter_medium_priority
        2L -> Res.string.filter_low_priority
        else -> Res.string.filter_no_priority
    }
}

suspend fun HeaderFormatter.headerStrings(values: Collection<Long>, groupMode: Int): Map<Long, String> {
    val dateFormatter = DateFormatter.create(is24HourFormat = false)
    return values
        .mapNotNull { value ->
            try {
                value to headerString(value, groupMode, dateFormatter)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e(e) { "Failed to format header $value (groupMode=$groupMode)" }
                null
            }
        }
        .toMap()
}

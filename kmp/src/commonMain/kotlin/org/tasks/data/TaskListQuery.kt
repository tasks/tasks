package org.tasks.data

import co.touchlab.kermit.Logger
import com.todoroo.astrid.core.SortHelper
import kotlin.jvm.JvmStatic
import org.tasks.data.TaskListQueryNonRecursive.getNonRecursiveQuery
import org.tasks.data.TaskListQueryRecursive.getRecursiveQuery
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar
import org.tasks.data.entity.CaldavTask
import org.tasks.data.entity.Geofence
import org.tasks.data.entity.Place
import org.tasks.data.entity.Task
import org.tasks.data.sql.Criterion
import org.tasks.data.sql.Field.Companion.field
import org.tasks.data.sql.Join
import org.tasks.filters.AstridOrderingFilter
import org.tasks.filters.Filter
import org.tasks.preferences.QueryPreferences
import org.tasks.time.DateTimeUtils2.currentTimeMillis

object TaskListQuery {
    private const val CALDAV_METADATA_JOIN = "for_caldav"
    private val JOIN_CALDAV = Criterion.and(
            Task.ID.eq(field("$CALDAV_METADATA_JOIN.cd_task")),
            field("$CALDAV_METADATA_JOIN.cd_deleted").eq(0))
    val JOINS = """
        ${Join.left(CaldavTask.TABLE.`as`(CALDAV_METADATA_JOIN), JOIN_CALDAV)}
        ${Join.left(CaldavCalendar.TABLE, field("$CALDAV_METADATA_JOIN.cd_calendar").eq(CaldavCalendar.UUID))}
        ${Join.left(CaldavAccount.TABLE, CaldavCalendar.ACCOUNT.eq(CaldavAccount.UUID))}
        ${Join.left(Geofence.TABLE, Geofence.TASK.eq(Task.ID))}
        ${Join.left(Place.TABLE, Place.UID.eq(Geofence.PLACE))}
    """.trimIndent()
    val FIELDS = listOf(
            field("tasks.*"),
            field("$CALDAV_METADATA_JOIN.*"),
            field("${CaldavAccount.ACCOUNT_TYPE}").`as`("accountType"),
            field("geofences.*"),
            field("places.*"))

    @JvmStatic
    fun getQuery(
        preferences: QueryPreferences,
        filter: Filter,
        limit: Int? = null,
        showCollapsed: Boolean = false,
    ): String {
        val start = currentTimeMillis()
        return when {
            filter.supportsManualSort() && preferences.isManualSort ->
                getRecursiveQuery(filter, preferences, limit, showCollapsed)

            filter is AstridOrderingFilter && preferences.isAstridSort ->
                getNonRecursiveQuery(filter, preferences, limit)

            filter.supportsSorting() ->
                getRecursiveQuery(
                    filter,
                    preferences,
                    limit,
                    // The tag grouper handles collapsed hierarchies itself; it
                    // needs completed children even under collapsed active roots.
                    showCollapsed || (preferences.groupMode == SortHelper.GROUP_TAG_PARENT &&
                        preferences.completedTasksAtBottom && preferences.showCompleted &&
                        preferences.showCompletedSubtasks),
                )

            else -> getNonRecursiveQuery(filter, preferences, limit)
        }.also { Logger.v("TaskListQuery") { "Building query took ${currentTimeMillis() - start}ms" } }
    }
}

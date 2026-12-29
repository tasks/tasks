package org.tasks.filters

import com.todoroo.astrid.api.PermaSql
import org.tasks.CommonParcelize
import org.tasks.data.Redacted
import org.tasks.data.db.SearchIndexes
import org.tasks.data.db.SearchTerms
import org.tasks.db.QueryUtils
import org.tasks.data.entity.Task
import org.tasks.data.sql.Criterion
import org.tasks.data.sql.Field
import org.tasks.data.sql.Operator
import org.tasks.data.sql.Query
import org.tasks.data.sql.QueryTemplate

@CommonParcelize
data class SearchFilter(
    @Redacted override val title: String,
    @Redacted val query: String,
    val scope: Filter? = null,
) : Filter() {
    override val sql: String
        get() = QueryTemplate()
            .where(Criterion.and(searchableTasks, SearchIndexes.matches(terms)))
            .toString()

    override val scores: List<Query>
        get() = SearchIndexes.scores(terms)

    val commentsSql: String
        get() = SearchIndexes.comments(terms, searchableTasks)

    val attachmentsSql: String
        get() = SearchIndexes.attachments(terms, searchableTasks)

    val terms: SearchTerms
        get() = SearchTerms.parse(query)

    private val searchableTasks: Criterion
        get() {
            val notDeleted = Task.DELETION_DATE.eq(0)
            return scope
                ?.let { Criterion.and(notDeleted, it.contains(Task.ID)) }
                ?: notDeleted
        }

    override fun areItemsTheSame(other: FilterListItem): Boolean {
        return other is SearchFilter
    }

    override fun supportsHiddenTasks() = false
}

private fun Filter.contains(task: Field): Criterion {
    val tasks = Query.select(Task.ID)
        .from(Task.TABLE)
        .withQueryTemplate(
            PermaSql.replacePlaceholdersForQuery(QueryUtils.showHiddenAndCompleted(QueryUtils.removeOrder(sql!!)))
        )
    return object : Criterion(Operator.`in`) {
        override fun populate() = """
            $task IN (
                WITH RECURSIVE scope_tasks (task) AS (
                    SELECT * FROM ($tasks)
                    UNION
                    SELECT tasks._id FROM tasks
                    INNER JOIN scope_tasks ON tasks.parent = scope_tasks.task
                    WHERE tasks.deleted = 0
                )
                SELECT task FROM scope_tasks
            )
        """.trimIndent()
    }
}

enum class SearchSection { LIST, TAG, PLACE, FILTER, COMMENT, ATTACHMENT }

val Filter.searchSection: SearchSection
    get() = when (this) {
        is CaldavFilter -> SearchSection.LIST
        is TagFilter -> SearchSection.TAG
        is PlaceFilter -> SearchSection.PLACE
        else -> SearchSection.FILTER
    }

fun Filter.canScopeSearch(): Boolean =
    this !is MyTasksFilter && this !is SearchFilter && this !is EmptyFilter && sql != null

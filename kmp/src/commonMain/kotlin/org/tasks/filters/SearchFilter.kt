package org.tasks.filters

import org.tasks.CommonParcelize
import org.tasks.data.db.SearchIndexes
import org.tasks.data.db.SearchTerms
import org.tasks.data.entity.Task
import org.tasks.data.sql.Criterion
import org.tasks.data.sql.Query
import org.tasks.data.sql.QueryTemplate

@CommonParcelize
data class SearchFilter(
    override val title: String,
    val query: String,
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

    private val terms: SearchTerms
        get() = SearchTerms.parse(query)

    private val searchableTasks: Criterion
        get() = Task.DELETION_DATE.eq(0)

    override fun areItemsTheSame(other: FilterListItem): Boolean {
        return other is SearchFilter
    }

    override fun supportsHiddenTasks() = false
}

enum class SearchSection { LIST, TAG, PLACE, FILTER, COMMENT, ATTACHMENT }

val Filter.searchSection: SearchSection
    get() = when (this) {
        is CaldavFilter -> SearchSection.LIST
        is TagFilter -> SearchSection.TAG
        is PlaceFilter -> SearchSection.PLACE
        else -> SearchSection.FILTER
    }

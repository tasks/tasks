package org.tasks.data.db

import org.tasks.data.entity.Task
import org.tasks.data.entity.TaskFts
import org.tasks.data.sql.Criterion
import org.tasks.data.sql.Field
import org.tasks.data.sql.Query

object SearchIndexes {
    const val MIN_QUERY_LENGTH = 3

    fun canMatch(query: String): Boolean = Accents.strip(query).toCharacters().size >= MIN_QUERY_LENGTH

    fun phrase(query: String): String = "\"${query.replace("\"", "\"\"")}\""

    fun matches(query: String): Criterion =
        if (canMatch(query)) {
            Task.ID.`in`(TaskFts.TABLE.matching(phrase(query)))
        } else {
            Criterion.or(Task.TITLE.contains(query), Task.NOTES.contains(query))
        }

    private fun Field.contains(term: String): Criterion =
        Criterion.or(Accents.globs(term).map(::glob))

    private fun Table.matching(phrase: String): Query =
        Query.select(column("rowid")).from(this).where(Field.field(name()).match(phrase))
}

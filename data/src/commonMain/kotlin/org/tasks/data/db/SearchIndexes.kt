package org.tasks.data.db

import org.tasks.data.entity.Task
import org.tasks.data.entity.TaskFts
import org.tasks.data.sql.Criterion
import org.tasks.data.sql.Field
import org.tasks.data.sql.Query

object SearchIndexes {
    const val MIN_QUERY_LENGTH = 3
    private const val TITLE_WEIGHT = 10.0
    private const val NOTES_WEIGHT = 1.0
    private const val TITLE_SCORE = -100
    private const val TERM_SCORE = -1000

    fun canMatch(query: String): Boolean = Accents.strip(query).toCharacters().size >= MIN_QUERY_LENGTH

    fun phrase(query: String): String = "\"${query.replace("\"", "\"\"")}\""

    fun matches(terms: SearchTerms): Criterion =
        Criterion.or(terms.all.map(::matches))

    private fun matches(term: String): Criterion =
        if (canMatch(term)) {
            Task.ID.`in`(TaskFts.TABLE.matching(phrase(term)))
        } else {
            Criterion.or(Task.TITLE.contains(term), Task.NOTES.contains(term))
        }

    fun scores(terms: SearchTerms): List<Query> {
        val indexed = (terms.all + listOfNotNull(terms.phrase)).filter(::canMatch)
        val relevance = listOfNotNull(
            indexed.takeIf { it.isNotEmpty() }?.let { bm25(it.joinToString(" OR ", transform = ::phrase)) }
        )
        val titles = terms.all.map { score(TITLE_SCORE, titleMatches(it)) }
        val matchedTerms = terms.all
            .takeIf { it.size > 1 }
            .orEmpty()
            .map { score(TERM_SCORE, matches(it)) }
        return relevance + titles + matchedTerms
    }

    private fun titleMatches(term: String): Criterion =
        if (canMatch(term)) {
            Task.ID.`in`(TaskFts.TABLE.matching("title : ${phrase(term)}"))
        } else {
            Task.TITLE.contains(term)
        }

    private fun bm25(expression: String): Query =
        Query.select(
            TaskFts.TABLE.column("rowid").`as`("task"),
            Field.field("bm25(${TaskFts.TABLE.name()}, $TITLE_WEIGHT, $NOTES_WEIGHT)").`as`("score"),
        )
            .from(TaskFts.TABLE)
            .where(Field.field(TaskFts.TABLE.name()).match(expression))

    private fun score(score: Int, criterion: Criterion): Query =
        Query.select(Task.ID.`as`("task"), Field.field("$score").`as`("score"))
            .from(Task.TABLE)
            .where(criterion)

    private fun Field.contains(term: String): Criterion =
        Criterion.or(Accents.globs(term).map(::glob))

    private fun Table.matching(phrase: String): Query =
        Query.select(column("rowid")).from(this).where(Field.field(name()).match(phrase))
}

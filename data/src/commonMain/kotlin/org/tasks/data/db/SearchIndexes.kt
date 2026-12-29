package org.tasks.data.db

import org.tasks.data.entity.Attachment
import org.tasks.data.entity.AttachmentFts
import org.tasks.data.entity.AttachmentWordFts
import org.tasks.data.entity.CommentFts
import org.tasks.data.entity.CommentWordFts
import org.tasks.data.entity.Task
import org.tasks.data.entity.TaskAttachment
import org.tasks.data.entity.TaskFts
import org.tasks.data.entity.TaskWordFts
import org.tasks.data.entity.UserActivity
import org.tasks.data.sql.Criterion
import org.tasks.data.sql.Field
import org.tasks.data.sql.Join
import org.tasks.data.sql.Query

object SearchIndexes {
    const val MIN_QUERY_LENGTH = 3
    private const val TITLE_WEIGHT = 10.0
    private const val NOTES_WEIGHT = 1.0
    private const val TITLE_SCORE = -100
    private const val TERM_SCORE = -1000
    private const val TITLE_WORD_START_SCORE = -100
    private const val NOTES_WORD_START_SCORE = -10

    fun canMatch(query: String): Boolean = Accents.strip(query).toCharacters().size >= MIN_QUERY_LENGTH

    fun phrase(query: String): String = "\"${query.replace("\"", "\"\"")}\""

    fun matches(terms: SearchTerms): Criterion =
        Criterion.or(terms.all.map(::matches))

    fun comments(terms: SearchTerms, tasks: Criterion): String =
        taskMatches(
            id = UserActivity.ID,
            text = UserActivity.MESSAGE,
            from = UserActivity.TABLE,
            joins = listOf(Join.inner(Task.TABLE, Task.UUID.eq(UserActivity.TASK))),
            terms = terms,
            tasks = tasks,
            startsWord = { term -> UserActivity.ID.`in`(CommentWordFts.TABLE.matching("${phrase(term)}*")) },
        ) { term ->
            matches(term, CommentFts.TABLE, UserActivity.ID, UserActivity.MESSAGE)
        }

    fun attachments(terms: SearchTerms, tasks: Criterion): String =
        taskMatches(
            id = Attachment.ID,
            text = TaskAttachment.NAME,
            from = Attachment.TABLE,
            joins = listOf(
                Join.inner(TaskAttachment.TABLE, TaskAttachment.UUID.eq(Attachment.FILE_UUID)),
                Join.inner(Task.TABLE, Task.ID.eq(Attachment.TASK)),
            ),
            terms = terms,
            tasks = tasks,
            startsWord = { term -> TaskAttachment.ID.`in`(AttachmentWordFts.TABLE.matching("${phrase(term)}*")) },
        ) { term ->
            matches(term, AttachmentFts.TABLE, TaskAttachment.ID, TaskAttachment.NAME)
        }

    private fun taskMatches(
        id: Field,
        text: Field,
        from: Table,
        joins: List<Join>,
        terms: SearchTerms,
        tasks: Criterion,
        startsWord: (String) -> Criterion,
        matches: (String) -> Criterion,
    ): String {
        val query = Query.select(Field.field("tasks.*"), id.`as`("match_id"), text.`as`("match_text"))
            .from(from)
            .join(*joins.toTypedArray())
            .where(Criterion.and(tasks, Criterion.or(terms.all.map(matches))))
        val matchedTerms = terms.all.joinToString(" + ") { matches(it).toString() }
        val startedWords = terms.all.filter(::hasWords)
            .map { startsWord(it).toString() }
            .ifEmpty { listOf("0") }
            .joinToString(" + ")
        return "$query ORDER BY $matchedTerms DESC, $startedWords DESC, $id DESC"
    }

    private fun matches(term: String): Criterion =
        matches(term, TaskFts.TABLE, Task.ID, Task.TITLE, Task.NOTES)

    private fun matches(term: String, index: Table, id: Field, vararg columns: Field): Criterion =
        if (canMatch(term)) {
            id.`in`(index.matching(phrase(term)))
        } else {
            Criterion.or(columns.map { it.contains(term) })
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
            .map { score(TERM_SCORE * terms.all.size, matches(it)) }
        val wordStarts = terms.all.filter(::hasWords).flatMap { term ->
            listOf(
                score(TITLE_WORD_START_SCORE, Task.ID.`in`(TaskWordFts.TABLE.matching("title : ${phrase(term)}*"))),
                score(NOTES_WORD_START_SCORE, Task.ID.`in`(TaskWordFts.TABLE.matching("notes : ${phrase(term)}*"))),
            )
        }
        return relevance + titles + wordStarts + matchedTerms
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

    private fun hasWords(term: String): Boolean = term.any(Char::isLetterOrDigit)

    private fun Table.matching(phrase: String): Query =
        Query.select(column("rowid")).from(this).where(Field.field(name()).match(phrase))
}

package org.tasks.data.db

import org.tasks.data.entity.Attachment
import org.tasks.data.entity.AttachmentFts
import org.tasks.data.entity.CommentFts
import org.tasks.data.entity.Task
import org.tasks.data.entity.TaskAttachment
import org.tasks.data.entity.TaskFts
import org.tasks.data.entity.UserActivity
import org.tasks.data.sql.Criterion
import org.tasks.data.sql.Field
import org.tasks.data.sql.Join
import org.tasks.data.sql.Query

object SearchIndexes {
    const val MIN_QUERY_LENGTH = 3

    fun canMatch(query: String): Boolean = Accents.strip(query).toCharacters().size >= MIN_QUERY_LENGTH

    fun phrase(query: String): String = "\"${query.replace("\"", "\"\"")}\""

    fun matches(query: String): Criterion =
        if (canMatch(query)) {
            val phrase = phrase(query)
            Criterion.or(
                Task.ID.`in`(TaskFts.TABLE.matching(phrase)),
                Task.UUID.`in`(comments(UserActivity.ID.`in`(CommentFts.TABLE.matching(phrase)))),
                Task.ID.`in`(attachments(TaskAttachment.ID.`in`(AttachmentFts.TABLE.matching(phrase)))),
            )
        } else {
            Criterion.or(
                Task.TITLE.contains(query),
                Task.NOTES.contains(query),
                Task.UUID.`in`(comments(UserActivity.MESSAGE.contains(query))),
                Task.ID.`in`(attachments(TaskAttachment.NAME.contains(query))),
            )
        }

    private fun Field.contains(term: String): Criterion =
        Accents.globs(term).map(::glob).reduce { either, other -> Criterion.or(either, other) }

    private fun Table.matching(phrase: String): Query =
        Query.select(column("rowid")).from(this).where(Field.field(name()).match(phrase))

    private fun comments(criterion: Criterion): Query =
        Query.select(UserActivity.TASK).from(UserActivity.TABLE).where(criterion)

    private fun attachments(criterion: Criterion): Query =
        Query.select(Attachment.TASK)
            .from(Attachment.TABLE)
            .join(Join.inner(TaskAttachment.TABLE, TaskAttachment.UUID.eq(Attachment.FILE_UUID)))
            .where(criterion)
}

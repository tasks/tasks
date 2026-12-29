package org.tasks.data.entity

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Fts5
import androidx.room3.FtsOptions
import org.tasks.data.db.Table

@Fts5(contentEntity = Task::class, contentRowId = "_id", tokenizer = FtsOptions.TOKENIZER_TRIGRAM, tokenizerArgs = ["remove_diacritics", "1"])
@Entity(tableName = "task_fts")
data class TaskFts(
    @ColumnInfo(name = "title") val title: String?,
    @ColumnInfo(name = "notes") val notes: String?,
) {
    companion object {
        val TABLE = Table("task_fts")
    }
}

@Fts5(contentEntity = Task::class, contentRowId = "_id", tokenizer = FtsOptions.TOKENIZER_UNICODE61, tokenizerArgs = ["remove_diacritics", "2"])
@Entity(tableName = "task_word_fts")
data class TaskWordFts(
    @ColumnInfo(name = "title") val title: String?,
    @ColumnInfo(name = "notes") val notes: String?,
) {
    companion object {
        val TABLE = Table("task_word_fts")
    }
}

@Fts5(contentEntity = UserActivity::class, contentRowId = "_id", tokenizer = FtsOptions.TOKENIZER_TRIGRAM, tokenizerArgs = ["remove_diacritics", "1"])
@Entity(tableName = "comment_fts")
data class CommentFts(
    @ColumnInfo(name = "message") val message: String?,
) {
    companion object {
        val TABLE = Table("comment_fts")
    }
}

@Fts5(contentEntity = UserActivity::class, contentRowId = "_id", tokenizer = FtsOptions.TOKENIZER_UNICODE61, tokenizerArgs = ["remove_diacritics", "2"])
@Entity(tableName = "comment_word_fts")
data class CommentWordFts(
    @ColumnInfo(name = "message") val message: String?,
) {
    companion object {
        val TABLE = Table("comment_word_fts")
    }
}

@Fts5(contentEntity = TaskAttachment::class, contentRowId = "file_id", tokenizer = FtsOptions.TOKENIZER_TRIGRAM, tokenizerArgs = ["remove_diacritics", "1"])
@Entity(tableName = "attachment_fts")
data class AttachmentFts(
    @ColumnInfo(name = "filename") val filename: String?,
) {
    companion object {
        val TABLE = Table("attachment_fts")
    }
}

@Fts5(contentEntity = TaskAttachment::class, contentRowId = "file_id", tokenizer = FtsOptions.TOKENIZER_UNICODE61, tokenizerArgs = ["remove_diacritics", "2"])
@Entity(tableName = "attachment_word_fts")
data class AttachmentWordFts(
    @ColumnInfo(name = "filename") val filename: String?,
) {
    companion object {
        val TABLE = Table("attachment_word_fts")
    }
}

@Fts5(contentEntity = TagData::class, contentRowId = "_id", tokenizer = FtsOptions.TOKENIZER_TRIGRAM, tokenizerArgs = ["remove_diacritics", "1"])
@Entity(tableName = "tag_fts")
data class TagFts(
    @ColumnInfo(name = "name") val name: String?,
)

@Fts5(contentEntity = Place::class, contentRowId = "place_id", tokenizer = FtsOptions.TOKENIZER_TRIGRAM, tokenizerArgs = ["remove_diacritics", "1"])
@Entity(tableName = "place_fts")
data class PlaceFts(
    @ColumnInfo(name = "name") val name: String?,
    @ColumnInfo(name = "address") val address: String?,
)

@Fts5(contentEntity = CaldavCalendar::class, contentRowId = "cdl_id", tokenizer = FtsOptions.TOKENIZER_TRIGRAM, tokenizerArgs = ["remove_diacritics", "1"])
@Entity(tableName = "list_fts")
data class ListFts(
    @ColumnInfo(name = "cdl_name") val name: String?,
)

@Fts5(contentEntity = Filter::class, contentRowId = "_id", tokenizer = FtsOptions.TOKENIZER_TRIGRAM, tokenizerArgs = ["remove_diacritics", "1"])
@Entity(tableName = "filter_fts")
data class FilterFts(
    @ColumnInfo(name = "title") val title: String?,
)

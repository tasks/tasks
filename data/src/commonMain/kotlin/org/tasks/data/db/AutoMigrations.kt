package org.tasks.data.db

import androidx.room3.DeleteColumn
import androidx.room3.RenameColumn
import androidx.room3.migration.AutoMigrationSpec
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

@DeleteColumn(tableName = "caldav_accounts", columnName = "cda_encryption_key")
@DeleteColumn(tableName = "caldav_accounts", columnName = "cda_repeat")
class AutoMigrate83to84: AutoMigrationSpec

@RenameColumn(tableName = "tagdata", fromColumnName = "td_icon", toColumnName = "td_icon")
@RenameColumn(tableName = "places", fromColumnName = "place_icon", toColumnName = "place_icon")
@RenameColumn(tableName = "filters", fromColumnName = "f_icon", toColumnName = "f_icon")
@RenameColumn(tableName = "caldav_lists", fromColumnName = "cdl_icon", toColumnName = "cdl_icon")
class AutoMigrate88to89: AutoMigrationSpec

@DeleteColumn(tableName = "caldav_tasks", columnName = "cd_last_sync")
class AutoMigrate93to94: AutoMigrationSpec

class AutoMigrate99to100 : AutoMigrationSpec {
    override suspend fun onPostMigrate(connection: SQLiteConnection) {
        listOf("task_fts", "comment_fts", "attachment_fts", "tag_fts", "place_fts", "list_fts", "filter_fts").forEach {
            connection.execSQL("INSERT INTO `$it` (`$it`) VALUES ('rebuild')")
        }
    }
}

class AutoMigrate100to101 : AutoMigrationSpec {
    override suspend fun onPostMigrate(connection: SQLiteConnection) {
        listOf("task_word_fts", "comment_word_fts", "attachment_word_fts").forEach {
            connection.execSQL("INSERT INTO `$it` (`$it`) VALUES ('rebuild')")
        }
    }
}

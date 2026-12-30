package org.tasks.data.db

import androidx.room3.AutoMigration
import androidx.room3.ConstructedBy
import androidx.room3.Database
import androidx.room3.RoomDatabase
import androidx.room3.RoomDatabaseConstructor
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import org.tasks.data.dao.AlarmDao
import org.tasks.data.dao.ApiDao
import org.tasks.data.dao.Astrid2ContentProviderDao
import org.tasks.data.dao.CaldavDao
import org.tasks.data.dao.CompletionDao
import org.tasks.data.dao.DeletionDao
import org.tasks.data.dao.DirtyDao
import org.tasks.data.dao.FilterDao
import org.tasks.data.dao.GoogleTaskDao
import org.tasks.data.dao.LocationDao
import org.tasks.data.dao.METADATA_CATEGORY_TAG
import org.tasks.data.dao.MetadataDao
import org.tasks.data.dao.NotificationDao
import org.tasks.data.dao.PrincipalDao
import org.tasks.data.dao.TagDao
import org.tasks.data.dao.TagDataDao
import org.tasks.data.dao.TaskAttachmentDao
import org.tasks.data.dao.SearchDao
import org.tasks.data.dao.TaskDao
import org.tasks.data.dao.TaskListMetadataDao
import org.tasks.data.dao.UpgraderDao
import org.tasks.data.dao.UserActivityDao
import org.tasks.data.entity.Alarm
import org.tasks.data.entity.Attachment
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar
import org.tasks.data.entity.CaldavTask
import org.tasks.data.entity.Filter
import org.tasks.data.entity.Geofence
import org.tasks.data.entity.Notification
import org.tasks.data.entity.Place
import org.tasks.data.entity.Principal
import org.tasks.data.entity.PrincipalAccess
import org.tasks.data.entity.MetadataSyncState
import org.tasks.data.entity.MetadataTombstone
import org.tasks.data.entity.Tag
import org.tasks.data.entity.TagData
import org.tasks.data.entity.Task
import org.tasks.data.entity.TaskAttachment
import org.tasks.data.entity.TaskDirtyVersion
import org.tasks.data.entity.TaskFts
import org.tasks.data.entity.TaskWordFts
import org.tasks.data.entity.CommentFts
import org.tasks.data.entity.CommentWordFts
import org.tasks.data.entity.AttachmentFts
import org.tasks.data.entity.AttachmentWordFts
import org.tasks.data.entity.TagFts
import org.tasks.data.entity.PlaceFts
import org.tasks.data.entity.ListFts
import org.tasks.data.entity.FilterFts
import org.tasks.data.entity.TaskListMetadata
import org.tasks.data.entity.UserActivity

@Database(
    entities = [
        Notification::class,
        TagData::class,
        MetadataSyncState::class,
        MetadataTombstone::class,
        UserActivity::class,
        TaskAttachment::class,
        TaskListMetadata::class,
        Task::class,
        Alarm::class,
        Place::class,
        Geofence::class,
        Tag::class,
        Filter::class,
        CaldavCalendar::class,
        CaldavTask::class,
        CaldavAccount::class,
        Principal::class,
        PrincipalAccess::class,
        Attachment::class,
        TaskDirtyVersion::class,
        TaskFts::class,
        TaskWordFts::class,
        CommentWordFts::class,
        AttachmentWordFts::class,
        CommentFts::class,
        AttachmentFts::class,
        TagFts::class,
        PlaceFts::class,
        ListFts::class,
        FilterFts::class,
    ],
    autoMigrations = [
        AutoMigration(from = 83, to = 84, spec = AutoMigrate83to84::class),
        AutoMigration(from = 88, to = 89, spec = AutoMigrate88to89::class),
        AutoMigration(from = 91, to = 92),
        AutoMigration(from = 93, to = 94, spec = AutoMigrate93to94::class),
        AutoMigration(from = 99, to = 100, spec = AutoMigrate99to100::class),
        AutoMigration(from = 100, to = 101, spec = AutoMigrate100to101::class),
    ],
    version = 101
)
@ConstructedBy(DatabaseConstructor::class)
abstract class Database : RoomDatabase() {
    abstract fun notificationDao(): NotificationDao
    abstract fun tagDataDao(): TagDataDao
    abstract fun userActivityDao(): UserActivityDao
    abstract fun taskAttachmentDao(): TaskAttachmentDao
    abstract fun taskListMetadataDao(): TaskListMetadataDao
    abstract fun alarmDao(): AlarmDao
    abstract fun locationDao(): LocationDao
    abstract fun tagDao(): TagDao
    abstract fun googleTaskDao(): GoogleTaskDao
    abstract fun filterDao(): FilterDao
    abstract fun taskDao(): TaskDao
    abstract fun dirtyDao(): DirtyDao
    abstract fun caldavDao(): CaldavDao
    abstract fun deletionDao(): DeletionDao
    abstract fun contentProviderDao(): Astrid2ContentProviderDao
    abstract fun apiDao(): ApiDao
    abstract fun upgraderDao(): UpgraderDao
    abstract fun principalDao(): PrincipalDao
    abstract fun completionDao(): CompletionDao
    abstract fun metadataDao(): MetadataDao
    abstract fun searchDao(): SearchDao

    /** @return human-readable database name for debugging
     */
    override fun toString(): String {
        return "DB:$name"
    }

    val name: String
        get() = NAME

    companion object {
        const val NAME = "database"

        val TASK_DIRTY_TRIGGER = """
            CREATE TRIGGER IF NOT EXISTS task_dirty_after_insert
            AFTER INSERT ON caldav_tasks
            WHEN (
              SELECT cda_account_type
              FROM caldav_lists
              INNER JOIN caldav_accounts ON cda_uuid = cdl_account
              WHERE cdl_uuid = NEW.cd_calendar
            ) IS NOT ${CaldavAccount.TYPE_LOCAL}
            BEGIN
              INSERT OR IGNORE INTO task_dirty (caldav_task_id, dirty_version, synced_version)
              VALUES (NEW.cd_id, 1, 0);
            END
        """.trimIndent()

        val TAG_METADATA_STATE_CLEANUP_TRIGGER = """
            CREATE TRIGGER IF NOT EXISTS tag_metadata_state_cleanup
            AFTER DELETE ON tagdata
            BEGIN
              DELETE FROM metadata_sync_state WHERE category = '$METADATA_CATEGORY_TAG' AND local_id = OLD._id;
            END
        """.trimIndent()

        private class FtsIndex(
            val table: String,
            val content: String,
            val rowId: String,
            val columns: List<String>,
        )

        private val FTS_INDEXES = listOf(
            FtsIndex("task_fts", "tasks", "_id", listOf("title", "notes")),
            FtsIndex("task_word_fts", "tasks", "_id", listOf("title", "notes")),
            FtsIndex("comment_fts", "userActivity", "_id", listOf("message")),
            FtsIndex("comment_word_fts", "userActivity", "_id", listOf("message")),
            FtsIndex("attachment_fts", "attachment_file", "file_id", listOf("filename")),
            FtsIndex("attachment_word_fts", "attachment_file", "file_id", listOf("filename")),
            FtsIndex("tag_fts", "tagdata", "_id", listOf("name")),
            FtsIndex("place_fts", "places", "place_id", listOf("name", "address")),
            FtsIndex("list_fts", "caldav_lists", "cdl_id", listOf("cdl_name")),
            FtsIndex("filter_fts", "filters", "_id", listOf("title")),
        )

        val FTS_UPDATE_TRIGGERS: List<String> = FTS_INDEXES.flatMap { fts ->
            val columns = fts.columns.joinToString(", ") { "`$it`" }
            val values = fts.columns.joinToString(", ") { "NEW.`$it`" }
            val changed = fts.columns.joinToString(" OR ") { "OLD.`$it` IS NOT NEW.`$it`" }
            listOf(
                "DROP TRIGGER IF EXISTS room_fts_content_sync_${fts.table}_BEFORE_UPDATE",
                "DROP TRIGGER IF EXISTS room_fts_content_sync_${fts.table}_AFTER_UPDATE",
                "DROP TRIGGER IF EXISTS ${fts.table}_before_update",
                "DROP TRIGGER IF EXISTS ${fts.table}_after_update",
                "CREATE TRIGGER IF NOT EXISTS ${fts.table}_before_change " +
                        "BEFORE UPDATE OF $columns ON `${fts.content}` WHEN $changed " +
                        "BEGIN DELETE FROM `${fts.table}` WHERE `rowid`=OLD.`${fts.rowId}`; END",
                "CREATE TRIGGER IF NOT EXISTS ${fts.table}_after_change " +
                        "AFTER UPDATE OF $columns ON `${fts.content}` WHEN $changed " +
                        "BEGIN INSERT INTO `${fts.table}`(`rowid`, $columns) " +
                        "VALUES (NEW.`${fts.rowId}`, $values); END",
            )
        }

        val CALLBACK = object : RoomDatabase.Callback() {
            override suspend fun onOpen(connection: SQLiteConnection) {
                connection.execSQL(TASK_DIRTY_TRIGGER)
                connection.execSQL(TAG_METADATA_STATE_CLEANUP_TRIGGER)
                FTS_UPDATE_TRIGGERS.forEach { connection.execSQL(it) }
            }
        }
    }
}

@Suppress("KotlinNoActualForExpect", "NO_ACTUAL_FOR_EXPECT")
expect object DatabaseConstructor : RoomDatabaseConstructor<org.tasks.data.db.Database> {
    override fun initialize(): org.tasks.data.db.Database
}

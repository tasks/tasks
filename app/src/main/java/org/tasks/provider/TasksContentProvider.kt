package org.tasks.provider

import android.content.ContentProvider
import android.content.ContentValues
import android.content.UriMatcher
import android.database.Cursor
import android.net.Uri
import androidx.sqlite.db.SupportSQLiteQueryBuilder
import org.tasks.data.entity.Task
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import org.tasks.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.tasks.analytics.AnalyticsEvents
import org.tasks.analytics.Firebase
import org.tasks.data.ContentProviderDaoBlocking

@Deprecated("See CONTENT_PROVIDER.md")
class TasksContentProvider : ContentProvider() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)


    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface TasksContentProviderEntryPoint {
        val contentProviderDao: ContentProviderDaoBlocking
        val firebase: Firebase
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?): Cursor? {
        val hilt = hilt()
        logUse(
            when (URI_MATCHER.match(uri)) {
                URI_TODO_AGENDA -> "todo_agenda"
                URI_TASKS -> "tasks"
                URI_LISTS -> "lists"
                URI_GOOGLE_TASK_LISTS -> "google_task_lists"
                else -> "unknown"
            }
        )
        return when (URI_MATCHER.match(uri)) {
            URI_TODO_AGENDA -> {
                val columns = hilt.contentProviderDao
                    .rawQuery("SELECT ${TODO_AGENDA_COLUMNS.joinToString()} FROM $TODO_AGENDA_TABLES LIMIT 0")
                    .use { it.columnNames.toSet() }
                require(isSafeSelection(selection, columns)) { "Unsupported selection" }
                hilt.contentProviderDao.rawQuery(
                    SupportSQLiteQueryBuilder
                        .builder(TODO_AGENDA_TABLES)
                        .columns(TODO_AGENDA_COLUMNS)
                        .selection(selection, selectionArgs)
                        .create()
                        .sql
                )
            }
            URI_TASKS -> hilt.contentProviderDao.getTasks()
            URI_LISTS -> hilt.contentProviderDao.getLists()
            URI_GOOGLE_TASK_LISTS -> null
            else -> throw IllegalStateException("Unrecognized URI: $uri")
        }
    }

    override fun onCreate() = true

    override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?) = 0

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun getType(uri: Uri): String? = null

    private fun logUse(collection: String) {
        val caller = runCatching { callingPackage }.getOrNull() ?: "unknown"
        val analytics = hilt().firebase
        scope.launch {
            analytics.logEventOncePerDay(
                event = AnalyticsEvents.CONTENT_PROVIDER_TASKS,
                dedupeBy = caller,
                AnalyticsEvents.PARAM_PACKAGE to caller,
                AnalyticsEvents.PARAM_COLLECTION to collection,
            )
        }
    }

    private fun hilt() =
            EntryPointAccessors.fromApplication(
                    context!!.applicationContext,
                    TasksContentProviderEntryPoint::class.java)

    companion object {
        private val TODO_AGENDA_COLUMNS =
            arrayOf("${Task.TABLE_NAME}.*", "cdl_id", "cdl_name", "cdl_color")
        private const val TODO_AGENDA_TABLES =
                """${Task.TABLE_NAME}
                LEFT JOIN caldav_tasks ON cd_task = _id
                LEFT JOIN caldav_lists ON cdl_uuid = cd_calendar"""
        private const val AUTHORITY = BuildConfig.APPLICATION_ID
        private const val PURE_CALENDAR_WIDGET = "org.tasks.tasksprovider"
        @JvmField val CONTENT_URI: Uri = Uri.parse("content://$AUTHORITY")
        const val URI_TASKS = 1
        const val URI_OPEN_TASK = 2
        private const val URI_LISTS = 3
        private const val URI_GOOGLE_TASK_LISTS = 4
        private const val URI_TODO_AGENDA = 100
        val URI_MATCHER = UriMatcher(UriMatcher.NO_MATCH).apply {
            addURI(AUTHORITY, "tasks", URI_TASKS)
            addURI(AUTHORITY, "tasks/*", URI_OPEN_TASK)
            addURI(AUTHORITY, "lists", URI_LISTS)
            addURI(AUTHORITY, "google_lists", URI_GOOGLE_TASK_LISTS)
            addURI(AUTHORITY, "todoagenda", URI_TODO_AGENDA)
            addURI(PURE_CALENDAR_WIDGET, "tasks/*", URI_OPEN_TASK)
        }
    }
}

private val SELECTION_TOKEN =
    Regex("""[ \t\r\n]+|-?[0-9]+|[A-Za-z_][A-Za-z0-9_]*|<=|>=|<>|!=|==|[=<>(),]""")
private const val MAX_SELECTION_LENGTH = 4096
private val SELECTION_KEYWORDS = setOf("AND", "OR", "NOT", "IN", "IS", "NULL")

internal fun isSafeSelection(selection: String?, columns: Set<String>): Boolean {
    if (selection.isNullOrBlank()) return true
    if (selection.length > MAX_SELECTION_LENGTH) return false
    val allowed = columns.map { it.lowercase() }.toSet()
    var index = 0
    while (index < selection.length) {
        val token = SELECTION_TOKEN.matchAt(selection, index)?.value ?: return false
        if (token[0].isLetter() || token[0] == '_') {
            if (token.uppercase() !in SELECTION_KEYWORDS && token.lowercase() !in allowed) {
                return false
            }
        }
        index += token.length
    }
    return true
}

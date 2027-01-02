package org.tasks.kmp

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.InterProcessCoordinator
import androidx.datastore.core.ReadScope
import androidx.datastore.core.Storage
import androidx.datastore.core.StorageConnection
import androidx.datastore.core.WriteScope
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesSerializer
import androidx.datastore.preferences.core.emptyPreferences
import co.touchlab.kermit.Logger
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.FileSystem
import okio.Path.Companion.toPath
import org.tasks.kmp.org.tasks.time.TextStyle

expect fun formatNumber(number: Int, languageTag: String? = null): String

expect fun formatCurrency(
    unscaled: Long,
    scale: Int,
    currencyCode: String,
    roundUp: Boolean,
    languageTag: String? = null,
): String?

expect val PROD_ID: String

expect val DEV_URL: String

expect fun osDescription(): String

expect fun languageDisplayName(languageTag: String): String?

expect fun firstDayOfWeek(): kotlinx.datetime.DayOfWeek

expect fun parseLocalizedInteger(text: String?): Int?

/**
 * The app's preferences, in [OkioStorage]. Not [PreferenceDataStoreFactory.createWithPath]: on the
 * JVM and on Android that uses DataStore's FileStorage, which replaces the file with
 * `Files.move(REPLACE_EXISTING)`. Without ATOMIC_MOVE that deletes the old file before the new one
 * is renamed, and DataStore reads the file without its lock while a write is under way, so such a
 * read could find no file and give empty preferences. OkioStorage writes the same format and
 * replaces the file with an atomic move. [GuardedStorage] around it keeps reads and writes of the
 * file apart and never takes a missing, empty or corrupt file for "no preferences" once this app
 * has read or written some.
 */
fun createDataStore(producePath: () -> String): DataStore<Preferences> =
    PreferenceDataStoreFactory.create(
        storage = GuardedStorage(
            delegate = OkioStorage(FileSystem.SYSTEM, PreferencesSerializer) { producePath().toPath() },
            isEmpty = { it.asMap().isEmpty() },
        ),
        corruptionHandler = ReplaceFileCorruptionHandler {
            Logger.e { "Preferences datastore corrupted, resetting to defaults" }
            emptyPreferences()
        },
    )

/**
 * [delegate], with reads and writes of the file one at a time (within this process), and the last
 * value read or written kept in memory. Once that is not [isEmpty], a read that gives an empty
 * value (no file or an empty file: the defaults) or finds a corrupt file gives that value instead
 * (logged), so the next write puts it back. Only a write makes the value empty again.
 */
internal class GuardedStorage<T>(
    private val delegate: Storage<T>,
    private val isEmpty: (T) -> Boolean,
) : Storage<T> {
    private val mutex = Mutex()

    /** Only used with [mutex] held. */
    private var lastKnown: Any? = NONE

    override fun createConnection(): StorageConnection<T> = Connection(delegate.createConnection())

    @Suppress("UNCHECKED_CAST")
    private suspend fun guardedRead(scope: ReadScope<T>): T {
        val known = lastKnown.takeIf { it !== NONE && !isEmpty(it as T) } as T?
        val value = try {
            scope.readData()
        } catch (e: CorruptionException) {
            if (known == null) throw e
            Logger.e(e, tag = TAG) { "Preferences file unreadable, keeping what was read before" }
            return known
        }
        if (known != null && isEmpty(value)) {
            Logger.w(tag = TAG) { "Preferences file missing or empty, keeping what was read before" }
            return known
        }
        lastKnown = value
        return value
    }

    private inner class Connection(private val connection: StorageConnection<T>) : StorageConnection<T> {
        override val coordinator: InterProcessCoordinator get() = connection.coordinator

        override suspend fun <R> readScope(block: suspend ReadScope<T>.(locked: Boolean) -> R): R =
            mutex.withLock {
                connection.readScope { locked ->
                    val scope = this
                    object : ReadScope<T> {
                        override suspend fun readData(): T = guardedRead(scope)
                        override fun close() = scope.close()
                    }.block(locked)
                }
            }

        override suspend fun writeScope(block: suspend WriteScope<T>.() -> Unit) =
            mutex.withLock {
                var written: Any? = NONE
                connection.writeScope {
                    val scope = this
                    object : WriteScope<T> {
                        override suspend fun readData(): T = guardedRead(scope)
                        override suspend fun writeData(value: T) {
                            scope.writeData(value)
                            written = value
                        }
                        override fun close() = scope.close()
                    }.block()
                }
                // only once the file was replaced
                if (written !== NONE) lastKnown = written
            }

        override fun close() = connection.close()
    }

    private companion object {
        const val TAG = "GuardedStorage"
        val NONE = Any()
    }
}

const val dataStoreFileName = "tasks.preferences_pb"

expect fun formatTime(timestamp: Long, is24HourFormat: Boolean): String

expect fun formatDayOfWeek(timestamp: Long, style: TextStyle, languageTag: String? = null): String

package org.tasks.kmp

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesSerializer
import androidx.datastore.preferences.core.emptyPreferences
import co.touchlab.kermit.Logger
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
 * replaces the file with an atomic move.
 */
fun createDataStore(producePath: () -> String): DataStore<Preferences> =
    PreferenceDataStoreFactory.create(
        storage = OkioStorage(FileSystem.SYSTEM, PreferencesSerializer) { producePath().toPath() },
        corruptionHandler = ReplaceFileCorruptionHandler {
            Logger.e { "Preferences datastore corrupted, resetting to defaults" }
            emptyPreferences()
        },
    )

const val dataStoreFileName = "tasks.preferences_pb"

expect fun formatTime(timestamp: Long, is24HourFormat: Boolean): String

expect fun formatDayOfWeek(timestamp: Long, style: TextStyle, languageTag: String? = null): String

package org.tasks.kmp

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.byteArrayPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okio.Path.Companion.toPath
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

class PreferencesStorageTest {
    @get:Rule val folder = TemporaryFolder()

    private val file: File get() = File(folder.root, dataStoreFileName)

    /**
     * The file is replaced in one step: someone looking at it while the app writes always finds
     * it. DataStore's FileStorage (PreferenceDataStoreFactory.createWithPath) replaces it with
     * Files.move(REPLACE_EXISTING), which deletes the old file before it renames the new one.
     */
    @Test
    fun theFileNeverDisappearsDuringWrites() = runBlocking(Dispatchers.IO) {
        val dataStore = createDataStore { file.absolutePath }
        dataStore.edit { prefs -> repeat(KEYS) { prefs[stringPreferencesKey("key$it")] = "value $it" } }
        val writes = AtomicInteger()
        val looks = AtomicInteger()
        val missing = AtomicInteger()
        val end = System.currentTimeMillis() + 2_000
        val jobs = listOf(
            async {
                while (System.currentTimeMillis() < end) {
                    dataStore.edit { it[intPreferencesKey("counter")] = writes.incrementAndGet() }
                }
            },
            async {
                while (System.currentTimeMillis() < end) {
                    looks.incrementAndGet()
                    if (!file.exists()) missing.incrementAndGet()
                }
            },
        )
        withTimeout(60_000) { jobs.awaitAll() }
        println("writes: ${writes.get()}, looks: ${looks.get()}, file missing: ${missing.get()}")
        assertEquals(0, missing.get())
    }

    /**
     * Reads that come in while another coroutine writes must see the preferences as they were
     * before or after that write, never "no preferences". With createWithPath some of them got
     * empty preferences: DataStore reads the file without its lock while a write is under way, and
     * then it can fall in the moment the file is gone.
     */
    @Test
    fun readsDuringWritesNeverSeeEmptyPreferences() = runBlocking(Dispatchers.IO) {
        val dataStore = createDataStore { file.absolutePath }
        dataStore.edit { prefs -> repeat(KEYS) { prefs[stringPreferencesKey("key$it")] = "value $it" } }
        val writes = AtomicInteger()
        val reads = AtomicInteger()
        val wrong = Collections.synchronizedList(ArrayList<String>())
        val end = System.currentTimeMillis() + 5_000
        val jobs = buildList {
            add(async {
                while (System.currentTimeMillis() < end) {
                    dataStore.edit { it[intPreferencesKey("counter")] = writes.incrementAndGet() }
                }
            })
            repeat(READERS) {
                add(async {
                    while (System.currentTimeMillis() < end) {
                        val size = try {
                            dataStore.data.first().asMap().size
                        } catch (e: Exception) {
                            wrong.add(e.toString()); continue
                        }
                        reads.incrementAndGet()
                        if (size < KEYS) wrong.add("$size keys")
                    }
                })
            }
        }
        withTimeout(60_000) { jobs.awaitAll() }
        println("writes: ${writes.get()}, reads: ${reads.get()}, wrong: ${wrong.size} ${wrong.take(5)}")
        assertEquals(emptyList<String>(), wrong.toList())
    }

    /** The file format is the same: a file written by createWithPath reads the same. */
    @Test
    fun aFileWrittenByCreateWithPathReadsTheSame() = runBlocking {
        val old = File(folder.root, "old.preferences_pb")
        val before = PreferenceDataStoreFactory.createWithPath { old.absolutePath.toPath() }
            .also { it.edit { prefs -> prefs.putSamples() } }
            .data.first()
        old.copyTo(file)

        val now = createDataStore { file.absolutePath }.data.first()

        assertEquals(before.asMap().keys, now.asMap().keys)
        for (key in before.asMap().keys) {
            val a = before.asMap()[key]
            val b = now.asMap()[key]
            if (a is ByteArray) assertArrayEquals(a, b as ByteArray) else assertEquals(a, b)
        }
        assertEquals("Café 🍴", now[stringPreferencesKey("string")])
    }

    /** And the other way round, so going back to an older version keeps the preferences. */
    @Test
    fun createWithPathReadsAFileWrittenHere() = runBlocking {
        val before = createDataStore { file.absolutePath }
            .also { it.edit { prefs -> prefs.putSamples() } }
            .data.first()
        val copy = File(folder.root, "copy.preferences_pb")
        file.copyTo(copy)

        val old = PreferenceDataStoreFactory.createWithPath { copy.absolutePath.toPath() }.data.first()

        assertEquals(before.asMap().keys, old.asMap().keys)
        assertEquals(before[longPreferencesKey("long")], old[longPreferencesKey("long")])
        assertEquals(before[stringSetPreferencesKey("set")], old[stringSetPreferencesKey("set")])
    }

    @Test
    fun aNewFileStartsEmpty() = runBlocking {
        val dataStore: DataStore<Preferences> = createDataStore { file.absolutePath }
        assertEquals(0, dataStore.data.first().asMap().size)
        dataStore.edit { it[intPreferencesKey("width")] = 5 }
        assertEquals(mapOf<Preferences.Key<*>, Any>(Pair(intPreferencesKey("width"), 5)), dataStore.data.first().asMap())
        assertEquals(true, file.exists())
    }

    private fun androidx.datastore.preferences.core.MutablePreferences.putSamples() {
        this[stringPreferencesKey("string")] = "Café 🍴"
        this[intPreferencesKey("int")] = 42
        this[longPreferencesKey("long")] = 1_700_000_000_000
        this[booleanPreferencesKey("boolean")] = true
        this[floatPreferencesKey("float")] = 1.5f
        this[doublePreferencesKey("double")] = 2.25
        this[stringSetPreferencesKey("set")] = setOf("a", "b")
        this[byteArrayPreferencesKey("bytes")] = byteArrayOf(0, 1, 2)
    }

    private companion object {
        const val KEYS = 10
        const val READERS = 4
    }
}

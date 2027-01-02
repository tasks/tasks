package org.tasks.kmp

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.test.assertFailsWith

/** Once preferences were read or written, a file that is gone, empty or corrupt does not wipe them. */
class GuardedStorageTest {
    @get:Rule val folder = TemporaryFolder()

    private val file: File get() = File(folder.root, dataStoreFileName)
    private val name = stringPreferencesKey("name")
    private val width = intPreferencesKey("width")

    /** The preferences as another DataStore reads them from a copy of the file. */
    private fun onDisk(): Map<String, Any> = runBlocking {
        val copy = File(folder.root, "copy-${System.nanoTime()}.preferences_pb")
        file.copyTo(copy)
        createDataStore { copy.absolutePath }.data.first().asMap().mapKeys { it.key.name }
    }

    @Test
    fun aMovedAwayFileDoesNotCountAsEmpty() = runBlocking {
        val dataStore = createDataStore { file.absolutePath }
        dataStore.edit { it[name] = "Café 🍴"; it[width] = 800 }
        Files.move(file.toPath(), File(folder.root, "away").toPath(), StandardCopyOption.ATOMIC_MOVE)

        dataStore.edit { it[width] = 900 }

        assertEquals(mapOf("name" to "Café 🍴", "width" to 900), onDisk())
    }

    @Test
    fun anEmptiedOrCorruptFileDoesNotCountAsEmpty() = runBlocking {
        val dataStore = createDataStore { file.absolutePath }
        dataStore.edit { it[name] = "Work"; it[width] = 800 }
        file.writeBytes(ByteArray(0))
        dataStore.edit { it[width] = 5 }
        assertEquals(mapOf("name" to "Work", "width" to 5), onDisk())

        file.writeBytes(byteArrayOf(0x0a, 0x7f, 0x01))
        dataStore.edit { it[width] = 6 }
        assertEquals(mapOf("name" to "Work", "width" to 6), onDisk())
    }

    @Test
    fun aFailedWriteKeepsEverything() = runBlocking {
        val dataStore = createDataStore { file.absolutePath }
        dataStore.edit { it[name] = "Work"; it[width] = 800 }
        // the file cannot be replaced
        assertTrue(folder.root.setWritable(false))
        try {
            assertFailsWith<IOException> { dataStore.edit { it[width] = 900 } }
        } finally {
            folder.root.setWritable(true)
        }
        assertEquals(mapOf("name" to "Work", "width" to 800), dataStore.data.first().asMap().mapKeys { it.key.name })
        dataStore.edit { it[width] = 1000 }
        assertEquals(mapOf("name" to "Work", "width" to 1000), onDisk())
    }

    @Test
    fun aNewOrCorruptFileStillStartsEmpty() = runBlocking {
        // nothing read before: the defaults, as without the guard
        file.writeBytes(byteArrayOf(0x0a, 0x7f, 0x01))
        val dataStore = createDataStore { file.absolutePath }
        assertEquals(0, dataStore.data.first().asMap().size)
        dataStore.edit { it[width] = 5 }
        assertEquals(mapOf("width" to 5), onDisk())
    }

    @Test
    fun removingEveryKeyIsKept() = runBlocking {
        // only a write makes the preferences empty again
        val dataStore = createDataStore { file.absolutePath }
        dataStore.edit { it[width] = 5 }
        dataStore.edit { it.clear() }
        assertEquals(0, dataStore.data.first().asMap().size)
        dataStore.edit { it[name] = "x" }
        assertEquals(mapOf("name" to "x"), onDisk())
    }
}

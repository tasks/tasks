package org.tasks.caldav.push

import android.content.Context
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import org.tasks.security.KeyStoreEncryption
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

/** Endpoint credentials and subscription URLs are local to this installation. */
@Singleton
internal class PushStore @Inject constructor(
    @ApplicationContext context: Context,
    encryption: KeyStoreEncryption,
) {
    private val store = DataStoreFactory.create(
        serializer = object : Serializer<List<Registration>> {
            override val defaultValue = emptyList<Registration>()

            override suspend fun readFrom(input: InputStream): List<Registration> {
                val clear = encryption.decrypt(input.readBytes().decodeToString())
                return if (clear.isNullOrBlank()) defaultValue else Json.decodeFromString(clear)
            }

            override suspend fun writeTo(t: List<Registration>, output: OutputStream) {
                val encrypted = checkNotNull(encryption.encrypt(Json.encodeToString(t)))
                output.write(encrypted.encodeToByteArray())
            }
        },
        produceFile = { context.noBackupFilesDir.resolve("dav-push") },
    )

    val data = store.data

    suspend fun get(instance: String) = data.first().find { it.instance == instance }

    suspend fun put(value: Registration) {
        store.updateData { rows -> rows.filterNot { it.account == value.account } + value }
    }

    suspend fun remove(instance: String) {
        store.updateData { rows -> rows.filterNot { it.instance == instance } }
    }
}

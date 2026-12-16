package org.tasks.data.db

import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.room3.testing.MigrationTestHelper
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import java.nio.file.Files
import java.nio.file.Paths

internal actual fun tempDatabasePath(): String =
    Files.createTempDirectory("room-migration-test").resolve("migration-test.db").toString()

internal actual fun migrationTestHelper(schemaDir: String, path: String) = MigrationTestHelper(
    schemaDirectoryPath = Paths.get(schemaDir),
    databasePath = Paths.get(path),
    driver = BundledSQLiteDriver(),
    databaseClass = Database::class,
)

internal actual fun databaseBuilder(path: String): RoomDatabase.Builder<Database> =
    Room.databaseBuilder<Database>(name = path)

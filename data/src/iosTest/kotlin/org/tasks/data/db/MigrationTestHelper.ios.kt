package org.tasks.data.db

import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.room3.testing.MigrationTestHelper
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID

internal actual fun tempDatabasePath(): String =
    NSTemporaryDirectory() + "migration-test-" + NSUUID().UUIDString + ".db"

internal actual fun migrationTestHelper(schemaDir: String, path: String) = MigrationTestHelper(
    schemaDirectoryPath = schemaDir,
    fileName = path,
    driver = BundledSQLiteDriver(),
    databaseClass = Database::class,
)

internal actual fun databaseBuilder(path: String): RoomDatabase.Builder<Database> =
    Room.databaseBuilder<Database>(name = path)

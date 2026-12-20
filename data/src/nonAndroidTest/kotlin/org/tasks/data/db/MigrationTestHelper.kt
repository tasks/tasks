package org.tasks.data.db

import androidx.room3.RoomDatabase
import androidx.room3.testing.MigrationTestHelper

internal expect fun tempDatabasePath(): String

internal expect fun migrationTestHelper(schemaDir: String, path: String): MigrationTestHelper

internal expect fun databaseBuilder(path: String): RoomDatabase.Builder<Database>

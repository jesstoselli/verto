package com.verto.data.db

import androidx.room.AutoMigration
import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.DeleteTable
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.migration.AutoMigrationSpec
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

@Database(
    entities = [
        InboxItemEntity::class,
        CategoryEntity::class,
        HabitEntity::class,
        HabitMarkEntity::class,
        TaskEntity::class,
        StepEntity::class,
        OutboxEntity::class,
        SyncStateEntity::class,
    ],
    version = 12,
    // Phones already hold real data in version 1: auto-migrations only, never a destructive fallback.
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4, spec = DropRoutines::class),
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7),
        AutoMigration(from = 7, to = 8),
        AutoMigration(from = 8, to = 9),
        AutoMigration(from = 9, to = 10),
        AutoMigration(from = 10, to = 11),
        AutoMigration(from = 11, to = 12),
    ],
)
@ConstructedBy(VertoDatabaseConstructor::class)
abstract class VertoDatabase : RoomDatabase() {
    abstract fun inboxDao(): InboxDao
    abstract fun categoryDao(): CategoryDao

    abstract fun habitDao(): HabitDao
    abstract fun taskDao(): TaskDao
    abstract fun stepDao(): StepDao
    abstract fun outboxDao(): OutboxDao
    abstract fun syncStateDao(): SyncStateDao
}

/**
 * Routines and anchors are gone from the app. Their rows are dropped only on this phone: the outbox
 * is left alone, so the server keeps them intact in case they ever come back.
 */
@DeleteTable(tableName = "anchors")
@DeleteTable(tableName = "anchor_events")
@DeleteTable(tableName = "routines")
@DeleteTable(tableName = "routine_logs")
@DeleteTable(tableName = "day_energy")
class DropRoutines : AutoMigrationSpec {
    override fun onPostMigrate(connection: SQLiteConnection) {
        connection.execSQL("DELETE FROM steps WHERE taskId IS NULL")
    }
}

// Room's KSP processor generates the actual object for every target.
@Suppress("KotlinNoActualForExpect")
expect object VertoDatabaseConstructor : RoomDatabaseConstructor<VertoDatabase> {
    override fun initialize(): VertoDatabase
}

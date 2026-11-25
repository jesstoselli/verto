package com.verto.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "inbox_items")
data class InboxItemEntity(
    @PrimaryKey val id: String,
    val text: String,
    val createdAt: Long,
    val source: String,
    val state: String,
    val updatedAt: Long,
    val deletedAt: Long?,
)

// dueKind and pinnedToToday are legacy columns kept for the one-off move of pinned tasks onto a date.
@Entity(tableName = "tasks", indices = [Index("seriesId")])
data class TaskEntity(
    @PrimaryKey val id: String,
    val title: String,
    val notes: String?,
    val dueDate: String?,
    val dueKind: String?,
    val pinnedToToday: Boolean,
    val doneAt: Long?,
    val updatedAt: Long,
    val deletedAt: Long?,
    @ColumnInfo(defaultValue = "0") val urgent: Boolean = false,
    @ColumnInfo(defaultValue = "0") val position: Int = 0,
    // ISO day numbers like "2,4"; empty once the series is stopped. Only the series record has it.
    @ColumnInfo(defaultValue = "NULL") val repeatDays: String? = null,
    @ColumnInfo(defaultValue = "NULL") val seriesStart: String? = null,
    @ColumnInfo(defaultValue = "NULL") val seriesEnd: String? = null,
    @ColumnInfo(defaultValue = "NULL") val seriesId: String? = null,
    // Wire values like "morning,evening"; null or "" means none.
    @ColumnInfo(defaultValue = "NULL") val reminders: String? = null,
    @ColumnInfo(defaultValue = "NULL") val categoryId: String? = null,
    // Series records only: RepeatKind wire value (null = weekly) and the N of "a cada N dias".
    @ColumnInfo(defaultValue = "NULL") val repeatKind: String? = null,
    @ColumnInfo(defaultValue = "NULL") val repeatEvery: Int? = null,
    // "14:30"; its reminder fires half an hour before.
    @ColumnInfo(defaultValue = "NULL") val reminderTime: String? = null,
)

// routineId, plan and energy are legacy columns: new writes leave them null / "low", but the table keeps them.
@Entity(tableName = "steps", indices = [Index("taskId")])
data class StepEntity(
    @PrimaryKey val id: String,
    val taskId: String?,
    val routineId: String?,
    val plan: String?,
    // "order" is an SQL keyword.
    @ColumnInfo(name = "position") val order: Int,
    val title: String,
    val energy: String,
    val doneAt: Long?,
    val updatedAt: Long,
    val deletedAt: Long?,
)

/** One pending row per record: rewriting a record replaces its entry, so a push sends only the latest state. */
@Entity(tableName = "outbox", indices = [Index(value = ["entityType", "entityId"], unique = true)])
data class OutboxEntity(
    @PrimaryKey(autoGenerate = true) val seq: Long = 0,
    val entityType: String,
    val entityId: String,
    val payload: String,
    val deletedAt: Long?,
    val clientUpdatedAt: Long,
)

/** Small named values the sync engine keeps next to the data they describe (pull cursor, last sync). */
@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val name: String,
    val value: String,
)

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val color: String,
    val updatedAt: Long,
    val deletedAt: Long?,
)

@Entity(tableName = "habits")
data class HabitEntity(
    @PrimaryKey val id: String,
    val name: String,
    val color: String,
    val position: Int,
    val updatedAt: Long,
    val deletedAt: Long?,
)

/** One day a habit was done. The id comes from (habit, date), so two devices marking the same day agree. */
@Entity(tableName = "habit_marks", indices = [Index("habitId")])
data class HabitMarkEntity(
    @PrimaryKey val id: String,
    val habitId: String,
    // ISO date, the logical day it was done.
    val date: String,
    val updatedAt: Long,
    val deletedAt: Long?,
)

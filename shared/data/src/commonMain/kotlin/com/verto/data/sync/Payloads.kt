package com.verto.data.sync

import com.verto.data.WireLists
import com.verto.data.db.CategoryEntity
import com.verto.data.db.HabitEntity
import com.verto.data.db.HabitMarkEntity
import com.verto.data.db.InboxItemEntity
import com.verto.data.db.StepEntity
import com.verto.data.db.TaskEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Instant

// Unknown keys are ignored so a newer client can add fields without breaking this one.
internal val SyncJson = Json {
    encodeDefaults = true
    ignoreUnknownKeys = true
}

// Key names are the sync contract with the API (SyncEntityCatalog.cs); rename nothing here without the server.
// updatedAt is not required by the server; it travels so a pulled row keeps its original edit time.

@Serializable
internal data class InboxPayload(
    val text: String,
    val createdAt: String,
    val source: String,
    val state: String,
    val updatedAt: String? = null,
)

// dueKind, pinnedToToday, routineId, plan and energy are legacy keys: the server still requires some of
// them, so they always go out with neutral values and are only read back for the move to dated tasks.

@Serializable
internal data class TaskPayload(
    val title: String,
    val notes: String? = null,
    val dueDate: String? = null,
    val dueKind: String? = null,
    val pinnedToToday: Boolean = false,
    val doneAt: String? = null,
    val updatedAt: String? = null,
    val urgent: Boolean = false,
    val position: Int? = null,
    val repeatDays: List<Int>? = null,
    val seriesStart: String? = null,
    val seriesEnd: String? = null,
    val seriesId: String? = null,
    val reminders: List<String>? = null,
    val categoryId: String? = null,
    val repeatKind: String? = null,
    val repeatEvery: Int? = null,
    val reminderTime: String? = null,
)

@Serializable
internal data class StepPayload(
    val taskId: String?,
    val routineId: String? = null,
    val plan: String? = null,
    val order: Int,
    val title: String,
    val energy: String = LOW_ENERGY,
    val doneAt: String?,
    val updatedAt: String? = null,
)

internal fun Long.iso(): String = Instant.fromEpochMilliseconds(this).toString()

internal fun InboxItemEntity.toPayload() = InboxPayload(text, createdAt.iso(), source, state, updatedAt.iso())

internal fun TaskEntity.toPayload() = TaskPayload(
    title, notes, dueDate, dueKind = null, pinnedToToday = false, doneAt?.iso(), updatedAt.iso(), urgent, position,
    repeatDays = repeatDays?.let(WireLists::columnToDayNumbers),
    seriesStart, seriesEnd, seriesId,
    reminders = WireLists.columnToReminderWires(reminders).ifEmpty { null },
    categoryId = categoryId,
    repeatKind = repeatKind,
    repeatEvery = repeatEvery,
    reminderTime = reminderTime,
)

internal fun StepEntity.toPayload() =
    StepPayload(taskId, routineId = null, plan = null, order, title, energy = LOW_ENERGY, doneAt?.iso(), updatedAt.iso())

internal const val LOW_ENERGY = "low"

@Serializable
internal data class CategoryPayload(
    val name: String,
    val color: String,
    val updatedAt: String? = null,
)

internal fun CategoryEntity.toPayload() = CategoryPayload(name, color, updatedAt.iso())

@Serializable
internal data class HabitPayload(
    val name: String,
    val color: String,
    val position: Int = 0,
    val updatedAt: String? = null,
)

internal fun HabitEntity.toPayload() = HabitPayload(name, color, position, updatedAt.iso())

@Serializable
internal data class HabitMarkPayload(
    val habitId: String,
    val date: String,
    val updatedAt: String? = null,
)

internal fun HabitMarkEntity.toPayload() = HabitMarkPayload(habitId, date, updatedAt.iso())

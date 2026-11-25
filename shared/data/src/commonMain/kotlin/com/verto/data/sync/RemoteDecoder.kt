package com.verto.data.sync

import com.verto.data.WireLists
import com.verto.data.db.CategoryEntity
import com.verto.data.db.HabitEntity
import com.verto.data.db.HabitMarkEntity
import com.verto.data.db.InboxItemEntity
import com.verto.data.db.StepEntity
import com.verto.data.db.TaskEntity
import kotlinx.datetime.LocalDate
import kotlinx.serialization.SerializationException
import kotlin.time.Instant

internal sealed interface Decoded {
    data class Row(val entity: Any) : Decoded

    /** A type this app dropped on purpose: skipped for good, never parked. */
    data object Ignored : Decoded

    /** A newer client's type or field: parked and retried on later pulls. */
    data object Unreadable : Decoded
}

/** Turns a pulled record back into the row it came from. */
internal object RemoteDecoder {

    // Routines, anchors and the day's energy left the app; the server keeps them, this phone does not.
    private val removedTypes = setOf("anchor", "anchor_event", "routine", "routine_log", "day_energy")

    /** One bad record is reported instead of thrown, so it never stops the whole pull. */
    fun decode(entityType: String, id: String, payload: String, deletedAt: Long?, receivedAt: Long, today: LocalDate): Decoded {
        if (entityType in removedTypes) return Decoded.Ignored
        return try {
            when (entityType) {
                "category" -> SyncJson.decodeFromString(CategoryPayload.serializer(), payload).run {
                    Decoded.Row(CategoryEntity(id, name, color, updatedAt.msOr(receivedAt), deletedAt))
                }
                "habit" -> SyncJson.decodeFromString(HabitPayload.serializer(), payload).run {
                    Decoded.Row(HabitEntity(id, name, color, position, updatedAt.msOr(receivedAt), deletedAt))
                }
                "habit_mark" -> SyncJson.decodeFromString(HabitMarkPayload.serializer(), payload).run {
                    Decoded.Row(HabitMarkEntity(id, habitId, date, updatedAt.msOr(receivedAt), deletedAt))
                }
                "inbox_item" -> SyncJson.decodeFromString(InboxPayload.serializer(), payload).run {
                    Decoded.Row(InboxItemEntity(id, text, createdAt.ms(), source, state, updatedAt.msOr(receivedAt), deletedAt))
                }
                "task" -> SyncJson.decodeFromString(TaskPayload.serializer(), payload).run {
                    // A pin meant "I'll do it today", which outweighs any date; the pin itself is gone.
                    Decoded.Row(
                        TaskEntity(id, title, notes, if (pinnedToToday) today.toString() else dueDate, dueKind, false, doneAt?.ms(), updatedAt.msOr(receivedAt), deletedAt, urgent, position ?: Int.MAX_VALUE, repeatDays?.let(WireLists::dayNumbersToColumn), seriesStart, seriesEnd, seriesId, WireLists.reminderWiresToColumn(reminders), categoryId, repeatKind, repeatEvery, reminderTime),
                    )
                }
                "step" -> SyncJson.decodeFromString(StepPayload.serializer(), payload).run {
                    // A step without a task belonged to a routine.
                    if (taskId == null) {
                        Decoded.Ignored
                    } else {
                        Decoded.Row(StepEntity(id, taskId, routineId, plan, order, title, energy, doneAt?.ms(), updatedAt.msOr(receivedAt), deletedAt))
                    }
                }
                else -> Decoded.Unreadable
            }
        } catch (_: SerializationException) {
            Decoded.Unreadable
        } catch (_: IllegalArgumentException) {
            Decoded.Unreadable
        }
    }

    private fun String.ms(): Long = Instant.parse(this).toEpochMilliseconds()

    private fun String?.msOr(fallback: Long): Long = this?.ms() ?: fallback
}

package com.verto.data.sync

import com.verto.data.db.InboxItemEntity
import com.verto.data.db.StepEntity
import com.verto.data.db.TaskEntity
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
    fun decode(entityType: String, id: String, payload: String, deletedAt: Long?, receivedAt: Long): Decoded {
        if (entityType in removedTypes) return Decoded.Ignored
        return try {
            when (entityType) {
                "inbox_item" -> SyncJson.decodeFromString(InboxPayload.serializer(), payload).run {
                    Decoded.Row(InboxItemEntity(id, text, createdAt.ms(), source, state, updatedAt.msOr(receivedAt), deletedAt))
                }
                "task" -> SyncJson.decodeFromString(TaskPayload.serializer(), payload).run {
                    Decoded.Row(
                        TaskEntity(id, title, notes, dueDate, dueKind, pinnedToToday, doneAt?.ms(), updatedAt.msOr(receivedAt), deletedAt, urgent, position ?: Int.MAX_VALUE),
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

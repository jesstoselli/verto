package com.verto.data.sync

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import com.verto.data.db.CategoryEntity
import com.verto.data.db.HabitEntity
import com.verto.data.db.HabitMarkEntity
import com.verto.data.db.InboxItemEntity
import com.verto.data.db.OutboxEntity
import com.verto.data.db.StepEntity
import com.verto.data.db.SyncStateEntity
import com.verto.data.db.TaskEntity
import com.verto.data.db.VertoDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlin.time.Instant

/** A change pulled from the server, payload still as JSON text. */
@Serializable
data class RemoteChange(
    val entityType: String,
    val id: String,
    val payload: String,
    val deletedAt: Long?,
)

/** The only way in to the database for app code: writes go through [write], so none can skip the outbox. */
class LocalStore(internal val db: VertoDatabase) {

    /** Row and outbox entry commit together, so the sync engine can never miss a local change. */
    suspend fun <T> write(block: suspend WriteScope.() -> T): T =
        db.useWriterConnection { transactor ->
            transactor.immediateTransaction { WriteScope(db).block() }
        }

    suspend fun pendingBatch(limit: Int): List<OutboxEntity> = db.outboxDao().oldest(limit)

    suspend fun markSent(seqs: List<Long>) {
        if (seqs.isNotEmpty()) db.outboxDao().deleteSent(seqs)
    }

    fun observePendingCount(): Flow<Int> = db.outboxDao().observeSize()

    /**
     * Writes pulled records straight to their tables (they must not go back out through the outbox)
     * and moves the cursor in the same transaction, so a crash never skips or half-applies a page.
     * A record this build cannot read (a newer client's type or field) is parked instead of dropped,
     * since the cursor moves past it, and retried on every pull until an update can read it.
     * Types this app dropped on purpose (routines and friends) are skipped for good, even when parked.
     */
    suspend fun applyRemote(changes: List<RemoteChange>, cursor: Long, receivedAt: Long, today: LocalDate) {
        db.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val stillParked = linkedMapOf<Pair<String, String>, RemoteChange>()
                for (change in readParked() + changes) {
                    // A local edit still waiting in the outbox wins: it reaches the server on the next push.
                    if (db.outboxDao().hasPending(change.entityType, change.id)) continue
                    val key = change.entityType to change.id
                    when (val decoded = RemoteDecoder.decode(change.entityType, change.id, change.payload, change.deletedAt, receivedAt, today)) {
                        is Decoded.Row -> {
                            upsertQuietly(decoded.entity)
                            // The server knows it now, so a later touch has no siblings to send along.
                            when (val row = decoded.entity) {
                                is TaskEntity -> forgetGenerated(db, row.id)
                                is StepEntity -> row.taskId?.let { forgetGenerated(db, it) }
                            }
                            stillParked.remove(key)
                        }
                        Decoded.Ignored -> stillParked.remove(key)
                        // The server accepts tombstones with a minimal payload: delete by id.
                        Decoded.Unreadable -> if (change.deletedAt != null) {
                            markDeleted(change.entityType, change.id, change.deletedAt)
                            if (change.entityType == "task") forgetGenerated(db, change.id)
                            stillParked.remove(key)
                        } else {
                            stillParked[key] = change
                        }
                    }
                }
                db.syncStateDao().put(SyncStateEntity(PARKED, SyncJson.encodeToString(stillParked.values.toList())))
                db.syncStateDao().put(SyncStateEntity(CURSOR, cursor.toString()))
            }
        }
    }

    suspend fun cursor(): Long = db.syncStateDao().get(CURSOR)?.toLongOrNull() ?: 0L

    suspend fun lastSyncedAt(): Instant? = db.syncStateDao().get(LAST_SYNCED_AT)?.let { Instant.parse(it) }

    suspend fun setLastSyncedAt(at: Instant) = db.syncStateDao().put(SyncStateEntity(LAST_SYNCED_AT, at.toString()))

    private suspend fun upsertQuietly(row: Any) {
        when (row) {
            is InboxItemEntity -> db.inboxDao().upsert(row)
            is CategoryEntity -> db.categoryDao().upsert(row)
            is HabitEntity -> db.habitDao().upsert(row)
            is HabitMarkEntity -> db.habitDao().upsertMark(row)
            is TaskEntity -> db.taskDao().upsert(row)
            is StepEntity -> db.stepDao().upsert(row)
            else -> Unit
        }
    }

    internal suspend fun parked(): List<RemoteChange> = readParked()

    private suspend fun readParked(): List<RemoteChange> =
        db.syncStateDao().get(PARKED)?.let { SyncJson.decodeFromString<List<RemoteChange>>(it) } ?: emptyList()

    private suspend fun markDeleted(entityType: String, id: String, deletedAt: Long) {
        when (entityType) {
            "category" -> db.categoryDao().get(id)?.let { db.categoryDao().upsert(it.copy(deletedAt = deletedAt, updatedAt = deletedAt)) }
            "habit" -> db.habitDao().get(id)?.let { db.habitDao().upsert(it.copy(deletedAt = deletedAt, updatedAt = deletedAt)) }
            "habit_mark" -> db.habitDao().getMark(id)?.let { db.habitDao().upsertMark(it.copy(deletedAt = deletedAt, updatedAt = deletedAt)) }
            "inbox_item" -> db.inboxDao().get(id)?.let { db.inboxDao().upsert(it.copy(deletedAt = deletedAt, updatedAt = deletedAt)) }
            "task" -> db.taskDao().get(id)?.let { db.taskDao().upsert(it.copy(deletedAt = deletedAt, updatedAt = deletedAt)) }
            "step" -> db.stepDao().get(id)?.let { db.stepDao().upsert(it.copy(deletedAt = deletedAt, updatedAt = deletedAt)) }
            else -> Unit
        }
    }

    internal companion object {
        const val CURSOR = "pull_cursor"
        const val LAST_SYNCED_AT = "last_synced_at"
        const val PARKED = "parked_changes"
        const val LIST_FIRST_MIGRATED = "list_first_migrated"
        const val GENERATED = "generated_occurrences"
        const val REMOVED_BY_EDIT = "occurrences_removed_by_edit"
    }
}

// Local-only sets of record ids, kept in sync_state: they describe this phone's history, not the records.
private suspend fun readIds(db: VertoDatabase, name: String): Set<String> =
    db.syncStateDao().get(name)?.let { SyncJson.decodeFromString<List<String>>(it).toSet() } ?: emptySet()

private suspend fun saveIds(db: VertoDatabase, name: String, ids: Set<String>) =
    db.syncStateDao().put(SyncStateEntity(name, SyncJson.encodeToString(ids.sorted())))

/** True when [taskId] was still an untouched generated occurrence. */
private suspend fun forgetGenerated(db: VertoDatabase, taskId: String): Boolean {
    val ids = readIds(db, LocalStore.GENERATED)
    if (taskId !in ids) return false
    saveIds(db, LocalStore.GENERATED, ids - taskId)
    return true
}

class WriteScope internal constructor(private val db: VertoDatabase) {

    suspend fun put(entity: CategoryEntity) {
        db.categoryDao().upsert(entity)
        enqueue("category", entity.id, SyncJson.encodeToString(entity.toPayload()), entity.deletedAt, entity.updatedAt)
    }

    suspend fun put(entity: HabitEntity) {
        db.habitDao().upsert(entity)
        enqueue("habit", entity.id, SyncJson.encodeToString(entity.toPayload()), entity.deletedAt, entity.updatedAt)
    }

    suspend fun put(entity: HabitMarkEntity) {
        db.habitDao().upsertMark(entity)
        enqueue("habit_mark", entity.id, SyncJson.encodeToString(entity.toPayload()), entity.deletedAt, entity.updatedAt)
    }

    suspend fun put(entity: InboxItemEntity) {
        db.inboxDao().upsert(entity)
        enqueue("inbox_item", entity.id, SyncJson.encodeToString(entity.toPayload()), entity.deletedAt, entity.updatedAt)
    }

    suspend fun put(entity: TaskEntity) {
        db.taskDao().upsert(entity)
        val wasGenerated = forgetGenerated(db, entity.id)
        enqueue(entity)
        if (wasGenerated) db.stepDao().forTask(entity.id).forEach { enqueue(it) }
    }

    suspend fun put(entity: StepEntity) {
        db.stepDao().upsert(entity)
        val taskId = entity.taskId
        // Parent first, then every sibling: a phone that pulls the parent never generates its steps.
        if (taskId != null && forgetGenerated(db, taskId)) {
            db.taskDao().get(taskId)?.let { enqueue(it) }
            db.stepDao().forTask(taskId).forEach { enqueue(it) }
        }
        enqueue(entity)
    }

    /**
     * The one write that skips the outbox. An untouched occurrence is derived the same way on every phone,
     * so pushing it could only overwrite a done or deleted copy on the server; a pulled copy must win over
     * it instead, which works because nothing for it is pending. The first [put] on it or one of its steps
     * queues the whole occurrence.
     */
    internal suspend fun putGenerated(task: TaskEntity, steps: List<StepEntity>) {
        steps.forEach { db.stepDao().upsert(it) }
        db.taskDao().upsert(task)
        saveIds(db, LocalStore.GENERATED, readIds(db, LocalStore.GENERATED) + task.id)
    }

    /**
     * Moves a row within its day. An untouched occurrence stays untouched: its place is local layout, and
     * queueing it would let it overwrite a done or deleted copy on the server.
     */
    internal suspend fun reposition(entity: TaskEntity) {
        if (entity.id in readIds(db, LocalStore.GENERATED)) db.taskDao().upsert(entity) else put(entity)
    }

    /** Keeps the untouched set to occurrences that can still be touched, so it does not grow forever. */
    internal suspend fun keepGenerated(stillOpen: suspend (TaskEntity) -> Boolean) {
        val ids = readIds(db, LocalStore.GENERATED)
        val kept = ids.filter { id -> db.taskDao().get(id)?.let { stillOpen(it) } == true }.toSet()
        if (kept != ids) saveIds(db, LocalStore.GENERATED, kept)
    }

    /**
     * Occurrences tombstoned because a series edit dropped their weekday. Only these come back when the
     * weekday does; a "Só esse dia" tombstone looks the same on the row, so the reason lives here.
     */
    internal suspend fun removedByEdit(): Set<String> = readIds(db, LocalStore.REMOVED_BY_EDIT)

    internal suspend fun setRemovedByEdit(ids: Set<String>) = saveIds(db, LocalStore.REMOVED_BY_EDIT, ids)

    private suspend fun enqueue(entity: TaskEntity) =
        enqueue("task", entity.id, SyncJson.encodeToString(entity.toPayload()), entity.deletedAt, entity.updatedAt)

    private suspend fun enqueue(entity: StepEntity) =
        enqueue("step", entity.id, SyncJson.encodeToString(entity.toPayload()), entity.deletedAt, entity.updatedAt)

    private suspend fun enqueue(type: String, id: String, payload: String, deletedAt: Long?, updatedAt: Long) =
        db.outboxDao().enqueue(
            OutboxEntity(entityType = type, entityId = id, payload = payload, deletedAt = deletedAt, clientUpdatedAt = updatedAt),
        )
}

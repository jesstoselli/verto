package com.verto.data

import com.verto.data.db.InboxItemEntity
import com.verto.data.db.StepEntity
import com.verto.data.db.TaskEntity
import com.verto.data.sync.toEnum
import com.verto.domain.model.InboxItem
import com.verto.domain.model.Step
import com.verto.domain.model.Task
import kotlinx.datetime.LocalDate
import kotlin.time.Instant

private fun Long.toInstant(): Instant = Instant.fromEpochMilliseconds(this)

internal fun InboxItemEntity.toDomain() =
    InboxItem(id, text, createdAt.toInstant(), source.toEnum(), state.toEnum(), rawSince = updatedAt.toInstant())

internal fun TaskEntity.toDomain() = Task(
    id = id,
    title = title,
    notes = notes,
    dueDate = dueDate?.let { LocalDate.parse(it) },
    doneAt = doneAt?.toInstant(),
    urgent = urgent,
    position = position,
)

/** A write through the app means she picked the date herself, so the legacy pin is cleared. */
internal fun Task.toEntity(updatedAt: Long, deletedAt: Long? = null) = TaskEntity(
    id = id,
    title = title,
    notes = notes,
    dueDate = dueDate?.toString(),
    dueKind = null,
    pinnedToToday = false,
    doneAt = doneAt?.toEpochMilliseconds(),
    updatedAt = updatedAt,
    deletedAt = deletedAt,
    urgent = urgent,
    position = position,
)

// Steps without a task were routine steps; the migration and the decoder keep them out of the table.
internal fun StepEntity.toDomain() = Step(id, checkNotNull(taskId), order, title, doneAt?.toInstant())

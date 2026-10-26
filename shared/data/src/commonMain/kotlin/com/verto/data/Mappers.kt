package com.verto.data

import com.verto.data.db.InboxItemEntity
import com.verto.data.db.StepEntity
import com.verto.data.db.TaskEntity
import com.verto.data.sync.toEnum
import com.verto.domain.model.InboxItem
import com.verto.domain.model.ReminderPeriod
import com.verto.domain.model.Step
import com.verto.domain.model.Task
import com.verto.domain.model.Repeat
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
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
    seriesId = seriesId,
    repeat = seriesStart?.let { start ->
        Repeat(
            days = repeatDays.orEmpty().split(',').filter { it.isNotBlank() }.map { DayOfWeek(it.toInt()) }.toSet(),
            start = LocalDate.parse(start),
            end = seriesEnd?.let { LocalDate.parse(it) },
        )
    },
    reminders = reminders.toReminderPeriods(),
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
    repeatDays = repeat?.days?.map { it.isoDayNumber }?.sorted()?.joinToString(","),
    seriesStart = repeat?.start?.toString(),
    seriesEnd = repeat?.end?.toString(),
    seriesId = seriesId,
    reminders = reminders.toWire(),
)

// A period this build does not know (a newer client's) is left out rather than failing the read.
internal fun String?.toReminderPeriods(): Set<ReminderPeriod> {
    val wires = orEmpty().split(',').toSet()
    return ReminderPeriod.entries.filter { it.wire in wires }.toSet()
}

internal fun Set<ReminderPeriod>.toWire(): String? =
    sortedBy { it.ordinal }.joinToString(",") { it.wire }.ifEmpty { null }

// Steps without a task were routine steps; the migration and the decoder keep them out of the table.
internal fun StepEntity.toDomain() = Step(id, checkNotNull(taskId), order, title, doneAt?.toInstant())

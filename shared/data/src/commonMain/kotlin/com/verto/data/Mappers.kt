package com.verto.data

import kotlinx.datetime.LocalTime
import com.verto.data.db.CategoryEntity
import com.verto.data.db.InboxItemEntity
import com.verto.data.db.StepEntity
import com.verto.data.db.TaskEntity
import com.verto.data.sync.toEnum
import com.verto.domain.model.Category
import com.verto.domain.model.CategoryColor
import com.verto.domain.model.InboxItem
import com.verto.domain.model.Step
import com.verto.domain.model.Task
import com.verto.domain.model.Repeat
import com.verto.domain.model.RepeatKind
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
    seriesId = seriesId,
    repeat = seriesStart?.takeIf { isSeries }?.let { start ->
        Repeat(
            days = WireLists.columnToDays(repeatDays),
            start = LocalDate.parse(start),
            end = seriesEnd?.let { LocalDate.parse(it) },
            kind = RepeatKind.fromWire(repeatKind),
            every = repeatEvery ?: 1,
        )
    },
    reminders = WireLists.columnToReminders(reminders),
    categoryId = categoryId,
    reminderTime = reminderTime?.let { runCatching { LocalTime.parse(it) }.getOrNull() },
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
    repeatDays = repeat?.days?.let(WireLists::daysToColumn),
    seriesStart = repeat?.start?.toString(),
    seriesEnd = repeat?.end?.toString(),
    repeatKind = repeat?.kind?.takeIf { it != RepeatKind.Weekly }?.wire,
    repeatEvery = repeat?.takeIf { it.kind == RepeatKind.EveryNDays }?.every,
    seriesId = seriesId,
    reminders = WireLists.remindersToColumn(reminders),
    categoryId = categoryId,
    reminderTime = reminderTime?.toString(),
)

// Steps without a task were routine steps; the migration and the decoder keep them out of the table.
internal fun StepEntity.toDomain() = Step(id, checkNotNull(taskId), order, title, doneAt?.toInstant())

internal fun CategoryEntity.toDomain() = Category(id, name, CategoryColor.fromWire(color))

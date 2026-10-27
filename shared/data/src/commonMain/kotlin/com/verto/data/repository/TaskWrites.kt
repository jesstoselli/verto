package com.verto.data.repository

import com.verto.data.isSeries

import com.verto.data.IdGenerator
import com.verto.data.db.StepDao
import com.verto.data.db.StepEntity
import com.verto.data.db.TaskDao
import com.verto.data.db.TaskEntity
import com.verto.data.sync.LOW_ENERGY
import com.verto.data.sync.WriteScope
import com.verto.data.toDomain
import com.verto.data.toEntity
import com.verto.domain.model.Task
import com.verto.domain.rules.TaskRules
import kotlin.time.Instant

/**
 * A record pulled without a position sits at Int.MAX_VALUE, where "max + 1" would wrap to the top;
 * renumbering the day first keeps a new task at the end.
 */
internal suspend fun WriteScope.nextPositionOn(taskDao: TaskDao, dueDate: String?, excludingId: String, nowMs: Long): Int {
    val max = taskDao.maxPositionOn(dueDate, excludingId) ?: return 0
    if (max < Int.MAX_VALUE) return max + 1
    val day = taskDao.active()
        .filter { it.dueDate == dueDate && !it.isSeries && it.id != excludingId }
        .sortedWith(compareBy<TaskEntity> { it.position }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }.thenBy { it.id })
    day.forEachIndexed { index, row ->
        if (row.position != index) reposition(row.copy(position = index, updatedAt = nowMs))
    }
    return day.size
}

/**
 * Writes a task the way the editor's "Salvar" means it. An edit keeps the row's series link unless
 * [keepSeriesLink] is off, which is how an occurrence becomes a plain task.
 */
internal suspend fun WriteScope.writeTask(
    taskDao: TaskDao,
    stepDao: StepDao,
    ids: IdGenerator,
    draft: TaskDraft,
    id: String,
    now: Instant,
    keepSeriesLink: Boolean = true,
) {
    val nowMs = now.toEpochMilliseconds()
    val existing = taskDao.get(id)
    val current = stepDao.forTask(id)
    val draftSteps = draft.steps.filter { it.title.isNotBlank() }
    val kept = draftSteps.mapNotNull { it.id }.toSet()
    current.filter { it.id !in kept }.forEach { put(it.copy(deletedAt = nowMs, updatedAt = nowMs)) }

    val steps = draftSteps.mapIndexed { index, step ->
        StepEntity(
            id = step.id ?: ids.newId(),
            taskId = id,
            routineId = null,
            plan = null,
            order = index,
            title = step.title.trim(),
            energy = LOW_ENERGY,
            doneAt = current.firstOrNull { it.id == step.id }?.doneAt,
            updatedAt = nowMs,
            deletedAt = null,
        )
    }
    steps.forEach { put(it) }

    val dueDate = draft.dueDate
    // A day change (or a new task) joins the end of that day; otherwise the user's order stays.
    val position = if (existing == null || existing.dueDate != dueDate?.toString()) {
        nextPositionOn(taskDao, dueDate?.toString(), id, nowMs)
    } else {
        existing.position
    }
    val task = Task(
        id = id,
        title = draft.title.trim(),
        notes = draft.notes?.trim()?.ifBlank { null },
        dueDate = draft.dueDate,
        doneAt = existing?.doneAt?.let { Instant.fromEpochMilliseconds(it) },
        urgent = draft.urgent,
        position = position,
        // Reminders hang off the due date, so an undated task has nothing to remind about.
        reminders = if (dueDate == null) emptySet() else draft.reminders,
        reminderTime = if (dueDate == null) null else draft.reminderTime,
        categoryId = draft.categoryId,
    )
    // Only a change to the step list re-derives doneAt; otherwise a "Concluir" or "Reabrir" tapped
    // in the editor would be undone by the "Salvar" that follows it.
    val stepsChanged = draftSteps.any { it.id == null } || current.any { it.id !in kept }
    val doneAt = if (stepsChanged) TaskRules.doneAtAfterStepChange(task, steps.map { it.toDomain() }, now) else task.doneAt
    val entity = task.copy(doneAt = doneAt).toEntity(nowMs)
    put(
        if (keepSeriesLink && existing != null) {
            entity.copy(
                repeatDays = existing.repeatDays,
                seriesStart = existing.seriesStart,
                seriesEnd = existing.seriesEnd,
                seriesId = existing.seriesId,
                repeatKind = existing.repeatKind,
                repeatEvery = existing.repeatEvery,
            )
        } else {
            entity
        },
    )
}

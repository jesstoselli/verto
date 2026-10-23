package com.verto.data.repository

import com.verto.data.IdGenerator
import com.verto.data.db.StepEntity
import com.verto.data.db.TaskEntity
import com.verto.data.sync.LocalStore
import com.verto.data.sync.WriteScope
import com.verto.data.sync.LOW_ENERGY
import com.verto.data.toDomain
import com.verto.data.toEntity
import com.verto.domain.model.Step
import com.verto.domain.model.Task
import com.verto.domain.rules.TaskRules
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate
import kotlin.time.Clock
import kotlin.time.Instant

class TaskRepository(
    private val store: LocalStore,
    private val clock: Clock,
    private val ids: IdGenerator,
) {
    private val taskDao = store.db.taskDao()
    private val stepDao = store.db.stepDao()

    fun observeTasks(): Flow<List<Task>> = taskDao.observeActive().map { rows -> rows.map { it.toDomain() } }

    fun observeAllSteps(): Flow<List<Step>> = stepDao.observeActive().map { rows -> rows.map { it.toDomain() } }

    suspend fun draftFor(id: String): TaskDraft? {
        val row = taskDao.get(id)?.takeIf { it.deletedAt == null } ?: return null
        return TaskDraft(
            id = row.id,
            title = row.title,
            notes = row.notes,
            dueDate = row.dueDate?.let { LocalDate.parse(it) },
            urgent = row.urgent,
            steps = stepDao.forTask(id).map { StepDraft(it.id, it.title) },
            done = row.doneAt != null,
        )
    }

    suspend fun save(draft: TaskDraft): String {
        require(draft.title.isNotBlank()) { "A task needs a title" }
        val id = draft.id ?: ids.newId()
        val now = clock.now()
        val nowMs = now.toEpochMilliseconds()
        store.write {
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
                nextPositionOn(dueDate?.toString(), id, nowMs)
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
            )
            // Only a change to the step list re-derives doneAt; otherwise a "Concluir" or "Reabrir" tapped
            // in the editor would be undone by the "Salvar" that follows it.
            val stepsChanged = draftSteps.any { it.id == null } || current.any { it.id !in kept }
            val doneAt = if (stepsChanged) TaskRules.doneAtAfterStepChange(task, steps.map { it.toDomain() }, now) else task.doneAt
            put(task.copy(doneAt = doneAt).toEntity(nowMs))
        }
        return id
    }

    /**
     * A record pulled without a position sits at Int.MAX_VALUE, where "max + 1" would wrap to the top;
     * renumbering the day first keeps a new task at the end.
     */
    private suspend fun WriteScope.nextPositionOn(dueDate: String?, excludingId: String, nowMs: Long): Int {
        val max = taskDao.maxPositionOn(dueDate, excludingId) ?: return 0
        if (max < Int.MAX_VALUE) return max + 1
        val day = taskDao.active()
            .filter { it.dueDate == dueDate && it.id != excludingId }
            .sortedWith(compareBy<TaskEntity> { it.position }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }.thenBy { it.id })
        day.forEachIndexed { index, row ->
            if (row.position != index) put(row.copy(position = index, updatedAt = nowMs))
        }
        return day.size
    }

    /** Finishing checks every open step, so the list never shows a done task with unchecked steps. */
    suspend fun setDone(id: String, done: Boolean) {
        val nowMs = clock.now().toEpochMilliseconds()
        store.write {
            val row = taskDao.get(id) ?: return@write
            put(row.copy(doneAt = if (done) row.doneAt ?: nowMs else null, updatedAt = nowMs))
            if (done) {
                stepDao.forTask(id).filter { it.doneAt == null }.forEach { put(it.copy(doneAt = nowMs, updatedAt = nowMs)) }
            }
        }
    }

    /** Persists the visual order of one group; rows already in place are not rewritten, so sync stays small. */
    suspend fun reorder(orderedIds: List<String>) {
        val nowMs = clock.now().toEpochMilliseconds()
        store.write {
            orderedIds.forEachIndexed { index, id ->
                val row = taskDao.get(id) ?: return@forEachIndexed
                if (row.position != index) put(row.copy(position = index, updatedAt = nowMs))
            }
        }
    }

    suspend fun toggleStep(stepId: String) {
        val now = clock.now()
        val nowMs = now.toEpochMilliseconds()
        store.write {
            val step = stepDao.get(stepId) ?: return@write
            val taskId = step.taskId ?: return@write
            put(step.copy(doneAt = if (step.doneAt == null) nowMs else null, updatedAt = nowMs))
            val task = taskDao.get(taskId) ?: return@write
            val doneAt = TaskRules.doneAtAfterStepChange(task.toDomain(), stepDao.forTask(taskId).map { it.toDomain() }, now)
            if (doneAt?.toEpochMilliseconds() != task.doneAt) {
                put(task.copy(doneAt = doneAt?.toEpochMilliseconds(), updatedAt = nowMs))
            }
        }
    }

    suspend fun delete(id: String) {
        val nowMs = clock.now().toEpochMilliseconds()
        store.write {
            taskDao.get(id)?.let { put(it.copy(deletedAt = nowMs, updatedAt = nowMs)) }
            stepDao.forTask(id).forEach { put(it.copy(deletedAt = nowMs, updatedAt = nowMs)) }
        }
    }
}

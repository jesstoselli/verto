package com.verto.data.repository

import com.verto.data.IdGenerator
import com.verto.data.db.TaskEntity
import com.verto.data.isSeries
import com.verto.data.sync.LocalStore
import com.verto.data.toDomain
import com.verto.data.WireLists
import com.verto.domain.model.RepeatKind
import com.verto.domain.model.Step
import com.verto.domain.model.Task
import com.verto.domain.rules.TaskRules
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate
import kotlin.time.Clock

class TaskRepository(
    private val store: LocalStore,
    private val clock: Clock,
    private val ids: IdGenerator,
) {
    private val taskDao = store.db.taskDao()
    private val stepDao = store.db.stepDao()

    fun observeTasks(): Flow<List<Task>> = taskDao.observeActive().map { rows -> rows.map { it.toDomain() } }

    fun observeAllSteps(): Flow<List<Step>> = stepDao.observeActive().map { rows -> rows.map { it.toDomain() } }

    /** (seriesId, date) of every occurrence deleted with "Só esse dia" or by a series change. */
    fun observeDeletedOccurrences(): Flow<Set<Pair<String, LocalDate>>> =
        taskDao.observeDeletedOccurrences().map { rows -> rows.map { it.seriesId to LocalDate.parse(it.dueDate) }.toSet() }

    suspend fun draftFor(id: String): TaskDraft? {
        val row = taskDao.get(id)?.takeIf { it.deletedAt == null } ?: return null
        val repeat = row.seriesId?.let { taskDao.get(it) }?.toDomain()?.repeat
        return TaskDraft(
            id = row.id,
            title = row.title,
            notes = row.notes,
            dueDate = row.dueDate?.let { LocalDate.parse(it) },
            urgent = row.urgent,
            reminders = WireLists.columnToReminders(row.reminders),
            reminderTime = row.toDomain().reminderTime,
            categoryId = row.categoryId,
            steps = stepDao.forTask(id).map { StepDraft(it.id, it.title) },
            done = row.doneAt != null,
            seriesId = row.seriesId,
            repeatDays = repeat?.days.orEmpty(),
            repeatKind = repeat?.kind ?: RepeatKind.Weekly,
            repeatEvery = repeat?.every ?: 1,
        )
    }

    suspend fun save(draft: TaskDraft): String {
        require(draft.title.isNotBlank()) { "A task needs a title" }
        val id = draft.id ?: ids.newId()
        val now = clock.now()
        store.write { writeTask(taskDao, stepDao, ids, draft, id, now) }
        return id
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

    /**
     * Moves pending plain tasks to [to] (null is "Sem pressa"), each joining the end of that day in the
     * given order. Done tasks and anything belonging to a series stay put: a single occurrence has no day
     * of its own to move to.
     */
    suspend fun move(ids: List<String>, to: LocalDate?): MoveUndo {
        val nowMs = clock.now().toEpochMilliseconds()
        val target = to?.toString()
        val before = mutableListOf<TaskEntity>()
        store.write {
            ids.forEach { id ->
                val row = taskDao.get(id) ?: return@forEach
                if (row.deletedAt != null || row.doneAt != null || row.isSeries || row.seriesId != null) return@forEach
                if (row.dueDate == target) return@forEach
                before += row
                val position = nextPositionOn(taskDao, target, id, nowMs)
                // Reminders hang off the due date, so an undated task has nothing to remind about.
                put(
                    row.copy(
                        dueDate = target,
                        position = position,
                        reminders = if (to == null) null else row.reminders,
                        reminderTime = if (to == null) null else row.reminderTime,
                        updatedAt = nowMs,
                    ),
                )
            }
        }
        return MoveUndo(before)
    }

    /** Puts the day, place and reminders of each moved task back; anything else edited since stays. */
    suspend fun undoMove(undo: MoveUndo) {
        val nowMs = clock.now().toEpochMilliseconds()
        store.write {
            undo.before.forEach { was ->
                val row = taskDao.get(was.id)?.takeIf { it.deletedAt == null } ?: return@forEach
                put(row.copy(dueDate = was.dueDate, position = was.position, reminders = was.reminders, reminderTime = was.reminderTime, updatedAt = nowMs))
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

/** What one [TaskRepository.move] changed. */
class MoveUndo internal constructor(internal val before: List<TaskEntity>) {
    val count: Int get() = before.size
}

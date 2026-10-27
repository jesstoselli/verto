package com.verto.data.repository

import com.verto.data.isOpenOccurrence
import com.verto.data.isActiveSeries
import com.verto.data.WireLists
import com.verto.data.DeterministicIds
import com.verto.data.IdGenerator
import com.verto.data.db.StepEntity
import com.verto.data.db.TaskEntity
import com.verto.data.sync.LOW_ENERGY
import com.verto.data.sync.LocalStore
import com.verto.data.sync.WriteScope
import com.verto.data.toDomain
import com.verto.domain.model.Repeat
import com.verto.domain.model.RepeatKind
import com.verto.domain.rules.SeriesRules
import com.verto.domain.rules.TaskListRules
import com.verto.domain.rules.TaskRules
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlin.time.Clock

/**
 * Whether occurrences may be generated now. The server keeps the last push, so a signed-in phone that
 * has not pulled yet could overwrite done occurrences and tombstones with fresh copies.
 */
fun interface GenerationGate {
    suspend fun open(): Boolean
}

/**
 * Signed out there is no server to clobber. Signed in, wait for a whole sync: the cursor moves per page,
 * so a reinstall would otherwise generate between pages, before the later pages bring the real records.
 */
fun firstSyncGate(signedIn: suspend () -> Boolean, store: LocalStore) =
    GenerationGate { !signedIn() || store.lastSyncedAt() != null }

/**
 * Weekly series: a template task record (undated, with `repeatDays`) plus one ordinary task per day,
 * generated for the coming week under ids derived from (series, date).
 */
class SeriesRepository(
    private val store: LocalStore,
    private val clock: Clock,
    private val ids: IdGenerator,
    private val gate: GenerationGate,
) {
    private val taskDao = store.db.taskDao()
    private val stepDao = store.db.stepDao()

    /** One independent task per date; a single date is a plain save, so an existing task just moves. */
    suspend fun saveCopies(draft: TaskDraft, dates: Set<LocalDate>): List<String> {
        require(draft.title.isNotBlank()) { "A task needs a title" }
        require(dates.isNotEmpty()) { "Copies need at least one date" }
        val now = clock.now()
        val sorted = dates.sorted()
        // The task being edited takes the first date; the others start fresh, with steps of their own.
        val firstId = draft.id ?: ids.newId()
        val copy = draft.copy(id = null, done = false, steps = draft.steps.map { it.copy(id = null) })
        val created = sorted.drop(1).map { ids.newId() to it }
        store.write {
            writeTask(taskDao, stepDao, ids, draft.copy(dueDate = sorted.first()), firstId, now)
            created.forEach { (id, date) -> writeTask(taskDao, stepDao, ids, copy.copy(dueDate = date), id, now) }
        }
        return listOf(firstId) + created.map { it.first }
    }

    /** [start] is the earliest date she picked; the series never generates before it. */
    suspend fun createSeries(
        draft: TaskDraft,
        days: Set<DayOfWeek>,
        start: LocalDate,
        today: LocalDate,
        kind: RepeatKind = RepeatKind.Weekly,
        every: Int = 1,
    ): String {
        require(draft.title.isNotBlank()) { "A task needs a title" }
        require(days.isNotEmpty()) { "A series needs at least one weekday" }
        val id = ids.newId()
        val nowMs = clock.now().toEpochMilliseconds()
        store.write { newSeries(id, draft, rule(days, start, kind, every), nowMs) }
        ensureOccurrences(today)
        return id
    }

    private suspend fun WriteScope.newSeries(id: String, draft: TaskDraft, repeat: Repeat, nowMs: Long) {
        put(
            TaskEntity(
                id = id,
                title = draft.title.trim(),
                notes = draft.notes.cleaned(),
                dueDate = null,
                dueKind = null,
                pinnedToToday = false,
                doneAt = null,
                updatedAt = nowMs,
                deletedAt = null,
                urgent = draft.urgent,
                repeatDays = WireLists.daysToColumn(repeat.days),
                reminders = WireLists.remindersToColumn(draft.reminders),
                reminderTime = draft.reminderTime?.toString(),
                categoryId = draft.categoryId,
                seriesStart = repeat.start.toString(),
                repeatKind = repeat.kindColumn(),
                repeatEvery = repeat.everyColumn(),
            ),
        )
        mergeSteps(id, draft.stepTitles(), nowMs)
    }

    /**
     * A plain task turned weekly becomes the occurrence of its (earliest picked) day, keeping its id, steps
     * and done state; one transaction, so a failed save leaves no half-made series to duplicate on retry.
     * That day's generated id gets a tombstone so no twin appears. It is queued, unlike a generated row:
     * another phone generates that id too, and only the pulled tombstone stops it there.
     */
    suspend fun convertToSeries(
        taskId: String,
        draft: TaskDraft,
        days: Set<DayOfWeek>,
        start: LocalDate,
        today: LocalDate,
        kind: RepeatKind = RepeatKind.Weekly,
        every: Int = 1,
    ): String {
        require(draft.title.isNotBlank()) { "A task needs a title" }
        require(days.isNotEmpty()) { "A series needs at least one weekday" }
        val id = ids.newId()
        val now = clock.now()
        val nowMs = now.toEpochMilliseconds()
        val repeat = rule(days, start, kind, every)
        store.write {
            newSeries(id, draft, repeat, nowMs)
            // A Saturday task made "todo dia útil" is not one of its days: it stays a plain task, so no
            // later edit of the series can tombstone it (and its checked steps) as an off-rule occurrence.
            if (!repeat.matches(start)) {
                writeTask(taskDao, stepDao, ids, draft.copy(dueDate = start), taskId, now, keepSeriesLink = false)
                return@write
            }
            writeTask(taskDao, stepDao, ids, draft.copy(dueDate = start), taskId, now)
            val task = taskDao.get(taskId) ?: return@write
            put(task.copy(seriesId = id))
            put(
                task.copy(
                    id = DeterministicIds.of("occurrence", id, start.toString()),
                    doneAt = null,
                    deletedAt = nowMs,
                    seriesId = id,
                ),
            )
        }
        ensureOccurrences(today)
        return id
    }

    /**
     * [start] is the earliest day picked in the sheet. Only the kinds that count from a date use it, and only
     * when the edit really asks for a new count: see [newStart].
     */
    suspend fun saveSeries(
        occurrenceId: String,
        draft: TaskDraft,
        days: Set<DayOfWeek>,
        today: LocalDate,
        kind: RepeatKind = RepeatKind.Weekly,
        every: Int = 1,
        start: LocalDate? = null,
    ) {
        require(draft.title.isNotBlank()) { "A task needs a title" }
        require(days.isNotEmpty()) { "A series needs at least one weekday" }
        val now = clock.now()
        val nowMs = now.toEpochMilliseconds()
        val title = draft.title.trim()
        val notes = draft.notes.cleaned()
        val titles = draft.stepTitles()
        val reminders = WireLists.remindersToColumn(draft.reminders)
        val time = draft.reminderTime?.toString()
        store.write {
            val seriesId = taskDao.get(occurrenceId)?.seriesId ?: draft.seriesId ?: return@write
            val series = taskDao.get(seriesId) ?: return@write
            val oldStart = series.seriesStart?.let { LocalDate.parse(it) } ?: today
            val repeat = rule(days, newStart(series.toDomain().repeat, oldStart, kind, every, days, start), kind, every)
            put(
                series.copy(
                    title = title,
                    notes = notes,
                    urgent = draft.urgent,
                    repeatDays = WireLists.daysToColumn(repeat.days),
                    seriesStart = repeat.start.toString(),
                    repeatKind = repeat.kindColumn(),
                    repeatEvery = repeat.everyColumn(),
                    reminders = reminders,
                    reminderTime = time,
                    categoryId = draft.categoryId,
                    updatedAt = nowMs,
                ),
            )
            mergeSteps(seriesId, titles, nowMs)
            for (occurrence in pendingFrom(seriesId, today)) {
                if (!repeat.matches(LocalDate.parse(occurrence.dueDate!!))) {
                    tombstone(occurrence, nowMs)
                    setRemovedByEdit(removedByEdit() + occurrence.id)
                    continue
                }
                val steps = mergeSteps(occurrence.id, titles, nowMs)
                val updated = occurrence.copy(title = title, notes = notes, urgent = draft.urgent, reminders = reminders, reminderTime = time, categoryId = draft.categoryId, updatedAt = nowMs)
                // A removed step can leave only checked ones, which finishes the day like any task.
                val doneAt = TaskRules.doneAtAfterStepChange(updated.toDomain(), steps.map { it.toDomain() }, now)
                put(updated.copy(doneAt = doneAt?.toEpochMilliseconds()))
            }
            revive(seriesId, repeat, title, notes, draft.urgent, reminders, time, draft.categoryId, titles, today, nowMs)
        }
        ensureOccurrences(today)
    }

    /**
     * A day dropped by an edit and then brought back by another: its tombstoned occurrence blocks generation
     * by id, so it is revived from the template instead. Queued, since the tombstone already reached the server.
     */
    private suspend fun WriteScope.revive(
        seriesId: String,
        repeat: Repeat,
        title: String,
        notes: String?,
        urgent: Boolean,
        reminders: String?,
        reminderTime: String?,
        categoryId: String?,
        titles: List<String>,
        today: LocalDate,
        nowMs: Long,
    ) {
        val window = today..today.plus(TaskListRules.WEEK_DAYS - 1, DateTimeUnit.DAY)
        val stillRelevant = mutableSetOf<String>()
        for (id in removedByEdit()) {
            val row = taskDao.get(id)?.takeIf { it.deletedAt != null } ?: continue
            val date = row.dueDate?.let { LocalDate.parse(it) } ?: continue
            if (date < today) continue
            if (row.seriesId != seriesId || date !in window || !repeat.matches(date)) {
                stillRelevant += id
                continue
            }
            titles.forEachIndexed { index, stepTitle ->
                put(newStep(DeterministicIds.of("step", id, index.toString()), id, index, stepTitle, nowMs))
            }
            put(
                row.copy(
                    title = title,
                    notes = notes,
                    urgent = urgent,
                    reminders = reminders,
                    reminderTime = reminderTime,
                    categoryId = categoryId,
                    doneAt = null,
                    deletedAt = null,
                    updatedAt = nowMs,
                    position = nextPositionOn(taskDao, row.dueDate, id, nowMs),
                ),
            )
        }
        setRemovedByEdit(stillRelevant)
    }

    /** "Só esse dia": the tombstone itself is what keeps that day from being generated again. */
    suspend fun deleteOccurrence(occurrenceId: String) {
        val nowMs = clock.now().toEpochMilliseconds()
        store.write {
            taskDao.get(occurrenceId)?.let { tombstone(it, nowMs) }
            setRemovedByEdit(removedByEdit() - occurrenceId)
        }
    }

    /** "Parar de repetir": the series record stays, so past occurrences still point at it. */
    suspend fun stopSeries(seriesId: String, today: LocalDate) {
        val nowMs = clock.now().toEpochMilliseconds()
        store.write { stop(seriesId, today, nowMs) }
    }

    /** The repeat check turned off on an occurrence: the series stops and this day stays as a plain task. */
    suspend fun detach(occurrenceId: String, draft: TaskDraft, today: LocalDate) {
        require(draft.title.isNotBlank()) { "A task needs a title" }
        val now = clock.now()
        store.write {
            val seriesId = taskDao.get(occurrenceId)?.seriesId ?: draft.seriesId
            // Unlinked first, so stopping the series does not tombstone it (and its checked steps).
            writeTask(taskDao, stepDao, ids, draft, occurrenceId, now, keepSeriesLink = false)
            if (seriesId != null) stop(seriesId, today, now.toEpochMilliseconds())
        }
    }

    /**
     * Never rewrites a row that exists locally, live or deleted, and never queues what it generates, so a
     * pulled tombstone or edit always wins (see [WriteScope.putGenerated]).
     */
    suspend fun ensureOccurrences(today: LocalDate) {
        if (!gate.open()) return
        val nowMs = clock.now().toEpochMilliseconds()
        store.write {
            keepGenerated { it.isOpenOccurrence(today) }
            // Reviving only matters inside the window, so a day that has passed no longer needs remembering.
            val removed = removedByEdit()
            val stillAhead = removed.filterTo(mutableSetOf()) { id ->
                taskDao.get(id)?.dueDate?.let { LocalDate.parse(it) >= today } == true
            }
            if (stillAhead != removed) setRemovedByEdit(stillAhead)
            for (series in taskDao.active().filter { it.isActiveSeries }) {
                val repeat = series.toDomain().repeat ?: continue
                val template = stepDao.forTask(series.id)
                for (date in SeriesRules.windowDates(repeat, today)) {
                    val id = DeterministicIds.of("occurrence", series.id, date.toString())
                    if (taskDao.get(id) != null) continue
                    generate(series, template, id, date, nowMs)
                }
            }
        }
    }

    private suspend fun WriteScope.generate(series: TaskEntity, template: List<StepEntity>, id: String, date: LocalDate, nowMs: Long) {
        val steps = template.mapIndexedNotNull { index, step ->
            val stepId = DeterministicIds.of("step", id, index.toString())
            if (stepDao.get(stepId) != null) null else newStep(stepId, id, index, step.title, nowMs)
        }
        putGenerated(
            TaskEntity(
                id = id,
                title = series.title,
                notes = series.notes,
                dueDate = date.toString(),
                dueKind = null,
                pinnedToToday = false,
                doneAt = null,
                updatedAt = nowMs,
                deletedAt = null,
                urgent = series.urgent,
                position = nextPositionOn(taskDao, date.toString(), id, nowMs),
                seriesId = series.id,
                reminders = series.reminders,
                reminderTime = series.reminderTime,
                categoryId = series.categoryId,
            ),
            steps,
        )
    }

    private suspend fun WriteScope.stop(seriesId: String, today: LocalDate, nowMs: Long) {
        val series = taskDao.get(seriesId) ?: return
        if (series.repeatDays != "") {
            put(series.copy(repeatDays = "", seriesEnd = today.toString(), updatedAt = nowMs))
        }
        pendingFrom(seriesId, today).forEach { tombstone(it, nowMs) }
    }

    /** Occurrences she can still act on: not done and not in the past. */
    private suspend fun pendingFrom(seriesId: String, today: LocalDate): List<TaskEntity> =
        taskDao.occurrencesOf(seriesId).filter { it.isOpenOccurrence(today) }

    private suspend fun WriteScope.tombstone(task: TaskEntity, nowMs: Long) {
        stepDao.forTask(task.id).forEach { put(it.copy(deletedAt = nowMs, updatedAt = nowMs)) }
        put(task.copy(deletedAt = nowMs, updatedAt = nowMs))
    }

    /**
     * Matches steps by trimmed title, in order, so a checked step survives a template edit; ids carry no
     * meaning across occurrences, only titles do. Returns the task's steps as they now stand.
     */
    private suspend fun WriteScope.mergeSteps(taskId: String, titles: List<String>, nowMs: Long): List<StepEntity> {
        val unmatched = stepDao.forTask(taskId).toMutableList()
        val merged = titles.mapIndexed { index, title ->
            val match = unmatched.firstOrNull { it.title.trim() == title }?.also { unmatched.remove(it) }
            when {
                match == null -> newStep(ids.newId(), taskId, index, title, nowMs).also { put(it) }
                match.order != index || match.title != title ->
                    match.copy(order = index, title = title, updatedAt = nowMs).also { put(it) }
                else -> match
            }
        }
        unmatched.forEach { put(it.copy(deletedAt = nowMs, updatedAt = nowMs)) }
        return merged
    }

    private fun newStep(id: String, taskId: String, order: Int, title: String, nowMs: Long) = StepEntity(
        id = id,
        taskId = taskId,
        routineId = null,
        plan = null,
        order = order,
        title = title,
        energy = LOW_ENERGY,
        doneAt = null,
        updatedAt = nowMs,
        deletedAt = null,
    )

    /**
     * Weekly and weekdays never move their start. The kinds that count (every other week, monthly, every N
     * days) keep it while the old count still lands on the picked day: opening a monthly-31st occurrence on
     * Nov 30 must not move the series to the 30th. A new kind, a new N, or a day off the old count restarts there.
     */
    private fun newStart(
        old: Repeat?,
        oldStart: LocalDate,
        kind: RepeatKind,
        every: Int,
        days: Set<DayOfWeek>,
        start: LocalDate?,
    ): LocalDate {
        if (start == null || kind == RepeatKind.Weekly || kind == RepeatKind.Weekdays) return oldStart
        val sameCount = old != null && old.kind == kind && (kind != RepeatKind.EveryNDays || old.every == every.coerceIn(2, 30))
        return if (sameCount && rule(days, oldStart, kind, every).matches(start)) oldStart else start
    }

    /** Kinds that count from a date keep only the start's weekday, as the mark that stopping clears. */
    private fun rule(days: Set<DayOfWeek>, start: LocalDate, kind: RepeatKind, every: Int) = when (kind) {
        RepeatKind.Weekly, RepeatKind.Biweekly -> Repeat(days, start, kind = kind)
        RepeatKind.Weekdays -> Repeat(Repeat.WORK_WEEK, start, kind = kind)
        RepeatKind.Monthly -> Repeat(setOf(start.dayOfWeek), start, kind = kind)
        RepeatKind.EveryNDays -> Repeat(setOf(start.dayOfWeek), start, kind = kind, every = every.coerceIn(2, 30))
    }

    private fun Repeat.kindColumn(): String? = kind.takeIf { it != RepeatKind.Weekly }?.wire

    private fun Repeat.everyColumn(): Int? = every.takeIf { kind == RepeatKind.EveryNDays }

    private fun TaskDraft.stepTitles(): List<String> = steps.map { it.title.trim() }.filter { it.isNotEmpty() }

    private fun String?.cleaned(): String? = this?.trim()?.ifBlank { null }

}

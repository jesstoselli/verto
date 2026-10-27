package com.verto.data.repository

import com.verto.data.DataGraph
import com.verto.data.db.TaskEntity
import com.verto.domain.model.ReminderPeriod
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TaskRepositoryTest {

    private val graph = DataGraph()
    private val tasks = graph.tasks

    @AfterTest
    fun close() = graph.db.close()

    private fun step(title: String, id: String? = null) = StepDraft(id, title)

    private suspend fun task(id: String) = tasks.observeTasks().first().single { it.id == id }

    @Test
    fun save_newTask_storesStepsInOrder() = runTest {
        val id = tasks.save(TaskDraft(null, "Fazer IR", steps = listOf(step("abrir site"), step("baixar programa"))))

        val draft = tasks.draftFor(id)!!
        assertEquals(listOf("abrir site", "baixar programa"), draft.steps.map { it.title })
    }

    @Test
    fun save_clearsTheLegacyPin() = runTest {
        graph.db.taskDao().upsert(TaskEntity("t1", "Ligar", null, null, "hard", true, null, 1_000, null))

        tasks.save(tasks.draftFor("t1")!!.copy(title = "Ligar pro banco"))

        val row = graph.db.taskDao().get("t1")!!
        assertEquals(false, row.pinnedToToday)
        assertNull(row.dueKind)
    }

    @Test
    fun toggleStep_lastStep_finishesTask_andUndoReopensIt() = runTest {
        val id = tasks.save(TaskDraft(null, "IR", steps = listOf(step("abrir site"))))
        val stepId = tasks.draftFor(id)!!.steps.single().id!!

        tasks.toggleStep(stepId)
        assertNotNull(task(id).doneAt)

        tasks.toggleStep(stepId)
        assertNull(task(id).doneAt)
    }

    @Test
    fun save_removingLastOpenStep_finishesTask() = runTest {
        val id = tasks.save(TaskDraft(null, "IR", steps = listOf(step("abrir site"), step("enviar"))))
        val (first, _) = tasks.draftFor(id)!!.steps
        tasks.toggleStep(first.id!!)

        tasks.save(TaskDraft(id, "IR", steps = listOf(first)))

        assertNotNull(task(id).doneAt)
    }

    @Test
    fun save_addingStepToDoneTask_reopensIt() = runTest {
        val id = tasks.save(TaskDraft(null, "IR", steps = listOf(step("abrir site"))))
        val only = tasks.draftFor(id)!!.steps.single()
        tasks.toggleStep(only.id!!)

        tasks.save(TaskDraft(id, "IR", steps = listOf(only, step("enviar"))))

        assertNull(task(id).doneAt)
    }

    @Test
    fun delete_softDeletesTaskAndSteps() = runTest {
        val id = tasks.save(TaskDraft(null, "IR", dueDate = LocalDate(2026, 10, 20), steps = listOf(step("abrir site"))))

        tasks.delete(id)

        assertTrue(tasks.observeTasks().first().isEmpty())
        assertTrue(tasks.observeAllSteps().first().isEmpty())
        assertTrue(graph.db.outboxDao().all().all { it.deletedAt != null })
    }

    @Test
    fun save_withSameSteps_keepsAManualFinish() = runTest {
        val id = tasks.save(TaskDraft(null, "IR", steps = listOf(step("abrir site"), step("enviar"))))
        tasks.toggleStep(tasks.draftFor(id)!!.steps.first().id!!)
        tasks.setDone(id, true)

        tasks.save(tasks.draftFor(id)!!)

        assertNotNull(task(id).doneAt)
    }

    @Test
    fun save_withSameSteps_keepsAManualReopen() = runTest {
        val id = tasks.save(TaskDraft(null, "IR", steps = listOf(step("abrir site"))))
        tasks.toggleStep(tasks.draftFor(id)!!.steps.single().id!!)
        tasks.setDone(id, false)

        tasks.save(tasks.draftFor(id)!!)

        assertNull(task(id).doneAt)
    }

    private val oct16 = LocalDate(2026, 10, 16)
    private val oct17 = LocalDate(2026, 10, 17)
    private val oct23 = LocalDate(2026, 10, 23)

    private suspend fun position(id: String) = task(id).position

    @Test
    fun save_newTask_goesToTheEndOfItsDay() = runTest {
        val ids = listOf("a", "b", "c").map { tasks.save(TaskDraft(null, it, dueDate = oct16)) }

        assertEquals(listOf(0, 1, 2), ids.map { position(it) })
    }

    @Test
    fun save_afterARecordWithoutPosition_stillGoesLast() = runTest {
        // A pulled record that never had a position is stored at Int.MAX_VALUE.
        graph.db.taskDao().upsert(TaskEntity("legacy", "Banco", null, oct16.toString(), null, false, null, 1_000, null, false, Int.MAX_VALUE))
        val first = tasks.save(TaskDraft(null, "a", dueDate = oct16))

        val id = tasks.save(TaskDraft(null, "Arrumar", dueDate = oct16))

        val day = tasks.observeTasks().first().filter { it.dueDate == oct16 }.sortedWith(compareBy({ it.position }, { it.title }))
        assertEquals(listOf("legacy", first, id), day.map { it.id })
        assertTrue(day.all { it.position >= 0 })
    }

    @Test
    fun save_sameDate_keepsPosition() = runTest {
        val a = tasks.save(TaskDraft(null, "a", dueDate = oct16))
        val b = tasks.save(TaskDraft(null, "b", dueDate = oct16))
        tasks.reorder(listOf(b, a))

        tasks.save(tasks.draftFor(a)!!.copy(title = "a2"))

        assertEquals(1, position(a))
    }

    @Test
    fun save_newDate_goesToTheEndOfThatDay() = runTest {
        val a = tasks.save(TaskDraft(null, "a", dueDate = oct16))
        tasks.save(TaskDraft(null, "x", dueDate = oct17))
        tasks.save(TaskDraft(null, "y", dueDate = oct17))

        tasks.save(tasks.draftFor(a)!!.copy(dueDate = oct17))

        assertEquals(2, position(a))
    }

    @Test
    fun save_noDate_ordersSemPressaSeparately() = runTest {
        tasks.save(TaskDraft(null, "dated", dueDate = oct16))
        val a = tasks.save(TaskDraft(null, "a"))
        val b = tasks.save(TaskDraft(null, "b"))

        assertEquals(listOf(0, 1), listOf(position(a), position(b)))
    }

    private fun seriesRecord(id: String, position: Int) =
        TaskEntity(id, "Academia", null, null, null, false, null, 1_000, null, false, position, repeatDays = "2", seriesStart = "2026-10-20")

    @Test
    fun save_noDate_ignoresSeriesRecords() = runTest {
        // A series record is undated too, but it never shows in "Sem pressa".
        graph.db.taskDao().upsert(seriesRecord("s1", 5))

        val a = tasks.save(TaskDraft(null, "a"))

        assertEquals(0, position(a))
    }

    @Test
    fun save_noDate_renumberingLeavesSeriesRecordsAlone() = runTest {
        graph.db.taskDao().upsert(seriesRecord("s1", 3))
        graph.db.taskDao().upsert(TaskEntity("legacy", "Banco", null, null, null, false, null, 1_000, null, false, Int.MAX_VALUE))

        val a = tasks.save(TaskDraft(null, "a"))

        assertEquals(listOf(0, 1), listOf(position("legacy"), position(a)))
        assertEquals(3, graph.db.taskDao().get("s1")!!.position)
        assertTrue(graph.db.outboxDao().all().none { it.entityId == "s1" })
    }

    @Test
    fun draftFor_occurrence_exposesItsSeries() = runTest {
        val sid = graph.series.createSeries(TaskDraft(null, "Academia"), setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY), oct23, oct23)
        val occurrence = graph.db.taskDao().active().first { it.seriesId == sid }.id

        val draft = tasks.draftFor(occurrence)!!

        assertEquals(sid, draft.seriesId)
        assertEquals(setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY), draft.repeatDays)
        assertNull(tasks.draftFor(tasks.save(TaskDraft(null, "solta")))!!.seriesId)
    }

    @Test
    fun save_keepsTheSeriesLink() = runTest {
        val sid = graph.series.createSeries(TaskDraft(null, "Academia"), setOf(DayOfWeek.TUESDAY), oct23, oct23)
        val occurrence = graph.db.taskDao().active().first { it.seriesId == sid }.id

        tasks.save(tasks.draftFor(occurrence)!!.copy(title = "Academia cedo"))

        assertEquals(sid, graph.db.taskDao().get(occurrence)!!.seriesId)
    }

    @Test
    fun save_persistsUrgent_andDraftReturnsIt() = runTest {
        val id = tasks.save(TaskDraft(null, "a", urgent = true))

        assertTrue(task(id).urgent)
        assertTrue(tasks.draftFor(id)!!.urgent)
    }

    @Test
    fun reorder_writesOnlyWhatMoved() = runTest {
        val (a, b, c) = listOf("a", "b", "c").map { tasks.save(TaskDraft(null, it, dueDate = oct16)) }
        val outbox = graph.db.outboxDao()
        outbox.deleteSent(outbox.all().map { it.seq })

        tasks.reorder(listOf(a, c, b))

        assertEquals(setOf(b, c), outbox.all().map { it.entityId }.toSet())
    }

    @Test
    fun setDone_checksEveryStep() = runTest {
        val id = tasks.save(TaskDraft(null, "IR", steps = listOf(step("abrir"), step("enviar"))))

        tasks.setDone(id, true)

        assertNotNull(task(id).doneAt)
        assertTrue(tasks.observeAllSteps().first().all { it.doneAt != null })
    }

    @Test
    fun setDone_false_keepsSteps() = runTest {
        val id = tasks.save(TaskDraft(null, "IR", steps = listOf(step("abrir"), step("enviar"))))
        tasks.setDone(id, true)

        tasks.setDone(id, false)

        assertNull(task(id).doneAt)
        assertTrue(tasks.observeAllSteps().first().all { it.doneAt != null })
    }

    @Test
    fun save_dropsBlankSteps() = runTest {
        val id = tasks.save(TaskDraft(null, "a", steps = listOf(step("separar"), step(" "), step(""))))

        assertEquals(listOf("separar"), tasks.draftFor(id)!!.steps.map { it.title })
    }

    @Test
    fun reminders_saveAndLoad() = runTest {
        val periods = setOf(ReminderPeriod.Morning, ReminderPeriod.Evening)
        val id = tasks.save(TaskDraft(null, "IR", dueDate = LocalDate(2026, 10, 16), reminders = periods))

        assertEquals(periods, tasks.draftFor(id)!!.reminders)
        assertEquals(periods, task(id).reminders)
        assertEquals("morning,evening", graph.db.taskDao().get(id)!!.reminders)
    }

    @Test
    fun noDate_clearsReminders() = runTest {
        val id = tasks.save(TaskDraft(null, "IR", dueDate = LocalDate(2026, 10, 16), reminders = setOf(ReminderPeriod.Morning)))

        tasks.save(tasks.draftFor(id)!!.copy(dueDate = null))

        assertEquals(emptySet(), tasks.draftFor(id)!!.reminders)
        assertNull(graph.db.taskDao().get(id)!!.reminders)
    }

    @Test
    fun category_isSavedAndLoaded() = runTest {
        val id = tasks.save(TaskDraft(null, "Relatório", dueDate = kotlinx.datetime.LocalDate(2026, 10, 20), categoryId = "work"))

        assertEquals("work", tasks.draftFor(id)!!.categoryId)
        assertEquals("work", tasks.observeTasks().first().single().categoryId)

        tasks.save(tasks.draftFor(id)!!.copy(categoryId = null))
        assertEquals(null, tasks.draftFor(id)!!.categoryId)
    }

    @Test
    fun reminderTime_isSaved_andDroppedWithTheDate() = runTest {
        val id = tasks.save(TaskDraft(null, "Consulta", dueDate = LocalDate(2026, 10, 16), reminderTime = LocalTime(14, 30)))
        assertEquals(LocalTime(14, 30), tasks.draftFor(id)!!.reminderTime)

        tasks.save(tasks.draftFor(id)!!.copy(dueDate = null))

        assertNull(tasks.draftFor(id)!!.reminderTime)
    }
}

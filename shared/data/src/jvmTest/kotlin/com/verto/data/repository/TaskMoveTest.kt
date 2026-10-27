package com.verto.data.repository

import com.verto.data.DataGraph
import com.verto.domain.model.ReminderPeriod
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TaskMoveTest {

    private val graph = DataGraph()
    private val tasks = graph.tasks
    private val taskDao = graph.db.taskDao()

    @AfterTest
    fun close() = graph.db.close()

    private fun oct(day: Int) = LocalDate(2026, 10, day)

    private suspend fun row(id: String) = taskDao.get(id)!!

    private suspend fun clearOutbox() = graph.db.outboxDao().deleteSent(graph.db.outboxDao().all().map { it.seq })

    @Test
    fun move_changesTheDay_joinsTheEnd_andKeepsTheRest() = runTest {
        tasks.save(TaskDraft(null, "Já lá", dueDate = oct(24)))
        val id = tasks.save(
            TaskDraft(null, "Ligar", dueDate = oct(23), urgent = true, reminders = setOf(ReminderPeriod.Morning), steps = listOf(StepDraft(null, "achar número"))),
        )
        clearOutbox()

        tasks.move(listOf(id), oct(24))

        val moved = row(id)
        assertEquals("2026-10-24", moved.dueDate)
        assertEquals(1, moved.position)
        assertEquals(true, moved.urgent)
        assertEquals(setOf(ReminderPeriod.Morning), tasks.draftFor(id)!!.reminders)
        assertEquals(listOf("achar número"), tasks.draftFor(id)!!.steps.map { it.title })
        assertTrue(graph.db.outboxDao().all().any { it.entityId == id })
    }

    @Test
    fun move_toSomeday_dropsTheReminders() = runTest {
        val id = tasks.save(TaskDraft(null, "Ligar", dueDate = oct(23), reminders = setOf(ReminderPeriod.Evening)))

        tasks.move(listOf(id), null)

        assertEquals(null, row(id).dueDate)
        assertEquals(emptySet(), tasks.draftFor(id)!!.reminders)
    }

    @Test
    fun move_several_keepsTheirOrder() = runTest {
        val a = tasks.save(TaskDraft(null, "A", dueDate = oct(20)))
        val b = tasks.save(TaskDraft(null, "B", dueDate = oct(21)))
        tasks.save(TaskDraft(null, "Hoje", dueDate = oct(23)))

        tasks.move(listOf(a, b), oct(23))

        assertEquals(listOf(1, 2), listOf(row(a).position, row(b).position))
    }

    @Test
    fun move_leavesDoneTasksAndSeriesOccurrencesAlone() = runTest {
        val done = tasks.save(TaskDraft(null, "Feita", dueDate = oct(23)))
        tasks.setDone(done, true)
        val sid = graph.series.createSeries(TaskDraft(null, "Academia"), setOf(DayOfWeek.SATURDAY), start = oct(23), today = oct(23))
        val occurrence = taskDao.active().single { it.seriesId == sid }.id

        tasks.move(listOf(done, occurrence, sid), oct(25))

        assertEquals("2026-10-23", row(done).dueDate)
        assertEquals("2026-10-24", row(occurrence).dueDate)
        assertEquals(null, row(sid).dueDate)
    }

    @Test
    fun undo_putsDayPositionAndRemindersBack() = runTest {
        tasks.save(TaskDraft(null, "Antes", dueDate = oct(23)))
        val id = tasks.save(TaskDraft(null, "Ligar", dueDate = oct(23), reminders = setOf(ReminderPeriod.Morning)))
        tasks.save(TaskDraft(null, "Depois", dueDate = oct(23)))

        val undo = tasks.move(listOf(id), null)
        tasks.undoMove(undo)

        val back = row(id)
        assertEquals("2026-10-23", back.dueDate)
        assertEquals(1, back.position)
        assertEquals(setOf(ReminderPeriod.Morning), tasks.draftFor(id)!!.reminders)
    }
}

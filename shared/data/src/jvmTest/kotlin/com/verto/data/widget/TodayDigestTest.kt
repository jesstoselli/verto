package com.verto.data.widget

import com.verto.data.DataGraph
import com.verto.data.TestZone
import com.verto.data.localAt
import com.verto.data.repository.TaskDraft
import com.verto.domain.model.CategoryColor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class TodayDigestTest {

    private val graph = DataGraph(localAt(23, 10))
    private val digest = TodayDigestSource(graph.tasks, graph.categories, graph.clock, { TestZone }, { graph.settings })

    @AfterTest
    fun close() = graph.db.close()

    private fun oct(day: Int) = LocalDate(2026, 10, day)

    @Test
    fun overdueFirst_thenToday_onlyPending_inListOrder() = runTest {
        graph.tasks.save(TaskDraft(null, "Atrasada", dueDate = oct(21)))
        graph.tasks.save(TaskDraft(null, "Primeira", dueDate = oct(23), urgent = true))
        val done = graph.tasks.save(TaskDraft(null, "Feita", dueDate = oct(23)))
        graph.tasks.setDone(done, true)
        graph.tasks.save(TaskDraft(null, "Segunda", dueDate = oct(23)))
        graph.tasks.save(TaskDraft(null, "Amanhã", dueDate = oct(24)))
        graph.tasks.save(TaskDraft(null, "Sem data"))

        val today = digest.current()

        assertEquals(oct(23), today.date)
        assertEquals(listOf("Atrasada", "Primeira", "Segunda"), today.rows.map { it.title })
        assertEquals(listOf(true, false, false), today.rows.map { it.overdue })
        assertEquals(listOf(false, true, false), today.rows.map { it.urgent })
    }

    @Test
    fun rows_carryTheirLiveCategoryColour() = runTest {
        val work = graph.categories.save(null, "Trabalho", CategoryColor.Orchid)
        val gone = graph.categories.save(null, "Velha", CategoryColor.Blue)
        graph.tasks.save(TaskDraft(null, "Relatório", dueDate = oct(23), categoryId = work))
        graph.tasks.save(TaskDraft(null, "Órfã", dueDate = oct(23), categoryId = gone))
        graph.categories.delete(gone)

        assertEquals(listOf(CategoryColor.Orchid, null), digest.current().rows.map { it.color })
    }

    @Test
    fun beforeTheDayTurns_todayIsStillYesterday() = runTest {
        graph.clock.now = localAt(24, 2)
        graph.tasks.save(TaskDraft(null, "Ontem à noite", dueDate = oct(23)))

        val today = digest.current()

        assertEquals(oct(23), today.date)
        assertEquals(listOf("Ontem à noite"), today.rows.map { it.title })
    }

    @Test
    fun observe_followsChanges_soAFinishedTaskLeaves() = runTest {
        val a = graph.tasks.save(TaskDraft(null, "A", dueDate = oct(23)))
        graph.tasks.save(TaskDraft(null, "B", dueDate = oct(23)))
        assertEquals(listOf("A", "B"), digest.observe().first().rows.map { it.title })

        graph.tasks.setDone(a, true)

        assertEquals(listOf("B"), digest.observe().first { it.rows.size == 1 }.rows.map { it.title })
    }
}

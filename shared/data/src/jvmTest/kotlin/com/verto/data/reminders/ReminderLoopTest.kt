package com.verto.data.reminders

import com.verto.data.DataGraph
import com.verto.data.TestZone
import com.verto.data.localAt
import com.verto.data.repository.ReminderNotice
import com.verto.data.repository.ReminderRepository
import com.verto.data.repository.TaskDraft
import com.verto.domain.model.ReminderPeriod
import com.verto.domain.rules.ReminderSlot
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ReminderLoopTest {

    private val graph = DataGraph(localAt(23, 7))
    private val repository = ReminderRepository(graph.store, graph.clock, { TestZone }, { graph.settings })
    private val posted = mutableListOf<Pair<ReminderSlot, ReminderNotice>>()
    private val loop = ReminderLoop(repository, ReminderActions(repository, graph.tasks) { true }, graph.clock) { slot, notice -> posted += slot to notice }

    @AfterTest
    fun close() = graph.db.close()

    private fun oct(day: Int) = LocalDate(2026, 10, day)

    @Test
    fun wakesAtTheNextSlot_thenPostsItOnce() = runTest {
        graph.tasks.save(TaskDraft(null, "Ligar", dueDate = oct(23), reminders = setOf(ReminderPeriod.Morning)))
        graph.clock.now = localAt(23, 8, 30)

        assertEquals(localAt(23, 9), loop.pass())
        assertEquals(emptyList(), posted)

        graph.clock.now = localAt(23, 9, 1)
        loop.pass()
        loop.pass()

        assertEquals(listOf("Ligar"), posted.map { it.second.title })
    }

    @Test
    fun aSlotThatPassedBeforeItWasEverSeen_staysSilent() = runTest {
        graph.clock.now = localAt(23, 10)
        graph.tasks.save(TaskDraft(null, "Ligar", dueDate = oct(23), reminders = setOf(ReminderPeriod.Morning)))

        loop.pass()

        assertEquals(emptyList(), posted)
    }

    @Test
    fun withNothingAhead_checksBackWithinTheHour() = runTest {
        assertEquals(localAt(23, 8), loop.pass())
    }
}

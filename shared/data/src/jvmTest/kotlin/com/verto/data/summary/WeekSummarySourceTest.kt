package com.verto.data.summary

import com.verto.data.DataGraph
import com.verto.data.TestZone
import com.verto.data.localAt
import com.verto.data.repository.TaskDraft
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.toInstant
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WeekSummarySourceTest {

    // Sunday 25/10, 17:00.
    private val graph = DataGraph(localAt(25, 17))
    private val source = WeekSummarySource(graph.store, graph.tasks, graph.clock, { TestZone }, { graph.settings })

    @AfterTest
    fun close() = graph.db.close()

    private fun oct(day: Int) = LocalDate(2026, 10, day)

    @Test
    fun card_showsFromSundayEvening_throughMonday() = runTest {
        assertNull(source.cardWeek())

        graph.clock.now = localAt(25, 18)
        assertEquals(oct(19), source.cardWeek())

        graph.clock.now = localAt(26, 21)
        assertEquals(oct(19), source.cardWeek())

        graph.clock.now = localAt(27, 9)
        assertNull(source.cardWeek())
    }

    @Test
    fun dismissing_hidesTheCardUntilTheNextWeek() = runTest {
        graph.clock.now = localAt(25, 19)
        source.dismiss(oct(19))
        assertNull(source.cardWeek())

        // Sunday 1/11, 19:00.
        graph.clock.now = LocalDateTime(2026, 11, 1, 19, 0).toInstant(TestZone)
        assertEquals(oct(26), source.cardWeek())
    }

    @Test
    fun summary_countsWhatWasDone() = runTest {
        val id = graph.tasks.save(TaskDraft(null, "Feita", dueDate = oct(22)))
        graph.clock.now = localAt(22, 15)
        graph.tasks.setDone(id, true)

        assertEquals(1, source.summary(oct(19)).tasksDone)
    }
}

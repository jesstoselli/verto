package com.verto.data

import com.verto.data.db.TaskEntity
import com.verto.data.reminders.ReminderScheduler
import com.verto.data.repository.GenerationGate
import com.verto.data.repository.SeriesRepository
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class DailyUpkeepTest {

    private val graph = DataGraph(localAt(22, 10))
    private val log = mutableListOf<String>()
    private var generationFails = false
    private val series = SeriesRepository(
        graph.store,
        graph.clock,
        graph.ids,
        GenerationGate {
            log += "generate"
            if (generationFails) error("disk full")
            true
        },
    )
    private val scheduler = object : ReminderScheduler {
        override fun reschedule() = error("the upkeep must wait for the alarms, not fire and forget")
        override suspend fun rescheduleNow() {
            log += "reschedule"
        }
    }
    private val upkeep = DailyUpkeep(series, scheduler) { oct(22) }

    @AfterTest
    fun close() = graph.db.close()

    private fun oct(day: Int) = LocalDate(2026, 10, day)

    // A series that arrived by pull while she never opened the Tasks screen.
    private suspend fun pulledSeries() = graph.store.write {
        put(
            TaskEntity(
                id = "pulled-series",
                title = "Academia",
                notes = null,
                dueDate = null,
                dueKind = null,
                pinnedToToday = false,
                doneAt = null,
                updatedAt = 1L,
                deletedAt = null,
                repeatDays = "2,4",
                seriesStart = "2026-10-22",
            ),
        )
    }

    @Test
    fun runs_generation_then_reschedule() = runTest {
        pulledSeries()

        upkeep.run()

        assertEquals(listOf("generate", "reschedule"), log)
        val dates = graph.db.taskDao().active().filter { it.seriesId == "pulled-series" }.mapNotNull { it.dueDate }.sorted()
        assertEquals(listOf("2026-10-22", "2026-10-27"), dates)
    }

    @Test
    fun failedGeneration_stillReschedules() = runTest {
        generationFails = true

        upkeep.run()

        assertEquals(listOf("generate", "reschedule"), log)
    }

    @Test
    fun explicitDay_overridesTheProvider() = runTest {
        pulledSeries()

        upkeep.run(oct(23))

        val dates = graph.db.taskDao().active().filter { it.seriesId == "pulled-series" }.mapNotNull { it.dueDate }.sorted()
        assertEquals(listOf("2026-10-27", "2026-10-29"), dates)
    }
}

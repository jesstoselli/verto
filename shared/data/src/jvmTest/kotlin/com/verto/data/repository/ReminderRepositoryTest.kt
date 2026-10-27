package com.verto.data.repository

import com.verto.data.DataGraph
import com.verto.data.TestZone
import com.verto.data.db.SyncStateEntity
import com.verto.data.localAt
import com.verto.domain.VertoSettings
import com.verto.domain.model.ReminderPeriod
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReminderRepositoryTest {

    private val graph = DataGraph(localAt(23, 7))
    private val tasks = graph.tasks
    private val reminders = ReminderRepository(graph.store, graph.clock, { TestZone }, { graph.settings })

    @AfterTest
    fun close() = graph.db.close()

    private fun oct(day: Int) = LocalDate(2026, 10, day)

    private suspend fun irToday(): String = tasks.save(
        TaskDraft(
            null,
            "Fazer IR",
            dueDate = oct(23),
            urgent = true,
            reminders = setOf(ReminderPeriod.Morning),
            steps = listOf(StepDraft(null, "abrir site"), StepDraft(null, "enviar")),
        ),
    )

    @Test
    fun upcoming_offersTheTasksSlots() = runTest {
        val id = irToday()

        val slots = reminders.upcoming()

        assertEquals(listOf(Triple(id, oct(23), ReminderPeriod.Morning)), slots.map { Triple(it.taskId, it.date, it.period) })
        assertEquals(localAt(23, 9), slots.single().at)
    }

    @Test
    fun claim_marksFired_andReturnsNotice() = runTest {
        val id = irToday()
        tasks.toggleStep(tasks.draftFor(id)!!.steps.first().id!!)

        val notice = reminders.claim(id, oct(23), ReminderPeriod.Morning)

        assertEquals(ReminderNotice(id, "Fazer IR", stepsLeft = 1, stepsTotal = 2, dueDate = oct(23), urgent = true), notice)
        assertTrue("$id|2026-10-23|morning" in graph.db.syncStateDao().get(ReminderRepository.FIRED)!!)
    }

    @Test
    fun firedSlot_isNotOfferedAgain() = runTest {
        val id = irToday()
        reminders.claim(id, oct(23), ReminderPeriod.Morning)

        assertTrue(reminders.upcoming().isEmpty())
        assertNull(reminders.claim(id, oct(23), ReminderPeriod.Morning))
    }

    @Test
    fun claim_doneTask_returnsNull() = runTest {
        val id = irToday()
        tasks.setDone(id, true)

        assertNull(reminders.claim(id, oct(23), ReminderPeriod.Morning))
        assertNull(graph.db.syncStateDao().get(ReminderRepository.FIRED))
    }

    @Test
    fun claim_periodNoLongerPicked_returnsNull() = runTest {
        val id = irToday()

        assertNull(reminders.claim(id, oct(23), ReminderPeriod.Evening))
    }

    @Test
    fun claim_prunesEntriesOlderThanYesterday() = runTest {
        val id = irToday()
        graph.db.syncStateDao().put(
            SyncStateEntity(ReminderRepository.FIRED, """["old|2026-10-21|morning","kept|2026-10-22|evening"]"""),
        )

        reminders.claim(id, oct(23), ReminderPeriod.Morning)

        val log = graph.db.syncStateDao().get(ReminderRepository.FIRED)!!
        assertFalse("old|" in log, log)
        assertTrue("kept|2026-10-22|evening" in log, log)
    }

    @Test
    fun recentDue_offersTodaysPassedSlotsWithinTheMargin_notFiredOnes() = runTest {
        val id = irToday()
        val evening = tasks.save(TaskDraft(null, "Ligar", dueDate = oct(23), reminders = setOf(ReminderPeriod.Afternoon)))
        graph.clock.now = localAt(23, 14, 30)

        assertEquals(listOf(evening), reminders.recentDue().map { it.taskId })

        reminders.claim(evening, oct(23), ReminderPeriod.Afternoon)
        assertTrue(reminders.recentDue().isEmpty())
        // 09:00 is past the two-hour margin.
        assertTrue(reminders.recentDue().none { it.taskId == id })
    }

    @Test
    fun recentDue_skipsTasksNoLongerOwed() = runTest {
        val id = tasks.save(TaskDraft(null, "Ligar", dueDate = oct(23), reminders = setOf(ReminderPeriod.Afternoon)))
        tasks.setDone(id, true)
        graph.clock.now = localAt(23, 14, 30)

        assertTrue(reminders.recentDue().isEmpty())
    }

    // Past midnight the margin reaches yesterday's evening, which is no longer owed.
    @Test
    fun recentDue_afterMidnight_skipsYesterdaysSlots() = runTest {
        val late = VertoSettings(quietStart = LocalTime(3, 0), quietEnd = LocalTime(3, 0), eveningAt = LocalTime(23, 30))
        val nightOwl = ReminderRepository(graph.store, graph.clock, { TestZone }, { late })
        tasks.save(TaskDraft(null, "Ligar", dueDate = oct(23), urgent = true, reminders = setOf(ReminderPeriod.Evening)))
        graph.clock.now = localAt(23, 23, 45)
        assertEquals(1, nightOwl.recentDue().size)

        graph.clock.now = localAt(24, 0, 30)

        assertTrue(nightOwl.recentDue().isEmpty())
    }

    @Test
    fun upcoming_skipsSeriesTemplates_butOffersOccurrences() = runTest {
        // 23/10/2026 is a Friday: the series' Friday occurrence is today.
        val sid = graph.series.createSeries(
            TaskDraft(null, "Remédio", reminders = setOf(ReminderPeriod.Morning)),
            setOf(DayOfWeek.FRIDAY),
            start = oct(23),
            today = oct(23),
        )

        val slots = reminders.upcoming()

        assertTrue(slots.none { it.taskId == sid })
        assertEquals(1, slots.size)
    }

    @Test
    fun claim_seriesTemplate_returnsNull() = runTest {
        val sid = graph.series.createSeries(
            TaskDraft(null, "Remédio", reminders = setOf(ReminderPeriod.Morning)),
            setOf(DayOfWeek.FRIDAY),
            start = oct(23),
            today = oct(23),
        )

        assertNull(reminders.claim(sid, oct(23), ReminderPeriod.Morning))
    }

    @Test
    fun timedTask_isOffered_halfAnHourBefore_andClaimCarriesTheTime() = runTest {
        val id = tasks.save(TaskDraft(null, "Consulta", dueDate = oct(23), reminderTime = LocalTime(14, 30)))

        val slot = reminders.upcoming().single()
        assertEquals(ReminderPeriod.Timed, slot.period)
        assertEquals(localAt(23, 14), slot.at)

        val notice = reminders.claim(id, oct(23), ReminderPeriod.Timed)
        assertEquals(LocalTime(14, 30), notice!!.reminderTime)
    }
}

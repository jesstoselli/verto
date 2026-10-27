package com.verto.data.repository

import com.verto.data.DataGraph
import com.verto.data.DeterministicIds
import com.verto.data.db.StepEntity
import com.verto.data.db.TaskEntity
import com.verto.data.localAt
import com.verto.data.toDomain
import com.verto.data.sync.RemoteChange
import com.verto.data.sync.SyncJson
import com.verto.data.sync.toPayload
import com.verto.domain.model.ReminderPeriod
import com.verto.domain.model.RepeatKind
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.serialization.encodeToString
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SeriesRepositoryTest {

    private val graph = DataGraph(localAt(23, 10))
    private val series = graph.series
    private val tasks = graph.tasks
    private val taskDao = graph.db.taskDao()
    private val stepDao = graph.db.stepDao()

    @AfterTest
    fun close() = graph.db.close()

    private fun oct(day: Int) = LocalDate(2026, 10, day)
    private val today = oct(23)
    private val tueThu = setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY)

    private fun gym(vararg steps: String) = TaskDraft(null, "Academia", notes = "levar toalha", steps = steps.map { StepDraft(null, it) })

    private fun occurrenceId(seriesId: String, date: LocalDate) = DeterministicIds.of("occurrence", seriesId, date.toString())

    private suspend fun liveOccurrences(seriesId: String): List<TaskEntity> =
        taskDao.active().filter { it.seriesId == seriesId }.sortedBy { it.dueDate }

    private suspend fun stepsOf(taskId: String): List<StepEntity> = stepDao.forTask(taskId)

    @Test
    fun createSeries_generatesTheWindow() = runTest {
        val sid = series.createSeries(gym("alongar", "correr"), tueThu, start = today, today = today)

        val record = taskDao.get(sid)!!
        assertNull(record.dueDate)
        assertEquals("2,4", record.repeatDays)
        assertEquals("2026-10-23", record.seriesStart)
        assertEquals(listOf("alongar", "correr"), stepsOf(sid).map { it.title })

        val occurrences = liveOccurrences(sid)
        assertEquals(listOf("2026-10-27", "2026-10-29"), occurrences.map { it.dueDate })
        assertEquals(listOf(occurrenceId(sid, oct(27)), occurrenceId(sid, oct(29))), occurrences.map { it.id })
        occurrences.forEach { occurrence ->
            assertEquals("Academia", occurrence.title)
            assertEquals("levar toalha", occurrence.notes)
            assertNull(occurrence.repeatDays)
            val steps = stepsOf(occurrence.id)
            assertEquals(listOf("alongar", "correr"), steps.map { it.title })
            assertEquals(listOf(0, 1).map { DeterministicIds.of("step", occurrence.id, it.toString()) }, steps.map { it.id })
            assertTrue(steps.all { it.doneAt == null })
        }
    }

    @Test
    fun createSeries_placesOccurrencesAtTheEndOfTheirDay() = runTest {
        tasks.save(TaskDraft(null, "Pagar boleto", dueDate = oct(27)))

        val sid = series.createSeries(gym(), tueThu, start = today, today = today)

        assertEquals(1, taskDao.get(occurrenceId(sid, oct(27)))!!.position)
        assertEquals(0, taskDao.get(occurrenceId(sid, oct(29)))!!.position)
    }

    @Test
    fun ensure_isIdempotent() = runTest {
        val sid = series.createSeries(gym("alongar"), tueThu, start = today, today = today)
        val rows = taskDao.active() to stepDao.forTask(occurrenceId(sid, oct(27)))
        val outbox = graph.db.outboxDao().all()

        series.ensureOccurrences(today)

        assertEquals(rows, taskDao.active() to stepDao.forTask(occurrenceId(sid, oct(27))))
        assertEquals(outbox, graph.db.outboxDao().all())
    }

    private suspend fun queued(): Set<String> = graph.db.outboxDao().all().map { it.entityId }.toSet()

    private suspend fun pull(cursor: Long, vararg rows: Any) {
        val changes = rows.map { row ->
            when (row) {
                is TaskEntity -> RemoteChange("task", row.id, SyncJson.encodeToString(row.toPayload()), row.deletedAt)
                is StepEntity -> RemoteChange("step", row.id, SyncJson.encodeToString(row.toPayload()), row.deletedAt)
                else -> error("unexpected row $row")
            }
        }
        graph.store.applyRemote(changes, cursor = cursor, receivedAt = 9_000, today = today)
    }

    @Test
    fun ensure_doesNotQueueUntouchedOccurrences() = runTest {
        val sid = series.createSeries(gym("alongar"), tueThu, start = today, today = today)

        assertEquals(2, liveOccurrences(sid).size)
        assertEquals(setOf(sid) + stepsOf(sid).map { it.id }, queued())
    }

    @Test
    fun renumberingADay_leavesUntouchedOccurrencesUnqueued() = runTest {
        val sid = series.createSeries(gym("alongar"), tueThu, start = today, today = today)
        val tuesday = occurrenceId(sid, oct(27))
        // A record pulled without a position forces the next add on that day to renumber it.
        val legacy = tasks.save(TaskDraft(null, "Pagar boleto", dueDate = oct(27)))
        graph.db.taskDao().upsert(taskDao.get(legacy)!!.copy(position = Int.MAX_VALUE))
        // A gap in the numbering, so renumbering has to move the occurrence too.
        graph.db.taskDao().upsert(taskDao.get(tuesday)!!.copy(position = 5))
        graph.db.outboxDao().deleteSent(graph.db.outboxDao().all().map { it.seq })

        tasks.save(TaskDraft(null, "Comprar ração", dueDate = oct(27)))

        assertTrue(tuesday !in queued())
        assertEquals(0, taskDao.get(tuesday)!!.position)
    }

    @Test
    fun pulledDoneOccurrence_winsOverGeneratedOne() = runTest {
        val sid = series.createSeries(gym("alongar"), tueThu, start = today, today = today)
        val tuesday = occurrenceId(sid, oct(27))
        val step = stepsOf(tuesday).single()

        pull(1, taskDao.get(tuesday)!!.copy(doneAt = 5_000, updatedAt = 5_000), step.copy(doneAt = 5_000, updatedAt = 5_000))

        assertEquals(5_000, taskDao.get(tuesday)!!.doneAt)
        assertEquals(5_000, stepDao.get(step.id)!!.doneAt)
    }

    @Test
    fun touchingAGeneratedStep_queuesStepAndParent() = runTest {
        val sid = series.createSeries(gym("alongar", "correr"), tueThu, start = today, today = today)
        val tuesday = occurrenceId(sid, oct(27))
        val (stretch, run) = stepsOf(tuesday)

        tasks.toggleStep(stretch.id)

        // The sibling goes too: a phone that pulls the parent never generates its steps.
        assertTrue(queued().containsAll(listOf(tuesday, stretch.id, run.id)))
        assertTrue(occurrenceId(sid, oct(29)) !in queued())
        val sent = graph.db.outboxDao().all().associateBy { it.entityId }
        assertTrue(sent.getValue(tuesday).seq < sent.getValue(stretch.id).seq)
    }

    @Test
    fun ensureBetweenPullPages_doesNotOverwrite() = runTest {
        val record = TaskEntity("s1", "Academia", null, null, null, false, null, 1_000, null, repeatDays = "2,4", seriesStart = "2026-10-20")
        pull(1, record)

        series.ensureOccurrences(today)
        val tuesday = occurrenceId("s1", oct(27))
        assertNull(taskDao.get(tuesday)!!.doneAt)

        val done = TaskEntity(tuesday, "Academia", null, "2026-10-27", null, false, 4_000, 4_000, null, seriesId = "s1")
        pull(2, done)

        assertEquals(4_000, taskDao.get(tuesday)!!.doneAt)
        assertTrue(tuesday !in queued())
    }

    @Test
    fun deletedOccurrence_isNotRegenerated() = runTest {
        val sid = series.createSeries(gym("alongar"), tueThu, start = today, today = today)
        val tuesday = occurrenceId(sid, oct(27))

        series.deleteOccurrence(tuesday)
        series.ensureOccurrences(today)

        assertNotNull(taskDao.get(tuesday)!!.deletedAt)
        assertTrue(stepDao.forTask(tuesday).isEmpty())
        assertEquals(listOf("2026-10-29"), liveOccurrences(sid).map { it.dueDate })
    }

    @Test
    fun pulledTombstone_blocksRegeneration() = runTest {
        val record = TaskEntity("s1", "Academia", null, null, null, false, null, 1_000, null, repeatDays = "2,4", seriesStart = "2026-10-20")
        val tuesday = occurrenceId("s1", oct(27))
        val tombstone = TaskEntity(tuesday, "Academia", null, "2026-10-27", null, false, null, 2_000, 2_000, seriesId = "s1")
        graph.store.applyRemote(
            listOf(record, tombstone).map { RemoteChange("task", it.id, SyncJson.encodeToString(it.toPayload()), it.deletedAt) },
            cursor = 1,
            receivedAt = 3_000,
            today = today,
        )

        series.ensureOccurrences(today)

        assertNotNull(taskDao.get(tuesday)!!.deletedAt)
        assertEquals(listOf("2026-10-29"), liveOccurrences("s1").map { it.dueDate })
    }

    @Test
    fun gateClosed_generatesNothing() = runTest {
        graph.generationOpen = false

        val sid = series.createSeries(gym("alongar"), tueThu, start = today, today = today)
        series.ensureOccurrences(today)

        assertNotNull(taskDao.get(sid))
        assertTrue(liveOccurrences(sid).isEmpty())

        graph.generationOpen = true
        series.ensureOccurrences(today)
        assertEquals(2, liveOccurrences(sid).size)
    }

    @Test
    fun seriesStart_isTheEarliestPickedDate() = runTest {
        val sid = series.createSeries(gym(), setOf(DayOfWeek.WEDNESDAY), start = LocalDate(2026, 11, 4), today = today)

        assertEquals("2026-11-04", taskDao.get(sid)!!.seriesStart)
        assertTrue(liveOccurrences(sid).isEmpty())
    }

    @Test
    fun saveSeries_mergesStepsByTitle_andSkipsDone() = runTest {
        // Created on Tue 20/10: 20 and 22 are now past, 27 and 29 are ahead.
        val sid = series.createSeries(gym("alongar", "correr"), tueThu, start = oct(20), today = oct(20))
        series.ensureOccurrences(today)
        val past = occurrenceId(sid, oct(22))
        val tuesday = occurrenceId(sid, oct(27))
        val thursday = occurrenceId(sid, oct(29))
        val stretch = stepsOf(tuesday).first { it.title == "alongar" }
        val run = stepsOf(tuesday).first { it.title == "correr" }
        tasks.toggleStep(stretch.id)
        tasks.setDone(thursday, true)

        series.saveSeries(
            tuesday,
            TaskDraft(tuesday, " Academia cedo ", notes = null, urgent = true, steps = listOf(StepDraft(stretch.id, " alongar "), StepDraft(null, "nadar"))),
            tueThu,
            today,
        )

        val open = taskDao.get(tuesday)!!
        assertEquals("Academia cedo", open.title)
        assertNull(open.notes)
        assertTrue(open.urgent)
        assertEquals(sid, open.seriesId)
        val steps = stepsOf(tuesday)
        assertEquals(listOf("alongar", "nadar"), steps.map { it.title })
        assertEquals(stretch.id, steps[0].id)
        assertNotNull(steps[0].doneAt)
        assertNull(steps[1].doneAt)
        assertNotNull(stepDao.get(run.id)!!.deletedAt)

        assertEquals("Academia", taskDao.get(thursday)!!.title)
        assertEquals(listOf("alongar", "correr"), stepsOf(thursday).map { it.title })
        assertEquals("Academia", taskDao.get(past)!!.title)
        assertEquals(listOf("alongar", "correr"), stepsOf(past).map { it.title })

        val record = taskDao.get(sid)!!
        assertEquals("Academia cedo", record.title)
        assertTrue(record.urgent)
        assertEquals(listOf("alongar", "nadar"), stepsOf(sid).map { it.title })
    }

    @Test
    fun saveSeries_repeatedStepTitles_matchInOrder() = runTest {
        val sid = series.createSeries(gym("água", "água"), tueThu, start = today, today = today)
        val tuesday = occurrenceId(sid, oct(27))
        val (first, second) = stepsOf(tuesday)
        tasks.toggleStep(second.id)

        series.saveSeries(tuesday, TaskDraft(tuesday, "Academia", steps = listOf("água", "água", "água").map { StepDraft(null, it) }), tueThu, today)

        val steps = stepsOf(tuesday)
        assertEquals(listOf(first.id, second.id), steps.take(2).map { it.id })
        assertEquals(listOf(false, true, false), steps.map { it.doneAt != null })
    }

    @Test
    fun saveSeries_removedWeekday_tombstonesThoseOccurrences() = runTest {
        val sid = series.createSeries(gym("alongar"), tueThu, start = today, today = today)
        val tuesday = occurrenceId(sid, oct(27))
        val thursday = occurrenceId(sid, oct(29))

        // Edited from the Thursday one, which loses its day.
        series.saveSeries(thursday, TaskDraft(thursday, "Academia", steps = listOf(StepDraft(null, "alongar"))), setOf(DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY), today)

        assertNotNull(taskDao.get(thursday)!!.deletedAt)
        assertTrue(stepsOf(thursday).isEmpty())
        assertEquals(listOf(tuesday, occurrenceId(sid, oct(28))), liveOccurrences(sid).map { it.id })
        assertEquals("2,3", taskDao.get(sid)!!.repeatDays)
    }

    @Test
    fun readdedWeekday_revivesItsOccurrence() = runTest {
        val sid = series.createSeries(gym("alongar", "correr"), tueThu, start = today, today = today)
        val thursday = occurrenceId(sid, oct(29))
        tasks.toggleStep(stepsOf(thursday).first().id)
        series.saveSeries(thursday, TaskDraft(thursday, "Academia", steps = listOf("alongar", "correr").map { StepDraft(null, it) }), setOf(DayOfWeek.TUESDAY), today)
        assertNotNull(taskDao.get(thursday)!!.deletedAt)

        val tuesday = occurrenceId(sid, oct(27))
        series.saveSeries(tuesday, TaskDraft(tuesday, "Academia", steps = listOf("alongar", "nadar").map { StepDraft(null, it) }), tueThu, today)

        val revived = taskDao.get(thursday)!!
        assertNull(revived.deletedAt)
        assertNull(revived.doneAt)
        assertEquals(sid, revived.seriesId)
        assertEquals(listOf("alongar", "nadar"), stepsOf(thursday).map { it.title })
        assertTrue(stepsOf(thursday).all { it.doneAt == null })
        assertEquals(listOf(tuesday, thursday), liveOccurrences(sid).map { it.id })
        assertNull(graph.db.outboxDao().all().single { it.entityId == thursday }.deletedAt)
    }

    @Test
    fun removedByEdit_forgetsDaysThatHavePassed() = runTest {
        val sid = series.createSeries(gym("alongar"), tueThu, start = today, today = today)
        val thursday = occurrenceId(sid, oct(29))
        series.saveSeries(occurrenceId(sid, oct(27)), TaskDraft(null, "Academia", steps = listOf(StepDraft(null, "alongar"))), setOf(DayOfWeek.TUESDAY), today)
        assertEquals(setOf(thursday), graph.store.write { removedByEdit() })

        series.ensureOccurrences(oct(30))

        assertEquals(emptySet(), graph.store.write { removedByEdit() })
    }

    @Test
    fun soEsseDia_staysDeleted_afterWeekdayEdits() = runTest {
        val sid = series.createSeries(gym("alongar"), tueThu, start = today, today = today)
        val tuesday = occurrenceId(sid, oct(27))
        val thursday = occurrenceId(sid, oct(29))
        series.deleteOccurrence(thursday)

        series.saveSeries(tuesday, TaskDraft(tuesday, "Academia", steps = listOf(StepDraft(null, "alongar"))), setOf(DayOfWeek.TUESDAY), today)
        series.saveSeries(tuesday, TaskDraft(tuesday, "Academia", steps = listOf(StepDraft(null, "alongar"))), tueThu, today)

        assertNotNull(taskDao.get(thursday)!!.deletedAt)
        assertEquals(listOf(tuesday), liveOccurrences(sid).map { it.id })
    }

    @Test
    fun stopSeries_keepsDoneOnes() = runTest {
        val sid = series.createSeries(gym("alongar"), tueThu, start = today, today = today)
        val tuesday = occurrenceId(sid, oct(27))
        val thursday = occurrenceId(sid, oct(29))
        tasks.setDone(tuesday, true)

        series.stopSeries(sid, today)
        series.ensureOccurrences(today)

        assertEquals(listOf(tuesday), liveOccurrences(sid).map { it.id })
        assertNotNull(taskDao.get(thursday)!!.deletedAt)
        val record = taskDao.get(sid)!!
        assertNull(record.deletedAt)
        assertEquals("", record.repeatDays)
        assertEquals("2026-10-23", record.seriesEnd)
    }

    @Test
    fun detach_turnsTheOpenOneIntoAPlainTask() = runTest {
        val sid = series.createSeries(gym("alongar", "correr"), tueThu, start = today, today = today)
        val tuesday = occurrenceId(sid, oct(27))
        val thursday = occurrenceId(sid, oct(29))
        val stretch = stepsOf(tuesday).first()
        tasks.toggleStep(stretch.id)

        series.detach(tuesday, tasks.draftFor(tuesday)!!.copy(title = "Academia só hoje"), today)

        val plain = taskDao.get(tuesday)!!
        assertNull(plain.deletedAt)
        assertNull(plain.seriesId)
        assertEquals("Academia só hoje", plain.title)
        assertEquals("2026-10-27", plain.dueDate)
        assertNotNull(stepDao.get(stretch.id)!!.doneAt)
        assertEquals(listOf("alongar", "correr"), stepsOf(tuesday).map { it.title })
        assertNotNull(taskDao.get(thursday)!!.deletedAt)
        assertEquals("", taskDao.get(sid)!!.repeatDays)
    }

    @Test
    fun convertToSeries_keepsProgress() = runTest {
        val id = tasks.save(TaskDraft(null, "Academia", dueDate = oct(27), steps = listOf("alongar", "correr").map { StepDraft(null, it) }))
        val stepIds = stepsOf(id).map { it.id }
        tasks.toggleStep(stepIds.first())

        val sid = series.convertToSeries(id, tasks.draftFor(id)!!.copy(title = "Academia cedo"), tueThu, start = oct(27), today = today)

        val row = taskDao.get(id)!!
        assertNull(row.deletedAt)
        assertEquals(sid, row.seriesId)
        assertEquals("Academia cedo", row.title)
        assertEquals("2026-10-27", row.dueDate)
        assertEquals(stepIds, stepsOf(id).map { it.id })
        assertEquals(listOf(true, false), stepsOf(id).map { it.doneAt != null })
        val record = taskDao.get(sid)!!
        assertEquals("2,4", record.repeatDays)
        assertEquals("2026-10-27", record.seriesStart)
        assertEquals(listOf("alongar", "correr"), stepsOf(sid).map { it.title })
        assertTrue(stepsOf(sid).all { it.doneAt == null })
    }

    @Test
    fun convertToSeries_noTwinOnItsDate() = runTest {
        val id = tasks.save(TaskDraft(null, "Academia", dueDate = oct(27)))

        val sid = series.convertToSeries(id, tasks.draftFor(id)!!, tueThu, start = oct(27), today = today)
        series.ensureOccurrences(today)

        assertEquals(listOf(id, occurrenceId(sid, oct(29))), liveOccurrences(sid).map { it.id })
    }

    @Test
    fun saveCopies_makesIndependentTasks() = runTest {
        val ids = series.saveCopies(TaskDraft(null, "Feira", steps = listOf(StepDraft(null, "lista"))), setOf(oct(31), oct(24)))

        assertEquals(2, ids.toSet().size)
        assertEquals(listOf("2026-10-24", "2026-10-31"), ids.map { taskDao.get(it)!!.dueDate })
        assertTrue(ids.all { taskDao.get(it)!!.seriesId == null })
        assertNotEquals(stepsOf(ids[0]).single().id, stepsOf(ids[1]).single().id)

        tasks.save(tasks.draftFor(ids[0])!!.copy(title = "Feira grande"))
        tasks.toggleStep(stepsOf(ids[0]).single().id)

        assertEquals("Feira", taskDao.get(ids[1])!!.title)
        assertNull(stepsOf(ids[1]).single().doneAt)
    }

    @Test
    fun saveCopies_oneDate_behavesLikeSave() = runTest {
        val id = tasks.save(TaskDraft(null, "Feira", dueDate = oct(24), steps = listOf(StepDraft(null, "lista"))))

        val ids = series.saveCopies(tasks.draftFor(id)!!, setOf(oct(25)))

        assertEquals(listOf(id), ids)
        assertEquals("2026-10-25", taskDao.get(id)!!.dueDate)
        assertEquals(1, taskDao.active().size)
    }

    @Test
    fun occurrences_inheritReminders() = runTest {
        val sid = series.createSeries(gym().copy(reminders = setOf(ReminderPeriod.Morning)), tueThu, start = today, today = today)

        assertEquals("morning", taskDao.get(sid)!!.reminders)
        assertEquals(listOf("morning", "morning"), liveOccurrences(sid).map { it.reminders })
    }

    @Test
    fun saveSeries_appliesRemindersToPendingOccurrences() = runTest {
        val sid = series.createSeries(gym(), tueThu, start = oct(20), today = oct(20))
        series.ensureOccurrences(today)
        val past = occurrenceId(sid, oct(22))
        val tuesday = occurrenceId(sid, oct(27))
        val thursday = occurrenceId(sid, oct(29))
        tasks.setDone(thursday, true)

        val periods = setOf(ReminderPeriod.Afternoon, ReminderPeriod.Evening)
        series.saveSeries(tuesday, tasks.draftFor(tuesday)!!.copy(reminders = periods), tueThu, today)

        assertEquals("afternoon,evening", taskDao.get(sid)!!.reminders)
        assertEquals("afternoon,evening", taskDao.get(tuesday)!!.reminders)
        assertNull(taskDao.get(thursday)!!.reminders)
        assertNull(taskDao.get(past)!!.reminders)
        assertEquals(periods, tasks.draftFor(tuesday)!!.reminders)
    }

    @Test
    fun saveCopies_copiesReminders() = runTest {
        val ids = series.saveCopies(TaskDraft(null, "Ligar", reminders = setOf(ReminderPeriod.Evening)), setOf(oct(27), oct(28)))

        assertEquals(listOf("evening", "evening"), ids.map { taskDao.get(it)!!.reminders })
    }

    @Test
    fun occurrencesAndCopies_carryTheCategory() = runTest {
        val sid = series.createSeries(gym().copy(categoryId = "health"), tueThu, start = today, today = today)
        assertEquals(listOf("health", "health"), liveOccurrences(sid).map { it.categoryId })

        series.saveSeries(occurrenceId(sid, oct(27)), gym().copy(categoryId = "work"), tueThu, today)
        assertEquals(listOf("work", "work"), liveOccurrences(sid).map { it.categoryId })

        val copies = series.saveCopies(TaskDraft(null, "Feira", categoryId = "home"), setOf(oct(24), oct(31)))
        assertEquals(listOf("home", "home"), copies.map { taskDao.get(it)!!.categoryId })
    }

    @Test
    fun createSeries_monthly_generatesOnlyItsDayInTheWindow() = runTest {
        val sid = series.createSeries(TaskDraft(null, "Pagar luz"), setOf(oct(25).dayOfWeek), start = oct(25), today = today, kind = RepeatKind.Monthly)

        assertEquals(listOf("2026-10-25"), liveOccurrences(sid).map { it.dueDate })
        val record = taskDao.get(sid)!!
        assertEquals("monthly", record.repeatKind)
        assertEquals(RepeatKind.Monthly, record.toDomain().repeat!!.kind)
    }

    @Test
    fun createSeries_everyNDays_keepsItsInterval() = runTest {
        val sid = series.createSeries(TaskDraft(null, "Regar"), setOf(today.dayOfWeek), start = today, today = today, kind = RepeatKind.EveryNDays, every = 3)

        assertEquals(listOf("2026-10-23", "2026-10-26", "2026-10-29"), liveOccurrences(sid).map { it.dueDate })
        assertEquals(3, taskDao.get(sid)!!.repeatEvery)
    }

    @Test
    fun saveSeries_weeklyToEveryOtherWeek_dropsTheOffWeek() = runTest {
        // Fri 23/10, Tue 27/10, Thu 29/10 are generated; every other week from 23/10 skips the week of 26/10.
        val sid = series.createSeries(gym(), setOf(DayOfWeek.FRIDAY, DayOfWeek.TUESDAY), start = today, today = today)
        val open = liveOccurrences(sid).first().id

        series.saveSeries(open, gym(), setOf(DayOfWeek.FRIDAY, DayOfWeek.TUESDAY), today, kind = RepeatKind.Biweekly)

        assertEquals(listOf("2026-10-23"), liveOccurrences(sid).map { it.dueDate })
        assertEquals("biweekly", taskDao.get(sid)!!.repeatKind)
    }

    @Test
    fun saveSeries_backToWeekly_bringsTheDroppedDaysBack() = runTest {
        val sid = series.createSeries(gym(), setOf(DayOfWeek.FRIDAY, DayOfWeek.TUESDAY), start = today, today = today)
        val open = liveOccurrences(sid).first().id
        series.saveSeries(open, gym(), setOf(DayOfWeek.FRIDAY, DayOfWeek.TUESDAY), today, kind = RepeatKind.Biweekly)

        series.saveSeries(open, gym(), setOf(DayOfWeek.FRIDAY, DayOfWeek.TUESDAY), today)

        assertEquals(listOf("2026-10-23", "2026-10-27"), liveOccurrences(sid).map { it.dueDate })
    }

    @Test
    fun draftFor_anOccurrence_carriesTheSeriesKind() = runTest {
        val sid = series.createSeries(TaskDraft(null, "Regar"), setOf(today.dayOfWeek), start = today, today = today, kind = RepeatKind.EveryNDays, every = 3)

        val draft = tasks.draftFor(liveOccurrences(sid).first().id)!!
        assertEquals(RepeatKind.EveryNDays, draft.repeatKind)
        assertEquals(3, draft.repeatEvery)
    }

    @Test
    fun seriesOccurrences_carryTheReminderTime_andAnEditChangesThem() = runTest {
        val sid = series.createSeries(TaskDraft(null, "Remédio", reminderTime = LocalTime(8, 0)), setOf(DayOfWeek.TUESDAY), start = today, today = today)
        val open = liveOccurrences(sid).single()
        assertEquals("08:00", open.reminderTime)

        series.saveSeries(open.id, TaskDraft(null, "Remédio", reminderTime = LocalTime(9, 0)), setOf(DayOfWeek.TUESDAY), today)

        assertEquals("09:00", liveOccurrences(sid).single().reminderTime)
        assertEquals("09:00", taskDao.get(sid)!!.reminderTime)
    }

    @Test
    fun editingAClampedMonthlyOccurrence_keepsTheSeriesDay() = runTest {
        val sid = series.createSeries(TaskDraft(null, "Pagar"), setOf(oct(31).dayOfWeek), start = oct(31), today = today, kind = RepeatKind.Monthly)
        val nov27 = LocalDate(2026, 11, 27)
        series.ensureOccurrences(nov27)
        val nov30 = liveOccurrences(sid).single { it.dueDate == "2026-11-30" }

        series.saveSeries(nov30.id, TaskDraft(null, "Pagar luz"), setOf(LocalDate(2026, 11, 30).dayOfWeek), nov27, RepeatKind.Monthly, start = LocalDate(2026, 11, 30))

        assertEquals("2026-10-31", taskDao.get(sid)!!.seriesStart)
    }

    @Test
    fun switchingToEveryOtherWeek_countsFromThePickedDay_soTheOpenOneStays() = runTest {
        // Started Fri 16/10; today is Fri 23/10, an odd week from the start.
        val sid = series.createSeries(gym(), setOf(DayOfWeek.FRIDAY), start = oct(16), today = today)
        val open = liveOccurrences(sid).single { it.dueDate == "2026-10-23" }

        series.saveSeries(open.id, gym(), setOf(DayOfWeek.FRIDAY), today, RepeatKind.Biweekly, start = today)

        assertEquals(listOf("2026-10-23"), liveOccurrences(sid).filter { it.dueDate!! >= "2026-10-23" }.map { it.dueDate })
    }

    @Test
    fun convertingAWeekendTask_toWeekdays_leavesItAPlainTask() = runTest {
        val saturday = oct(24)
        val id = tasks.save(TaskDraft(null, "Ler", dueDate = saturday, steps = listOf(StepDraft(null, "cap 1"))))

        val sid = series.convertToSeries(id, tasks.draftFor(id)!!, setOf(DayOfWeek.SATURDAY), start = saturday, today = today, kind = RepeatKind.Weekdays)

        assertNull(taskDao.get(id)!!.seriesId)
        assertEquals(listOf("2026-10-26", "2026-10-27", "2026-10-28", "2026-10-29"), liveOccurrences(sid).map { it.dueDate })
    }
}

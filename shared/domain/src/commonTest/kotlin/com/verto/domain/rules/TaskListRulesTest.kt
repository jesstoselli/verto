package com.verto.domain.rules

import com.verto.domain.FourAm
import com.verto.domain.SaoPaulo
import com.verto.domain.at
import com.verto.domain.task
import com.verto.domain.taskStep
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TaskListRulesTest {

    private fun d(day: Int) = LocalDate(2026, 10, day)

    private fun build(
        tasks: List<com.verto.domain.model.Task>,
        steps: List<com.verto.domain.model.Step> = emptyList(),
        now: kotlin.time.Instant = at(15, 12),
        deleted: Set<Pair<String, LocalDate>> = emptySet(),
    ) = TaskListRules.build(tasks, steps, now, SaoPaulo, FourAm, deleted)

    @Test
    fun emptyWeek_isStillShown() {
        val list = build(emptyList())
        assertEquals((15..21).map(::d), list.days.map { it.date })
        assertEquals(0, list.todayIndex)
        assertEquals(0, list.overdueCount)
        assertTrue(list.days.none { it.overdue })
    }

    @Test
    fun pastDays_showPendingAndRecentlyDone() {
        val list = build(
            listOf(
                task("a", dueDate = d(13)),
                task("b", dueDate = d(12), doneAt = at(13, 10)),
            ),
        )
        assertEquals(listOf(d(12), d(13)), list.days.filter { it.date < d(15) }.map { it.date })
        assertEquals(listOf(false, true), list.days.filter { it.date < d(15) }.map { it.overdue })
        assertEquals(1, list.overdueCount)
        assertEquals(2, list.todayIndex)
    }

    @Test
    fun mixedPastDay_isOverdue_butCountsOnlyPending() {
        val list = build(
            listOf(
                task("a", dueDate = d(13)),
                task("b", dueDate = d(13), doneAt = at(14, 9)),
            ),
        )
        val day = list.days.first()
        assertEquals(listOf("a", "b"), day.items.map { it.task.id })
        assertTrue(day.overdue)
        assertEquals(1, list.overdueCount)
    }

    @Test
    fun doneStaysForAWeek() {
        val tasks = listOf(task("a", dueDate = d(15), doneAt = at(15, 10)))
        val sixDaysLater = build(tasks, now = at(21, 20))
        assertEquals(listOf("a"), items(sixDaysLater).map { it.task.id })
        assertTrue(sixDaysLater.days.none { it.overdue })
        val aWeekLater = build(tasks, now = at(22, 4, 1))
        assertTrue(items(aWeekLater).isEmpty())
    }

    @Test
    fun doneWithoutDate_staysForAWeekInSemPressa() {
        val tasks = listOf(task("a", doneAt = at(15, 10)))
        assertEquals(listOf("a"), build(tasks, now = at(21, 20)).someday.map { it.task.id })
        assertTrue(build(tasks, now = at(22, 4, 1)).someday.isEmpty())
    }

    @Test
    fun farDates_onlyWhenUsed() {
        val list = build(listOf(task("a", dueDate = LocalDate(2026, 11, 4))))
        val dates = list.days.map { it.date }
        assertTrue(LocalDate(2026, 11, 4) in dates)
        assertFalse(d(25) in dates)
    }

    @Test
    fun orderedByPosition() {
        val list = build(
            listOf(
                task("c", dueDate = d(15), position = 2),
                task("b", dueDate = d(15), position = 1),
                task("a", dueDate = d(15), position = 1),
            ),
        )
        assertEquals(listOf("a", "b", "c"), list.days[0].items.map { it.task.id })
    }

    @Test
    fun positionTies_sortByTitle_thenId() {
        val list = build(
            listOf(
                com.verto.domain.model.Task("id-1", "Zelar", null, d(15), null, position = Int.MAX_VALUE),
                com.verto.domain.model.Task("id-2", "Arrumar", null, d(15), null, position = Int.MAX_VALUE),
                com.verto.domain.model.Task("id-0", "Arrumar", null, d(15), null, position = Int.MAX_VALUE),
                com.verto.domain.model.Task("id-3", "Mercado", null, d(15), null, position = 0),
            ),
        )
        assertEquals(listOf("id-3", "id-0", "id-2", "id-1"), list.days[0].items.map { it.task.id })
    }

    @Test
    fun somedayPending_countsOnlyUndone() {
        val list = build(
            listOf(
                task("a", dueDate = null),
                task("b", dueDate = null),
                task("done-today", dueDate = null, doneAt = at(15, 9)),
                task("dated", dueDate = d(16)),
            ),
        )
        assertEquals(3, list.someday.size)
        assertEquals(2, list.somedayPending)
    }

    @Test
    fun someday_isSeparate() {
        val list = build(
            listOf(
                task("a", dueDate = null, position = 1),
                task("b", dueDate = null, position = 0),
                task("done-old", dueDate = null, doneAt = at(8, 9)),
                task("done-today", dueDate = null, doneAt = at(15, 9)),
            ),
        )
        assertEquals(listOf("b", "done-today", "a"), list.someday.map { it.task.id })
        assertTrue(list.days.flatMap { it.items }.isEmpty())
    }

    @Test
    fun progress_followsSteps() {
        val steps = listOf(
            taskStep("s1", "a", order = 2, doneAt = at(15, 9)),
            taskStep("s2", "a", order = 0),
            taskStep("s3", "a", order = 1),
            taskStep("s4", "a", order = 3),
            taskStep("other", "z"),
        )
        val list = build(
            listOf(
                task("a", dueDate = d(15)),
                task("b", dueDate = d(15)),
                task("c", dueDate = d(15), doneAt = at(15, 9)),
            ),
            steps,
        )
        val items = list.days[0].items.associateBy { it.task.id }
        assertEquals(0.25f, items.getValue("a").progress)
        assertEquals(3, items.getValue("a").stepsLeft)
        assertEquals(listOf("s2", "s3", "s1", "s4"), items.getValue("a").steps.map { it.id })
        assertEquals(0f, items.getValue("b").progress)
        assertEquals(1f, items.getValue("c").progress)
    }

    @Test
    fun beforeDayStart_todayIsStillYesterday() {
        val list = build(listOf(task("a", dueDate = d(15))), now = at(16, 1))
        assertEquals(d(15), list.days[list.todayIndex].date)
        assertEquals(0, list.overdueCount)
        assertEquals(0, list.todayIndex)
    }

    private fun occ(id: String, day: Int, doneAt: kotlin.time.Instant? = null) =
        task(id, dueDate = d(day), doneAt = doneAt, seriesId = "s")

    private fun items(list: TaskList) = list.days.flatMap { it.items }

    @Test
    fun seriesRecords_areHidden() {
        val record = task("s", dueDate = d(27), repeat = com.verto.domain.model.Repeat(setOf(kotlinx.datetime.DayOfWeek.TUESDAY), d(1)))
        val list = build(listOf(record, task("a", dueDate = d(27))), now = at(23, 12))
        assertEquals(listOf("a"), items(list).map { it.task.id })
        assertTrue(list.someday.isEmpty())
    }

    @Test
    fun doneOccurrenceInThePast_staysForAWeek() {
        val list = build(listOf(occ("o1", 20, doneAt = at(20, 9)), occ("o2", 21)), now = at(23, 12))
        assertEquals(listOf("o1"), items(list).map { it.task.id })
        assertTrue(list.days.none { it.overdue })
    }

    @Test
    fun pastOccurrences_areNotOverdue() {
        val list = build(listOf(occ("o1", 20)), now = at(23, 12))
        assertTrue(list.days.none { it.overdue })
        assertEquals(0, list.overdueCount)
    }

    @Test
    fun nextOccurrence_carriesTheMissedDate() {
        val list = build(listOf(occ("o1", 20), occ("o2", 22), occ("o3", 27)), now = at(23, 12))
        assertEquals(listOf("o3"), items(list).map { it.task.id })
        assertEquals(d(22), items(list).single().missed)
    }

    @Test
    fun doneLastTime_noTrace() {
        val list = build(listOf(occ("o1", 22, doneAt = at(22, 10)), occ("o2", 27)), now = at(23, 12))
        assertEquals(null, items(list).single { it.task.id == "o2" }.missed)
    }

    @Test
    fun onlyTheNextOccurrenceGetsTheTrace() {
        val list = build(listOf(occ("o1", 22), occ("o2", 27), occ("o3", 29)), now = at(23, 12))
        val byId = items(list).associateBy { it.task.id }
        assertEquals(d(22), byId.getValue("o2").missed)
        assertEquals(null, byId.getValue("o3").missed)
    }

    @Test
    fun finishingTheTracedOne_doesNotMoveTheTrace() {
        val list = build(listOf(occ("o1", 22), occ("o2", 27, doneAt = at(23, 11)), occ("o3", 29)), now = at(23, 12))
        val byId = items(list).associateBy { it.task.id }
        assertEquals(null, byId.getValue("o3").missed)
    }

    @Test
    fun tombstonedPredecessor_leavesNoTrace() {
        // Mon/Tue/Thu series: Monday missed, Tuesday deleted with "Só esse dia", today is Wednesday.
        val list = build(listOf(occ("o1", 19), occ("o3", 22)), now = at(21, 12), deleted = setOf("s" to d(20)))
        assertEquals(null, items(list).single { it.task.id == "o3" }.missed)
    }

    @Test
    fun tombstoneOfAnotherSeries_doesNotHideTheTrace() {
        val list = build(listOf(occ("o1", 19), occ("o3", 22)), now = at(21, 12), deleted = setOf("other" to d(20)))
        assertEquals(d(19), items(list).single { it.task.id == "o3" }.missed)
    }

    private val tuesdays = com.verto.domain.model.Repeat(setOf(kotlinx.datetime.DayOfWeek.TUESDAY), d(1))

    @Test
    fun occurrenceOfAnActiveSeries_isRepeating() {
        val list = build(listOf(task("s", repeat = tuesdays), occ("o1", 27), task("a", dueDate = d(27))), now = at(23, 12))
        val byId = items(list).associateBy { it.task.id }
        assertTrue(byId.getValue("o1").repeating)
        assertFalse(byId.getValue("a").repeating)
    }

    @Test
    fun occurrenceOfAStoppedSeries_isNotRepeating() {
        val stopped = task("s", repeat = tuesdays.copy(days = emptySet(), end = d(23)))
        val list = build(listOf(stopped, occ("o1", 27)), now = at(23, 12))
        assertFalse(items(list).single().repeating)
    }
}

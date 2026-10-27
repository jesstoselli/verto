package com.verto.domain.rules

import com.verto.domain.FourAm
import com.verto.domain.SaoPaulo
import com.verto.domain.at
import com.verto.domain.model.Repeat
import com.verto.domain.task
import com.verto.domain.taskStep
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WeekSummaryRulesTest {

    private fun oct(day: Int) = LocalDate(2026, 10, day)

    // Mon 19/10 to Sun 25/10.
    private val week = oct(19)

    private fun summary(tasks: List<com.verto.domain.model.Task>, steps: List<com.verto.domain.model.Step> = emptyList()) =
        WeekSummaryRules.summarize(tasks, steps, week, SaoPaulo, FourAm)

    @Test
    fun weekShown_isThisOneOnSunday_andTheLastFullOneOtherwise() {
        assertEquals(oct(19), WeekSummaryRules.weekToShow(oct(25)))
        assertEquals(oct(19), WeekSummaryRules.weekToShow(oct(26)))
        assertEquals(oct(19), WeekSummaryRules.weekToShow(oct(31)))
        assertEquals(oct(26), WeekSummaryRules.weekToShow(LocalDate(2026, 11, 1)))
    }

    @Test
    fun countsTasksDoneInTheWeek_byTheirLogicalDay() {
        val tasks = listOf(
            task("seg", doneAt = at(19, 10)),
            task("qui1", doneAt = at(22, 9)),
            task("qui2", doneAt = at(22, 20)),
            // 02:00 on Friday is still Thursday's logical day.
            task("qui3", doneAt = at(23, 2)),
            // 03:00 on Monday still belongs to Sunday, the week before.
            task("antes", doneAt = at(19, 3)),
            task("depois", doneAt = at(26, 10)),
            task("aberta"),
        )

        val s = summary(tasks)

        assertEquals(4, s.tasksDone)
        assertEquals(oct(22), s.busiestDay)
        assertEquals(3, s.busiestCount)
    }

    @Test
    fun stepsDone_countTheirOwnDay() {
        val steps = listOf(taskStep("a", "t", doneAt = at(20, 10)), taskStep("b", "t", doneAt = at(27, 10)), taskStep("c", "t"))
        assertEquals(1, summary(listOf(task("t")), steps).stepsDone)
    }

    @Test
    fun byCategory_groupsUncategorisedUnderNull() {
        val tasks = listOf(
            task("a", doneAt = at(20, 10)).copy(categoryId = "work"),
            task("b", doneAt = at(21, 10)).copy(categoryId = "work"),
            task("c", doneAt = at(21, 11)),
        )
        assertEquals(mapOf("work" to 2, null to 1), summary(tasks).byCategory)
    }

    @Test
    fun repeats_countOccurrencesDueInTheWeek() {
        val series = task("s", repeat = Repeat(setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY), oct(1))).copy(title = "Regar plantas")
        val tasks = listOf(
            series,
            task("o1", dueDate = oct(20), doneAt = at(20, 9), seriesId = "s"),
            task("o2", dueDate = oct(22), seriesId = "s"),
            task("o3", dueDate = oct(27), seriesId = "s"),
        )

        val line = summary(tasks).repeats.single()
        assertEquals("Regar plantas", line.title)
        assertEquals(1, line.done)
        assertEquals(2, line.due)
        // The series record is a template, not a task she did.
        assertEquals(1, summary(tasks).tasksDone)
    }

    @Test
    fun emptyWeek_hasNoBusiestDay() {
        val s = summary(emptyList())
        assertEquals(0, s.tasksDone)
        assertNull(s.busiestDay)
    }
}

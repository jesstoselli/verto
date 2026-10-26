package com.verto.domain.rules

import com.verto.domain.model.Repeat
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertEquals

class SeriesRulesTest {
    private val friday = LocalDate(2026, 10, 23)
    private val tueThu = setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY)

    @Test
    fun windowDates_tuesdayThursday() {
        val dates = SeriesRules.windowDates(Repeat(tueThu, LocalDate(2026, 10, 1)), friday)
        assertEquals(listOf(LocalDate(2026, 10, 27), LocalDate(2026, 10, 29)), dates)
    }

    @Test
    fun windowDates_respectsStart() {
        assertEquals(emptyList(), SeriesRules.windowDates(Repeat(tueThu, LocalDate(2026, 11, 4)), friday))
    }

    @Test
    fun windowDates_stoppedIsEmpty() {
        assertEquals(emptyList(), SeriesRules.windowDates(Repeat(tueThu, LocalDate(2026, 10, 1), end = LocalDate(2026, 10, 25)), friday))
        assertEquals(emptyList(), SeriesRules.windowDates(Repeat(emptySet(), LocalDate(2026, 10, 1)), friday))
    }

    @Test
    fun isPastOccurrence_onlyForSeriesOccurrencesBeforeToday() {
        val today = kotlinx.datetime.LocalDate(2026, 10, 23)
        assertTrue(SeriesRules.isPastOccurrence(com.verto.domain.task("o", dueDate = kotlinx.datetime.LocalDate(2026, 10, 22), seriesId = "s"), today))
        assertFalse(SeriesRules.isPastOccurrence(com.verto.domain.task("o", dueDate = today, seriesId = "s"), today))
        assertFalse(SeriesRules.isPastOccurrence(com.verto.domain.task("plain", dueDate = kotlinx.datetime.LocalDate(2026, 10, 22)), today))
        assertFalse(SeriesRules.isPastOccurrence(com.verto.domain.task("someday", seriesId = "s"), today))
    }
}

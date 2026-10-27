package com.verto.domain.rules

import com.verto.domain.model.Repeat
import com.verto.domain.model.RepeatKind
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

    private fun oct(day: Int) = LocalDate(2026, 10, day)

    private fun window(repeat: Repeat, today: LocalDate, days: Int = 7) = SeriesRules.windowDates(repeat, today, days)

    @Test
    fun biweekly_skipsEveryOtherWeek_countingFromTheStartWeek() {
        // Start Tue 6/10: weeks of 5/10 and 19/10 are on, 12/10 and 26/10 off.
        val repeat = Repeat(setOf(DayOfWeek.TUESDAY), oct(6), kind = RepeatKind.Biweekly)
        assertEquals(listOf(oct(6), oct(20)), window(repeat, oct(5), 28))
    }

    @Test
    fun weekdays_areMondayToFriday() {
        val repeat = Repeat(Repeat.WORK_WEEK, oct(23), kind = RepeatKind.Weekdays)
        assertEquals(listOf(oct(23), oct(26), oct(27), oct(28), oct(29)), window(repeat, oct(23)))
    }

    @Test
    fun monthly_onTheStartDay_orTheLastDayOfAShortMonth() {
        val repeat = Repeat(setOf(DayOfWeek.SATURDAY), oct(31), kind = RepeatKind.Monthly)
        assertEquals(
            listOf(oct(31), LocalDate(2026, 11, 30), LocalDate(2026, 12, 31), LocalDate(2027, 1, 31), LocalDate(2027, 2, 28)),
            window(repeat, oct(1), 160),
        )
    }

    @Test
    fun everyNDays_countsFromTheStart() {
        val repeat = Repeat(setOf(DayOfWeek.FRIDAY), oct(23), kind = RepeatKind.EveryNDays, every = 3)
        assertEquals(listOf(oct(23), oct(26), oct(29)), window(repeat, oct(22), 9))
    }

    @Test
    fun matches_agreesWithTheWindow() {
        val repeat = Repeat(setOf(DayOfWeek.TUESDAY), oct(6), kind = RepeatKind.Biweekly)
        assertEquals(true, repeat.matches(oct(20)))
        assertEquals(false, repeat.matches(oct(13)))
        assertEquals(false, repeat.matches(LocalDate(2026, 9, 22)))
    }
}

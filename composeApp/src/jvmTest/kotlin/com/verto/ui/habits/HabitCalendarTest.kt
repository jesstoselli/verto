package com.verto.ui.habits

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HabitCalendarTest {

    @Test
    fun grid_startsOnMonday_andPadsTheEdges() {
        // November 2026 starts on a Sunday and ends on a Monday.
        val weeks = monthGrid(LocalDate(2026, 11, 1))

        assertEquals(7, weeks.first().size)
        assertEquals(List(6) { null } + LocalDate(2026, 11, 1), weeks.first())
        assertEquals(LocalDate(2026, 11, 30), weeks.last().first())
        assertNull(weeks.last()[1])
        assertEquals(30, weeks.flatten().count { it != null })
    }

    @Test
    fun countLine_namesTheMonth() {
        assertEquals("12 dias em novembro", countLine(12, LocalDate(2026, 11, 1)))
        assertEquals("1 dia em outubro", countLine(1, LocalDate(2026, 10, 1)))
        assertEquals("Nenhum dia em dezembro", countLine(0, LocalDate(2026, 12, 1)))
    }

    @Test
    fun monthTitle_capitalisesAndShowsTheYear() {
        assertEquals("Novembro 2026", monthTitle(LocalDate(2026, 11, 1)))
    }
}

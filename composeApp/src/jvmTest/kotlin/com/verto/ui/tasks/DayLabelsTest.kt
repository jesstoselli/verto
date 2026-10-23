package com.verto.ui.tasks

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class DayLabelsTest {
    private val today = LocalDate(2026, 10, 23)

    private fun header(date: LocalDate) = dayHeader(date, today)

    private fun assertHeader(date: LocalDate, name: String, detail: String) =
        assertEquals(DayHeader(name, detail), header(date), "for $date")

    @Test
    fun dayHeader_matchesTheSpecTable() {
        assertHeader(LocalDate(2026, 10, 23), "Hoje", "sexta, 23/10")
        assertHeader(LocalDate(2026, 10, 24), "Amanhã", "sábado, 24/10")
        assertHeader(LocalDate(2026, 10, 22), "Ontem", "quinta, 22/10")
        assertHeader(LocalDate(2026, 10, 21), "Anteontem", "quarta, 21/10")
        assertHeader(LocalDate(2026, 10, 25), "Domingo", "25/10")
        assertHeader(LocalDate(2026, 10, 29), "Quinta", "29/10")
        assertHeader(LocalDate(2026, 10, 20), "Terça", "20/10")
        assertHeader(LocalDate(2026, 10, 17), "Sábado", "17/10")
        assertHeader(LocalDate(2026, 11, 4), "4 de novembro", "quarta")
        assertHeader(LocalDate(2026, 10, 30), "30 de outubro", "sexta")
        assertHeader(LocalDate(2026, 10, 10), "10 de outubro", "sábado")
        assertHeader(LocalDate(2026, 10, 16), "16 de outubro", "sexta")
        assertHeader(LocalDate(2026, 11, 22), "22 de novembro", "domingo")
        assertHeader(LocalDate(2026, 11, 23), "Novembro", "23/11")
        assertHeader(LocalDate(2026, 12, 12), "Dezembro", "12/12")
        assertHeader(LocalDate(2027, 1, 3), "Janeiro", "3/1")
    }

    @Test
    fun dateChoices_onAFriday() {
        val choices = dateChoices(today)
        val labels = choices.filterIsInstance<DateChoice.On>().map { it.label }
        assertEquals(listOf("Hoje", "Amanhã", "Domingo", "Segunda", "Terça", "Quarta", "Quinta"), labels)
        assertEquals(LocalDate(2026, 10, 25), (choices[2] as DateChoice.On).date)
        assertEquals(DateChoice.Pick, choices[choices.size - 2])
        assertEquals(DateChoice.NoDate, choices.last())
        assertEquals(9, choices.size)
    }

    @Test
    fun pickLabel() {
        assertEquals("📅 Data…", pickLabel(null))
        assertEquals("📅 4/11", pickLabel(LocalDate(2026, 11, 4)))
    }

    @Test
    fun missedLabel_matchesTheHeaderNames() {
        assertEquals("ontem passou", missedLabel(LocalDate(2026, 10, 22), today))
        assertEquals("terça passou", missedLabel(LocalDate(2026, 10, 20), today))
        assertEquals("10 de outubro passou", missedLabel(LocalDate(2026, 10, 10), today))
    }
}

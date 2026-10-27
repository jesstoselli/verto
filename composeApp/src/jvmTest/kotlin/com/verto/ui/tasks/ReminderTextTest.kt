package com.verto.ui.tasks

import com.verto.data.repository.ReminderNotice
import com.verto.domain.model.ReminderPeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals

class ReminderTextTest {

    private val today = LocalDate(2026, 10, 27)

    private fun notice(steps: Int = 0, left: Int = 0, due: LocalDate = today, urgent: Boolean = false, time: LocalTime? = null) =
        ReminderNotice("t", "Consulta", left, steps, due, urgent, time)

    @Test
    fun period_withoutSteps_namesThePeriod() = assertEquals("Manhã", reminderBody(notice(), today, ReminderPeriod.Morning))

    @Test
    fun steps_sayHowManyAreLeft() =
        assertEquals("2 de 3 passos faltando", reminderBody(notice(steps = 3, left = 2), today, ReminderPeriod.Evening))

    @Test
    fun overdueUrgent_saysWhichDay() =
        assertEquals("Ficou de ontem", reminderBody(notice(due = LocalDate(2026, 10, 26), urgent = true), today, ReminderPeriod.Morning))

    @Test
    fun timed_leadsWithItsTime() {
        assertEquals("Às 14:30", reminderBody(notice(time = LocalTime(14, 30)), today, ReminderPeriod.Timed))
        assertEquals("Às 14:30 · 1 de 2 passos faltando", reminderBody(notice(steps = 2, left = 1, time = LocalTime(14, 30)), today, ReminderPeriod.Timed))
    }
}

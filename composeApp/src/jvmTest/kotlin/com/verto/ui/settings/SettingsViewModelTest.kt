package com.verto.ui.settings

import com.verto.ui.ViewModelTest
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsViewModelTest : ViewModelTest() {

    private fun viewModel() = SettingsViewModel(graph.settings, graph.scheduler)

    @Test
    fun dayStart_isSavedRightAway() {
        val vm = viewModel()

        vm.setDayStartHour(5)

        assertEquals(LocalTime(5, 0), graph.settings.current().dayStartsAt)
        assertEquals(5, vm.state.value.dayStartHour)
    }

    @Test
    fun quietHours_saveAsSoonAsBothAreValid() {
        val vm = viewModel()

        vm.setQuietStart("2")
        assertEquals(null, vm.state.value.message)

        vm.setQuietStart("2500")
        assertEquals("Use horários como 22:00.", vm.state.value.message)

        vm.setQuietStart("2300")
        vm.setQuietEnd("2300")
        assertEquals("O silêncio precisa começar e terminar em horários diferentes.", vm.state.value.message)
        assertEquals(LocalTime(8, 0), graph.settings.current().quietEnd)

        vm.setQuietEnd("0700")
        assertEquals("Horário de silêncio salvo.", vm.state.value.message)
        assertEquals(LocalTime(23, 0), graph.settings.current().quietStart)
        assertEquals(LocalTime(7, 0), graph.settings.current().quietEnd)
    }

    @Test
    fun reminderTimes_saveWhenValidAndOrdered() {
        val vm = viewModel()
        val before = graph.reschedules

        vm.setMorning("0830")

        assertEquals(LocalTime(8, 30), graph.settings.current().morningAt)
        assertEquals("0830", vm.state.value.morning)
        assertEquals(before + 1, graph.reschedules)
        assertEquals(null, vm.state.value.reminderMessage)
    }

    @Test
    fun reminderTimes_outOfOrder_showsTheError_andDoesNotSave() {
        val vm = viewModel()
        val before = graph.reschedules

        vm.setMorning("1500")

        assertEquals("Os horários precisam ficar em ordem: manhã, tarde, noite.", vm.state.value.reminderMessage)
        assertEquals(LocalTime(9, 0), graph.settings.current().morningAt)
        assertEquals(before, graph.reschedules)
    }

    @Test
    fun reminderMessage_doesNotTouchTheQuietHoursMessage() {
        val vm = viewModel()

        vm.setQuietEnd("0700")
        vm.setMorning("1500")

        assertEquals("Horário de silêncio salvo.", vm.state.value.message)
        assertEquals("Os horários precisam ficar em ordem: manhã, tarde, noite.", vm.state.value.reminderMessage)
    }

    @Test
    fun quietHours_rescheduleWhenSaved() {
        val vm = viewModel()
        val before = graph.reschedules

        vm.setQuietEnd("0700")

        assertEquals(before + 1, graph.reschedules)
    }

    @Test
    fun reminderInsideQuiet_warns() {
        val vm = viewModel()

        // The default silence is 22:00–08:00, across midnight.
        vm.setMorning("0730")
        assertEquals("Manhã cai no silêncio: chega às 8:00.", vm.state.value.reminderMessage)
        assertEquals(LocalTime(7, 30), graph.settings.current().morningAt)

        vm.setEvening("2230")
        assertEquals(
            "Manhã cai no silêncio: chega às 8:00. Noite cai no silêncio e não vai tocar.",
            vm.state.value.reminderMessage,
        )

        vm.setMorning("0900")
        vm.setEvening("1900")
        assertEquals(null, vm.state.value.reminderMessage)
    }

    @Test
    fun reminderInsideDaytimeQuiet_movesToItsEnd() {
        val vm = viewModel()
        vm.setQuietStart("1300")
        vm.setQuietEnd("1500")

        vm.setAfternoon("1400")

        assertEquals("Tarde cai no silêncio: chega às 15:00.", vm.state.value.reminderMessage)
    }
}

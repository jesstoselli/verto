package com.verto.ui.settings

import com.verto.ui.ViewModelTest
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsViewModelTest : ViewModelTest() {

    private fun viewModel() = SettingsViewModel(graph.settings)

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
}

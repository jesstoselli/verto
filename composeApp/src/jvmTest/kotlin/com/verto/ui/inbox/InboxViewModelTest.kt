package com.verto.ui.inbox

import com.verto.data.ZoneProvider
import com.verto.domain.model.InboxSource
import com.verto.ui.TestZone
import com.verto.ui.ViewModelTest
import com.verto.ui.uiAt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals

class InboxViewModelTest : ViewModelTest() {

    private fun viewModel() = InboxViewModel(graph.inbox, graph.ticker, ZoneProvider { TestZone }, graph.settings)

    @Test
    fun capture_showsTheItemAndClearsTheField() = runTest {
        val vm = viewModel()

        vm.onDraftChange("comprar pão")
        vm.capture()

        val state = vm.state.first { it.raw.isNotEmpty() }
        assertEquals("comprar pão", state.raw.single().text)
        assertEquals("", state.draft)
    }

    @Test
    fun today_isTheLogicalDay_forTheTaskSheet() = runTest {
        // Before the day starts it still counts as yesterday.
        graph.settings.update { it.copy(dayStartsAt = LocalTime(4, 0)) }
        graph.advanceTo(uiAt(16, 2))
        val vm = viewModel()

        assertEquals(LocalDate(2026, 10, 15), vm.state.first { it.today != null }.today)

        graph.advanceTo(uiAt(16, 5))
        assertEquals(LocalDate(2026, 10, 16), vm.state.first { it.today == LocalDate(2026, 10, 16) }.today)
    }

    @Test
    fun opening_incubatesStaleItemsSilently() = runTest {
        graph.clock.now = uiAt(10, 10)
        graph.inbox.capture("ideia antiga", InboxSource.App)
        graph.clock.now = uiAt(15, 10)

        val state = viewModel().state.first { it.incubated.isNotEmpty() }

        assertEquals("ideia antiga", state.incubated.single().text)
        assertEquals(emptyList(), state.raw)
    }
}

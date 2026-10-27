package com.verto.ui.summary

import com.verto.data.repository.TaskDraft
import com.verto.domain.model.CategoryColor
import com.verto.ui.ViewModelTest
import com.verto.ui.uiAt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WeekSummaryViewModelTest : ViewModelTest() {

    private fun viewModel() = track(WeekSummaryViewModel(graph.weekSummary, graph.categories, graph.ticker))

    private fun oct(day: Int) = LocalDate(2026, 10, day)

    @Test
    fun card_appearsOnSundayEvening_andDismissingHidesIt() = runTest {
        graph.advanceTo(uiAt(18, 17))
        val vm = viewModel()
        backgroundScope.launch { vm.state.collect { } }
        assertNull(vm.state.value.cardWeek)

        graph.advanceTo(uiAt(18, 18, 30))
        assertEquals(oct(12), vm.state.first { it.cardWeek != null }.cardWeek)

        vm.dismiss()

        vm.state.first { it.cardWeek == null }
    }

    @Test
    fun open_loadsTheWeek_withCategoryNamesAndColours() = runTest {
        val work = graph.categories.save(null, "Trabalho", CategoryColor.Orchid)
        val id = graph.tasks.save(TaskDraft(null, "Relatório", dueDate = oct(13), categoryId = work))
        graph.clock.now = uiAt(13, 15)
        graph.tasks.setDone(id, true)
        val vm = viewModel()

        vm.open(oct(12))

        val shown = vm.state.first { it.summary != null }
        assertEquals(1, shown.summary!!.tasksDone)
        assertEquals(listOf(CategoryLine("Trabalho", CategoryColor.Orchid, 1)), shown.categoryLines)

        vm.close()
        assertNull(vm.state.first { it.summary == null }.open)
    }
}

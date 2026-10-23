package com.verto.ui.tasks

import androidx.lifecycle.SavedStateHandle
import com.verto.data.ZoneProvider
import com.verto.data.repository.StepDraft
import com.verto.data.repository.TaskDraft
import com.verto.domain.model.StepEnergy
import com.verto.ui.TestZone
import com.verto.ui.ViewModelTest
import com.verto.ui.uiAt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TasksViewModelTest : ViewModelTest() {

    private fun viewModel(saved: SavedStateHandle = SavedStateHandle()) =
        TasksViewModel(graph.tasks, graph.ticker, ZoneProvider { TestZone }, graph.settings, saved)

    private fun oct(day: Int) = LocalDate(2026, 10, day)

    @Test
    fun opensWithThisWeek_andTodayIndex() = runTest {
        val state = viewModel().state.first { it.list != null }
        val list = state.list!!

        assertEquals((15..21).map(::oct), list.days.map { it.date })
        assertEquals(0, list.todayIndex)
        assertEquals(TasksTab.Days, state.tab)
    }

    @Test
    fun overdueCount_countsPendingInThePast() = runTest {
        graph.tasks.save(TaskDraft(null, "Pagar boleto", dueDate = oct(13)))
        graph.tasks.save(TaskDraft(null, "Ligar pro banco", dueDate = oct(14)))
        val done = graph.tasks.save(TaskDraft(null, "Lavar louça", dueDate = oct(14)))
        graph.tasks.setDone(done, true)
        graph.tasks.save(TaskDraft(null, "Comprar ração", dueDate = oct(15)))

        val list = viewModel().state.first { it.list?.overdueCount == 2 }.list!!

        assertEquals(listOf(oct(13), oct(14)), list.days.filter { it.overdue }.map { it.date })
        assertEquals(2, list.todayIndex)
    }

    @Test
    fun dayTurn_movesTodayAndCountsLeftovers() = runTest {
        val done = graph.tasks.save(TaskDraft(null, "Lavar louça", dueDate = oct(15)))
        graph.tasks.setDone(done, true)
        val pending = graph.tasks.save(TaskDraft(null, "Pagar boleto", dueDate = oct(15)))
        val vm = viewModel()
        vm.state.first { state -> state.list?.days?.first()?.items?.size == 2 }

        graph.advanceTo(uiAt(16, 4, 30))

        val list = vm.state.first { it.list?.todayIndex == 1 }.list!!
        val yesterday = list.days.first()
        assertEquals(oct(15), yesterday.date)
        assertTrue(yesterday.overdue)
        assertEquals(listOf(pending), yesterday.items.map { it.task.id })
        assertEquals(1, list.overdueCount)
        assertEquals(oct(16), list.days[list.todayIndex].date)
    }

    @Test
    fun reorder_changesTheOrderInTheSection() = runTest {
        val a = graph.tasks.save(TaskDraft(null, "A", dueDate = oct(15)))
        val b = graph.tasks.save(TaskDraft(null, "B", dueDate = oct(15)))
        val c = graph.tasks.save(TaskDraft(null, "C", dueDate = oct(15)))
        val vm = viewModel()
        vm.state.first { it.list?.days?.first()?.items?.size == 3 }

        vm.reorder(listOf(c, a, b))

        vm.state.first { state -> state.list?.days?.first()?.items?.map { it.task.id } == listOf(c, a, b) }
    }

    @Test
    fun complete_fillsProgress() = runTest {
        val id = graph.tasks.save(
            TaskDraft(
                null,
                "Mudar de casa",
                dueDate = oct(15),
                steps = (1..4).map { StepDraft(null, "Passo $it", StepEnergy.Low) },
            ),
        )
        val vm = viewModel()
        vm.state.first { it.list?.days?.first()?.items?.firstOrNull()?.steps?.size == 4 }

        vm.complete(id, true)

        // Tasks and steps arrive on separate flows, so wait for both halves of the write.
        val item = vm.state.first { state ->
            state.list?.days?.first()?.items?.firstOrNull()?.let { it.task.doneAt != null && it.stepsLeft == 0 } == true
        }.list!!.days.first().items.first()
        assertEquals(1f, item.progress)
        assertTrue(item.steps.all { it.doneAt != null })
    }

    @Test
    fun selectedTab_survivesTheProcessDying() = runTest {
        val saved = SavedStateHandle()
        viewModel(saved).selectTab(TasksTab.Someday)

        assertEquals(TasksTab.Someday, viewModel(saved).state.first { it.list != null }.tab)
    }

    @Test
    fun toggleExpanded_opensAndClosesOneTask() = runTest {
        val vm = viewModel()
        vm.state.first { it.list != null }

        vm.toggleExpanded("t1")
        assertEquals(setOf("t1"), vm.state.first { it.expanded.isNotEmpty() }.expanded)

        vm.toggleExpanded("t1")
        vm.state.first { it.expanded.isEmpty() }
    }
}

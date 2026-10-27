package com.verto.ui.tasks

import androidx.lifecycle.SavedStateHandle
import com.verto.data.ZoneProvider
import com.verto.data.repository.StepDraft
import com.verto.data.repository.TaskDraft
import com.verto.domain.model.CategoryColor
import com.verto.ui.TestZone
import com.verto.ui.ViewModelTest
import com.verto.ui.uiAt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TasksViewModelTest : ViewModelTest() {

    private fun viewModel(saved: SavedStateHandle = SavedStateHandle()) =
        track(TasksViewModel(graph.tasks, graph.categories, graph.scheduler, graph.upkeep, graph.ticker, ZoneProvider { TestZone }, graph.settings, saved))

    private fun oct(day: Int) = LocalDate(2026, 10, day)

    @Test
    fun complete_reschedules() = runTest {
        val id = graph.tasks.save(TaskDraft(null, "Comprar ração", dueDate = oct(15)))
        val vm = viewModel()
        vm.state.first { it.list != null }

        vm.complete(id, true)

        graph.rescheduleCount.first { it == 1 }
        assertTrue(graph.tasks.draftFor(id)!!.done)
    }

    @Test
    fun onResume_reschedules() = runTest {
        val vm = viewModel()
        vm.state.first { it.list != null }

        vm.onResume()

        graph.rescheduleCount.first { it == 1 }
    }

    @Test
    fun dayTurn_runsUpkeep() = runTest {
        graph.advanceTo(uiAt(22, 10))
        graph.series.createSeries(
            TaskDraft(null, "Academia"),
            setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY),
            start = oct(22),
            today = oct(22),
        )
        val vm = viewModel()
        backgroundScope.launch { vm.state.collect { } }
        vm.state.first { it.list != null }
        assertEquals(0, graph.reschedules)

        graph.advanceTo(uiAt(23, 4, 30))

        // The upkeep's last step is the reschedule, so once it is counted generation has finished.
        graph.rescheduleCount.first { it >= 1 }
        val dates = graph.tasks.observeTasks().first().map { it.dueDate }
        assertTrue(oct(29) in dates)
    }

    // Generation lives in DailyUpkeep now, so a list nobody opens can't leave series reminders silent.
    @Test
    fun showingTheList_doesNotGenerate() = runTest {
        val vm = viewModel()
        backgroundScope.launch { vm.state.collect { } }
        vm.state.first { it.list != null }
        graph.ticker.now.value = uiAt(15, 11)
        settle()

        assertEquals(0, graph.generationRuns)
        assertEquals(0, graph.reschedules)
    }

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
        // The finished one stays for the week; only the pending one counts as left behind.
        assertEquals(listOf(done, pending), yesterday.items.map { it.task.id })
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
                steps = (1..4).map { StepDraft(null, "Passo $it") },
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

    @Test
    fun dayTurn_showsTheNewDay_andHidesTheMissedOne() = runTest {
        graph.advanceTo(uiAt(22, 10))
        graph.series.createSeries(
            TaskDraft(null, "Academia"),
            setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY),
            start = oct(22),
            today = oct(22),
        )
        val vm = viewModel()
        vm.state.first { state -> state.list?.days?.any { it.date == oct(22) && it.items.size == 1 } == true }

        graph.advanceTo(uiAt(23, 4, 30))
        graph.series.ensureOccurrences(oct(23))

        val list = vm.state.first { state ->
            state.list?.days?.any { day -> day.items.any { it.task.dueDate == oct(29) } } == true
        }.list!!
        assertTrue(list.days.none { it.date == oct(22) })
        assertEquals(0, list.overdueCount)
        val next = list.days.flatMap { it.items }.single { it.task.dueDate == oct(27) }
        assertEquals(oct(22), next.missed)
    }

    // Two empty write transactions: whatever generation was already writing has finished.
    private suspend fun settle() = repeat(2) { graph.store.write { } }

    @Test
    fun deletedDayInBetween_leavesNoTrace_andStoppedSeriesLosesTheIcon() = runTest {
        graph.advanceTo(uiAt(19, 10))
        val seriesId = graph.series.createSeries(
            TaskDraft(null, "Academia"),
            setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.THURSDAY),
            start = oct(19),
            today = oct(19),
        )
        val tuesday = graph.tasks.observeTasks().first().single { it.seriesId == seriesId && it.dueDate == oct(20) }.id
        graph.series.deleteOccurrence(tuesday)
        graph.advanceTo(uiAt(21, 10))
        val vm = viewModel()

        val thursday = vm.state.first { state ->
            state.list?.days?.any { day -> day.date == oct(21) } == true &&
                state.list?.days?.flatMap { it.items }?.any { it.task.dueDate == oct(22) } == true
        }.list!!.days.flatMap { it.items }.single { it.task.dueDate == oct(22) }
        assertEquals(null, thursday.missed)
        assertTrue(thursday.repeating)

        graph.series.stopSeries(seriesId, oct(23))

        vm.state.first { state -> state.list?.days?.flatMap { it.items }?.single { it.task.dueDate == oct(22) }?.repeating == false }
    }

    @Test
    fun categoryColours_followTheCategories() = runTest {
        val work = graph.categories.save(null, "Trabalho", CategoryColor.Violet)
        val vm = viewModel()
        assertEquals(CategoryColor.Violet, vm.state.first { work in it.categoryColors }.categoryColors[work])

        graph.categories.delete(work)

        vm.state.first { work !in it.categoryColors }
    }

    @Test
    fun move_toTomorrow_saysSo_andUndoBringsItBack() = runTest {
        val id = graph.tasks.save(TaskDraft(null, "Ligar", dueDate = oct(15)))
        val vm = viewModel()
        vm.state.first { it.list != null }

        vm.move(id, oct(16))

        val notice = vm.state.first { it.notice != null }.notice!!
        assertEquals("Movida pra amanhã", notice.text)
        assertTrue(notice.undoable)
        assertEquals(oct(16), graph.tasks.draftFor(id)!!.dueDate)
        graph.rescheduleCount.first { it >= 1 }

        vm.undo(notice)

        vm.state.first { it.notice == null }
        assertEquals(oct(15), graph.tasks.draftFor(id)!!.dueDate)
    }

    @Test
    fun move_names_theTargetDay() = runTest {
        val id = graph.tasks.save(TaskDraft(null, "Ligar", dueDate = oct(15)))
        val vm = viewModel()
        vm.state.first { it.list != null }

        vm.move(id, null)
        assertEquals("Movida pra Sem pressa", vm.state.first { it.notice != null }.notice!!.text)

        vm.move(id, oct(17))
        assertEquals("Movida pra sábado", vm.state.first { it.notice?.text != "Movida pra Sem pressa" }.notice!!.text)

        vm.move(id, oct(30))
        assertEquals("Movida pra 30/10", vm.state.first { it.notice?.text == "Movida pra 30/10" }.notice!!.text)
    }

    @Test
    fun move_seriesOccurrence_explainsInstead() = runTest {
        graph.series.createSeries(TaskDraft(null, "Academia"), setOf(DayOfWeek.FRIDAY), start = oct(15), today = oct(15))
        val vm = viewModel()
        val occurrence = vm.state.first { it.list?.days?.any { d -> d.items.isNotEmpty() } == true }
            .list!!.days.flatMap { it.items }.single()

        vm.move(occurrence.task.id, oct(18))

        val notice = vm.state.first { it.notice != null }.notice!!
        assertEquals("Tarefa repetida: muda os dias editando.", notice.text)
        assertEquals(false, notice.undoable)
        assertEquals(oct(16), graph.tasks.draftFor(occurrence.task.id)!!.dueDate)
    }

    @Test
    fun bringOverdueToToday_movesEveryPendingPastTask() = runTest {
        val a = graph.tasks.save(TaskDraft(null, "A", dueDate = oct(12)))
        val b = graph.tasks.save(TaskDraft(null, "B", dueDate = oct(14)))
        val done = graph.tasks.save(TaskDraft(null, "Feita", dueDate = oct(14)))
        graph.tasks.setDone(done, true)
        val vm = viewModel()
        vm.state.first { it.list?.overdueCount == 2 }

        vm.bringOverdueToToday()

        assertEquals("2 tarefas trazidas pra hoje", vm.state.first { it.notice != null }.notice!!.text)
        assertEquals(listOf(oct(15), oct(15)), listOf(a, b).map { graph.tasks.draftFor(it)!!.dueDate })
        assertEquals(oct(14), graph.tasks.draftFor(done)!!.dueDate)
    }

    @Test
    fun move_toTheDayItIsAlreadyOn_saysSo() = runTest {
        val id = graph.tasks.save(TaskDraft(null, "Ligar", dueDate = oct(16)))
        val vm = viewModel()
        vm.state.first { it.list != null }

        vm.move(id, oct(16))

        val notice = vm.state.first { it.notice != null }.notice!!
        assertEquals("Já tá em amanhã.", notice.text)
        assertEquals(false, notice.undoable)
    }
}

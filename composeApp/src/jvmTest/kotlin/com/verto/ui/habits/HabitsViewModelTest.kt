package com.verto.ui.habits

import com.verto.data.ZoneProvider
import com.verto.domain.model.CategoryColor
import com.verto.ui.TestZone
import com.verto.ui.ViewModelTest
import com.verto.ui.uiAt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HabitsViewModelTest : ViewModelTest() {

    private fun viewModel() = track(HabitsViewModel(graph.habits, graph.ticker, ZoneProvider { TestZone }, graph.settings))

    private fun oct(day: Int) = LocalDate(2026, 10, day)

    @Test
    fun fizHoje_marksTheLogicalToday_andCountsTheMonth() = runTest {
        // 02:00 on the 16th is still the 15th's logical day.
        graph.advanceTo(uiAt(16, 2))
        val yoga = graph.habits.save(null, "Yoga", CategoryColor.Orchid)
        val vm = viewModel()
        vm.state.first { it.cards.isNotEmpty() }

        vm.toggleToday(yoga)

        val card = vm.state.first { it.cards.single().days.isNotEmpty() }.cards.single()
        assertEquals(setOf(oct(15)), card.days)
        assertTrue(card.doneToday)
        assertEquals("1 dia em outubro", countLine(card.daysIn(vm.state.value.month), vm.state.value.month))
    }

    @Test
    fun futureDays_cannotBeMarked_pastOnesCan() = runTest {
        val yoga = graph.habits.save(null, "Yoga", CategoryColor.Orchid)
        val vm = viewModel()
        vm.state.first { it.cards.isNotEmpty() }

        vm.toggle(yoga, oct(20))
        vm.toggle(yoga, oct(3))

        assertEquals(setOf(oct(3)), vm.state.first { it.cards.single().days.isNotEmpty() }.cards.single().days)
    }

    @Test
    fun months_goBack_butNotPastThisOne() = runTest {
        val vm = viewModel()
        vm.state.first { it.today != null }
        assertEquals(oct(1), vm.state.value.month)

        vm.nextMonth()
        assertEquals(oct(1), vm.state.value.month)

        vm.previousMonth()
        assertEquals(LocalDate(2026, 9, 1), vm.state.first { it.month != oct(1) }.month)
        assertTrue(vm.state.value.canGoForward)
    }

    @Test
    fun editor_createsRenamesAndDeletes() = runTest {
        val vm = viewModel()

        vm.startNew()
        vm.save()
        assertTrue(vm.state.first { it.editor != null }.editor!!.nameMissing)
        vm.setName("Yoga")
        vm.setColor(CategoryColor.Blue)
        vm.save()
        val created = vm.state.first { it.cards.isNotEmpty() }.cards.single().habit
        assertEquals("Yoga", created.name)
        assertEquals(CategoryColor.Blue, created.color)

        vm.edit(created)
        vm.askDelete()
        vm.confirmDelete()

        assertTrue(vm.state.first { it.cards.isEmpty() && it.editor == null }.cards.isEmpty())
        assertNull(vm.state.value.editor)
    }
}

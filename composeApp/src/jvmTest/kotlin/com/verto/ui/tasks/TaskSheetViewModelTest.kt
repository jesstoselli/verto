package com.verto.ui.tasks

import com.verto.data.repository.StepDraft
import com.verto.data.repository.TaskDraft
import com.verto.domain.model.InboxSource
import com.verto.domain.model.InboxState
import com.verto.domain.model.StepEnergy
import com.verto.ui.ViewModelTest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TaskSheetViewModelTest : ViewModelTest() {

    private val day = LocalDate(2026, 10, 16)

    private fun viewModel(args: TaskSheetArgs) = TaskSheetViewModel(args, graph.tasks, graph.inbox)

    @Test
    fun newTask_savesTitleDateUrgentAndSteps() = runTest {
        val vm = viewModel(TaskSheetArgs(initialDate = day))
        vm.setTitle("Lavar roupa")
        vm.toggleUrgent()
        vm.addStepAfter(-1)
        vm.addStepAfter(0)
        vm.addStepAfter(1)
        vm.setStep(0, "separar as brancas")
        vm.setStep(1, "")
        vm.setStep(2, "estender")

        vm.save()

        vm.state.first { it.saved }
        val saved = graph.tasks.draftFor(graph.tasks.observeTasks().first().single().id)!!
        assertEquals("Lavar roupa", saved.title)
        assertEquals(day, saved.dueDate)
        assertTrue(saved.urgent)
        assertEquals(listOf("separar as brancas", "estender"), saved.steps.map { it.title })
    }

    @Test
    fun edit_loadsTheTask_andMarksDirtyOnChange() = runTest {
        val id = graph.tasks.save(
            TaskDraft(null, "Ligar pro dentista", notes = "de manhã", dueDate = day, urgent = true,
                steps = listOf(StepDraft(null, "achar número", StepEnergy.Low))),
        )
        val vm = viewModel(TaskSheetArgs(taskId = id, initialDate = null))

        val loaded = vm.state.first { it.isEdit && it.title.isNotEmpty() }
        assertEquals("de manhã", loaded.notes)
        assertEquals(day, loaded.date)
        assertTrue(loaded.urgent)
        assertEquals(listOf("achar número"), loaded.steps)
        assertFalse(loaded.dirty)

        vm.setTitle("Ligar pra dentista")

        assertTrue(vm.state.value.dirty)
    }

    @Test
    fun edit_keepsStepIdsAndEnergy_throughReorder() = runTest {
        val id = graph.tasks.save(
            TaskDraft(null, "Mudança", steps = listOf(StepDraft(null, "a", StepEnergy.Hyperfocus), StepDraft(null, "b", StepEnergy.Low))),
        )
        val before = graph.tasks.draftFor(id)!!.steps
        val vm = viewModel(TaskSheetArgs(taskId = id, initialDate = null))
        vm.state.first { it.steps.size == 2 }

        vm.moveStep(0, 1)
        vm.save()

        vm.state.first { it.saved }
        val after = graph.tasks.draftFor(id)!!.steps
        assertEquals(listOf("b", "a"), after.map { it.title })
        assertEquals(before.reversed().map { it.id }, after.map { it.id })
        assertEquals(listOf(StepEnergy.Low, StepEnergy.Hyperfocus), after.map { it.energy })
    }

    @Test
    fun blankTitle_doesNotSave() = runTest {
        val vm = viewModel(TaskSheetArgs(initialDate = day))
        vm.setTitle("   ")

        vm.save()

        assertTrue(vm.state.value.titleMissing)
        assertFalse(vm.state.value.saved)
        assertEquals(emptyList(), graph.tasks.observeTasks().first())
    }

    @Test
    fun fromInbox_marksTheItemProcessed() = runTest {
        val inboxId = graph.inbox.capture("fazer IR", InboxSource.App)!!
        val vm = viewModel(TaskSheetArgs(initialTitle = "fazer IR", initialDate = day, fromInboxId = inboxId))

        vm.save()

        vm.state.first { it.saved }
        assertEquals(InboxState.Processed, graph.inbox.get(inboxId)!!.state)
    }

    @Test
    fun delete_removesTaskAndSteps() = runTest {
        val id = graph.tasks.save(TaskDraft(null, "Apagar", steps = listOf(StepDraft(null, "x"))))
        val vm = viewModel(TaskSheetArgs(taskId = id, initialDate = null))
        vm.state.first { it.title.isNotEmpty() }

        vm.delete()

        vm.state.first { it.deleted }
        assertEquals(null, graph.tasks.draftFor(id))
        assertEquals(emptyList(), graph.tasks.observeAllSteps().first())
    }
}

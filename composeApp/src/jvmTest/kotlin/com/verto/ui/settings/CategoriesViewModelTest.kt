package com.verto.ui.settings

import com.verto.domain.model.CategoryColor
import com.verto.ui.ViewModelTest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CategoriesViewModelTest : ViewModelTest() {

    private fun viewModel() = track(CategoriesViewModel(graph.categories))

    @Test
    fun newCategory_savesNameAndColour_andClosesTheEditor() = runTest {
        val vm = viewModel()
        vm.startNew()
        vm.setName("Trabalho")
        vm.setColor(CategoryColor.Violet)

        vm.save()

        val state = vm.state.first { it.categories.isNotEmpty() }
        assertEquals("Trabalho", state.categories.single().name)
        assertEquals(CategoryColor.Violet, state.categories.single().color)
        assertNull(state.editor)
    }

    @Test
    fun blankName_staysOpen_andSaysWhy() = runTest {
        val vm = viewModel()
        vm.startNew()

        vm.save()

        val editor = vm.state.first { it.editor != null }.editor!!
        assertTrue(editor.nameMissing)
        assertTrue(graph.categories.observeCategories().first().isEmpty())
    }

    @Test
    fun editing_renamesAndRecolours() = runTest {
        val id = graph.categories.save(null, "Casa", CategoryColor.Lagoon)
        val vm = viewModel()
        val category = vm.state.first { it.categories.isNotEmpty() }.categories.single()

        vm.edit(category)
        assertEquals("Casa", vm.state.first { it.editor != null }.editor!!.name)
        vm.setName("Casa e família")
        vm.setColor(CategoryColor.Blush)
        vm.save()

        val saved = vm.state.first { it.categories.singleOrNull()?.name == "Casa e família" }.categories.single()
        assertEquals(id, saved.id)
        assertEquals(CategoryColor.Blush, saved.color)
    }

    @Test
    fun delete_asksFirst_thenRemoves() = runTest {
        graph.categories.save(null, "Casa", CategoryColor.Lagoon)
        val vm = viewModel()
        vm.edit(vm.state.first { it.categories.isNotEmpty() }.categories.single())

        vm.askDelete()
        assertTrue(vm.state.first { it.editor?.confirmingDelete == true }.editor!!.confirmingDelete)
        vm.confirmDelete()

        val state = vm.state.first { it.categories.isEmpty() }
        assertNull(state.editor)
    }

    @Test
    fun name_isCappedAt30Characters() = runTest {
        val vm = viewModel()
        vm.startNew()

        vm.setName("a".repeat(40))

        assertEquals(30, vm.state.first { it.editor != null }.editor!!.name.length)
    }

    @Test
    fun deleteConfirmation_namesTheSavedCategory_notTheHalfTypedRename() = runTest {
        graph.categories.save(null, "Casa", CategoryColor.Lagoon)
        val vm = viewModel()
        vm.edit(vm.state.first { it.categories.isNotEmpty() }.categories.single())
        vm.setName("Cas")

        vm.askDelete()

        assertEquals("Casa", vm.state.first { it.editor?.confirmingDelete == true }.editor!!.originalName)
    }
}

package com.verto.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.verto.data.repository.CategoryRepository
import com.verto.domain.model.Category
import com.verto.domain.model.CategoryColor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The open editor: [id] is null for a new category; [originalName] is the saved name, for the delete prompt. */
data class CategoryEditor(
    val id: String?,
    val name: String,
    val color: CategoryColor,
    val originalName: String = name,
    val nameMissing: Boolean = false,
    val confirmingDelete: Boolean = false,
)

data class CategoriesUiState(
    val categories: List<Category> = emptyList(),
    val editor: CategoryEditor? = null,
)

class CategoriesViewModel(private val categories: CategoryRepository) : ViewModel() {

    private val editor = MutableStateFlow<CategoryEditor?>(null)

    val state: StateFlow<CategoriesUiState> = combine(categories.observeCategories(), editor) { list, open ->
        CategoriesUiState(list, open)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CategoriesUiState())

    fun startNew() {
        editor.value = CategoryEditor(id = null, name = "", color = CategoryColor.Lagoon)
    }

    fun edit(category: Category) {
        editor.value = CategoryEditor(category.id, category.name, category.color)
    }

    fun setName(text: String) = editor.update { it?.copy(name = text.take(MAX_NAME_LENGTH), nameMissing = false) }

    fun setColor(color: CategoryColor) = editor.update { it?.copy(color = color) }

    fun cancel() {
        editor.value = null
    }

    fun save() {
        val open = editor.value ?: return
        if (open.name.isBlank()) {
            editor.value = open.copy(nameMissing = true)
            return
        }
        editor.value = null
        viewModelScope.launch { categories.save(open.id, open.name, open.color) }
    }

    fun askDelete() = editor.update { it?.copy(confirmingDelete = true) }

    fun cancelDelete() = editor.update { it?.copy(confirmingDelete = false) }

    fun confirmDelete() {
        val id = editor.value?.id ?: return
        editor.value = null
        viewModelScope.launch { categories.delete(id) }
    }

    private companion object {
        // Long enough for "Trabalho", short enough to stay one pill in the sheet.
        const val MAX_NAME_LENGTH = 30
    }
}

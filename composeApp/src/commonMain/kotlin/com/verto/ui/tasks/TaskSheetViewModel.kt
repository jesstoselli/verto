package com.verto.ui.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.verto.data.repository.InboxRepository
import com.verto.data.repository.StepDraft
import com.verto.data.repository.TaskDraft
import com.verto.data.repository.TaskRepository
import com.verto.domain.model.InboxState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

data class TaskSheetArgs(
    val taskId: String? = null,
    val initialTitle: String = "",
    val initialDate: LocalDate?,
    val fromInboxId: String? = null,
)

data class TaskSheetState(
    val title: String,
    val notes: String,
    val date: LocalDate?,
    val urgent: Boolean,
    val steps: List<String>,
    val isEdit: Boolean,
    val dirty: Boolean,
    val saved: Boolean = false,
    val deleted: Boolean = false,
    val titleMissing: Boolean = false,
    val saveError: String? = null,
)

class TaskSheetViewModel(
    private val args: TaskSheetArgs,
    private val tasks: TaskRepository,
    private val inbox: InboxRepository,
) : ViewModel() {

    // Kept beside the visible titles so a stored step keeps its id through edits and reordering.
    private data class StepMeta(val id: String?)

    private val meta = mutableListOf<StepMeta>()
    private var saving = false

    private val _state = MutableStateFlow(
        TaskSheetState(
            title = args.initialTitle,
            notes = "",
            date = args.initialDate,
            urgent = false,
            steps = emptyList(),
            isEdit = args.taskId != null,
            dirty = false,
        ),
    )
    val state: StateFlow<TaskSheetState> = _state.asStateFlow()

    init {
        val id = args.taskId
        if (id != null) {
            viewModelScope.launch {
                val draft = tasks.draftFor(id)
                if (draft == null) {
                    _state.update { it.copy(deleted = true) }
                } else {
                    meta.clear()
                    meta += draft.steps.map { StepMeta(it.id) }
                    _state.update {
                        it.copy(
                            title = draft.title,
                            notes = draft.notes.orEmpty(),
                            date = draft.dueDate,
                            urgent = draft.urgent,
                            steps = draft.steps.map { step -> step.title },
                            dirty = false,
                        )
                    }
                }
            }
        }
    }

    private fun change(edit: (TaskSheetState) -> TaskSheetState) = _state.update { edit(it).copy(dirty = true) }

    fun setTitle(text: String) = change { it.copy(title = text, titleMissing = false) }

    fun setNotes(text: String) = change { it.copy(notes = text) }

    fun setDate(date: LocalDate?) = change { it.copy(date = date) }

    fun toggleUrgent() = change { it.copy(urgent = !it.urgent) }

    fun setStep(index: Int, text: String) = change { s ->
        if (index !in s.steps.indices) s else s.copy(steps = s.steps.toMutableList().also { it[index] = text })
    }

    /** `-1` inserts at the top, which is how the first step of an empty list is added. */
    fun addStepAfter(index: Int) = change { s ->
        val at = (index + 1).coerceIn(0, s.steps.size)
        meta.add(at, StepMeta(null))
        s.copy(steps = s.steps.toMutableList().also { it.add(at, "") })
    }

    fun removeStep(index: Int) = change { s ->
        if (index !in s.steps.indices) return@change s
        meta.removeAt(index)
        s.copy(steps = s.steps.toMutableList().also { it.removeAt(index) })
    }

    fun moveStep(from: Int, to: Int) = change { s ->
        if (from !in s.steps.indices || to !in s.steps.indices || from == to) return@change s
        meta.add(to, meta.removeAt(from))
        s.copy(steps = s.steps.toMutableList().also { it.add(to, it.removeAt(from)) })
    }

    fun save() {
        val current = _state.value
        if (current.title.isBlank()) {
            _state.update { it.copy(titleMissing = true) }
            return
        }
        if (saving) return
        saving = true
        _state.update { it.copy(saveError = null) }
        viewModelScope.launch {
            try {
                val steps = current.steps.mapIndexed { i, title -> StepDraft(meta[i].id, title) }
                tasks.save(
                    TaskDraft(
                        id = args.taskId,
                        title = current.title,
                        notes = current.notes,
                        dueDate = current.date,
                        urgent = current.urgent,
                        steps = steps,
                    ),
                )
                args.fromInboxId?.let { inbox.setState(it, InboxState.Processed) }
                _state.update { it.copy(saved = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The sheet stays open with the user's text, so nothing typed is lost.
                _state.update { it.copy(saveError = SAVE_FAILED) }
            } finally {
                saving = false
            }
        }
    }

    fun delete() {
        val id = args.taskId ?: return
        viewModelScope.launch {
            tasks.delete(id)
            _state.update { it.copy(deleted = true) }
        }
    }

    private companion object {
        const val SAVE_FAILED = "Não deu pra salvar. Tenta de novo."
    }
}

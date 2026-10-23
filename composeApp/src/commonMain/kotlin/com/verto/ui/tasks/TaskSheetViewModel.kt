package com.verto.ui.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.verto.data.repository.InboxRepository
import com.verto.data.repository.StepDraft
import com.verto.data.repository.TaskDraft
import com.verto.data.repository.TaskRepository
import com.verto.domain.model.InboxState
import com.verto.domain.model.StepEnergy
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
)

class TaskSheetViewModel(
    private val args: TaskSheetArgs,
    private val tasks: TaskRepository,
    private val inbox: InboxRepository,
) : ViewModel() {

    // Kept beside the visible titles so a stored step keeps its id and energy through edits and reordering.
    private data class StepMeta(val id: String?, val energy: StepEnergy)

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
                    meta += draft.steps.map { StepMeta(it.id, it.energy) }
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
        meta.add(at, StepMeta(null, StepEnergy.Low))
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
        viewModelScope.launch {
            val steps = current.steps.mapIndexed { i, title -> StepDraft(meta[i].id, title, meta[i].energy) }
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
        }
    }

    fun delete() {
        val id = args.taskId ?: return
        viewModelScope.launch {
            tasks.delete(id)
            _state.update { it.copy(deleted = true) }
        }
    }
}

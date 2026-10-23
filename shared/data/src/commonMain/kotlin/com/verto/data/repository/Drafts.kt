package com.verto.data.repository

import kotlinx.datetime.LocalDate

data class StepDraft(val id: String?, val title: String)

data class TaskDraft(
    val id: String?,
    val title: String,
    val notes: String? = null,
    val dueDate: LocalDate? = null,
    val urgent: Boolean = false,
    val steps: List<StepDraft> = emptyList(),
    /** Read-only on load; finishing a task goes through [TaskRepository.setDone]. */
    val done: Boolean = false,
)

package com.verto.data.repository

import kotlinx.datetime.LocalTime
import com.verto.domain.model.ReminderPeriod
import com.verto.domain.model.RepeatKind
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate

data class StepDraft(val id: String?, val title: String)

data class TaskDraft(
    val id: String?,
    val title: String,
    val notes: String? = null,
    val dueDate: LocalDate? = null,
    val urgent: Boolean = false,
    val reminders: Set<ReminderPeriod> = emptySet(),
    val reminderTime: LocalTime? = null,
    val categoryId: String? = null,
    val steps: List<StepDraft> = emptyList(),
    /** Read-only on load; finishing a task goes through [TaskRepository.setDone]. */
    val done: Boolean = false,
    /** Read-only on load: the series an occurrence belongs to, and that series' weekdays. */
    val seriesId: String? = null,
    val repeatDays: Set<DayOfWeek> = emptySet(),
    val repeatKind: RepeatKind = RepeatKind.Weekly,
    val repeatEvery: Int = 1,
)

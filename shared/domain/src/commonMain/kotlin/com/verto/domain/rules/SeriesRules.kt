package com.verto.domain.rules

import com.verto.domain.model.Repeat
import com.verto.domain.model.Task
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

object SeriesRules {
    /**
     * A series occurrence whose day has passed. One that was never done is gone for good: it leaves
     * the list, the overdue count and reminders (a missed repeat is never a debt).
     */
    fun isPastOccurrence(task: Task, today: LocalDate): Boolean =
        task.seriesId != null && task.dueDate?.let { it < today } == true

    /** Dates in [today, today + window) on the series' weekdays, on or after start, before end (if any). */
    fun windowDates(repeat: Repeat, today: LocalDate, window: Int = TaskListRules.WEEK_DAYS): List<LocalDate> {
        // A stopped series has nothing left to generate, even if `end` lies beyond the window.
        if (!repeat.active) return emptyList()
        return (0 until window)
            .map { today.plus(it, DateTimeUnit.DAY) }
            .filter { it.dayOfWeek in repeat.days && it >= repeat.start }
    }
}

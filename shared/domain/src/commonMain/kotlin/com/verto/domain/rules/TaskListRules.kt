package com.verto.domain.rules

import com.verto.domain.model.Step
import com.verto.domain.model.Task
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlin.time.Instant

data class TaskItem(val task: Task, val steps: List<Step>, val missed: LocalDate? = null, val repeating: Boolean = false) {
    val stepsLeft: Int get() = steps.count { it.doneAt == null }

    /** 0f..1f: done tasks 1f; with steps, done/total; without steps 0f. */
    val progress: Float
        get() = when {
            task.doneAt != null -> 1f
            steps.isEmpty() -> 0f
            else -> steps.count { it.doneAt != null }.toFloat() / steps.size
        }
}

data class DaySection(val date: LocalDate, val items: List<TaskItem>, val overdue: Boolean)

data class TaskList(
    val days: List<DaySection>,
    val someday: List<TaskItem>,
    val overdueCount: Int,
    val todayIndex: Int,
) {
    /** Finished undated tasks stay visible for a week but are not pending work, so they don't count. */
    val somedayPending: Int get() = someday.count { it.task.doneAt == null }
}

object TaskListRules {
    const val WEEK_DAYS = 7

    /** How many logical days a finished task stays on the list, today included: seeing it done is the reward. */
    const val DONE_DAYS = 7

    fun build(
        tasks: List<Task>,
        steps: List<Step>,
        now: Instant,
        zone: TimeZone,
        dayStartsAt: LocalTime,
        deletedOccurrences: Set<Pair<String, LocalDate>> = emptySet(),
    ): TaskList {
        val today = LogicalDay.of(now, zone, dayStartsAt)

        val doneSince = today.minus(DONE_DAYS - 1, DateTimeUnit.DAY)

        // A finished task stays for a week from the day it was finished on.
        // Series records are templates, and a past occurrence that was never done is gone.
        val visible = tasks.filter { task ->
            val doneAt = task.doneAt
            val due = task.dueDate
            !task.isSeries &&
                !(task.seriesId != null && due != null && due < today && doneAt == null) &&
                (doneAt == null || LogicalDay.of(doneAt, zone, dayStartsAt) >= doneSince)
        }

        val missedBy = missedTrace(tasks, today, deletedOccurrences)
        // A stopped series' leftovers are plain tasks to her, so they lose the repeat icon.
        val activeSeries = tasks.filter { it.repeat?.active == true }.map { it.id }.toSet()

        val stepsByTask = steps.groupBy { it.taskId }

        fun itemsOf(list: List<Task>) = list
            // Records pulled without a position all share Int.MAX_VALUE; title keeps them in the old "Hoje" order.
            .sortedWith(compareBy<Task> { it.position }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }.thenBy { it.id })
            .map { TaskItem(it, stepsByTask[it.id].orEmpty().sortedBy { s -> s.order }, missedBy[it.id], it.seriesId in activeSeries) }

        val dated = visible.filter { it.dueDate != null }.groupBy { it.dueDate!! }

        val week = (0 until WEEK_DAYS).map { today.plus(it, DateTimeUnit.DAY) }.toSet()
        val dates = (week + dated.keys).sorted()

        // A past day is overdue only while something in it is still pending; a day of finished work is not.
        val days = dates.map { date ->
            val dayTasks = dated[date].orEmpty()
            DaySection(date, itemsOf(dayTasks), overdue = date < today && dayTasks.any { it.doneAt == null })
        }

        return TaskList(
            days = days,
            someday = itemsOf(visible.filter { it.dueDate == null }),
            overdueCount = days.filter { it.overdue }.sumOf { day -> day.items.count { it.task.doneAt == null } },
            todayIndex = days.indexOfFirst { it.date == today },
        )
    }

    /**
     * Maps an occurrence id to the date of the unfinished past occurrence right before it, for each series' next one.
     * [deleted] holds (seriesId, date) of tombstoned occurrences: one of those in between leaves no trace.
     */
    private fun missedTrace(tasks: List<Task>, today: LocalDate, deleted: Set<Pair<String, LocalDate>>): Map<String, LocalDate> {
        val trace = mutableMapOf<String, LocalDate>()
        tasks.filter { it.seriesId != null && it.dueDate != null }
            .groupBy { it.seriesId }
            .values
            .forEach { occurrences ->
                val sorted = occurrences.sortedBy { it.dueDate }
                val next = sorted.firstOrNull { it.doneAt == null && it.dueDate!! >= today } ?: return@forEach
                // Immediately before, so finishing the next one moves the question to its own predecessor.
                val previous = sorted.lastOrNull { it.dueDate!! < next.dueDate!! } ?: return@forEach
                // Strictly later: a converted task shares its day with the tombstone that blocks its twin.
                val deletedAfter = deleted.any { (series, date) -> series == next.seriesId && date > previous.dueDate!! && date < next.dueDate!! }
                if (previous.dueDate!! < today && previous.doneAt == null && !deletedAfter) trace[next.id] = previous.dueDate!!
            }
        return trace
    }
}

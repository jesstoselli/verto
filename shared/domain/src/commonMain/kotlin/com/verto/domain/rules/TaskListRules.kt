package com.verto.domain.rules

import com.verto.domain.model.Step
import com.verto.domain.model.Task
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlin.time.Instant

data class TaskItem(val task: Task, val steps: List<Step>) {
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
)

object TaskListRules {
    const val WEEK_DAYS = 7

    fun build(
        tasks: List<Task>,
        steps: List<Step>,
        now: Instant,
        zone: TimeZone,
        dayStartsAt: LocalTime,
    ): TaskList {
        val today = LogicalDay.of(now, zone, dayStartsAt)

        // A finished task lingers only through the logical day it was finished on.
        val visible = tasks.filter { task ->
            val doneAt = task.doneAt
            doneAt == null || LogicalDay.of(doneAt, zone, dayStartsAt) == today
        }

        val stepsByTask = steps.groupBy { it.taskId }

        fun itemsOf(list: List<Task>) = list
            // Records pulled without a position all share Int.MAX_VALUE; title keeps them in the old "Hoje" order.
            .sortedWith(compareBy<Task> { it.position }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }.thenBy { it.id })
            .map { TaskItem(it, stepsByTask[it.id].orEmpty().sortedBy { s -> s.order }) }

        val dated = visible.filter { it.dueDate != null }.groupBy { it.dueDate!! }

        val week = (0 until WEEK_DAYS).map { today.plus(it, DateTimeUnit.DAY) }.toSet()
        val dates = (week + dated.keys.filter { date ->
            // Past days exist only for what is still pending.
            if (date < today) dated.getValue(date).any { it.doneAt == null } else true
        }).sorted()

        val days = dates.map { date ->
            val overdue = date < today
            val dayTasks = dated[date].orEmpty().let { list ->
                if (overdue) list.filter { it.doneAt == null } else list
            }
            DaySection(date, itemsOf(dayTasks), overdue)
        }

        return TaskList(
            days = days,
            someday = itemsOf(visible.filter { it.dueDate == null }),
            overdueCount = days.filter { it.overdue }.sumOf { it.items.size },
            todayIndex = days.indexOfFirst { it.date == today },
        )
    }
}

package com.verto.domain.rules

import com.verto.domain.model.Step
import com.verto.domain.model.Task
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlin.time.Instant

data class RepeatLine(val seriesId: String, val title: String, val done: Int, val due: Int)

/** A look back at one Monday-to-Sunday week: only what got done, never what didn't. */
data class WeekSummary(
    val weekStart: LocalDate,
    val tasksDone: Int,
    val stepsDone: Int,
    /** Category id (null = uncategorised) to tasks done. */
    val byCategory: Map<String?, Int>,
    val busiestDay: LocalDate?,
    val busiestCount: Int,
    val repeats: List<RepeatLine>,
) {
    val weekEnd: LocalDate get() = weekStart.plus(6, DateTimeUnit.DAY)
}

object WeekSummaryRules {

    /** On Sunday the week about to close; any other day, the last full week. */
    fun weekToShow(today: LocalDate): LocalDate {
        val monday = today.minus(today.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)
        return if (today.dayOfWeek == DayOfWeek.SUNDAY) monday else monday.minus(7, DateTimeUnit.DAY)
    }

    fun summarize(tasks: List<Task>, steps: List<Step>, weekStart: LocalDate, zone: TimeZone, dayStartsAt: LocalTime): WeekSummary {
        val week = weekStart..weekStart.plus(6, DateTimeUnit.DAY)
        fun dayOf(instant: Instant) = LogicalDay.of(instant, zone, dayStartsAt)

        val done = tasks.filter { !it.isSeries && it.doneAt?.let { at -> dayOf(at) in week } == true }
        val perDay = done.groupingBy { dayOf(it.doneAt!!) }.eachCount()
        // Ties go to the earlier day, which reads more naturally than an arbitrary pick.
        val busiest = perDay.entries.sortedWith(compareByDescending<Map.Entry<LocalDate, Int>> { it.value }.thenBy { it.key }).firstOrNull()

        val repeats = tasks.filter { it.isSeries }.mapNotNull { series ->
            val occurrences = tasks.filter { it.seriesId == series.id && it.dueDate?.let { d -> d in week } == true }
            if (occurrences.isEmpty()) null else RepeatLine(series.id, series.title, occurrences.count { it.doneAt != null }, occurrences.size)
        }.sortedBy { it.title.lowercase() }

        return WeekSummary(
            weekStart = weekStart,
            tasksDone = done.size,
            stepsDone = steps.count { it.doneAt?.let { at -> dayOf(at) in week } == true },
            byCategory = done.groupingBy { it.categoryId }.eachCount(),
            busiestDay = busiest?.key,
            busiestCount = busiest?.value ?: 0,
            repeats = repeats,
        )
    }
}

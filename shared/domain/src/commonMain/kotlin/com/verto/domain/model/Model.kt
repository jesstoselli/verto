package com.verto.domain.model

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlin.time.Instant

enum class InboxSource { Widget, Tile, Share, App }

enum class InboxState { Raw, Processed, Incubated, Discarded }

data class InboxItem(
    val id: String,
    val text: String,
    val createdAt: Instant,
    val source: InboxSource,
    val state: InboxState,
    /** When it last became raw: a restored item starts its incubation clock over. */
    val rawSince: Instant = createdAt,
)

data class Task(
    val id: String,
    val title: String,
    val notes: String?,
    val dueDate: LocalDate?,
    val doneAt: Instant?,
    val urgent: Boolean = false,
    val position: Int = 0,
    /** Set on a generated occurrence: the id of the series record it came from. */
    val seriesId: String? = null,
    /** Set on the series record itself, which is a template and never shows up as a task. */
    val repeat: Repeat? = null,
    val reminders: Set<ReminderPeriod> = emptySet(),
    /** Null, or an id whose category was deleted, both show as uncategorised. */
    val categoryId: String? = null,
    /** A chosen time of day; its reminder fires half an hour before it. */
    val reminderTime: LocalTime? = null,
) {
    val isSeries: Boolean get() = repeat != null
}

enum class ReminderPeriod(val wire: String) {
    Morning("morning"),
    Afternoon("afternoon"),
    Evening("evening"),

    /** The task's own [Task.reminderTime]: never stored in [Task.reminders], only a slot's kind. */
    Timed("timed"),
    ;

    companion object {
        /** The three set in Ajustes and offered as pills. */
        val dayParts: List<ReminderPeriod> = listOf(Morning, Afternoon, Evening)
    }
}

enum class RepeatKind(val wire: String) {
    Weekly("weekly"),
    Biweekly("biweekly"),
    Weekdays("weekdays"),
    Monthly("monthly"),
    EveryNDays("everyNDays"),
    ;

    companion object {
        // Absent or unknown (a newer client's kind) reads as weekly, which is what every older series is.
        fun fromWire(wire: String?): RepeatKind = entries.firstOrNull { it.wire == wire } ?: Weekly
    }
}

/**
 * [days] are the weekdays for the weekly kinds. Monthly and every-N-days series go by [start] alone and
 * keep its weekday in [days] only as the "still repeating" mark that stopping clears.
 */
data class Repeat(
    val days: Set<DayOfWeek>,
    val start: LocalDate,
    val end: LocalDate? = null,
    val kind: RepeatKind = RepeatKind.Weekly,
    /** The N of "a cada N dias"; 1 for every other kind. */
    val every: Int = 1,
) {
    val active: Boolean get() = days.isNotEmpty() && end == null

    /** Whether the series lands on [date], ignoring whether it is still active. */
    fun matches(date: LocalDate): Boolean {
        if (date < start) return false
        return when (kind) {
            RepeatKind.Weekly, RepeatKind.Weekdays -> date.dayOfWeek in days
            RepeatKind.Biweekly -> date.dayOfWeek in days && (mondayOf(start).daysUntil(mondayOf(date)) / 7) % 2 == 0
            RepeatKind.Monthly -> date.day == minOf(start.day, lengthOfMonth(date))
            RepeatKind.EveryNDays -> start.daysUntil(date) % every.coerceAtLeast(1) == 0
        }
    }

    companion object {
        val WORK_WEEK: Set<DayOfWeek> = setOf(
            DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY,
        )

        private fun mondayOf(date: LocalDate): LocalDate = date.minus(date.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)

        private fun lengthOfMonth(date: LocalDate): Int {
            val first = LocalDate(date.year, date.month, 1)
            return first.daysUntil(first.plus(1, DateTimeUnit.MONTH))
        }
    }
}

data class Step(
    val id: String,
    val taskId: String,
    val order: Int,
    val title: String,
    val doneAt: Instant?,
)

/** The betta palette the app already uses; coral stays out, since it means urgent and overdue. */
enum class CategoryColor(val wire: String) {
    Lagoon("lagoon"),
    Violet("violet"),
    Orchid("orchid"),
    Blush("blush"),
    Periwinkle("periwinkle"),
    Blue("blue"),
    ;

    companion object {
        // An unknown wire value (a newer client's colour) falls back instead of failing the read.
        fun fromWire(wire: String): CategoryColor = entries.firstOrNull { it.wire == wire } ?: Lagoon
    }
}

data class Category(val id: String, val name: String, val color: CategoryColor)

/** Something she wants to see how often she does; never a goal or a streak. */
data class Habit(val id: String, val name: String, val color: CategoryColor)

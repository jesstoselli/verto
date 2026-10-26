package com.verto.domain.model

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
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
) {
    val isSeries: Boolean get() = repeat != null
}

enum class ReminderPeriod(val wire: String) {
    Morning("morning"),
    Afternoon("afternoon"),
    Evening("evening"),
}

data class Repeat(
    val days: Set<DayOfWeek>,
    val start: LocalDate,
    val end: LocalDate? = null,
) {
    val active: Boolean get() = days.isNotEmpty() && end == null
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

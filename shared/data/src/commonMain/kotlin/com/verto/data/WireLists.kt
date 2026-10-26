package com.verto.data

import com.verto.data.db.TaskEntity
import com.verto.domain.model.ReminderPeriod
import com.verto.domain.rules.SeriesRules
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber

/**
 * The comma-separated lists the task table stores. The sync payload carries the same values as JSON
 * arrays, so every conversion between the two goes through here.
 */
internal object WireLists {

    // A stopped series keeps "" rather than null: null is what marks a row as not being a series at all.
    fun daysToColumn(days: Set<DayOfWeek>): String = dayNumbersToColumn(days.map { it.isoDayNumber }.sorted())

    fun dayNumbersToColumn(days: List<Int>): String = days.joinToString(",")

    fun columnToDayNumbers(column: String?): List<Int> = parts(column).map { it.toInt() }

    fun columnToDays(column: String?): Set<DayOfWeek> = columnToDayNumbers(column).map { DayOfWeek(it) }.toSet()

    fun remindersToColumn(periods: Set<ReminderPeriod>): String? =
        reminderWiresToColumn(periods.sortedBy { it.ordinal }.map { it.wire })

    // Raw wire values, so a period from a newer client survives a pull and a re-push untouched.
    fun reminderWiresToColumn(wires: List<String>?): String? = wires?.joinToString(",")?.ifEmpty { null }

    fun columnToReminderWires(column: String?): List<String> = parts(column)

    // A period this build does not know is left out rather than failing the read.
    fun columnToReminders(column: String?): Set<ReminderPeriod> {
        val wires = parts(column).toSet()
        return ReminderPeriod.entries.filter { it.wire in wires }.toSet()
    }

    private fun parts(column: String?): List<String> = column.orEmpty().split(',').filter { it.isNotBlank() }
}

/** A series record, running or stopped. `TaskDao.maxPositionOn` tests the same column in SQL. */
internal val TaskEntity.isSeries: Boolean get() = repeatDays != null

/** A series that still generates occurrences: stopping it leaves an empty day list. */
internal val TaskEntity.isActiveSeries: Boolean get() = !repeatDays.isNullOrEmpty()

/** An occurrence she can still act on: not done, not deleted, and not on a day that has passed. */
internal fun TaskEntity.isOpenOccurrence(today: LocalDate): Boolean =
    seriesId != null && deletedAt == null && doneAt == null && dueDate != null &&
        !SeriesRules.isPastOccurrence(toDomain(), today)

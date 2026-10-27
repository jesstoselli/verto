package com.verto.domain.rules

import com.verto.domain.VertoSettings
import com.verto.domain.model.ReminderPeriod
import com.verto.domain.model.Task
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.atTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

data class ReminderSlot(
    val taskId: String,
    val date: LocalDate,
    val period: ReminderPeriod,
    val at: Instant,
) {
    /** Identity used to notify each (task, date, period) at most once. */
    val key: String get() = "$taskId|$date|${period.wire}"
}

object ReminderRules {
    /** Future slots in (now, now + horizon], sorted by `at`. */
    fun upcoming(
        tasks: List<Task>,
        settings: VertoSettings,
        now: Instant,
        zone: TimeZone,
        horizon: Duration = 24.hours,
    ): List<ReminderSlot> = between(tasks, settings, now, now + horizon, zone)

    /** Slots in (from, to], sorted by `at`. Says nothing about whether a past one is still owed: see [stillDue]. */
    fun between(
        tasks: List<Task>,
        settings: VertoSettings,
        from: Instant,
        to: Instant,
        zone: TimeZone,
    ): List<ReminderSlot> {
        val today = from.toLocalDateTime(zone).date
        val last = to.toLocalDateTime(zone).date
        val dates = generateSequence(today) { it.plus(DatePeriod(days = 1)) }.takeWhile { it <= last }.toList()
        val slots = mutableListOf<ReminderSlot>()
        for (task in tasks) {
            if (task.doneAt != null || task.isSeries || (task.reminders.isEmpty() && task.reminderTime == null)) continue
            val due = task.dueDate ?: continue
            if (SeriesRules.isPastOccurrence(task, today)) continue
            for (date in dates) {
                if (!(due == date || (task.urgent && due < date))) continue
                for (period in task.reminders - ReminderPeriod.Timed) {
                    val time = effectiveTime(settings.timeOf(period), settings) ?: continue
                    val at = date.atTime(time).toInstant(zone)
                    if (at > from && at <= to) slots += ReminderSlot(task.id, date, period, at)
                }
                task.reminderTime?.let { time ->
                    val at = timedAt(date, time, zone)
                    if (at > from && at <= to) slots += ReminderSlot(task.id, date, ReminderPeriod.Timed, at)
                }
            }
        }
        return slots.sortedBy { it.at }
    }

    /** Fire-time re-check: is this slot still owed? Only today's slots are: a late delivery past midnight stays silent. */
    fun stillDue(task: Task?, date: LocalDate, period: ReminderPeriod, today: LocalDate): Boolean {
        if (date != today) return false
        if (task == null || task.doneAt != null || task.isSeries) return false
        if (period == ReminderPeriod.Timed) {
            if (task.reminderTime == null) return false
        } else if (period !in task.reminders) {
            return false
        }
        val due = task.dueDate ?: return false
        if (SeriesRules.isPastOccurrence(task, today)) return false
        return due == date || (task.urgent && due < date)
    }

    /**
     * Half an hour before the chosen time, so a late inexact alarm still lands ahead of it; never before the
     * day starts. Quiet hours don't apply: she picked this time herself.
     */
    fun timedAt(date: LocalDate, time: LocalTime, zone: TimeZone): Instant {
        val dayStart = date.atStartOfDayIn(zone)
        return maxOf(date.atTime(time).toInstant(zone) - TIMED_LEAD, dayStart)
    }

    val TIMED_LEAD: Duration = 30.minutes

    /**
     * The period time pushed to the end of quiet hours, or null when that end falls on another day. Public
     * so Ajustes can warn with the very rule the alarms follow.
     */
    fun effectiveTime(time: LocalTime, settings: VertoSettings): LocalTime? {
        val start = settings.quietStart
        val end = settings.quietEnd
        if (start == end) return time
        return if (start < end) {
            if (time >= start && time < end) end else time
        } else when {
            time >= start -> null
            time < end -> end
            else -> time
        }
    }
}

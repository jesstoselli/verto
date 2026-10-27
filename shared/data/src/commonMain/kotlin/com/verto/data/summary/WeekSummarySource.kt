package com.verto.data.summary

import com.verto.data.ZoneProvider
import com.verto.data.db.SyncStateEntity
import com.verto.data.repository.TaskRepository
import com.verto.data.sync.LocalStore
import com.verto.domain.SettingsSource
import com.verto.domain.rules.LogicalDay
import com.verto.domain.rules.WeekSummary
import com.verto.domain.rules.WeekSummaryRules
import kotlinx.coroutines.flow.first
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

/**
 * The weekly look back and when its card is offered. Dismissing is per phone, like the reminders' fired
 * log: it never syncs.
 */
class WeekSummarySource(
    private val store: LocalStore,
    private val tasks: TaskRepository,
    private val clock: Clock,
    private val zones: ZoneProvider,
    private val settings: SettingsSource,
) {
    private val stateDao = store.db.syncStateDao()

    suspend fun summary(weekStart: LocalDate): WeekSummary = WeekSummaryRules.summarize(
        tasks.observeTasks().first(),
        tasks.observeAllSteps().first(),
        weekStart,
        zones.current(),
        settings.current().dayStartsAt,
    )

    /** The week "Tua semana" shows when opened by hand: this one on Sunday, the last full one otherwise. */
    fun latestWeek(): LocalDate =
        WeekSummaryRules.weekToShow(LogicalDay.of(clock.now(), zones.current(), settings.current().dayStartsAt))

    /** The week the card would show now, or null: it lives from Sunday 18:00 through Monday, until dismissed. */
    suspend fun cardWeek(): LocalDate? {
        val now = clock.now()
        val zone = zones.current()
        val today = LogicalDay.of(now, zone, settings.current().dayStartsAt)
        val clockTime = now.toLocalDateTime(zone).time
        val showing = when (today.dayOfWeek) {
            DayOfWeek.SUNDAY -> clockTime >= CARD_FROM
            DayOfWeek.MONDAY -> true
            else -> false
        }
        if (!showing) return null
        val week = WeekSummaryRules.weekToShow(today)
        return week.takeIf { it.toString() != stateDao.get(DISMISSED) }
    }

    suspend fun dismiss(weekStart: LocalDate) {
        stateDao.put(SyncStateEntity(DISMISSED, weekStart.toString()))
    }

    internal companion object {
        const val DISMISSED = "week_summary_dismissed"
        val CARD_FROM = LocalTime(18, 0)
    }
}

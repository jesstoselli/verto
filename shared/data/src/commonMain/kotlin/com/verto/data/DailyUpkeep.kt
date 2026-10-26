package com.verto.data

import com.verto.data.reminders.ReminderScheduler
import com.verto.data.repository.SeriesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.LocalDate

/**
 * Keeps series occurrences generated and the reminder alarms set without depending on any screen: a phone
 * left alone, or signed out (no sync), still gets its series reminders. Callers are the app start, the
 * activity coming to the front, the end of a sync and the daily horizon alarm.
 */
class DailyUpkeep(
    private val series: SeriesRepository,
    private val reminders: ReminderScheduler,
    /** The logical day, so generation follows "Virada do dia" like the list does. */
    val today: () -> LocalDate,
) {
    // App start and the activity's first onStart land together; one pass at a time is enough.
    private val running = Mutex()

    suspend fun run(today: LocalDate = this.today()) = running.withLock {
        // Reminders for what already exists still matter when generation fails; the next run tries again.
        try {
            series.ensureOccurrences(today)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
        reminders.rescheduleNow()
    }
}

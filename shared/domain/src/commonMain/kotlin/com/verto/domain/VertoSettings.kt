package com.verto.domain

import com.verto.domain.model.ReminderPeriod
import kotlinx.datetime.LocalTime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days

/** Values the spec calls configurable. Ajustes edits the day start and the quiet hours. */
data class VertoSettings(
    val dayStartsAt: LocalTime = LocalTime(4, 0),
    val incubationAfter: Duration = 3.days,
    val quietStart: LocalTime = LocalTime(22, 0),
    val quietEnd: LocalTime = LocalTime(8, 0),
    val morningAt: LocalTime = LocalTime(9, 0),
    val afternoonAt: LocalTime = LocalTime(14, 0),
    val eveningAt: LocalTime = LocalTime(19, 0),
) {
    fun timeOf(period: ReminderPeriod): LocalTime = when (period) {
        ReminderPeriod.Morning -> morningAt
        ReminderPeriod.Afternoon -> afternoonAt
        ReminderPeriod.Evening -> eveningAt
        ReminderPeriod.Timed -> error("A timed reminder goes by the task's own time")
    }
}

/** Read on every use, like the time zone: Ajustes can change a value while a screen is open. */
fun interface SettingsSource {
    fun current(): VertoSettings
}

package com.verto.domain

import kotlinx.datetime.LocalTime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days

/** Values the spec calls configurable. Ajustes edits the day start and the quiet hours. */
data class VertoSettings(
    val dayStartsAt: LocalTime = LocalTime(4, 0),
    val incubationAfter: Duration = 3.days,
    val quietStart: LocalTime = LocalTime(22, 0),
    val quietEnd: LocalTime = LocalTime(8, 0),
)

/** Read on every use, like the time zone: Ajustes can change a value while a screen is open. */
fun interface SettingsSource {
    fun current(): VertoSettings
}

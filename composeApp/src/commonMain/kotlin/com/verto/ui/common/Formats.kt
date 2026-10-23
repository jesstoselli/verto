package com.verto.ui.common

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.number

internal val weekdayNames = listOf("segunda", "terça", "quarta", "quinta", "sexta", "sábado", "domingo")

internal val monthNames = listOf(
    "janeiro", "fevereiro", "março", "abril", "maio", "junho",
    "julho", "agosto", "setembro", "outubro", "novembro", "dezembro",
)

private fun Int.twoDigits(): String = toString().padStart(2, '0')

fun LocalDate.longPt(): String = "${weekdayNames[dayOfWeek.isoDayNumber - 1]}, $day de ${monthNames[month.number - 1]}"

fun LocalDate.shortPt(): String = "${day.twoDigits()}/${month.number.twoDigits()}"

fun LocalTime.hhmm(): String = "${hour.twoDigits()}:${minute.twoDigits()}"

/** What a masked time field keeps: the digits only, so the colon never has to be typed. */
fun clockDigits(input: String): String = input.filter { it.isDigit() }.take(4)

/**
 * Accepts the masked digits ("1430", or "7"/"12" for a whole hour) as well as "07:30" or "12:5".
 * Three digits are refused: the mask shows "93:0", which is not what "9:30" would mean.
 */
fun parseClock(text: String): LocalTime? {
    val trimmed = text.trim()
    if (':' !in trimmed && trimmed.all { it.isDigit() }) {
        return when (trimmed.length) {
            1, 2 -> parseClock("$trimmed:0")
            4 -> parseClock("${trimmed.take(2)}:${trimmed.drop(2)}")
            else -> null
        }
    }
    val parts = trimmed.split(":")
    if (parts.size > 2) return null
    val hour = parts[0].toIntOrNull() ?: return null
    val minute = if (parts.size == 2) parts[1].toIntOrNull() ?: return null else 0
    if (hour !in 0..23 || minute !in 0..59) return null
    return LocalTime(hour, minute)
}

/**
 * How far away a date is, in the words a time-blind brain uses: "amanhã", "sexta", "em 9 dias".
 * Within the coming week the weekday is unambiguous; a passed date is just "passou", never "atrasado".
 */
fun relativeDay(date: LocalDate, today: LocalDate): String {
    val days = today.daysUntil(date)
    return when {
        days < 0 -> "passou"
        days == 0 -> "hoje"
        days == 1 -> "amanhã"
        days < 7 -> weekdayNames[date.dayOfWeek.isoDayNumber - 1]
        else -> "em $days dias"
    }
}

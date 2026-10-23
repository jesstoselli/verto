package com.verto.ui.tasks

import com.verto.ui.common.monthNames
import com.verto.ui.common.weekdayNames
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.number
import kotlinx.datetime.plus

data class DayHeader(val name: String, val detail: String)

sealed interface DateChoice {
    data class On(val date: LocalDate, val label: String) : DateChoice
    data object Pick : DateChoice
    data object NoDate : DateChoice
}

// Unpadded on purpose: "4/11" reads lighter in a header than "04/11".
private fun LocalDate.dayMonth(): String = "$day/${month.number}"

private fun LocalDate.weekdayName(): String = weekdayNames[dayOfWeek.isoDayNumber - 1]

private fun String.capitalised(): String = replaceFirstChar { it.uppercase() }

fun dayHeader(date: LocalDate, today: LocalDate): DayHeader {
    val offset = today.daysUntil(date)
    val relative = when (offset) {
        0 -> "Hoje"
        1 -> "Amanhã"
        -1 -> "Ontem"
        -2 -> "Anteontem"
        else -> null
    }
    return when {
        relative != null -> DayHeader(relative, "${date.weekdayName()}, ${date.dayMonth()}")
        offset in 2..6 || offset in -6..-3 -> DayHeader(date.weekdayName().capitalised(), date.dayMonth())
        date >= today.plus(1, DateTimeUnit.MONTH) ->
            DayHeader(monthNames[date.month.number - 1].capitalised(), date.dayMonth())
        else -> DayHeader("${date.day} de ${monthNames[date.month.number - 1]}", date.weekdayName())
    }
}

fun missedLabel(missed: LocalDate, today: LocalDate): String =
    "${dayHeader(missed, today).name.lowercase()} passou"

fun dateChoices(today: LocalDate): List<DateChoice> {
    val weekdays = (2..6).map {
        val date = today.plus(it, DateTimeUnit.DAY)
        DateChoice.On(date, date.weekdayName().capitalised())
    }
    return listOf(
        DateChoice.On(today, "Hoje"),
        DateChoice.On(today.plus(1, DateTimeUnit.DAY), "Amanhã"),
    ) + weekdays + listOf(DateChoice.Pick, DateChoice.NoDate)
}

fun pickLabel(date: LocalDate?): String = if (date == null) "📅 Data…" else "📅 ${date.dayMonth()}"

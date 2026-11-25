package com.verto.ui.habits

import com.verto.ui.common.monthNames
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.number
import kotlinx.datetime.plus

/** Weeks of the month that starts at [first], Monday first, with nulls before the 1st and after the last day. */
fun monthGrid(first: LocalDate): List<List<LocalDate?>> {
    val next = first.plus(1, DateTimeUnit.MONTH)
    val days = generateSequence(first) { it.plus(1, DateTimeUnit.DAY) }.takeWhile { it < next }.toList()
    val cells = List<LocalDate?>(first.dayOfWeek.isoDayNumber - 1) { null } + days
    return cells.chunked(7).map { week -> week + List(7 - week.size) { null } }
}

fun countLine(days: Int, month: LocalDate): String {
    val name = monthNames[month.month.number - 1]
    return when (days) {
        0 -> "Nenhum dia em $name"
        1 -> "1 dia em $name"
        else -> "$days dias em $name"
    }
}

fun monthTitle(month: LocalDate): String =
    "${monthNames[month.month.number - 1].replaceFirstChar { it.uppercase() }} ${month.year}"

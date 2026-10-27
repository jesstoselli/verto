package com.verto.ui.tasks

import com.verto.data.repository.ReminderNotice
import com.verto.domain.model.ReminderPeriod
import kotlinx.datetime.LocalDate

/**
 * The line under a reminder's title, the same on the phone and the Mac. Overdue wins over the step count:
 * the point of an overdue nudge is that the day already went by. A timed one leads with its time, since it
 * arrives half an hour early.
 */
fun reminderBody(notice: ReminderNotice, date: LocalDate, period: ReminderPeriod): String {
    val time = notice.reminderTime?.takeIf { period == ReminderPeriod.Timed }?.let { "Às ${reminderClock(it)}" }
    val rest = when {
        notice.urgent && notice.dueDate < date -> "Ficou de ${dayHeader(notice.dueDate, date).name.lowercase()}"
        notice.stepsTotal > 0 -> "${notice.stepsLeft} de ${notice.stepsTotal} passos faltando"
        time != null -> null
        else -> reminderName(period)
    }
    return listOfNotNull(time, rest).joinToString(" · ")
}

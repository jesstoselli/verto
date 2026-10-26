package com.verto.data.reminders

import com.verto.data.repository.ReminderNotice
import com.verto.data.repository.ReminderRepository
import com.verto.data.repository.TaskRepository
import com.verto.domain.model.ReminderPeriod
import kotlinx.datetime.LocalDate

/** The platform-free half of a reminder: what firing and "Feito" do to the data. */
class ReminderActions(
    private val reminders: ReminderRepository,
    private val tasks: TaskRepository,
) {
    /** Null means stay silent: the slot is no longer owed or another alarm already took it. */
    suspend fun onFire(taskId: String, date: LocalDate, period: ReminderPeriod): ReminderNotice? =
        reminders.claim(taskId, date, period)

    /** Same as the done circle in the list, so the steps are checked too. */
    suspend fun onDone(taskId: String) = tasks.setDone(taskId, true)

    /** Which of these tasks no longer deserve a visible notification: finished, deleted or gone. */
    suspend fun finished(taskIds: Collection<String>): Set<String> =
        taskIds.filterTo(mutableSetOf()) { id -> tasks.draftFor(id)?.done != false }
}

package com.verto.data.reminders

/** Fire-and-forget: the platform implementation does its work off the calling thread. */
fun interface ReminderScheduler {
    fun reschedule()

    /** For callers that must know the alarms are set, like a receiver whose process may die right after. */
    suspend fun rescheduleNow() = reschedule()
}

/** Platforms without notifications, and the default until one is bound. */
object NoReminders : ReminderScheduler {
    override fun reschedule() {}
}

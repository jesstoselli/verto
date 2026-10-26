package com.verto.data.reminders

/** Fire-and-forget: the platform implementation does its work off the calling thread. */
fun interface ReminderScheduler {
    fun reschedule()
}

/** Platforms without notifications, and the default until one is bound. */
object NoReminders : ReminderScheduler {
    override fun reschedule() {}
}

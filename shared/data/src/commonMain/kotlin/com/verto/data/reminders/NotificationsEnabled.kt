package com.verto.data.reminders

/** Whether a posted notification would reach her right now: the permission, or notifications turned off for the app. */
fun interface NotificationsEnabled {
    fun enabled(): Boolean
}

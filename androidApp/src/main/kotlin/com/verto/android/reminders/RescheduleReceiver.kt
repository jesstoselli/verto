package com.verto.android.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** Alarms don't survive a reboot or an update, and a clock or zone change moves every slot's instant. */
class RescheduleReceiver : BroadcastReceiver(), KoinComponent {

    private val scheduler: AlarmReminderScheduler by inject()

    override fun onReceive(context: Context, intent: Intent) {
        // Exported for the system broadcasts, so anything else is ignored.
        if (intent.action !in SYSTEM_ACTIONS) return
        runAsync { scheduler.rescheduleNow() }
    }

    private companion object {
        val SYSTEM_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
        )
    }
}

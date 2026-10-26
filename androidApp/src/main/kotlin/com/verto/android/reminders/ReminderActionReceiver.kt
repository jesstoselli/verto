package com.verto.android.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.verto.data.reminders.ReminderActions
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** "Feito" from the shade: works with the app closed, the sync picks the change up later. */
class ReminderActionReceiver : BroadcastReceiver(), KoinComponent {

    private val actions: ReminderActions by inject()
    private val scheduler: AlarmReminderScheduler by inject()

    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getStringExtra(EXTRA_TASK) ?: return
        runAsync {
            actions.onDone(taskId)
            ReminderNotifications.cancelTask(context, taskId)
            scheduler.rescheduleNow()
        }
    }

    companion object {
        const val ACTION_DONE = "com.verto.android.reminders.DONE"
        const val EXTRA_TASK = "taskId"
    }
}

package com.verto.android.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.verto.data.DailyUpkeep
import com.verto.data.reminders.ReminderActions
import com.verto.domain.model.ReminderPeriod
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** A slot's alarm, or the horizon alarm. Either way the next alarms get set before the process may die. */
class ReminderReceiver : BroadcastReceiver(), KoinComponent {

    private val actions: ReminderActions by inject()
    private val scheduler: AlarmReminderScheduler by inject()
    private val upkeep: DailyUpkeep by inject()

    override fun onReceive(context: Context, intent: Intent) = runAsync {
        when (intent.action) {
            ACTION_FIRE -> {
                fire(context, intent)
                scheduler.rescheduleNow()
            }
            // Generates first, so a series' next occurrences get their alarms in this same pass.
            ACTION_HORIZON -> upkeep.run()
        }
    }

    private suspend fun fire(context: Context, intent: Intent) {
        val taskId = intent.getStringExtra(EXTRA_TASK) ?: return
        val date = intent.getStringExtra(EXTRA_DATE)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return
        val period = ReminderPeriod.entries.firstOrNull { it.wire == intent.getStringExtra(EXTRA_PERIOD) } ?: return
        val key = intent.data?.schemeSpecificPart ?: return
        ReminderIntents.cancelAlarms(context, key)
        val notice = actions.onFire(taskId, date, period) ?: return
        ReminderNotifications.post(context, notice, date, period, key)
    }

    companion object {
        const val ACTION_FIRE = "com.verto.android.reminders.FIRE"
        const val ACTION_HORIZON = "com.verto.android.reminders.HORIZON"
        const val EXTRA_TASK = "taskId"
        const val EXTRA_DATE = "date"
        const val EXTRA_PERIOD = "period"
    }
}

private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** goAsync keeps the process alive past onReceive; the database work must not run on the main thread. */
internal fun BroadcastReceiver.runAsync(block: suspend () -> Unit) {
    val pending = goAsync()
    receiverScope.launch {
        try {
            block()
        } finally {
            pending.finish()
        }
    }
}

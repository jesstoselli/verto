package com.verto.android.reminders

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.verto.data.reminders.NotificationsEnabled
import com.verto.data.reminders.ReminderActions
import com.verto.data.reminders.ReminderScheduler
import com.verto.data.reminders.planAlarms
import com.verto.data.repository.ReminderRepository
import com.verto.domain.rules.ReminderSlot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours

/**
 * Inexact, doze-tolerant alarms only: a reminder a few minutes late is fine, and exact alarms would need a
 * permission the spec rules out. Set keys live in prefs because AlarmManager can't list what it holds.
 */
class AlarmReminderScheduler(
    private val context: Context,
    private val reminders: ReminderRepository,
    private val actions: ReminderActions,
    private val notifications: NotificationsEnabled,
    private val clock: Clock,
) : ReminderScheduler {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val requests = Channel<Unit>(Channel.CONFLATED)
    private val mutex = Mutex()
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    init {
        scope.launch { for (request in requests) rescheduleNow() }
    }

    override fun reschedule() {
        requests.trySend(Unit)
    }

    /** For receivers, which must keep the process alive until the alarms are set. */
    override suspend fun rescheduleNow() {
        mutex.withLock {
            try {
                pass()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Reminder reschedule failed", e)
            }
        }
    }

    private suspend fun pass() {
        val previous = prefs.getStringSet(SET_KEYS, null).orEmpty()
        val plan = planAlarms(previous, reminders.upcoming(), reminders.recentDue(), notifications.enabled())
        plan.cancel.forEach { ReminderIntents.cancelAlarms(context, it) }
        for (slot in plan.arm) {
            val at = slot.at.toEpochMilliseconds()
            // setAndAllowWhileIdle alone gets a window that grows with the delay, up to an hour late. The
            // 10-minute window keeps the spec's promise while the phone is awake; it waits out doze, which is
            // what the allow-while-idle backstop is for. The claim makes sure only one of them notifies.
            alarms.setWindow(AlarmManager.RTC_WAKEUP, at, WINDOW_MS, firePending(slot, idle = false))
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, firePending(slot, idle = true))
        }
        prefs.edit().putStringSet(SET_KEYS, plan.tracked).apply()
        for (slot in plan.postNow) {
            val notice = actions.onFire(slot.taskId, slot.date, slot.period) ?: continue
            ReminderNotifications.post(context, notice, slot.date, slot.period, slot.key)
            ReminderIntents.cancelAlarms(context, slot.key)
        }

        // A phone left alone never opens the app, so the next day's slots are picked up by this alarm.
        val horizon = PendingIntent.getBroadcast(
            context,
            HORIZON_REQUEST,
            Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_HORIZON),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, (clock.now() + 23.hours).toEpochMilliseconds(), horizon)

        clearFinished()
    }

    private fun firePending(slot: ReminderSlot, idle: Boolean): PendingIntent {
        val intent = ReminderIntents.fire(context, slot.key, idle)
            .putExtra(ReminderReceiver.EXTRA_TASK, slot.taskId)
            .putExtra(ReminderReceiver.EXTRA_DATE, slot.date.toString())
            .putExtra(ReminderReceiver.EXTRA_PERIOD, slot.period.wire)
        return PendingIntent.getBroadcast(context, slot.key.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    // Done or deleted in the app (or on another device) means the shade shouldn't keep nagging about it.
    private suspend fun clearFinished() {
        val manager = context.getSystemService(NotificationManager::class.java)
        val shown = manager.activeNotifications.filter { it.tag != null && it.notification.channelId == ReminderNotifications.CHANNEL }
        if (shown.isEmpty()) return
        val finished = actions.finished(shown.map { it.tag }.toSet())
        shown.filter { it.tag in finished }.forEach { manager.cancel(it.tag, it.id) }
    }

    private companion object {
        const val TAG = "Verto"
        const val PREFS = "verto_reminders"
        const val SET_KEYS = "scheduled_keys"
        const val HORIZON_REQUEST = 0x5645_5254
        const val WINDOW_MS = 10 * 60 * 1000L
    }
}

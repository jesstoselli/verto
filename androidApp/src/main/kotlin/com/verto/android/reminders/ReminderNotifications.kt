package com.verto.android.reminders

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.verto.android.AndroidNotificationPermission
import com.verto.android.MainActivity
import com.verto.android.R
import com.verto.data.repository.ReminderNotice
import com.verto.domain.model.ReminderPeriod
import com.verto.ui.tasks.dayHeader
import com.verto.ui.tasks.reminderClock
import com.verto.ui.tasks.reminderName
import kotlinx.datetime.LocalDate

object ReminderNotifications {
    const val CHANNEL = "reminders"

    fun createChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Lembretes", NotificationManager.IMPORTANCE_DEFAULT))
    }

    /** One notification per slot (id from the key) so a later period never replaces an earlier one. */
    fun post(context: Context, notice: ReminderNotice, date: LocalDate, period: ReminderPeriod, key: String) {
        // Checked before the claim too; this covers a revoke in between, when the reminder is simply lost.
        if (!AndroidNotificationPermission(context).granted()) return
        val id = key.hashCode()
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java)
                .setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val done = PendingIntent.getBroadcast(
            context,
            id,
            Intent(context, ReminderActionReceiver::class.java)
                .setAction(ReminderActionReceiver.ACTION_DONE)
                .setData(ReminderIntents.data(key))
                .putExtra(ReminderActionReceiver.EXTRA_TASK, notice.taskId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(notice.title)
            .setContentText(body(notice, date, period))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, "Feito", done)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(notice.taskId, id, notification)
        } catch (_: SecurityException) {
            // Permission revoked between the check and the post.
        }
    }

    fun cancelTask(context: Context, taskId: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.activeNotifications.filter { it.tag == taskId }.forEach { manager.cancel(it.tag, it.id) }
    }

    // Overdue wins over the step count: the point of an overdue nudge is that the day already went by.
    // A timed one leads with its time, since it arrives half an hour early.
    private fun body(notice: ReminderNotice, date: LocalDate, period: ReminderPeriod): String {
        val time = notice.reminderTime?.takeIf { period == ReminderPeriod.Timed }?.let { "Às ${reminderClock(it)}" }
        val rest = when {
            notice.urgent && notice.dueDate < date -> "Ficou de ${dayHeader(notice.dueDate, date).name.lowercase()}"
            notice.stepsTotal > 0 -> "${notice.stepsLeft} de ${notice.stepsTotal} passos faltando"
            time != null -> null
            else -> reminderName(period)
        }
        return listOfNotNull(time, rest).joinToString(" · ")
    }
}

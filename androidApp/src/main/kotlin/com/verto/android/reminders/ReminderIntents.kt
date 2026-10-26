package com.verto.android.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Extras don't count when Android matches PendingIntents, so the slot key goes in the data: two keys whose
 * hashes collide still get their own alarms and their own "Feito", instead of one overwriting the other.
 */
internal object ReminderIntents {
    private const val SCHEME = "verto-reminder"
    private const val IDLE = "idle"

    /** The key reads back as `schemeSpecificPart`; the backstop differs only in the fragment. */
    fun data(key: String, idle: Boolean = false): Uri = Uri.fromParts(SCHEME, key, if (idle) IDLE else null)

    fun fire(context: Context, key: String, idle: Boolean): Intent =
        Intent(context, ReminderReceiver::class.java)
            .setAction(ReminderReceiver.ACTION_FIRE)
            .setData(data(key, idle))

    /** Both alarms of a slot: whichever arrives first makes the other pointless. */
    fun cancelAlarms(context: Context, key: String) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        for (idle in listOf(false, true)) {
            PendingIntent.getBroadcast(context, key.hashCode(), fire(context, key, idle), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
                ?.let { alarms.cancel(it); it.cancel() }
        }
    }
}

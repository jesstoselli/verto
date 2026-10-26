package com.verto.data.reminders

import com.verto.domain.rules.ReminderSlot

/**
 * One reschedule pass, decided without the platform. [tracked] is what the next pass will see as
 * `previous`: AlarmManager can't list what it holds, so the platform keeps this set itself.
 */
data class AlarmPlan(
    val arm: List<ReminderSlot>,
    val postNow: List<ReminderSlot>,
    val cancel: Set<String>,
    val tracked: Set<String>,
)

/**
 * [recentDue] are slots whose time passed but that are still owed and unfired. Only those that were armed
 * are posted now: their alarm is late, not missing. One that was never armed (a task saved after its
 * period) stays silent, since reminders never fire retroactively. They stay tracked so the alarm still
 * pending for them is cancelled once the claim has made it pointless.
 */
fun planAlarms(
    previous: Set<String>,
    upcoming: List<ReminderSlot>,
    recentDue: List<ReminderSlot>,
    notificationsEnabled: Boolean,
): AlarmPlan {
    // Nothing would be shown, so nothing should wake the phone; the next pass with them on re-arms.
    if (!notificationsEnabled) return AlarmPlan(emptyList(), emptyList(), previous, emptySet())
    val postNow = recentDue.filter { it.key in previous }
    val tracked = (upcoming + postNow).mapTo(mutableSetOf()) { it.key }
    return AlarmPlan(upcoming, postNow, previous - tracked, tracked)
}

package com.verto.data.reminders

import com.verto.data.repository.ReminderNotice
import com.verto.data.repository.ReminderRepository
import com.verto.domain.rules.ReminderSlot
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/**
 * Reminders for a platform with no alarm service, only a process that stays up (the Mac app): each [pass]
 * posts what came due and says when to look again. It follows [planAlarms], so a slot that passed before
 * the app ever saw it stays silent, exactly as on the phone.
 */
class ReminderLoop(
    private val reminders: ReminderRepository,
    private val actions: ReminderActions,
    private val clock: Clock,
    private val post: suspend (ReminderSlot, ReminderNotice) -> Unit,
) {
    private var watched = emptySet<String>()

    /** Returns when the next pass is due: the next slot, or within the hour so a new day's slots are found. */
    suspend fun pass(): Instant {
        val upcoming = reminders.upcoming()
        val plan = planAlarms(watched, upcoming, reminders.recentDue(), notificationsEnabled = true)
        for (slot in plan.postNow) {
            val notice = actions.onFire(slot.taskId, slot.date, slot.period) ?: continue
            post(slot, notice)
        }
        watched = plan.tracked
        val checkBack = clock.now() + 1.hours
        return upcoming.firstOrNull()?.at?.takeIf { it < checkBack } ?: checkBack
    }
}

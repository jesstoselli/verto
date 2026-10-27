package com.verto.desktop

import com.verto.data.reminders.ReminderActions
import com.verto.data.reminders.ReminderLoop
import com.verto.data.reminders.ReminderScheduler
import com.verto.data.repository.ReminderRepository
import com.verto.ui.tasks.reminderBody
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

/**
 * Reminders while the app runs, window open or not: one loop sleeps until the next slot, and any change
 * (a save, a sync, Ajustes) wakes it to look again. [notify] is set once the menu bar icon exists.
 */
class DesktopReminders(
    reminders: ReminderRepository,
    actions: ReminderActions,
    private val clock: Clock,
) : ReminderScheduler {

    @Volatile
    var notify: (title: String, body: String) -> Unit = { _, _ -> }

    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val loop = ReminderLoop(reminders, actions, clock) { slot, notice ->
        notify(notice.title, reminderBody(notice, slot.date, slot.period))
    }

    fun start(scope: CoroutineScope) {
        scope.launch {
            while (true) {
                val next = try {
                    loop.pass()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // A failed pass (the database busy at startup, say) is retried shortly rather than given up on.
                    clock.now() + 1.minutes
                }
                withTimeoutOrNull((next - clock.now()).coerceAtLeast(0.minutes)) { wake.receive() }
            }
        }
    }

    override fun reschedule() {
        wake.trySend(Unit)
    }
}

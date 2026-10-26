package com.verto.data.reminders

import com.verto.data.localAt
import com.verto.domain.model.ReminderPeriod
import com.verto.domain.rules.ReminderSlot
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AlarmPlanTest {

    private val today = LocalDate(2026, 10, 23)
    private val afternoon = ReminderSlot("a", today, ReminderPeriod.Afternoon, localAt(23, 14))
    private val evening = ReminderSlot("a", today, ReminderPeriod.Evening, localAt(23, 19))

    @Test
    fun upcomingSlots_areArmedAndTracked() {
        val plan = planAlarms(previous = emptySet(), upcoming = listOf(evening), recentDue = emptyList(), notificationsEnabled = true)

        assertEquals(listOf(evening), plan.arm)
        assertEquals(setOf(evening.key), plan.tracked)
        assertTrue(plan.cancel.isEmpty())
        assertTrue(plan.postNow.isEmpty())
    }

    // Opening the app at 14:10 for a 14:00 slot whose inexact alarm hasn't arrived yet.
    @Test
    fun dueUndeliveredSlot_isNotCancelled_andIsPostedNow() {
        val plan = planAlarms(
            previous = setOf(afternoon.key, evening.key),
            upcoming = listOf(evening),
            recentDue = listOf(afternoon),
            notificationsEnabled = true,
        )

        assertEquals(listOf(afternoon), plan.postNow)
        assertTrue(afternoon.key !in plan.cancel)
        assertEquals(listOf(evening), plan.arm)
    }

    // Saving at 10:00 a task with Manhã must not notify retroactively: it was never armed.
    @Test
    fun dueSlotThatWasNeverArmed_isNotPosted() {
        val plan = planAlarms(previous = emptySet(), upcoming = emptyList(), recentDue = listOf(afternoon), notificationsEnabled = true)

        assertTrue(plan.postNow.isEmpty())
    }

    @Test
    fun noLongerDueSlot_isCancelled() {
        val plan = planAlarms(
            previous = setOf(afternoon.key, evening.key),
            upcoming = listOf(evening),
            recentDue = emptyList(),
            notificationsEnabled = true,
        )

        assertEquals(setOf(afternoon.key), plan.cancel)
        assertTrue(plan.postNow.isEmpty())
        assertEquals(setOf(evening.key), plan.tracked)
    }

    @Test
    fun notificationsDisabled_armsNothing() {
        val plan = planAlarms(
            previous = setOf(afternoon.key, evening.key),
            upcoming = listOf(evening),
            recentDue = listOf(afternoon),
            notificationsEnabled = false,
        )

        assertTrue(plan.arm.isEmpty())
        assertTrue(plan.postNow.isEmpty())
        assertEquals(setOf(afternoon.key, evening.key), plan.cancel)
        assertTrue(plan.tracked.isEmpty())
    }
}

package com.verto.domain.rules

import com.verto.domain.SaoPaulo
import com.verto.domain.VertoSettings
import com.verto.domain.at
import com.verto.domain.model.ReminderPeriod.Afternoon
import com.verto.domain.model.ReminderPeriod.Evening
import com.verto.domain.model.ReminderPeriod.Morning
import com.verto.domain.model.ReminderPeriod
import com.verto.domain.task
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.time.Duration.Companion.hours
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReminderRulesTest {
    private val today = LocalDate(2026, 10, 15)
    private val yesterday = LocalDate(2026, 10, 14)
    private val settings = VertoSettings()

    private fun t(
        due: LocalDate? = today,
        periods: Set<ReminderPeriod> = setOf(Morning),
        urgent: Boolean = false,
        done: Boolean = false,
        seriesId: String? = null,
        repeat: com.verto.domain.model.Repeat? = null,
    ) = task("a", due, if (done) at(15, 1) else null, seriesId = seriesId, repeat = repeat)
        .copy(reminders = periods, urgent = urgent)

    private fun slots(task: com.verto.domain.model.Task, now: kotlin.time.Instant, s: VertoSettings = settings) =
        ReminderRules.upcoming(listOf(task), s, now, SaoPaulo)

    @Test
    fun taskToday_morningAndEvening_givesTwoSlots() {
        val r = slots(t(periods = setOf(Morning, Evening)), at(15, 7))
        assertEquals(listOf(at(15, 9), at(15, 19)), r.map { it.at })
        assertEquals("a|2026-10-15|morning", r.first().key)
    }

    @Test
    fun pastPeriod_isSkipped() {
        assertTrue(slots(t(), at(15, 15)).isEmpty())
    }

    @Test
    fun doneTask_hasNoSlots() = assertTrue(slots(t(done = true), at(15, 7)).isEmpty())

    @Test
    fun seriesTemplate_hasNoSlots() {
        val repeat = com.verto.domain.model.Repeat(setOf(kotlinx.datetime.DayOfWeek.THURSDAY), today)
        assertTrue(slots(t(repeat = repeat), at(15, 7)).isEmpty())
    }

    @Test
    fun pastOccurrence_hasNoSlots() {
        assertTrue(slots(t(due = yesterday, urgent = true, seriesId = "s"), at(15, 7)).isEmpty())
    }

    @Test
    fun overduePlain_isSilent() = assertTrue(slots(t(due = yesterday), at(15, 7)).isEmpty())

    @Test
    fun overdueUrgent_keepsReminding() {
        // 09:00 tomorrow is 25h after 08:00, so the default 24h horizon would not reach it.
        val r = ReminderRules.upcoming(
            listOf(t(due = yesterday, urgent = true)), settings, at(15, 8), SaoPaulo, horizon = 30.hours,
        )
        assertEquals(listOf(at(15, 9), at(16, 9)), r.map { it.at })
    }

    @Test
    fun slotInQuiet_movesToQuietEnd() {
        val s = settings.copy(quietStart = LocalTime(6, 0), quietEnd = LocalTime(10, 0))
        assertEquals(listOf(at(15, 10)), slots(t(), at(15, 5), s).map { it.at })
    }

    @Test
    fun slotInOvernightQuiet_isDropped() {
        assertTrue(slots(t(periods = setOf(Evening)), at(15, 7), settings.copy(eveningAt = LocalTime(23, 0))).isEmpty())
    }

    @Test
    fun overnightQuiet_earlyMorningSlotMovesToQuietEndSameDay() {
        val s = settings.copy(morningAt = LocalTime(6, 0))
        assertEquals(listOf(at(15, 8)), slots(t(), at(15, 5), s).map { it.at })
    }

    @Test
    fun movedTimeForward_offersTheNewInstant() {
        val s = settings.copy(morningAt = LocalTime(16, 0))
        assertEquals(listOf(at(15, 16)), slots(t(), at(15, 15), s).map { it.at })
    }

    @Test
    fun stillDue_rejectsDoneDeletedAndRemovedPeriod() {
        assertTrue(ReminderRules.stillDue(t(), today, Morning, today))
        assertFalse(ReminderRules.stillDue(null, today, Morning, today))
        assertFalse(ReminderRules.stillDue(t(done = true), today, Morning, today))
        assertFalse(ReminderRules.stillDue(t(periods = setOf(Afternoon)), today, Morning, today))
        assertFalse(ReminderRules.stillDue(t(due = yesterday), today, Morning, today))
        assertTrue(ReminderRules.stillDue(t(due = yesterday, urgent = true), today, Morning, today))
        assertFalse(ReminderRules.stillDue(t(due = yesterday, urgent = true, seriesId = "s"), today, Morning, today))
    }

    // A late delivery after midnight must not notify about the day that already ended.
    @Test
    fun stillDue_rejectsYesterdaysSlot() {
        assertFalse(ReminderRules.stillDue(t(due = yesterday), yesterday, Morning, today))
        assertFalse(ReminderRules.stillDue(t(due = yesterday, urgent = true), yesterday, Morning, today))
        assertFalse(ReminderRules.stillDue(t(due = today), yesterday, Morning, today))
        assertTrue(ReminderRules.stillDue(t(due = today), today, Morning, today))
    }

    @Test
    fun noPeriods_noSlots() = assertTrue(slots(t(periods = emptySet(), urgent = true), at(15, 7)).isEmpty())

    private fun timed(time: LocalTime, due: LocalDate = today, urgent: Boolean = false) =
        t(due = due, periods = emptySet(), urgent = urgent).copy(reminderTime = time)

    @Test
    fun timedReminder_firesHalfAnHourEarly() {
        val r = slots(timed(LocalTime(14, 30)), at(15, 7))
        assertEquals(listOf(at(15, 14)), r.map { it.at })
        assertEquals(ReminderPeriod.Timed, r.single().period)
        assertEquals("a|2026-10-15|timed", r.single().key)
    }

    @Test
    fun timedReminder_ignoresQuietHours() {
        assertEquals(listOf(at(15, 22, 30)), slots(timed(LocalTime(23, 0)), at(15, 7)).map { it.at })
    }

    @Test
    fun timedReminder_justAfterMidnight_firesAtMidnightTheSameDay() {
        assertEquals(listOf(at(16, 0)), slots(timed(LocalTime(0, 15), due = LocalDate(2026, 10, 16)), at(15, 7)).map { it.at })
    }

    @Test
    fun timedReminder_sitsBesideThePeriods() {
        val task = timed(LocalTime(16, 0)).copy(reminders = setOf(Morning))
        assertEquals(listOf(at(15, 9), at(15, 15, 30)), slots(task, at(15, 7)).map { it.at })
    }

    @Test
    fun timedReminder_stillDue_onlyWhileTheTaskHasATime() {
        assertTrue(ReminderRules.stillDue(timed(LocalTime(14, 0)), today, ReminderPeriod.Timed, today))
        assertFalse(ReminderRules.stillDue(t(), today, ReminderPeriod.Timed, today))
    }

    @Test
    fun dayParts_leaveTheTimedOneOut() {
        assertEquals(listOf(Morning, Afternoon, Evening), ReminderPeriod.dayParts)
    }
}

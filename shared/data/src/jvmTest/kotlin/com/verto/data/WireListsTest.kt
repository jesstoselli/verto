package com.verto.data

import com.verto.domain.model.ReminderPeriod
import kotlinx.datetime.DayOfWeek
import kotlin.test.Test
import kotlin.test.assertEquals

class WireListsTest {

    @Test
    fun days_roundTripSortedByIsoNumber() {
        val column = WireLists.daysToColumn(setOf(DayOfWeek.THURSDAY, DayOfWeek.TUESDAY))
        assertEquals("2,4", column)
        assertEquals(setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY), WireLists.columnToDays(column))
        assertEquals(listOf(2, 4), WireLists.columnToDayNumbers(column))
        assertEquals("2,4", WireLists.dayNumbersToColumn(listOf(2, 4)))
    }

    @Test
    fun stoppedSeries_isAnEmptyColumn_notNull() {
        assertEquals("", WireLists.daysToColumn(emptySet()))
        assertEquals(emptySet(), WireLists.columnToDays(""))
        assertEquals(emptyList(), WireLists.columnToDayNumbers(null))
    }

    @Test
    fun reminders_roundTrip_andUnknownPeriodsSurviveAsRawWire() {
        val column = WireLists.remindersToColumn(setOf(ReminderPeriod.Evening, ReminderPeriod.Morning))
        assertEquals("morning,evening", column)
        assertEquals(setOf(ReminderPeriod.Morning, ReminderPeriod.Evening), WireLists.columnToReminders(column))
        // A newer client's period is ignored when read, but a pull keeps it in the column.
        assertEquals("morning,dawn", WireLists.reminderWiresToColumn(listOf("morning", "dawn")))
        assertEquals(setOf(ReminderPeriod.Morning), WireLists.columnToReminders("morning,dawn"))
        assertEquals(listOf("morning", "dawn"), WireLists.columnToReminderWires("morning,dawn"))
    }

    @Test
    fun noReminders_isNull() {
        assertEquals(null, WireLists.remindersToColumn(emptySet()))
        assertEquals(null, WireLists.reminderWiresToColumn(emptyList()))
        assertEquals(null, WireLists.reminderWiresToColumn(null))
        assertEquals(emptyList(), WireLists.columnToReminderWires(null))
    }
}

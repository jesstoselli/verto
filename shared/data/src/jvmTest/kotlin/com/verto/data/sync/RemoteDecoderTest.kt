package com.verto.data.sync

import com.verto.data.Today
import com.verto.data.db.CategoryEntity
import com.verto.data.db.HabitEntity
import com.verto.data.db.HabitMarkEntity
import com.verto.data.db.InboxItemEntity
import com.verto.data.db.StepEntity
import com.verto.data.db.TaskEntity
import kotlinx.serialization.encodeToString
import kotlin.test.Test
import kotlin.test.assertEquals

class RemoteDecoderTest {

    private fun <T> roundTrip(type: String, id: String, payload: String, deletedAt: Long?): T {
        val decoded = RemoteDecoder.decode(type, id, payload, deletedAt, receivedAt = 9_999, today = Today)
        @Suppress("UNCHECKED_CAST")
        return (decoded as Decoded.Row).entity as T
    }

    @Test
    fun everyEntity_survivesTheTripThroughTheServer() {
        val inbox = InboxItemEntity("i", "texto", 1_000, "app", "raw", 2_000, null)
        val task = TaskEntity("t", "IR", "notas", "2026-10-20", null, false, 3_000, 4_000, null, urgent = true, position = 2, reminders = "afternoon")
        val taskStep = StepEntity("s1", "t", null, null, 2, "abrir site", "low", 5_000, 6_000, null)

        assertEquals(inbox, roundTrip("inbox_item", "i", SyncJson.encodeToString(inbox.toPayload()), null))
        assertEquals(task, roundTrip("task", "t", SyncJson.encodeToString(task.toPayload()), null))
        assertEquals(taskStep, roundTrip("step", "s1", SyncJson.encodeToString(taskStep.toPayload()), null))
    }

    @Test
    fun categories_andTheTaskLinkToThem_surviveTheTrip() {
        val category = CategoryEntity("c", "Trabalho", "violet", 2_000, null)
        val task = TaskEntity("t", "Relatório", null, "2026-10-20", null, false, null, 4_000, null, categoryId = "c")

        assertEquals(category, roundTrip("category", "c", SyncJson.encodeToString(category.toPayload()), null))
        assertEquals(task, roundTrip("task", "t", SyncJson.encodeToString(task.toPayload()), null))
    }

    @Test
    fun flexibleRepeat_survivesTheTrip_andAnOldSeriesReadsAsWeekly() {
        val monthly = TaskEntity("s", "Pagar luz", null, null, null, false, null, 4_000, null, repeatDays = "6", seriesStart = "2026-10-10", repeatKind = "monthly")
        val everyThree = TaskEntity("e", "Regar", null, null, null, false, null, 4_000, null, repeatDays = "5", seriesStart = "2026-10-23", repeatKind = "everyNDays", repeatEvery = 3)

        assertEquals(monthly, roundTrip("task", "s", SyncJson.encodeToString(monthly.toPayload()), null))
        assertEquals(everyThree, roundTrip("task", "e", SyncJson.encodeToString(everyThree.toPayload()), null))

        val old = roundTrip<TaskEntity>("task", "o", """{"title":"Academia","repeatDays":[2,4],"seriesStart":"2026-10-01"}""", null)
        assertEquals(null, old.repeatKind)
        assertEquals(null, old.repeatEvery)
    }

    @Test
    fun reminderTime_survivesTheTrip() {
        val task = TaskEntity("t", "Consulta", null, "2026-10-20", null, false, null, 4_000, null, reminderTime = "14:30")

        assertEquals(task, roundTrip("task", "t", SyncJson.encodeToString(task.toPayload()), null))
    }

    @Test
    fun habitsAndMarks_surviveTheTrip() {
        val habit = HabitEntity("h", "Yoga", "orchid", 2, 4_000, null)
        val mark = HabitMarkEntity("m", "h", "2026-11-25", 4_000, null)

        assertEquals(habit, roundTrip("habit", "h", SyncJson.encodeToString(habit.toPayload()), null))
        assertEquals(mark, roundTrip("habit_mark", "m", SyncJson.encodeToString(mark.toPayload()), null))
    }

    @Test
    fun legacyPinnedRecord_landsOnToday() {
        val task = roundTrip<TaskEntity>("task", "t", """{"title":"x","pinnedToToday":true}""", null)

        assertEquals("2026-10-23", task.dueDate)
        assertEquals(false, task.pinnedToToday)
        assertEquals(Int.MAX_VALUE, task.position)
    }

    @Test
    fun legacyPinnedRecordWithADate_landsOnToday() {
        val task = roundTrip<TaskEntity>(
            "task", "t", """{"title":"IR","notes":null,"dueDate":"2026-11-20","dueKind":"hard","pinnedToToday":true,"doneAt":null}""", null,
        )

        assertEquals("2026-10-23", task.dueDate)
    }

    @Test
    fun legacyDatedRecord_keepsItsDate() {
        val task = roundTrip<TaskEntity>("task", "t", """{"title":"IR","dueDate":"2026-10-20","dueKind":"hard"}""", null)

        assertEquals("2026-10-20", task.dueDate)
    }

    @Test
    fun missingUpdatedAt_fallsBackToWhenItArrived() {
        val item = roundTrip<InboxItemEntity>(
            "inbox_item", "i", """{"text":"pão","createdAt":"2026-10-15T12:00:00Z","source":"app","state":"raw"}""", null,
        )

        assertEquals(9_999, item.updatedAt)
    }

    @Test
    fun unknownKeys_areIgnored() {
        val item = roundTrip<InboxItemEntity>(
            "inbox_item", "i", """{"text":"pão","createdAt":"2026-10-15T12:00:00Z","source":"app","state":"raw","color":"lilac"}""", null,
        )

        assertEquals("pão", item.text)
    }

    @Test
    fun unknownTypeOrBrokenPayload_isUnreadable() {
        assertEquals(Decoded.Unreadable, RemoteDecoder.decode("habit", "h", "{}", null, 0, Today))
        assertEquals(Decoded.Unreadable, RemoteDecoder.decode("task", "t", """{"title":42}""", null, 0, Today))
    }

    @Test
    fun routineTypes_areIgnored() {
        listOf("anchor", "anchor_event", "routine", "routine_log", "day_energy").forEach { type ->
            assertEquals(Decoded.Ignored, RemoteDecoder.decode(type, "x", "{}", null, 0, Today), type)
            assertEquals(Decoded.Ignored, RemoteDecoder.decode(type, "x", "{}", 5_000, 0, Today), type)
        }
        val routineStep = """{"taskId":null,"routineId":"r","plan":"a","order":0,"title":"alongar","energy":"low","doneAt":null}"""
        assertEquals(Decoded.Ignored, RemoteDecoder.decode("step", "s", routineStep, null, 0, Today))
    }

    @Test
    fun taskWithoutPosition_goesToTheEnd() {
        val task = roundTrip<TaskEntity>(
            "task", "t", """{"title":"IR","notes":null,"dueDate":null,"dueKind":null,"pinnedToToday":false,"doneAt":null}""", null,
        )

        assertEquals(false, task.urgent)
        assertEquals(Int.MAX_VALUE, task.position)
    }

    @Test
    fun seriesAndOccurrence_decode() {
        val series = TaskEntity(
            "s", "Remédio", null, null, null, false, null, 1_000, null,
            repeatDays = "2,4", seriesStart = "2026-10-20", seriesEnd = "2026-12-31",
        )
        val stopped = series.copy(id = "s2", repeatDays = "", seriesEnd = null)
        val occurrence = TaskEntity("o", "Remédio", null, "2026-10-22", null, false, null, 1_000, null, seriesId = "s")

        assertEquals(series, roundTrip("task", "s", SyncJson.encodeToString(series.toPayload()), null))
        assertEquals(stopped, roundTrip("task", "s2", SyncJson.encodeToString(stopped.toPayload()), null))
        assertEquals(occurrence, roundTrip("task", "o", SyncJson.encodeToString(occurrence.toPayload()), null))
    }

    @Test
    fun tombstoneWithFullPayload_decodesAsDeletedRow() {
        val task = TaskEntity("o", "Remédio", null, "2026-10-22", null, false, null, 1_000, null, seriesId = "s")

        val row = roundTrip<TaskEntity>("task", "o", SyncJson.encodeToString(task.toPayload()), 7_000)

        assertEquals(7_000L, row.deletedAt)
        assertEquals("s", row.seriesId)
    }

    @Test
    fun emptyReminders_decodeAsNone() {
        val row = roundTrip<TaskEntity>("task", "t", """{"title":"IR","pinnedToToday":false,"reminders":[]}""", null)

        assertEquals(null, row.reminders)
    }
}

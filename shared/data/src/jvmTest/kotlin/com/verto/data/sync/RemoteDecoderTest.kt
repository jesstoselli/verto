package com.verto.data.sync

import com.verto.data.Today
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
        val task = TaskEntity("t", "IR", "notas", "2026-10-20", null, false, 3_000, 4_000, null, urgent = true, position = 2)
        val taskStep = StepEntity("s1", "t", null, null, 2, "abrir site", "low", 5_000, 6_000, null)

        assertEquals(inbox, roundTrip("inbox_item", "i", SyncJson.encodeToString(inbox.toPayload()), null))
        assertEquals(task, roundTrip("task", "t", SyncJson.encodeToString(task.toPayload()), null))
        assertEquals(taskStep, roundTrip("step", "s1", SyncJson.encodeToString(taskStep.toPayload()), null))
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
}

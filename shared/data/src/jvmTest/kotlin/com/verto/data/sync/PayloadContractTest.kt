package com.verto.data.sync

import com.verto.data.db.CategoryEntity
import com.verto.data.db.HabitEntity
import com.verto.data.db.HabitMarkEntity
import com.verto.data.db.InboxItemEntity
import com.verto.data.db.StepEntity
import com.verto.data.db.TaskEntity
import com.verto.data.db.inMemoryVertoDatabase
import com.verto.data.toDomain
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Mirrors SyncEntityCatalog.cs in the Verto API: a missing key there means a rejected push. */
class PayloadContractTest {

    private val required = mapOf(
        "inbox_item" to listOf("text", "createdAt", "source", "state"),
        "task" to listOf("title", "pinnedToToday"),
        "step" to listOf("order", "title", "energy"),
        "category" to listOf("name", "color"),
        "habit" to listOf("name", "color"),
        "habit_mark" to listOf("habitId", "date"),
    )

    private val db = inMemoryVertoDatabase()
    private val store = LocalStore(db)

    @AfterTest
    fun close() = db.close()

    private suspend fun writeOneOfEach() = store.write {
        put(InboxItemEntity("i", "texto", 1_000, "app", "raw", 1_000, null))
        // Legacy columns set on purpose: none of them may leak into what goes out.
        put(TaskEntity("t", "IR", null, "2026-10-20", "hard", true, null, 1_000, null))
        put(StepEntity("s", "t", "r", "c", 0, "abrir site", "hyperfocus", null, 1_000, null))
        put(CategoryEntity("c", "Trabalho", "lagoon", 1_000, null))
        put(HabitEntity("h", "Yoga", "orchid", 0, 1_000, null))
        put(HabitMarkEntity("m", "h", "2026-11-25", 1_000, null))
    }

    @Test
    fun everyPayload_hasTheKeysTheServerRequires() = runTest {
        writeOneOfEach()

        val entries = db.outboxDao().all()
        assertEquals(required.keys, entries.map { it.entityType }.toSet())
        entries.forEach { entry ->
            val payload = Json.parseToJsonElement(entry.payload).jsonObject
            required.getValue(entry.entityType).forEach { key ->
                assertTrue(key in payload, "${entry.entityType} payload is missing $key")
            }
        }
    }

    @Test
    fun legacyTaskFields_goOutNeutral() = runTest {
        writeOneOfEach()

        val task = Json.parseToJsonElement(db.outboxDao().all().single { it.entityType == "task" }.payload).jsonObject
        assertEquals("false", task.getValue("pinnedToToday").jsonPrimitive.content)
        assertEquals(JsonNull, task["dueKind"])
    }

    @Test
    fun legacyStepFields_goOutNeutral() = runTest {
        writeOneOfEach()

        val step = Json.parseToJsonElement(db.outboxDao().all().single { it.entityType == "step" }.payload).jsonObject
        assertEquals("t", step.getValue("taskId").jsonPrimitive.content)
        assertEquals(JsonNull, step["routineId"])
        assertEquals(JsonNull, step["plan"])
        assertEquals("low", step.getValue("energy").jsonPrimitive.content)
    }

    @Test
    fun taskPayload_carriesUrgentAndPosition() {
        val task = TaskEntity("t", "IR", null, null, null, false, null, 1_000, null, urgent = true, position = 3)

        val json = SyncJson.encodeToString(task.toPayload())

        assertTrue(""""urgent":true""" in json, json)
        assertTrue(""""position":3""" in json, json)
    }

    @Test
    fun seriesFields_roundTrip() {
        val series = TaskEntity(
            "s", "Remédio", null, null, null, false, null, 1_000, null,
            repeatDays = "2,4", seriesStart = "2026-10-20", seriesEnd = null,
        )
        val occurrence = TaskEntity("o", "Remédio", null, "2026-10-22", null, false, null, 1_000, null, seriesId = "s")

        val seriesJson = SyncJson.encodeToString(series.toPayload())
        val occurrenceJson = SyncJson.encodeToString(occurrence.toPayload())

        assertTrue(""""repeatDays":[2,4]""" in seriesJson, seriesJson)
        assertTrue(""""seriesStart":"2026-10-20"""" in seriesJson, seriesJson)
        assertTrue(""""seriesId":"s"""" in occurrenceJson, occurrenceJson)
    }

    @Test
    fun reminders_roundTrip() {
        val task = TaskEntity("t", "IR", null, "2026-10-20", null, false, null, 1_000, null, reminders = "morning,evening")

        val json = SyncJson.encodeToString(task.toPayload())

        assertTrue(""""reminders":["morning","evening"]""" in json, json)
        val back = RemoteDecoder.decode("task", "t", json, null, receivedAt = 9_999, today = com.verto.data.Today)
        assertEquals("morning,evening", ((back as Decoded.Row).entity as TaskEntity).reminders)
    }

    @Test
    fun absentReminders_meanNone() {
        val decoded = RemoteDecoder.decode("task", "t", """{"title":"IR","pinnedToToday":false}""", null, receivedAt = 9_999, today = com.verto.data.Today)

        val row = (decoded as Decoded.Row).entity as TaskEntity
        assertEquals(emptySet(), row.toDomain().reminders)
    }

    @Test
    fun taskPayload_carriesItsCategory() {
        val json = Json.parseToJsonElement(SyncJson.encodeToString(TaskEntity("t", "IR", null, null, null, false, null, 1_000, null, categoryId = "c").toPayload())).jsonObject
        assertEquals("c", json["categoryId"]?.jsonPrimitive?.content)
    }
}

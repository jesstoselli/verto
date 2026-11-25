package com.verto.data.db

import androidx.room.useReaderConnection
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.verto.data.sync.LocalStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertNull

class MigrationTest {

    @Test
    fun version1Database_upgradesWithItsRowsAndOutbox() = runTest {
        val file = File.createTempFile("verto-v1", ".db").apply { delete() }
        try {
            createDatabase(file, 1)

            val db = vertoDatabase(file)
            try {
                assertEquals("Fazer IR", db.taskDao().get("t1")?.title)
                assertEquals(listOf("t1"), db.outboxDao().all().map { it.entityId })
                assertEquals(0L, LocalStore(db).cursor())
            } finally {
                db.close()
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun version2Database_upgradesTasksWithUrgentAndPosition() = runTest {
        val file = File.createTempFile("verto-v2", ".db").apply { delete() }
        try {
            createDatabase(file, 2)

            val db = vertoDatabase(file)
            try {
                val task = db.taskDao().get("t1")
                assertEquals("Fazer IR", task?.title)
                assertEquals(false, task?.urgent)
                assertEquals(0, task?.position)
                assertEquals(listOf("t1"), db.outboxDao().all().map { it.entityId })
            } finally {
                db.close()
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun version3Database_dropsRoutinesKeepsTasks() = runTest {
        val file = File.createTempFile("verto-v3", ".db").apply { delete() }
        try {
            createDatabase(file, 3) {
                execSQL(
                    "INSERT INTO steps (id, taskId, routineId, plan, position, title, energy, doneAt, updatedAt, deletedAt) " +
                        "VALUES ('s1', 't1', NULL, NULL, 0, 'juntar recibos', 'low', NULL, 1000, NULL)",
                )
                execSQL(
                    "INSERT INTO steps (id, taskId, routineId, plan, position, title, energy, doneAt, updatedAt, deletedAt) " +
                        "VALUES ('s2', NULL, 'r1', 'a', 0, 'alongar', 'low', NULL, 1000, NULL)",
                )
                execSQL("INSERT INTO anchors (id, name, windowStart, windowEnd, updatedAt, deletedAt) VALUES ('a1', 'Almocei', '12:00', '14:00', 1000, NULL)")
            }

            val db = vertoDatabase(file)
            try {
                assertEquals("Fazer IR", db.taskDao().get("t1")?.title)
                assertEquals(listOf("s1"), db.stepDao().forTask("t1").map { it.id })
                assertNull(db.stepDao().get("s2"))
                assertEquals(emptyList(), tablesNamed(db, "anchors", "anchor_events", "routines", "routine_logs", "day_energy"))
                // Removing the routines locally must not reach the server as deletions.
                assertEquals(listOf("task" to "t1"), db.outboxDao().all().map { it.entityType to it.entityId })
            } finally {
                db.close()
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun version4Database_upgradesWithSeriesColumnsNull() = runTest {
        val file = File.createTempFile("verto-v4", ".db").apply { delete() }
        try {
            createDatabase(file, 4)

            val db = vertoDatabase(file)
            try {
                val task = db.taskDao().get("t1")
                assertEquals("Fazer IR", task?.title)
                assertNull(task?.repeatDays)
                assertNull(task?.seriesStart)
                assertNull(task?.seriesEnd)
                assertNull(task?.seriesId)
                assertEquals(listOf("t1"), db.outboxDao().all().map { it.entityId })
            } finally {
                db.close()
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun version5Database_gainsTheSeriesIndex() = runTest {
        val file = File.createTempFile("verto-v5", ".db").apply { delete() }
        try {
            createDatabase(file, 5)

            val db = vertoDatabase(file)
            try {
                assertEquals("Fazer IR", db.taskDao().get("t1")?.title)
                val indexes = db.useReaderConnection { connection ->
                    connection.usePrepared("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'tasks'") { statement ->
                        buildList { while (statement.step()) add(statement.getText(0)) }
                    }
                }
                assertTrue(indexes.any { "seriesId" in it }, "indexes: $indexes")
            } finally {
                db.close()
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun version8Database_gainsCategories_tasksStayUncategorised() = runTest {
        val file = File.createTempFile("verto-v8", ".db").apply { delete() }
        try {
            createDatabase(file, 8)

            val db = vertoDatabase(file)
            try {
                val task = db.taskDao().get("t1")
                assertEquals("Fazer IR", task?.title)
                assertNull(task?.categoryId)
                assertEquals(emptyList(), db.categoryDao().observeActive().first())
                assertEquals(listOf("t1"), db.outboxDao().all().map { it.entityId })
            } finally {
                db.close()
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun version7Database_dropsTheRoutineStepIndex_keepsTheRows() = runTest {
        val file = File.createTempFile("verto-v7", ".db").apply { delete() }
        try {
            createDatabase(file, 7)

            val db = vertoDatabase(file)
            try {
                assertEquals("Fazer IR", db.taskDao().get("t1")?.title)
                val indexes = db.useReaderConnection { connection ->
                    connection.usePrepared("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'steps'") { statement ->
                        buildList { while (statement.step()) add(statement.getText(0)) }
                    }
                }
                assertTrue(indexes.none { "routineId" in it }, "indexes: $indexes")
                assertTrue(indexes.any { "taskId" in it }, "indexes: $indexes")
            } finally {
                db.close()
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun version11Database_gainsEmptyHabitTables_keepsTasks() = runTest {
        val file = File.createTempFile("verto-v11", ".db").apply { delete() }
        try {
            createDatabase(file, 11)

            val db = vertoDatabase(file)
            try {
                assertEquals("Fazer IR", db.taskDao().get("t1")?.title)
                assertTrue(db.habitDao().observeActive().first().isEmpty())
                assertTrue(db.habitDao().observeLiveMarks().first().isEmpty())
            } finally {
                db.close()
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun version10Database_gainsReminderTimeNull() = runTest {
        val file = File.createTempFile("verto-v10", ".db").apply { delete() }
        try {
            createDatabase(file, 10)

            val db = vertoDatabase(file)
            try {
                val task = db.taskDao().get("t1")
                assertEquals("Fazer IR", task?.title)
                assertNull(task?.reminderTime)
            } finally {
                db.close()
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun version9Database_gainsRepeatKindAndEveryNull() = runTest {
        val file = File.createTempFile("verto-v9", ".db").apply { delete() }
        try {
            createDatabase(file, 9)

            val db = vertoDatabase(file)
            try {
                val task = db.taskDao().get("t1")
                assertEquals("Fazer IR", task?.title)
                assertNull(task?.repeatKind)
                assertNull(task?.repeatEvery)
            } finally {
                db.close()
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun version6Database_gainsRemindersNull() = runTest {
        val file = File.createTempFile("verto-v6", ".db").apply { delete() }
        try {
            createDatabase(file, 6)

            val db = vertoDatabase(file)
            try {
                val task = db.taskDao().get("t1")
                assertEquals("Fazer IR", task?.title)
                assertNull(task?.reminders)
                assertEquals(listOf("t1"), db.outboxDao().all().map { it.entityId })
            } finally {
                db.close()
            }
        } finally {
            file.delete()
        }
    }

    private suspend fun tablesNamed(db: VertoDatabase, vararg names: String): List<String> =
        db.useReaderConnection { connection ->
            connection.usePrepared("SELECT name FROM sqlite_master WHERE type = 'table'") { statement ->
                buildList { while (statement.step()) add(statement.getText(0)) }
            }
        }.filter { it in names }

    /** Builds the exact database an earlier version shipped, from its exported schema, with one task in it. */
    private fun createDatabase(file: File, version: Int, seed: SQLiteConnection.() -> Unit = {}) {
        val schema = Json.parseToJsonElement(File("schemas/com.verto.data.db.VertoDatabase/$version.json").readText())
            .jsonObject.getValue("database").jsonObject
        val connection = BundledSQLiteDriver().open(file.absolutePath)
        try {
            schema.getValue("entities").jsonArray.forEach { entity ->
                val table = entity.jsonObject.getValue("tableName").jsonPrimitive.content
                fun sql(raw: String) = raw.replace("\${TABLE_NAME}", table)
                connection.execSQL(sql(entity.jsonObject.getValue("createSql").jsonPrimitive.content))
                entity.jsonObject["indices"]?.jsonArray?.forEach { index ->
                    connection.execSQL(sql(index.jsonObject.getValue("createSql").jsonPrimitive.content))
                }
            }
            schema.getValue("setupQueries").jsonArray.forEach { connection.execSQL(it.jsonPrimitive.content) }
            connection.execSQL(
                "INSERT INTO tasks (id, title, notes, dueDate, dueKind, pinnedToToday, doneAt, updatedAt, deletedAt) " +
                    "VALUES ('t1', 'Fazer IR', NULL, NULL, NULL, 1, NULL, 1000, NULL)",
            )
            connection.execSQL(
                "INSERT INTO outbox (entityType, entityId, payload, deletedAt, clientUpdatedAt) " +
                    "VALUES ('task', 't1', '{}', NULL, 1000)",
            )
            connection.seed()
            connection.execSQL("PRAGMA user_version = $version")
        } finally {
            connection.close()
        }
    }
}

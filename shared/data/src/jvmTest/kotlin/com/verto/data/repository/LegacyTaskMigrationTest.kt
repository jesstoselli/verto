package com.verto.data.repository

import androidx.room.execSQL
import androidx.room.useWriterConnection
import com.verto.data.DataGraph
import com.verto.data.TestZone
import com.verto.data.ZoneProvider
import com.verto.data.db.TaskEntity
import com.verto.data.localAt
import com.verto.data.sync.LocalStore
import com.verto.domain.SettingsSource
import com.verto.domain.VertoSettings
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LegacyTaskMigrationTest {

    // 23 Oct 10:00 in São Paulo: the logical day is 2026-10-23.
    private val graph = DataGraph(localAt(23, 10))
    private val migration = LegacyTaskMigration(graph.store, graph.clock, ZoneProvider { TestZone }, SettingsSource { VertoSettings() })

    @AfterTest
    fun close() = graph.db.close()

    private suspend fun legacy(
        id: String,
        dueDate: String? = null,
        pinned: Boolean = false,
        kind: String? = null,
        position: Int = 0,
        title: String = id,
    ) {
        graph.db.taskDao().upsert(TaskEntity(id, title, null, dueDate, kind, pinned, null, 1_000, null, false, position))
    }

    private suspend fun task(id: String) = graph.db.taskDao().get(id)!!

    private suspend fun sql(statement: String) = graph.db.useWriterConnection { it.execSQL(statement) }

    @Test
    fun pinnedWithoutDate_landsOnToday() = runTest {
        legacy("a", pinned = true)

        migration.run()

        assertEquals("2026-10-23", task("a").dueDate)
        assertEquals(false, task("a").pinnedToToday)
    }

    @Test
    fun pinnedWithFutureDate_landsOnToday() = runTest {
        legacy("a", dueDate = "2026-11-20", pinned = true, kind = "hard")

        migration.run()

        assertEquals("2026-10-23", task("a").dueDate)
        assertNull(task("a").dueKind)
    }

    @Test
    fun datedNotPinned_keepsDate_notUrgent() = runTest {
        legacy("a", dueDate = "2026-10-30", kind = "soft")

        migration.run()

        assertEquals("2026-10-30", task("a").dueDate)
        assertEquals(false, task("a").urgent)
        assertNull(task("a").dueKind)
    }

    @Test
    fun neither_goesToSemPressa() = runTest {
        legacy("a")

        migration.run()

        assertNull(task("a").dueDate)
    }

    @Test
    fun positions_followTheOldOrder() = runTest {
        legacy("a", dueDate = "2026-10-23", position = 7)
        legacy("b", dueDate = "2026-10-23", position = 7)
        legacy("c", dueDate = "2026-10-24", position = 7)
        legacy("d", pinned = true, position = 7)
        legacy("e", position = 7)

        migration.run()

        assertEquals(listOf(0, 1, 2), listOf("a", "b", "d").map { task(it).position })
        assertEquals(0, task("c").position)
        assertEquals(0, task("e").position)
    }

    @Test
    fun sameOldDate_keepsTitleOrder_notIdOrder() = runTest {
        legacy("z", dueDate = "2026-10-23", title = "Arrumar")
        legacy("m", dueDate = "2026-10-23", title = "Banco")
        legacy("a", dueDate = "2026-10-23", title = "Correio")

        migration.run()

        assertEquals(listOf(0, 1, 2), listOf("z", "m", "a").map { task(it).position })
    }

    @Test
    fun changes_areQueued() = runTest {
        legacy("a", pinned = true)
        legacy("b", dueDate = "2026-10-30", position = 0)

        migration.run()

        // Even "b", already in shape, goes out: the server may hold it without a position.
        assertEquals(setOf("a", "b"), graph.db.outboxDao().all().map { it.entityId }.toSet())
    }

    @Test
    fun failedRun_leavesTheFlagUnset_soTheNextRunRetries() = runTest {
        legacy("a", pinned = true)
        sql("CREATE TRIGGER fail_update BEFORE UPDATE ON tasks BEGIN SELECT RAISE(ABORT, 'disk full'); END")

        assertFails { migration.run() }
        assertNull(graph.db.syncStateDao().get(LocalStore.LIST_FIRST_MIGRATED))

        sql("DROP TRIGGER fail_update")
        migration.run()

        assertEquals("2026-10-23", task("a").dueDate)
    }

    @Test
    fun secondRun_doesNothing() = runTest {
        legacy("a", pinned = true)
        migration.run()
        graph.db.outboxDao().deleteSent(graph.db.outboxDao().all().map { it.seq })
        legacy("b", pinned = true)

        migration.run()

        assertTrue(graph.db.outboxDao().all().isEmpty())
        assertEquals(true, task("b").pinnedToToday)
    }
}

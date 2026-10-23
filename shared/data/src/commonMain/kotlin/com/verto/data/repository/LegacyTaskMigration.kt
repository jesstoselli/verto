package com.verto.data.repository

import com.verto.data.ZoneProvider
import com.verto.data.db.SyncStateEntity
import com.verto.data.db.TaskEntity
import com.verto.data.sync.LocalStore
import com.verto.domain.SettingsSource
import com.verto.domain.rules.LogicalDay
import kotlin.time.Clock

/** Moves tasks from the pin-and-kind model onto plain dates plus a per-date order. */
class LegacyTaskMigration(
    private val store: LocalStore,
    private val clock: Clock,
    private val zones: ZoneProvider,
    private val settings: SettingsSource,
) {
    /** Runs once (flag "list_first_migrated" in sync_state); later calls do nothing. */
    suspend fun run() {
        if (store.db.syncStateDao().get(LocalStore.LIST_FIRST_MIGRATED) != null) return
        val now = clock.now()
        val today = LogicalDay.of(now, zones.current(), settings.current().dayStartsAt).toString()
        val tasks = store.db.taskDao().active()
        // One transaction: the flag and the rewritten rows land together, so a crash retries cleanly.
        store.write {
            val byNewDate = tasks.groupBy { if (it.pinnedToToday) today else it.dueDate }
            for ((newDate, group) in byNewDate) {
                // The old "Hoje" sorted by date (undated last), then title; ids are random, so they only break exact ties.
                val ordered = group.sortedWith(
                    compareBy<TaskEntity, String?>(nullsLast()) { it.dueDate }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
                        .thenBy { it.id },
                )
                ordered.forEachIndexed { index, task ->
                    val migrated = task.copy(
                        dueDate = newDate,
                        dueKind = null,
                        pinnedToToday = false,
                        position = index,
                    )
                    // Queued even when unchanged: the server may hold this record without a position, and
                    // another install would read it back as Int.MAX_VALUE.
                    put(migrated.copy(updatedAt = now.toEpochMilliseconds()))
                }
            }
            store.db.syncStateDao().put(SyncStateEntity(LocalStore.LIST_FIRST_MIGRATED, "1"))
        }
    }
}

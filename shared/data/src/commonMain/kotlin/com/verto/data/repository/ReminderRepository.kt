package com.verto.data.repository

import kotlinx.datetime.LocalTime
import com.verto.data.ZoneProvider
import com.verto.data.db.SyncStateEntity
import com.verto.data.sync.LocalStore
import com.verto.data.sync.SyncJson
import com.verto.data.toDomain
import com.verto.domain.SettingsSource
import com.verto.domain.model.ReminderPeriod
import com.verto.domain.rules.ReminderRules
import com.verto.domain.rules.ReminderSlot
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

/** What a reminder notification shows, read from the task at the moment it fires. */
data class ReminderNotice(
    val taskId: String,
    val title: String,
    val stepsLeft: Int,
    val stepsTotal: Int,
    val dueDate: LocalDate,
    val urgent: Boolean,
    /** Set for a timed reminder's notice, which says the time. */
    val reminderTime: LocalTime? = null,
)

/**
 * Turns tasks into reminder slots and hands each slot out at most once. The fired log is local on
 * purpose: every phone notifies on its own, so it never syncs.
 */
class ReminderRepository(
    private val store: LocalStore,
    private val clock: Clock,
    private val zones: ZoneProvider,
    private val settings: SettingsSource,
) {
    private val taskDao = store.db.taskDao()
    private val stepDao = store.db.stepDao()
    private val stateDao = store.db.syncStateDao()

    /** Series templates are in the list on purpose: [ReminderRules] is what knows to skip them. */
    suspend fun upcoming(): List<ReminderSlot> {
        val fired = readFired()
        val tasks = taskDao.active().map { it.toDomain() }
        return ReminderRules.upcoming(tasks, settings.current(), clock.now(), zones.current())
            .filter { it.key !in fired }
    }

    /**
     * Slots whose time passed within [margin] but that are still owed and not yet fired: an inexact alarm
     * may land minutes after its time, and a reschedule in between must not drop it.
     */
    suspend fun recentDue(margin: Duration = RECENT_MARGIN): List<ReminderSlot> {
        val now = clock.now()
        val zone = zones.current()
        val today = now.toLocalDateTime(zone).date
        val fired = readFired()
        val tasks = taskDao.active().map { it.toDomain() }.associateBy { it.id }
        return ReminderRules.between(tasks.values.toList(), settings.current(), now - margin, now, zone)
            .filter { it.key !in fired && ReminderRules.stillDue(tasks[it.taskId], it.date, it.period, today) }
    }

    /**
     * Re-checks the slot against the task as it is now and marks it fired in the same transaction, so two
     * alarms for one slot (a reschedule racing a firing) notify once.
     */
    suspend fun claim(taskId: String, date: LocalDate, period: ReminderPeriod): ReminderNotice? {
        val today = clock.now().toLocalDateTime(zones.current()).date
        return store.write {
            val task = taskDao.get(taskId)?.takeIf { it.deletedAt == null }?.toDomain()
            if (task == null || !ReminderRules.stillDue(task, date, period, today)) return@write null
            val key = ReminderSlot(taskId, date, period, clock.now()).key
            val fired = readFired()
            if (key in fired) return@write null
            val yesterday = today.minus(1, DateTimeUnit.DAY)
            val kept = fired.filter { firedDate(it)?.let { d -> d >= yesterday } ?: false }.toSet() + key
            stateDao.put(SyncStateEntity(FIRED, SyncJson.encodeToString(KEYS, kept.sorted())))
            val steps = stepDao.forTask(taskId)
            ReminderNotice(
                taskId = task.id,
                title = task.title,
                stepsLeft = steps.count { it.doneAt == null },
                stepsTotal = steps.size,
                dueDate = checkNotNull(task.dueDate),
                urgent = task.urgent,
                reminderTime = task.reminderTime,
            )
        }
    }

    private suspend fun readFired(): Set<String> =
        stateDao.get(FIRED)?.let { SyncJson.decodeFromString(KEYS, it).toSet() } ?: emptySet()

    // Keys are "taskId|date|period"; the date is read from the end so an id can never shift it.
    private fun firedDate(key: String): LocalDate? {
        val parts = key.split('|')
        if (parts.size < 3) return null
        return runCatching { LocalDate.parse(parts[parts.size - 2]) }.getOrNull()
    }

    internal companion object {
        const val FIRED = "reminders_fired"
        val RECENT_MARGIN = 2.hours
        private val KEYS = ListSerializer(String.serializer())
    }
}

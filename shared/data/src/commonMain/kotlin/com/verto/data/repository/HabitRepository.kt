package com.verto.data.repository

import com.verto.data.DeterministicIds
import com.verto.data.IdGenerator
import com.verto.data.db.HabitEntity
import com.verto.data.db.HabitMarkEntity
import com.verto.data.sync.LocalStore
import com.verto.domain.model.CategoryColor
import com.verto.domain.model.Habit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate
import kotlin.time.Clock

class HabitRepository(
    private val store: LocalStore,
    private val clock: Clock,
    private val ids: IdGenerator,
) {
    private val habitDao = store.db.habitDao()

    fun observeHabits(): Flow<List<Habit>> =
        habitDao.observeActive().map { rows -> rows.map { Habit(it.id, it.name, CategoryColor.fromWire(it.color)) } }

    /** The days each live habit was done, by habit id; a habit with none is absent. */
    fun observeMarks(): Flow<Map<String, Set<LocalDate>>> = habitDao.observeLiveMarks().map { rows ->
        rows.groupBy({ it.habitId }, { LocalDate.parse(it.date) }).mapValues { it.value.toSet() }
    }

    /** Creates at the end of the list when [id] is null, otherwise renames and recolours. Returns the id. */
    suspend fun save(id: String?, name: String, color: CategoryColor): String {
        require(name.isNotBlank()) { "A habit needs a name" }
        val habitId = id ?: ids.newId()
        val nowMs = clock.now().toEpochMilliseconds()
        store.write {
            val existing = id?.let { habitDao.get(it) }
            // A colour from a newer build reads as its fallback here; a rename must not overwrite it with that fallback.
            val wire = existing?.color?.takeIf { CategoryColor.fromWire(it) == color } ?: color.wire
            val position = existing?.position ?: ((habitDao.maxPosition() ?: -1) + 1)
            put(HabitEntity(habitId, name.trim(), wire, position, nowMs, null))
        }
        return habitId
    }

    /** Marks [date] done, or undoes it. The same id comes back on a re-mark, so devices never duplicate a day. */
    suspend fun toggle(habitId: String, date: LocalDate) {
        val nowMs = clock.now().toEpochMilliseconds()
        val id = DeterministicIds.of("habit_mark", habitId, date.toString())
        store.write {
            val mark = habitDao.getMark(id)
            val done = mark != null && mark.deletedAt == null
            put(HabitMarkEntity(id, habitId, date.toString(), nowMs, if (done) nowMs else null))
        }
    }

    /** The marks go too, so a deleted habit leaves nothing behind on any device. */
    suspend fun delete(id: String) {
        val nowMs = clock.now().toEpochMilliseconds()
        store.write {
            habitDao.liveMarksOf(id).forEach { put(it.copy(deletedAt = nowMs, updatedAt = nowMs)) }
            habitDao.get(id)?.let { put(it.copy(deletedAt = nowMs, updatedAt = nowMs)) }
        }
    }
}

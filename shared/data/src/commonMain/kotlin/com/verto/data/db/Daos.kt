package com.verto.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface InboxDao {
    @Query("SELECT * FROM inbox_items WHERE deletedAt IS NULL ORDER BY createdAt DESC")
    fun observeActive(): Flow<List<InboxItemEntity>>

    @Query("SELECT * FROM inbox_items WHERE deletedAt IS NULL")
    suspend fun active(): List<InboxItemEntity>

    @Query("SELECT * FROM inbox_items WHERE id = :id")
    suspend fun get(id: String): InboxItemEntity?

    @Upsert
    suspend fun upsert(entity: InboxItemEntity)
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks WHERE deletedAt IS NULL ORDER BY title COLLATE NOCASE")
    fun observeActive(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE deletedAt IS NULL")
    suspend fun active(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun get(id: String): TaskEntity?

    // "IS" so a null date matches the undated ("Sem pressa") group too; series records are undated but never listed.
    // "repeatDays IS NULL" is TaskEntity.isSeries in SQL: series records never take a place in a day.
    @Query("SELECT MAX(position) FROM tasks WHERE deletedAt IS NULL AND repeatDays IS NULL AND dueDate IS :dueDate AND id != :excludingId")
    suspend fun maxPositionOn(dueDate: String?, excludingId: String): Int?

    @Query("SELECT * FROM tasks WHERE deletedAt IS NULL AND seriesId = :seriesId")
    suspend fun occurrencesOf(seriesId: String): List<TaskEntity>

    @Query("SELECT seriesId, dueDate FROM tasks WHERE deletedAt IS NOT NULL AND seriesId IS NOT NULL AND dueDate IS NOT NULL")
    fun observeDeletedOccurrences(): Flow<List<DeletedOccurrence>>

    @Upsert
    suspend fun upsert(entity: TaskEntity)
}

@Dao
interface StepDao {
    @Query("SELECT * FROM steps WHERE deletedAt IS NULL AND taskId IS NOT NULL ORDER BY position")
    fun observeActive(): Flow<List<StepEntity>>

    @Query("SELECT * FROM steps WHERE id = :id")
    suspend fun get(id: String): StepEntity?

    @Query("SELECT * FROM steps WHERE taskId = :taskId AND deletedAt IS NULL ORDER BY position")
    suspend fun forTask(taskId: String): List<StepEntity>

    @Upsert
    suspend fun upsert(entity: StepEntity)
}

@Dao
interface OutboxDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueue(entry: OutboxEntity)

    @Query("SELECT * FROM outbox ORDER BY seq")
    suspend fun all(): List<OutboxEntity>

    @Query("SELECT * FROM outbox ORDER BY seq LIMIT :limit")
    suspend fun oldest(limit: Int): List<OutboxEntity>

    // REPLACE gives a rewritten record a new seq, so deleting by seq never drops an edit made after the read.
    @Query("DELETE FROM outbox WHERE seq IN (:seqs)")
    suspend fun deleteSent(seqs: List<Long>)

    @Query("SELECT EXISTS(SELECT 1 FROM outbox WHERE entityType = :entityType AND entityId = :entityId)")
    suspend fun hasPending(entityType: String, entityId: String): Boolean

    @Query("SELECT COUNT(*) FROM outbox")
    fun observeSize(): Flow<Int>
}

@Dao
interface SyncStateDao {
    @Query("SELECT value FROM sync_state WHERE name = :name")
    suspend fun get(name: String): String?

    @Upsert
    suspend fun put(row: SyncStateEntity)
}

/** Where a tombstoned occurrence sat: enough for the missed trace, which must not skip over it. */
data class DeletedOccurrence(val seriesId: String, val dueDate: String)

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories WHERE deletedAt IS NULL ORDER BY name COLLATE NOCASE")
    fun observeActive(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun get(id: String): CategoryEntity?

    @Upsert
    suspend fun upsert(entity: CategoryEntity)
}

@Dao
interface HabitDao {
    @Query("SELECT * FROM habits WHERE deletedAt IS NULL ORDER BY position, name COLLATE NOCASE")
    fun observeActive(): Flow<List<HabitEntity>>

    @Query("SELECT * FROM habits WHERE id = :id")
    suspend fun get(id: String): HabitEntity?

    @Query("SELECT MAX(position) FROM habits WHERE deletedAt IS NULL")
    suspend fun maxPosition(): Int?

    @Upsert
    suspend fun upsert(entity: HabitEntity)

    @Query("SELECT * FROM habit_marks WHERE deletedAt IS NULL")
    fun observeLiveMarks(): Flow<List<HabitMarkEntity>>

    @Query("SELECT * FROM habit_marks WHERE id = :id")
    suspend fun getMark(id: String): HabitMarkEntity?

    @Query("SELECT * FROM habit_marks WHERE habitId = :habitId AND deletedAt IS NULL")
    suspend fun liveMarksOf(habitId: String): List<HabitMarkEntity>

    @Upsert
    suspend fun upsertMark(entity: HabitMarkEntity)
}

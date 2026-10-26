package com.verto.data.repository

import com.verto.data.IdGenerator
import com.verto.data.db.CategoryEntity
import com.verto.data.sync.LocalStore
import com.verto.data.toDomain
import com.verto.domain.model.Category
import com.verto.domain.model.CategoryColor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.time.Clock

class CategoryRepository(
    private val store: LocalStore,
    private val clock: Clock,
    private val ids: IdGenerator,
) {
    private val categoryDao = store.db.categoryDao()

    fun observeCategories(): Flow<List<Category>> = categoryDao.observeActive().map { rows -> rows.map { it.toDomain() } }

    /** Creates when [id] is null, otherwise renames and recolours. Returns the id. */
    suspend fun save(id: String?, name: String, color: CategoryColor): String {
        require(name.isNotBlank()) { "A category needs a name" }
        val categoryId = id ?: ids.newId()
        val nowMs = clock.now().toEpochMilliseconds()
        store.write { put(CategoryEntity(categoryId, name.trim(), color.wire, nowMs, null)) }
        return categoryId
    }

    // Tasks keep the id: a deleted category simply stops resolving, so they show as uncategorised.
    suspend fun delete(id: String) {
        val nowMs = clock.now().toEpochMilliseconds()
        store.write {
            categoryDao.get(id)?.let { put(it.copy(deletedAt = nowMs, updatedAt = nowMs)) }
        }
    }
}

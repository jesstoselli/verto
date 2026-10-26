package com.verto.data.repository

import com.verto.data.DataGraph
import com.verto.domain.model.CategoryColor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CategoryRepositoryTest {

    private val graph = DataGraph()
    private val categories = graph.categories

    @AfterTest
    fun close() = graph.db.close()

    private suspend fun queued(): Set<String> = graph.db.outboxDao().all().map { it.entityId }.toSet()

    @Test
    fun save_createsAndLists_byName() = runTest {
        categories.save(null, "Trabalho", CategoryColor.Lagoon)
        categories.save(null, "  casa ", CategoryColor.Orchid)

        val listed = categories.observeCategories().first()
        assertEquals(listOf("casa", "Trabalho"), listed.map { it.name })
        assertEquals(CategoryColor.Orchid, listed.first().color)
    }

    @Test
    fun save_existing_renamesAndRecolours_andQueuesIt() = runTest {
        val id = categories.save(null, "Trabalho", CategoryColor.Lagoon)
        graph.db.outboxDao().deleteSent(graph.db.outboxDao().all().map { it.seq })

        categories.save(id, "Escritório", CategoryColor.Violet)

        val category = categories.observeCategories().first().single()
        assertEquals("Escritório", category.name)
        assertEquals(CategoryColor.Violet, category.color)
        assertEquals(setOf(id), queued())
    }

    @Test
    fun blankName_isRefused() = runTest {
        assertFailsWith<IllegalArgumentException> { categories.save(null, "  ", CategoryColor.Blue) }
    }

    @Test
    fun delete_hidesIt_queuesATombstone_andLeavesTasksAlone() = runTest {
        val id = categories.save(null, "Trabalho", CategoryColor.Lagoon)
        val task = graph.tasks.save(TaskDraft(null, "Relatório", categoryId = id))

        categories.delete(id)

        assertTrue(categories.observeCategories().first().isEmpty())
        assertNotNull(graph.db.outboxDao().all().single { it.entityId == id }.deletedAt)
        // The task keeps the id; with no live category behind it, it shows as uncategorised.
        assertEquals(id, graph.tasks.draftFor(task)!!.categoryId)
    }

    @Test
    fun rename_keepsAColourThisBuildDoesNotKnow() = runTest {
        val id = categories.save(null, "Trabalho", CategoryColor.Lagoon)
        graph.db.categoryDao().upsert(graph.db.categoryDao().get(id)!!.copy(color = "amber"))

        categories.save(id, "Escritório", CategoryColor.fromWire("amber"))

        val row = graph.db.categoryDao().get(id)!!
        assertEquals("Escritório", row.name)
        assertEquals("amber", row.color)
    }

    @Test
    fun recolour_replacesAnUnknownColour() = runTest {
        val id = categories.save(null, "Trabalho", CategoryColor.Lagoon)
        graph.db.categoryDao().upsert(graph.db.categoryDao().get(id)!!.copy(color = "amber"))

        categories.save(id, "Trabalho", CategoryColor.Violet)

        assertEquals("violet", graph.db.categoryDao().get(id)!!.color)
    }
}

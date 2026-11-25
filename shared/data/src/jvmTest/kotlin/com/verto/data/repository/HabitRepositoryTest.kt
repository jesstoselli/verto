package com.verto.data.repository

import com.verto.data.DataGraph
import com.verto.data.DeterministicIds
import com.verto.domain.model.CategoryColor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class HabitRepositoryTest {

    private val graph = DataGraph()
    private val habits = graph.habits
    private val outbox = graph.db.outboxDao()

    @AfterTest
    fun close() = graph.db.close()

    private fun nov(day: Int) = LocalDate(2026, 11, day)

    @Test
    fun save_createsInOrder_andRenames() = runTest {
        val yoga = habits.save(null, "Yoga", CategoryColor.Orchid)
        habits.save(null, "  Ler ", CategoryColor.Blue)

        habits.save(yoga, "Yoga em casa", CategoryColor.Lagoon)

        val listed = habits.observeHabits().first()
        assertEquals(listOf("Yoga em casa", "Ler"), listed.map { it.name })
        assertEquals(CategoryColor.Lagoon, listed.first().color)
    }

    @Test
    fun blankName_isRefused() = runTest {
        assertFailsWith<IllegalArgumentException> { habits.save(null, " ", CategoryColor.Blue) }
    }

    @Test
    fun toggle_marksUnmarksAndMarksAgain_underOneIdPerDay() = runTest {
        val yoga = habits.save(null, "Yoga", CategoryColor.Orchid)
        val id = DeterministicIds.of("habit_mark", yoga, "2026-11-25")

        habits.toggle(yoga, nov(25))
        assertEquals(setOf(nov(25)), habits.observeMarks().first().getValue(yoga))
        assertTrue(outbox.all().any { it.entityType == "habit_mark" && it.entityId == id && it.deletedAt == null })

        habits.toggle(yoga, nov(25))
        assertEquals(null, habits.observeMarks().first()[yoga])
        assertNotNull(outbox.all().single { it.entityId == id }.deletedAt)

        habits.toggle(yoga, nov(25))
        assertEquals(setOf(nov(25)), habits.observeMarks().first().getValue(yoga))
    }

    @Test
    fun delete_takesTheMarksAlong() = runTest {
        val yoga = habits.save(null, "Yoga", CategoryColor.Orchid)
        habits.toggle(yoga, nov(24))
        habits.toggle(yoga, nov(25))

        habits.delete(yoga)

        assertTrue(habits.observeHabits().first().isEmpty())
        assertTrue(habits.observeMarks().first().isEmpty())
        assertEquals(2, outbox.all().count { it.entityType == "habit_mark" && it.deletedAt != null })
    }
}

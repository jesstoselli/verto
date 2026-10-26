package com.verto.data.reminders

import com.verto.data.DataGraph
import com.verto.data.TestZone
import com.verto.data.localAt
import com.verto.data.repository.ReminderRepository
import com.verto.data.repository.StepDraft
import com.verto.data.repository.TaskDraft
import com.verto.domain.model.ReminderPeriod
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReminderActionsTest {

    private val graph = DataGraph(localAt(23, 9, 5))
    private val tasks = graph.tasks
    private var notificationsOn = true
    private val actions = ReminderActions(
        ReminderRepository(graph.store, graph.clock, { TestZone }, { graph.settings }),
        tasks,
        { notificationsOn },
    )

    @AfterTest
    fun close() = graph.db.close()

    private val today = LocalDate(2026, 10, 23)

    private suspend fun morningAndEvening(): String = tasks.save(
        TaskDraft(
            null,
            "Fazer IR",
            dueDate = today,
            reminders = setOf(ReminderPeriod.Morning, ReminderPeriod.Evening),
            steps = listOf(StepDraft(null, "abrir site"), StepDraft(null, "enviar")),
        ),
    )

    @Test
    fun feitoAction_finishesTask_andLaterSlotsSkip() = runTest {
        val id = morningAndEvening()

        assertNotNull(actions.onFire(id, today, ReminderPeriod.Morning))
        actions.onDone(id)

        assertNull(actions.onFire(id, today, ReminderPeriod.Evening))
        assertTrue(tasks.draftFor(id)!!.done)
        assertTrue(graph.db.stepDao().forTask(id).all { it.doneAt != null })
    }

    // Claiming would burn the slot for nothing: nobody sees a notification that can't be posted.
    @Test
    fun onFire_withNotificationsOff_leavesTheSlotUnclaimed() = runTest {
        val id = morningAndEvening()
        notificationsOn = false

        assertNull(actions.onFire(id, today, ReminderPeriod.Morning))

        notificationsOn = true
        assertNotNull(actions.onFire(id, today, ReminderPeriod.Morning))
    }

    @Test
    fun finished_picksDoneDeletedAndMissingTasks() = runTest {
        val open = morningAndEvening()
        val done = morningAndEvening().also { tasks.setDone(it, true) }
        val deleted = morningAndEvening().also { tasks.delete(it) }

        assertEquals(setOf(done, deleted, "gone"), actions.finished(listOf(open, done, deleted, "gone")))
    }
}

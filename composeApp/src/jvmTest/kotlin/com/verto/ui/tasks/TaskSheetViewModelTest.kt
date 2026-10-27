package com.verto.ui.tasks

import androidx.room.execSQL
import androidx.room.useWriterConnection
import com.verto.data.repository.StepDraft
import com.verto.data.repository.TaskDraft
import com.verto.domain.model.CategoryColor
import com.verto.domain.model.InboxSource
import com.verto.domain.model.InboxState
import com.verto.domain.model.ReminderPeriod
import com.verto.domain.model.RepeatKind
import com.verto.ui.ViewModelTest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TaskSheetViewModelTest : ViewModelTest() {

    private val day = LocalDate(2026, 10, 16)

    // The graph starts on Thursday, Oct 15.
    private val today = LocalDate(2026, 10, 15)

    private fun oct(day: Int) = LocalDate(2026, 10, day)

    private var notificationsAllowed = true

    private fun viewModel(args: TaskSheetArgs) = track(
        TaskSheetViewModel(
            args, today, graph.tasks, graph.series, graph.inbox,
            categories = graph.categories,
            settings = graph.settings,
            permission = { notificationsAllowed },
            reminders = graph.scheduler,
        ),
    )

    private suspend fun gymSeries(vararg days: DayOfWeek): String = graph.series.createSeries(
        TaskDraft(null, "Academia", steps = listOf(StepDraft(null, "alongar"))),
        days.toSet(),
        start = today,
        today = today,
    )

    private suspend fun occurrence(seriesId: String, date: LocalDate): String =
        graph.tasks.observeTasks().first().single { it.seriesId == seriesId && it.dueDate == date }.id

    private suspend fun visible() = graph.tasks.observeTasks().first().filter { !it.isSeries }

    @Test
    fun newTask_savesTitleDateUrgentAndSteps() = runTest {
        val vm = viewModel(TaskSheetArgs(initialDate = day))
        vm.setTitle("Lavar roupa")
        vm.toggleUrgent()
        vm.addStepAfter(-1)
        vm.addStepAfter(0)
        vm.addStepAfter(1)
        vm.setStep(0, "separar as brancas")
        vm.setStep(1, "")
        vm.setStep(2, "estender")

        vm.save()

        vm.state.first { it.saved }
        val saved = graph.tasks.draftFor(graph.tasks.observeTasks().first().single().id)!!
        assertEquals("Lavar roupa", saved.title)
        assertEquals(day, saved.dueDate)
        assertTrue(saved.urgent)
        assertEquals(listOf("separar as brancas", "estender"), saved.steps.map { it.title })
    }

    private suspend fun sql(statement: String) = graph.db.useWriterConnection { it.execSQL(statement) }

    @Test
    fun save_failure_keepsTheSheetOpen_andAllowsARetry() = runTest {
        sql("CREATE TRIGGER fail_insert BEFORE INSERT ON tasks BEGIN SELECT RAISE(ABORT, 'disk full'); END")
        val vm = viewModel(TaskSheetArgs(initialDate = day))
        vm.setTitle("Lavar roupa")

        vm.save()

        val failed = vm.state.first { it.saveError != null }
        assertFalse(failed.saved)
        assertEquals("Não deu pra salvar. Tenta de novo.", failed.saveError)

        sql("DROP TRIGGER fail_insert")
        vm.save()

        val retried = vm.state.first { it.saved }
        assertNull(retried.saveError)
        assertEquals(listOf("Lavar roupa"), graph.tasks.observeTasks().first().map { it.title })
    }

    @Test
    fun edit_loadsTheTask_andMarksDirtyOnChange() = runTest {
        val id = graph.tasks.save(
            TaskDraft(null, "Ligar pro dentista", notes = "de manhã", dueDate = day, urgent = true,
                steps = listOf(StepDraft(null, "achar número"))),
        )
        val vm = viewModel(TaskSheetArgs(taskId = id, initialDate = null))

        val loaded = vm.state.first { it.isEdit && it.title.isNotEmpty() }
        assertEquals("de manhã", loaded.notes)
        assertEquals(setOf(day), loaded.dates)
        assertTrue(loaded.urgent)
        assertEquals(listOf("achar número"), loaded.steps)
        assertFalse(loaded.dirty)

        vm.setTitle("Ligar pra dentista")

        assertTrue(vm.state.value.dirty)
    }

    @Test
    fun edit_keepsStepIds_throughReorder() = runTest {
        val id = graph.tasks.save(
            TaskDraft(null, "Mudança", steps = listOf(StepDraft(null, "a"), StepDraft(null, "b"))),
        )
        val before = graph.tasks.draftFor(id)!!.steps
        val vm = viewModel(TaskSheetArgs(taskId = id, initialDate = null))
        vm.state.first { it.steps.size == 2 }

        vm.moveStep(0, 1)
        vm.save()

        vm.state.first { it.saved }
        val after = graph.tasks.draftFor(id)!!.steps
        assertEquals(listOf("b", "a"), after.map { it.title })
        assertEquals(before.reversed().map { it.id }, after.map { it.id })
    }

    @Test
    fun blankTitle_doesNotSave() = runTest {
        val vm = viewModel(TaskSheetArgs(initialDate = day))
        vm.setTitle("   ")

        vm.save()

        assertTrue(vm.state.value.titleMissing)
        assertFalse(vm.state.value.saved)
        assertEquals(emptyList(), graph.tasks.observeTasks().first())
    }

    @Test
    fun fromInbox_marksTheItemProcessed() = runTest {
        val inboxId = graph.inbox.capture("fazer IR", InboxSource.App)!!
        val vm = viewModel(TaskSheetArgs(initialTitle = "fazer IR", initialDate = day, fromInboxId = inboxId))

        vm.save()

        vm.state.first { it.saved }
        assertEquals(InboxState.Processed, graph.inbox.get(inboxId)!!.state)
    }

    @Test
    fun delete_removesTaskAndSteps() = runTest {
        val id = graph.tasks.save(TaskDraft(null, "Apagar", steps = listOf(StepDraft(null, "x"))))
        val vm = viewModel(TaskSheetArgs(taskId = id, initialDate = null))
        vm.state.first { it.title.isNotEmpty() }

        vm.delete()

        vm.state.first { it.deleted }
        assertEquals(null, graph.tasks.draftFor(id))
        assertEquals(emptyList(), graph.tasks.observeAllSteps().first())
        assertEquals(1, graph.reschedules)
    }

    @Test
    fun severalDays_withoutCheck_makeCopies() = runTest {
        val vm = viewModel(TaskSheetArgs(initialDate = today))
        vm.setTitle("Regar as plantas")
        vm.addStepAfter(-1)
        vm.setStep(0, "encher o regador")
        vm.toggleDate(oct(17))

        vm.save()

        vm.state.first { it.saved }
        val tasks = visible()
        assertEquals(setOf(today, oct(17)), tasks.map { it.dueDate }.toSet())
        assertTrue(tasks.all { it.title == "Regar as plantas" && it.seriesId == null })
        assertTrue(graph.tasks.observeTasks().first().none { it.isSeries })
        tasks.forEach { assertEquals(listOf("encher o regador"), graph.tasks.draftFor(it.id)!!.steps.map { s -> s.title }) }
    }

    @Test
    fun severalDays_onAnExistingTask_keepItOnTheEarliestDay() = runTest {
        val id = graph.tasks.save(TaskDraft(null, "Pagar boleto", dueDate = oct(17)))
        val vm = viewModel(TaskSheetArgs(taskId = id, initialDate = null))
        vm.state.first { it.title.isNotEmpty() }
        vm.toggleDate(today)

        vm.save()

        vm.state.first { it.saved }
        assertEquals(today, graph.tasks.draftFor(id)!!.dueDate)
        assertEquals(setOf(today, oct(17)), visible().map { it.dueDate }.toSet())
    }

    @Test
    fun weeklyCheck_createsASeries() = runTest {
        val vm = viewModel(TaskSheetArgs(initialDate = today))
        vm.setTitle("Academia")
        vm.toggleDate(oct(19))
        vm.setWeekly(true)

        vm.save()

        vm.state.first { it.saved }
        val series = graph.tasks.observeTasks().first().single { it.isSeries }
        assertEquals(setOf(DayOfWeek.THURSDAY, DayOfWeek.MONDAY), series.repeat!!.days)
        assertEquals(today, series.repeat!!.start)
        assertEquals(setOf(today, oct(19)), visible().filter { it.seriesId == series.id }.map { it.dueDate }.toSet())
    }

    @Test
    fun lastDay_cannotBeDeselected() = runTest {
        val vm = viewModel(TaskSheetArgs(initialDate = today))

        vm.toggleDate(today)
        assertEquals(setOf(today), vm.state.value.dates)

        vm.toggleDate(oct(16))
        vm.toggleDate(today)
        assertEquals(setOf(oct(16)), vm.state.value.dates)
    }

    @Test
    fun noDate_clearsDaysAndCheck() = runTest {
        val vm = viewModel(TaskSheetArgs(initialDate = today))
        vm.toggleDate(oct(16))
        vm.setWeekly(true)

        vm.setNoDate()

        assertEquals(emptySet<LocalDate>(), vm.state.value.dates)
        assertFalse(vm.state.value.weekly)

        vm.setWeekly(true)
        assertFalse(vm.state.value.weekly)
    }

    @Test
    fun pickDate_replacesThePreviousPick_butKeepsQuickDays() = runTest {
        val vm = viewModel(TaskSheetArgs(initialDate = today))

        vm.pickDate(oct(30))
        vm.pickDate(LocalDate(2026, 11, 4))

        assertEquals(setOf(today, LocalDate(2026, 11, 4)), vm.state.value.dates)
    }

    @Test
    fun editingAnOccurrence_loadsWeekdaysAndCheck() = runTest {
        val seriesId = gymSeries(DayOfWeek.MONDAY, DayOfWeek.FRIDAY)
        val vm = viewModel(TaskSheetArgs(taskId = occurrence(seriesId, oct(16)), initialDate = null))

        val loaded = vm.state.first { it.title.isNotEmpty() }

        assertTrue(loaded.isSeries)
        assertTrue(loaded.weekly)
        assertEquals(setOf(oct(16), oct(19)), loaded.dates)
        assertFalse(loaded.dirty)
    }

    @Test
    fun checkOnOccurrence_savesTheSeries() = runTest {
        val seriesId = gymSeries(DayOfWeek.FRIDAY)
        val vm = viewModel(TaskSheetArgs(taskId = occurrence(seriesId, oct(16)), initialDate = null))
        vm.state.first { it.title.isNotEmpty() }
        vm.setTitle("Academia cedo")
        vm.toggleDate(oct(19))

        vm.save()

        vm.state.first { it.saved }
        val series = graph.tasks.observeTasks().first().single { it.id == seriesId }
        assertEquals("Academia cedo", series.title)
        assertEquals(setOf(DayOfWeek.FRIDAY, DayOfWeek.MONDAY), series.repeat!!.days)
    }

    @Test
    fun deleteOccurrence_asksFirst_thenOnlyThisDay() = runTest {
        val seriesId = gymSeries(DayOfWeek.FRIDAY)
        val id = occurrence(seriesId, oct(16))
        val vm = viewModel(TaskSheetArgs(taskId = id, initialDate = null))
        vm.state.first { it.title.isNotEmpty() }

        vm.delete()

        assertTrue(vm.state.value.confirmDelete)
        assertFalse(vm.state.value.deleted)
        assertTrue(graph.tasks.draftFor(id) != null)

        vm.deleteOnlyThisDay()

        vm.state.first { it.deleted }
        assertNull(graph.tasks.draftFor(id))
        assertEquals(true, graph.tasks.observeTasks().first().single { it.id == seriesId }.repeat?.active)
        assertEquals(1, graph.reschedules)
    }

    @Test
    fun cancelDelete_closesTheDialog_only() = runTest {
        val seriesId = gymSeries(DayOfWeek.FRIDAY)
        val id = occurrence(seriesId, oct(16))
        val vm = viewModel(TaskSheetArgs(taskId = id, initialDate = null))
        vm.state.first { it.title.isNotEmpty() }

        vm.delete()
        vm.cancelDelete()

        assertFalse(vm.state.value.confirmDelete)
        assertFalse(vm.state.value.deleted)
        assertTrue(graph.tasks.draftFor(id) != null)
    }

    @Test
    fun stopRepeating_fromTheDialog() = runTest {
        val seriesId = gymSeries(DayOfWeek.FRIDAY)
        val id = occurrence(seriesId, oct(16))
        val vm = viewModel(TaskSheetArgs(taskId = id, initialDate = null))
        vm.state.first { it.title.isNotEmpty() }

        vm.delete()
        vm.stopRepeating()

        vm.state.first { it.deleted }
        assertTrue(graph.tasks.observeTasks().first().single { it.id == seriesId }.repeat?.active != true)
        assertEquals(emptyList(), visible().filter { it.seriesId == seriesId })
        assertEquals(1, graph.reschedules)
    }

    @Test
    fun uncheckOnOccurrence_detaches() = runTest {
        val seriesId = gymSeries(DayOfWeek.FRIDAY)
        val id = occurrence(seriesId, oct(16))
        val vm = viewModel(TaskSheetArgs(taskId = id, initialDate = null))
        vm.state.first { it.title.isNotEmpty() }

        vm.setWeekly(false)
        vm.save()

        vm.state.first { it.saved }
        val detached = graph.tasks.draftFor(id)!!
        assertNull(detached.seriesId)
        assertEquals(oct(16), detached.dueDate)
        assertTrue(graph.tasks.observeTasks().first().single { it.id == seriesId }.repeat?.active != true)
    }

    @Test
    fun uncheckOnMultiDaySeries_keepsTheOpenDay_noCopies() = runTest {
        val seriesId = gymSeries(DayOfWeek.MONDAY, DayOfWeek.FRIDAY)
        val monday = occurrence(seriesId, oct(19))
        val vm = viewModel(TaskSheetArgs(taskId = monday, initialDate = null))
        vm.state.first { it.title.isNotEmpty() }

        vm.setWeekly(false)

        assertEquals(setOf(oct(19)), vm.state.value.dates)

        vm.save()

        vm.state.first { it.saved }
        val detached = graph.tasks.draftFor(monday)!!
        assertNull(detached.seriesId)
        assertEquals(oct(19), detached.dueDate)
        assertEquals(listOf(monday), visible().map { it.id })
    }

    @Test
    fun recheckingWeekly_bringsTheSeriesDaysBack() = runTest {
        val seriesId = gymSeries(DayOfWeek.MONDAY, DayOfWeek.FRIDAY)
        val monday = occurrence(seriesId, oct(19))
        val vm = viewModel(TaskSheetArgs(taskId = monday, initialDate = null))
        val loaded = vm.state.first { it.title.isNotEmpty() }.dates

        vm.setWeekly(false)
        vm.setWeekly(true)

        assertEquals(loaded, vm.state.value.dates)
        assertEquals(true, vm.state.value.weekly)
    }

    @Test
    fun weeklyCheck_onAPlainTask_keepsItAsItsOccurrence() = runTest {
        val id = graph.tasks.save(TaskDraft(null, "Academia", dueDate = today, steps = listOf(StepDraft(null, "alongar"), StepDraft(null, "correr"))))
        val stretch = graph.tasks.draftFor(id)!!.steps.first().id!!
        graph.tasks.toggleStep(stretch)
        val vm = viewModel(TaskSheetArgs(taskId = id, initialDate = null))
        vm.state.first { it.title.isNotEmpty() }
        vm.toggleDate(oct(19))
        vm.setWeekly(true)

        vm.save()

        vm.state.first { it.saved }
        val series = graph.tasks.observeTasks().first().single { it.isSeries }
        val occurrences = visible().filter { it.seriesId == series.id }.sortedBy { it.dueDate }
        assertEquals(listOf(today, oct(19)), occurrences.map { it.dueDate })
        assertEquals(id, occurrences.first().id)
        assertEquals(stretch, graph.tasks.draftFor(id)!!.steps.first().id)
        assertTrue(graph.tasks.observeAllSteps().first().single { it.id == stretch }.doneAt != null)
    }

    @Test
    fun category_savesWithTheTask_andTappingAgainClearsIt() = runTest {
        val work = graph.categories.save(null, "Trabalho", CategoryColor.Violet)
        val vm = viewModel(TaskSheetArgs(initialDate = day))
        assertEquals(listOf("Trabalho"), vm.state.first { it.categories.isNotEmpty() }.categories.map { it.name })
        vm.setTitle("Relatório")

        vm.toggleCategory(work)
        assertEquals(work, vm.state.value.categoryId)
        vm.toggleCategory(work)
        assertEquals(null, vm.state.value.categoryId)
        vm.toggleCategory(work)

        vm.save()

        vm.state.first { it.saved }
        assertEquals(work, graph.tasks.draftFor(graph.tasks.observeTasks().first().single().id)!!.categoryId)
    }

    @Test
    fun editing_loadsTheCategory() = runTest {
        val work = graph.categories.save(null, "Trabalho", CategoryColor.Violet)
        val id = graph.tasks.save(TaskDraft(null, "Relatório", dueDate = day, categoryId = work))

        val vm = viewModel(TaskSheetArgs(taskId = id, initialDate = null))

        assertEquals(work, vm.state.first { it.title.isNotEmpty() }.categoryId)
    }

    @Test
    fun deletedCategory_isDroppedOnTheNextSave() = runTest {
        val work = graph.categories.save(null, "Trabalho", CategoryColor.Violet)
        val id = graph.tasks.save(TaskDraft(null, "Relatório", dueDate = day, categoryId = work))
        graph.categories.delete(work)

        val vm = viewModel(TaskSheetArgs(taskId = id, initialDate = null))
        vm.state.first { it.title.isNotEmpty() }
        vm.save()

        vm.state.first { it.saved }
        assertNull(graph.tasks.draftFor(id)!!.categoryId)
    }

    @Test
    fun reminders_saveWithTheTask() = runTest {
        val vm = viewModel(TaskSheetArgs(initialDate = day))
        vm.setTitle("Tomar remédio")
        vm.toggleReminder(ReminderPeriod.Morning)
        vm.toggleReminder(ReminderPeriod.Evening)
        vm.toggleReminder(ReminderPeriod.Afternoon)
        vm.toggleReminder(ReminderPeriod.Afternoon)

        vm.save()

        vm.state.first { it.saved }
        val id = graph.tasks.observeTasks().first().single().id
        assertEquals(setOf(ReminderPeriod.Morning, ReminderPeriod.Evening), graph.tasks.draftFor(id)!!.reminders)
        assertEquals(1, graph.reschedules)

        val reopened = viewModel(TaskSheetArgs(taskId = id, initialDate = null))
        assertEquals(setOf(ReminderPeriod.Morning, ReminderPeriod.Evening), reopened.state.first { it.title.isNotEmpty() }.reminders)
    }

    @Test
    fun reminderTimes_comeFromSettings() = runTest {
        graph.settings.update { it.copy(morningAt = LocalTime(7, 30)) }
        val vm = viewModel(TaskSheetArgs(initialDate = day))

        assertEquals(LocalTime(7, 30), vm.state.value.reminderTimes[ReminderPeriod.Morning])
        assertEquals("Manhã 7:30", reminderLabel(ReminderPeriod.Morning, LocalTime(7, 30)))
        assertEquals("Tarde 14:00", reminderLabel(ReminderPeriod.Afternoon, LocalTime(14, 0)))
        assertEquals("Noite 19:05", reminderLabel(ReminderPeriod.Evening, LocalTime(19, 5)))
    }

    @Test
    fun noDate_clearsReminders() = runTest {
        val vm = viewModel(TaskSheetArgs(initialDate = today))
        vm.toggleReminder(ReminderPeriod.Morning)

        vm.setNoDate()

        assertEquals(emptySet<ReminderPeriod>(), vm.state.value.reminders)
    }

    @Test
    fun seriesEdit_carriesReminders() = runTest {
        val seriesId = gymSeries(DayOfWeek.FRIDAY, DayOfWeek.MONDAY)
        val vm = viewModel(TaskSheetArgs(taskId = occurrence(seriesId, oct(16)), initialDate = null))
        vm.state.first { it.title.isNotEmpty() }
        vm.toggleReminder(ReminderPeriod.Afternoon)

        vm.save()

        vm.state.first { it.saved }
        val all = graph.tasks.observeTasks().first()
        assertEquals(setOf(ReminderPeriod.Afternoon), all.single { it.id == seriesId }.reminders)
        val occurrences = all.filter { it.seriesId == seriesId && !it.isSeries }
        assertTrue(occurrences.isNotEmpty())
        assertTrue(occurrences.all { it.reminders == setOf(ReminderPeriod.Afternoon) })
    }

    @Test
    fun copies_carryReminders() = runTest {
        val vm = viewModel(TaskSheetArgs(initialDate = today))
        vm.setTitle("Regar as plantas")
        vm.toggleDate(oct(17))
        vm.toggleReminder(ReminderPeriod.Evening)

        vm.save()

        vm.state.first { it.saved }
        val copies = visible()
        assertEquals(2, copies.size)
        assertTrue(copies.all { it.reminders == setOf(ReminderPeriod.Evening) })
    }

    @Test
    fun saveWithReminders_withoutPermission_asksOnce() = runTest {
        notificationsAllowed = false
        val vm = viewModel(TaskSheetArgs(initialDate = day))
        vm.setTitle("Tomar remédio")
        vm.toggleReminder(ReminderPeriod.Morning)

        vm.save()

        val saved = vm.state.first { it.saved }
        assertTrue(saved.askNotificationPermission)

        vm.notificationPermissionAsked()
        assertFalse(vm.state.value.askNotificationPermission)
    }

    @Test
    fun saveWithoutReminders_orWithPermission_doesNotAsk() = runTest {
        notificationsAllowed = false
        val plain = viewModel(TaskSheetArgs(initialDate = day))
        plain.setTitle("Lavar roupa")
        plain.save()
        assertFalse(plain.state.first { it.saved }.askNotificationPermission)

        notificationsAllowed = true
        val allowed = viewModel(TaskSheetArgs(initialDate = day))
        allowed.setTitle("Tomar remédio")
        allowed.toggleReminder(ReminderPeriod.Morning)
        allowed.save()
        assertFalse(allowed.state.first { it.saved }.askNotificationPermission)
    }

    @Test
    fun repeatMonthly_createsAMonthlySeries_fromTheEarliestDay() = runTest {
        val vm = viewModel(TaskSheetArgs(initialDate = oct(20)))
        vm.setTitle("Pagar luz")
        vm.toggleDate(oct(17))
        vm.setRepeat(RepeatKind.Monthly)
        assertTrue(vm.state.value.earliestDayOnly)

        vm.save()
        vm.state.first { it.saved }

        val record = graph.tasks.observeTasks().first().single { it.isSeries }
        assertEquals(RepeatKind.Monthly, record.repeat!!.kind)
        assertEquals(oct(17), record.repeat!!.start)
        assertEquals(listOf(oct(17)), visible().map { it.dueDate })
    }

    @Test
    fun repeatEveryNDays_keepsTheNumber_withinTwoToThirty() = runTest {
        val vm = viewModel(TaskSheetArgs(initialDate = today))
        vm.setTitle("Regar")
        vm.setRepeat(RepeatKind.EveryNDays)
        assertEquals(2, vm.state.value.every)
        vm.setEvery(40)
        assertEquals(30, vm.state.value.every)
        vm.setEvery(3)

        vm.save()
        vm.state.first { it.saved }

        assertEquals(listOf(oct(15), oct(18), oct(21)), visible().map { it.dueDate }.sortedBy { it })
    }

    @Test
    fun notRepeating_isWhatNoRepeatKindMeans() = runTest {
        val vm = viewModel(TaskSheetArgs(initialDate = today))
        vm.setRepeat(RepeatKind.Weekdays)
        assertTrue(vm.state.value.weekly)

        vm.setRepeat(null)

        assertFalse(vm.state.value.weekly)
    }

    @Test
    fun editingAnOccurrence_loadsTheSeriesKind() = runTest {
        val sid = graph.series.createSeries(TaskDraft(null, "Regar"), setOf(today.dayOfWeek), start = today, today = today, kind = RepeatKind.EveryNDays, every = 3)
        val vm = viewModel(TaskSheetArgs(taskId = occurrence(sid, oct(18)), initialDate = null))

        val loaded = vm.state.first { it.title == "Regar" }

        assertTrue(loaded.weekly)
        assertEquals(RepeatKind.EveryNDays, loaded.repeatKind)
        assertEquals(3, loaded.every)
        assertEquals(setOf(oct(18)), loaded.dates)
    }

    @Test
    fun reminderTime_isSaved_asksForNotifications_andGoesWithSemData() = runTest {
        notificationsAllowed = false
        val vm = viewModel(TaskSheetArgs(initialDate = day))
        vm.setTitle("Consulta")
        vm.setReminderTime(LocalTime(14, 30))

        vm.save()
        val saved = vm.state.first { it.saved }

        assertTrue(saved.askNotificationPermission)
        assertEquals(LocalTime(14, 30), graph.tasks.observeTasks().first().single().reminderTime)

        val other = viewModel(TaskSheetArgs(initialDate = day))
        other.setReminderTime(LocalTime(9, 0))
        other.setNoDate()
        assertNull(other.state.value.reminderTime)
    }

    @Test
    fun editing_loadsTheReminderTime() = runTest {
        val id = graph.tasks.save(TaskDraft(null, "Consulta", dueDate = day, reminderTime = LocalTime(14, 30)))
        val vm = viewModel(TaskSheetArgs(taskId = id, initialDate = null))

        assertEquals(LocalTime(14, 30), vm.state.first { it.title == "Consulta" }.reminderTime)
    }
}

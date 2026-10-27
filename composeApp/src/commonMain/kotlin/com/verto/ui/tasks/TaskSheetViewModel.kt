package com.verto.ui.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.verto.data.reminders.ReminderScheduler
import com.verto.data.repository.CategoryRepository
import com.verto.data.repository.InboxRepository
import com.verto.data.repository.SeriesRepository
import com.verto.data.repository.StepDraft
import com.verto.data.repository.TaskDraft
import com.verto.data.repository.TaskRepository
import com.verto.domain.SettingsSource
import com.verto.domain.model.InboxState
import com.verto.domain.model.Category
import com.verto.domain.model.ReminderPeriod
import com.verto.domain.model.RepeatKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus

data class TaskSheetArgs(
    val taskId: String? = null,
    val initialTitle: String = "",
    val initialDate: LocalDate?,
    val fromInboxId: String? = null,
)

data class TaskSheetState(
    val title: String,
    val notes: String,
    /** Empty means "Sem data". */
    val dates: Set<LocalDate>,
    val urgent: Boolean,
    val reminders: Set<ReminderPeriod> = emptySet(),
    /** "⏰ Hora…": its reminder fires half an hour before. */
    val reminderTime: LocalTime? = null,
    val categoryId: String? = null,
    /** Her categories, for the pills; kept current while the sheet is open. */
    val categories: List<Category> = emptyList(),
    /** Read once when the sheet opens; Ajustes cannot change while the sheet covers the screen. */
    val reminderTimes: Map<ReminderPeriod, LocalTime> = emptyMap(),
    val steps: List<String>,
    val isEdit: Boolean,
    val dirty: Boolean,
    val saved: Boolean = false,
    val deleted: Boolean = false,
    val titleMissing: Boolean = false,
    val saveError: String? = null,
    /** Repeats at all; [repeatKind] says how. Named for the old "Toda semana" check it replaced. */
    val weekly: Boolean = false,
    val repeatKind: RepeatKind = RepeatKind.Weekly,
    /** The N of "a cada N dias". */
    val every: Int = MIN_EVERY,
    /** Editing an occurrence of a series that still repeats. */
    val isSeries: Boolean = false,
    val confirmDelete: Boolean = false,
    /** Set by a save with reminders while notifications are off; the host shows the system dialog. */
    val askNotificationPermission: Boolean = false,
) {
    /** Monthly and every-N-days go by one date, so a second picked day would be quietly ignored; the sheet says so. */
    val earliestDayOnly: Boolean
        get() = weekly && dates.size > 1 && (repeatKind == RepeatKind.Monthly || repeatKind == RepeatKind.EveryNDays)
}

const val MIN_EVERY = 2
const val MAX_EVERY = 30

fun repeatName(kind: RepeatKind): String = when (kind) {
    RepeatKind.Weekly -> "Toda semana"
    RepeatKind.Biweekly -> "A cada 2 semanas"
    RepeatKind.Weekdays -> "Todo dia útil"
    RepeatKind.Monthly -> "Todo mês"
    RepeatKind.EveryNDays -> "A cada N dias"
}

fun reminderName(period: ReminderPeriod): String = when (period) {
    ReminderPeriod.Morning -> "Manhã"
    ReminderPeriod.Afternoon -> "Tarde"
    ReminderPeriod.Evening -> "Noite"
    ReminderPeriod.Timed -> "Hora"
}

/** "9:00": the hour unpadded, as people write it. */
fun reminderClock(time: LocalTime): String = "${time.hour}:${time.minute.toString().padStart(2, '0')}"

fun reminderLabel(period: ReminderPeriod, time: LocalTime): String = "${reminderName(period)} ${reminderClock(time)}"

/** [today] is the logical day the sheet opened on; series start, stop and regenerate from it. */
class TaskSheetViewModel(
    private val args: TaskSheetArgs,
    private val today: LocalDate,
    private val tasks: TaskRepository,
    private val series: SeriesRepository,
    private val inbox: InboxRepository,
    private val categories: CategoryRepository,
    settings: SettingsSource,
    private val permission: NotificationPermission,
    private val reminders: ReminderScheduler,
) : ViewModel() {

    // Kept beside the visible titles so a stored step keeps its id through edits and reordering.
    private data class StepMeta(val id: String?)

    private val meta = mutableListOf<StepMeta>()
    private var saving = false
    private var seriesId: String? = null
    private var occurrenceDate: LocalDate? = null
    private var seriesDates: Set<LocalDate> = emptySet()

    // The quick pills; any other selected date came from "📅 Data…".
    private val week: List<LocalDate> = (0..6).map { today.plus(it, DateTimeUnit.DAY) }

    private val _state = MutableStateFlow(
        TaskSheetState(
            title = args.initialTitle,
            notes = "",
            dates = setOfNotNull(args.initialDate),
            urgent = false,
            reminderTimes = settings.current().let { s -> ReminderPeriod.dayParts.associateWith(s::timeOf) },
            steps = emptyList(),
            isEdit = args.taskId != null,
            dirty = false,
        ),
    )
    val state: StateFlow<TaskSheetState> = _state.asStateFlow()

    init {
        viewModelScope.launch { categories.observeCategories().collect { list -> _state.update { it.copy(categories = list) } } }
        val id = args.taskId
        if (id != null) {
            viewModelScope.launch {
                val draft = tasks.draftFor(id)
                if (draft == null) {
                    _state.update { it.copy(deleted = true) }
                } else {
                    meta.clear()
                    meta += draft.steps.map { StepMeta(it.id) }
                    // A stopped series' leftover occurrence edits like any plain task.
                    val repeating = draft.seriesId != null && draft.repeatDays.isNotEmpty()
                    if (repeating) {
                        seriesId = draft.seriesId
                        occurrenceDate = draft.dueDate
                        seriesDates = when (draft.repeatKind) {
                            // These go by a date, not weekdays; the occurrence's own day stands for them.
                            RepeatKind.Monthly, RepeatKind.EveryNDays -> setOfNotNull(draft.dueDate)
                            else -> week.filter { day -> day.dayOfWeek in draft.repeatDays }.toSet()
                        }
                    }
                    _state.update {
                        it.copy(
                            title = draft.title,
                            notes = draft.notes.orEmpty(),
                            dates = if (repeating) {
                                seriesDates
                            } else {
                                setOfNotNull(draft.dueDate)
                            },
                            weekly = repeating,
                            repeatKind = draft.repeatKind,
                            every = draft.repeatEvery.coerceIn(MIN_EVERY, MAX_EVERY),
                            isSeries = repeating,
                            urgent = draft.urgent,
                            reminders = draft.reminders,
                            reminderTime = draft.reminderTime,
                            categoryId = draft.categoryId,
                            steps = draft.steps.map { step -> step.title },
                            dirty = false,
                        )
                    }
                }
            }
        }
    }

    private fun change(edit: (TaskSheetState) -> TaskSheetState) = _state.update { edit(it).copy(dirty = true) }

    fun setTitle(text: String) = change { it.copy(title = text, titleMissing = false) }

    fun setNotes(text: String) = change { it.copy(notes = text) }

    /** The last day stays selected; leaving the task undated is what "Sem data" is for. */
    fun toggleDate(date: LocalDate) = change { s ->
        when {
            date !in s.dates -> s.copy(dates = s.dates + date)
            s.dates.size == 1 -> s
            else -> s.copy(dates = s.dates - date)
        }
    }

    /** At most one date from the picker at a time: a new pick replaces the previous one. */
    fun pickDate(date: LocalDate) = change { s -> s.copy(dates = s.dates.filter { it in week }.toSet() + date) }

    /** Reminders fire on the task's day, so an undated task cannot keep any. */
    fun setNoDate() = change { it.copy(dates = emptySet(), weekly = false, reminders = emptySet(), reminderTime = null) }

    /**
     * Turning it off on an occurrence keeps only that occurrence's own day: the other pills only stood for
     * the series' weekdays, and keeping them would turn into copies and move this day to the earliest one.
     */
    fun setWeekly(on: Boolean) = change { s ->
        when {
            on && s.dates.isEmpty() -> s
            !on && s.isSeries && s.weekly -> s.copy(weekly = false, dates = setOfNotNull(occurrenceDate))
            // Ticking it again right away means "never mind": the series keeps its own days.
            on && s.isSeries && !s.weekly && s.dates == setOfNotNull(occurrenceDate) -> s.copy(weekly = true, dates = seriesDates)
            else -> s.copy(weekly = on)
        }
    }

    /** Null is "Não repetir"; any kind turns repeating on, the way the old check did. */
    fun setRepeat(kind: RepeatKind?) {
        if (kind == null) {
            setWeekly(false)
            return
        }
        setWeekly(true)
        change { s -> if (s.weekly) s.copy(repeatKind = kind) else s }
    }

    fun setEvery(n: Int) = change { it.copy(every = n.coerceIn(MIN_EVERY, MAX_EVERY)) }

    fun toggleUrgent() = change { it.copy(urgent = !it.urgent) }

    /** One category at most; tapping the selected one leaves the task uncategorised. */
    fun toggleCategory(id: String) = change { s -> s.copy(categoryId = if (s.categoryId == id) null else id) }

    fun toggleReminder(period: ReminderPeriod) = change { s ->
        s.copy(reminders = if (period in s.reminders) s.reminders - period else s.reminders + period)
    }

    fun setReminderTime(time: LocalTime?) = change { it.copy(reminderTime = time) }

    fun notificationPermissionAsked() = _state.update { it.copy(askNotificationPermission = false) }

    fun setStep(index: Int, text: String) = change { s ->
        if (index !in s.steps.indices) s else s.copy(steps = s.steps.toMutableList().also { it[index] = text })
    }

    /** `-1` inserts at the top, which is how the first step of an empty list is added. */
    fun addStepAfter(index: Int) = change { s ->
        val at = (index + 1).coerceIn(0, s.steps.size)
        meta.add(at, StepMeta(null))
        s.copy(steps = s.steps.toMutableList().also { it.add(at, "") })
    }

    fun removeStep(index: Int) = change { s ->
        if (index !in s.steps.indices) return@change s
        meta.removeAt(index)
        s.copy(steps = s.steps.toMutableList().also { it.removeAt(index) })
    }

    fun moveStep(from: Int, to: Int) = change { s ->
        if (from !in s.steps.indices || to !in s.steps.indices || from == to) return@change s
        meta.add(to, meta.removeAt(from))
        s.copy(steps = s.steps.toMutableList().also { it.add(to, it.removeAt(from)) })
    }

    fun save() {
        val current = _state.value
        if (current.title.isBlank()) {
            _state.update { it.copy(titleMissing = true) }
            return
        }
        if (saving) return
        saving = true
        _state.update { it.copy(saveError = null) }
        viewModelScope.launch {
            try {
                val steps = current.steps.mapIndexed { i, title -> StepDraft(meta[i].id, title) }
                val draft = TaskDraft(
                    id = args.taskId,
                    title = current.title,
                    notes = current.notes,
                    dueDate = current.dates.minOrNull(),
                    urgent = current.urgent,
                    reminders = current.reminders,
                    reminderTime = current.reminderTime,
                    // A category deleted elsewhere has no pill to clear it with, so it is dropped here.
                    categoryId = current.categoryId?.takeIf { categories.isLive(it) },
                    steps = steps,
                    seriesId = seriesId,
                )
                route(current, draft)
                args.fromInboxId?.let { inbox.setState(it, InboxState.Processed) }
                // Alarms follow the saved rows right away instead of waiting for the next sync or app start.
                reminders.reschedule()
                val ask = (current.reminders.isNotEmpty() || current.reminderTime != null) && !permission.granted()
                _state.update { it.copy(saved = true, askNotificationPermission = ask) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The sheet stays open with the user's text, so nothing typed is lost.
                _state.update { it.copy(saveError = SAVE_FAILED) }
            } finally {
                saving = false
            }
        }
    }

    private suspend fun route(current: TaskSheetState, draft: TaskDraft) {
        val dates = current.dates.sorted()
        val weekdays = dates.map { it.dayOfWeek }.toSet()
        val kind = current.repeatKind
        val occurrenceId = args.taskId
        when {
            current.isSeries && occurrenceId != null && current.weekly ->
                series.saveSeries(occurrenceId, draft, weekdays, today, kind, current.every, start = dates.first())
            current.isSeries && occurrenceId != null -> {
                series.detach(occurrenceId, draft, today)
                // The other picked days become plain copies, as they would for any task.
                if (dates.size > 1) {
                    val copy = draft.copy(id = null, seriesId = null, steps = draft.steps.map { it.copy(id = null) })
                    series.saveCopies(copy, dates.drop(1).toSet())
                }
            }
            current.weekly && occurrenceId != null ->
                series.convertToSeries(occurrenceId, draft, weekdays, start = dates.first(), today = today, kind = kind, every = current.every)
            current.weekly -> series.createSeries(draft, weekdays, start = dates.first(), today = today, kind = kind, every = current.every)
            dates.size > 1 -> series.saveCopies(draft, dates.toSet())
            else -> tasks.save(draft)
        }
    }

    fun delete() {
        val id = args.taskId ?: return
        if (_state.value.isSeries) {
            _state.update { it.copy(confirmDelete = true) }
            return
        }
        viewModelScope.launch {
            tasks.delete(id)
            reminders.reschedule()
            _state.update { it.copy(deleted = true) }
        }
    }

    fun cancelDelete() = _state.update { it.copy(confirmDelete = false) }

    fun deleteOnlyThisDay() {
        val id = args.taskId ?: return
        _state.update { it.copy(confirmDelete = false) }
        viewModelScope.launch {
            series.deleteOccurrence(id)
            reminders.reschedule()
            _state.update { it.copy(deleted = true) }
        }
    }

    fun stopRepeating() {
        val id = seriesId ?: return
        _state.update { it.copy(confirmDelete = false) }
        viewModelScope.launch {
            series.stopSeries(id, today)
            reminders.reschedule()
            _state.update { it.copy(deleted = true) }
        }
    }

    private companion object {
        const val SAVE_FAILED = "Não deu pra salvar. Tenta de novo."
    }
}

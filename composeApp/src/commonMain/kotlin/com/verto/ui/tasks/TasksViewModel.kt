package com.verto.ui.tasks

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.verto.data.DailyUpkeep
import com.verto.data.ZoneProvider
import com.verto.data.reminders.ReminderScheduler
import com.verto.data.repository.CategoryRepository
import com.verto.data.repository.MoveUndo
import com.verto.data.repository.TaskRepository
import com.verto.domain.SettingsSource
import com.verto.domain.model.CategoryColor
import com.verto.domain.rules.LogicalDay
import com.verto.domain.rules.TaskList
import com.verto.domain.rules.TaskListRules
import com.verto.ui.common.Ticker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.number
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.time.Instant

enum class TasksTab { Days, Someday }

data class TasksUiState(
    val list: TaskList? = null,
    val tab: TasksTab = TasksTab.Days,
    val expanded: Set<String> = emptySet(),
    /** Live categories only: a task pointing at a deleted one finds nothing here and shows as uncategorised. */
    val categoryColors: Map<String, CategoryColor> = emptyMap(),
    /** A short message under the list, after a move; [Notice.undoable] ones carry a "Desfazer". */
    val notice: Notice? = null,
)

data class Notice(val id: Int, val text: String, internal val undo: MoveUndo? = null) {
    val undoable: Boolean get() = undo != null
}

private data class DayClock(val now: Instant, val zone: TimeZone, val dayStartsAt: LocalTime) {
    val today get() = LogicalDay.of(now, zone, dayStartsAt)
}

class TasksViewModel(
    private val tasks: TaskRepository,
    private val categories: CategoryRepository,
    private val reminders: ReminderScheduler,
    private val upkeep: DailyUpkeep,
    ticker: Ticker,
    zones: ZoneProvider,
    settings: SettingsSource,
    private val saved: SavedStateHandle,
) : ViewModel() {

    private val tab = saved.getStateFlow(TAB_KEY, TasksTab.Days.name)
        .map { name -> TasksTab.entries.firstOrNull { it.name == name } ?: TasksTab.Days }

    private val expanded = MutableStateFlow(emptySet<String>())

    private val notice = MutableStateFlow<Notice?>(null)
    private var noticeCount = 0

    // Settings are read, not observed: a resume re-reads them so a new day start shows at once.
    private val resumes = MutableStateFlow(0)

    // The list only changes when the logical day does, so minute ticks inside one day don't rebuild it.
    private val clock = combine(ticker.ticks(), resumes) { now, _ ->
        DayClock(now, zones.current(), settings.current().dayStartsAt)
    }.distinctUntilChangedBy { Triple(it.today, it.zone, it.dayStartsAt) }

    // Alarms and generation live in DailyUpkeep; the screen only asks again when the day turns under it.
    // A separate branch of the merge, so a slow generation never holds the list back.
    val state: StateFlow<TasksUiState> = merge(listState(), upkeepOnDayTurn())
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TasksUiState())

    // The first day is the app start's upkeep to cover, so only a later turn runs it.
    private fun upkeepOnDayTurn(): Flow<TasksUiState> = clock
        .map { it.today }
        .distinctUntilChanged()
        .drop(1)
        .transform<LocalDate, TasksUiState> { today ->
            try {
                upkeep.run(today)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }

    private fun listState(): Flow<TasksUiState> = combine(
        combine(
            tasks.observeTasks(),
            tasks.observeDeletedOccurrences(),
            categories.observeCategories().map { list -> list.associate { it.id to it.color } },
            ::Triple,
        ),
        tasks.observeAllSteps(),
        clock,
        combine(tab, expanded, notice, ::Triple),
    ) { (taskRows, deleted, categoryColors), steps, day, (selected, open, shown) ->
        TasksUiState(
            list = TaskListRules.build(taskRows, steps, day.now, day.zone, day.dayStartsAt, deleted),
            tab = selected,
            expanded = open,
            categoryColors = categoryColors,
            notice = shown,
        )
    }

    fun selectTab(tab: TasksTab) {
        saved[TAB_KEY] = tab.name
    }

    fun toggleExpanded(taskId: String) {
        expanded.update { if (taskId in it) it - taskId else it + taskId }
    }

    fun complete(taskId: String, done: Boolean) {
        viewModelScope.launch {
            tasks.setDone(taskId, done)
            requestReschedule()
        }
    }

    fun toggleStep(stepId: String) {
        viewModelScope.launch { tasks.toggleStep(stepId) }
    }

    fun reorder(orderedIds: List<String>) {
        viewModelScope.launch { tasks.reorder(orderedIds) }
    }

    /** Moves one task to [to] (null is "Sem pressa"); a series occurrence only gets an explanation. */
    fun move(taskId: String, to: LocalDate?) {
        val list = state.value.list ?: return
        val item = (list.days.flatMap { it.items } + list.someday).firstOrNull { it.task.id == taskId } ?: return
        if (item.task.seriesId != null) {
            show("Tarefa repetida: muda os dias editando.", null)
            return
        }
        val today = list.days.getOrNull(list.todayIndex)?.date ?: return
        // Swiping "Amanhã" on a task that is already there would otherwise do nothing, silently.
        if (item.task.dueDate == to) {
            show(if (to == null) "Já tá em Sem pressa." else "Já tá em ${targetName(to, today)}.", null)
            return
        }
        viewModelScope.launch {
            val undo = tasks.move(listOf(taskId), to)
            if (undo.count > 0) show("Movida pra ${targetName(to, today)}", undo)
            requestReschedule()
        }
    }

    /** Every pending task on a past day joins the end of today, in the order they are listed. */
    fun bringOverdueToToday() {
        val list = state.value.list ?: return
        val today = list.days.getOrNull(list.todayIndex)?.date ?: return
        val ids = list.days.filter { it.date < today }.flatMap { it.items }.filter { it.task.doneAt == null }.map { it.task.id }
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val undo = tasks.move(ids, today)
            if (undo.count > 0) {
                show(if (undo.count == 1) "1 tarefa trazida pra hoje" else "${undo.count} tarefas trazidas pra hoje", undo)
            }
            requestReschedule()
        }
    }

    fun undo(shown: Notice) {
        val undo = shown.undo ?: return
        notice.update { if (it?.id == shown.id) null else it }
        viewModelScope.launch {
            tasks.undoMove(undo)
            requestReschedule()
        }
    }

    fun noticeShown(shown: Notice) {
        notice.update { if (it?.id == shown.id) null else it }
    }

    private fun show(text: String, undo: MoveUndo?) {
        notice.value = Notice(++noticeCount, text, undo)
    }

    fun onResume() {
        resumes.update { it + 1 }
        // Notification permission may have been granted in the system settings while the app was away.
        requestReschedule()
    }

    // A failing platform scheduler must not take the list down with it.
    private fun requestReschedule() {
        try {
            reminders.reschedule()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    private companion object {
        const val TAB_KEY = "tasks_tab"
    }
}

private fun targetName(to: LocalDate?, today: LocalDate): String {
    if (to == null) return "Sem pressa"
    return when (val offset = today.daysUntil(to)) {
        0 -> "hoje"
        1 -> "amanhã"
        in 2..6 -> dayHeader(to, today).name.replaceFirstChar { it.lowercase() }
        else -> "${to.day}/${to.month.number}"
    }
}

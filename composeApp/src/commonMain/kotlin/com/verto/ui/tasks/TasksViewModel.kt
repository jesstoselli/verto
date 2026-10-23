package com.verto.ui.tasks

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.verto.data.ZoneProvider
import com.verto.data.repository.SeriesRepository
import com.verto.data.repository.TaskRepository
import com.verto.domain.SettingsSource
import com.verto.domain.rules.LogicalDay
import com.verto.domain.rules.TaskList
import com.verto.domain.rules.TaskListRules
import com.verto.ui.common.Ticker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.time.Instant

enum class TasksTab { Days, Someday }

data class TasksUiState(
    val list: TaskList? = null,
    val tab: TasksTab = TasksTab.Days,
    val expanded: Set<String> = emptySet(),
)

private data class DayClock(val now: Instant, val zone: TimeZone, val dayStartsAt: LocalTime) {
    val today get() = LogicalDay.of(now, zone, dayStartsAt)
}

class TasksViewModel(
    private val tasks: TaskRepository,
    private val series: SeriesRepository,
    ticker: Ticker,
    zones: ZoneProvider,
    settings: SettingsSource,
    private val saved: SavedStateHandle,
) : ViewModel() {

    private val tab = saved.getStateFlow(TAB_KEY, TasksTab.Days.name)
        .map { name -> TasksTab.entries.firstOrNull { it.name == name } ?: TasksTab.Days }

    private val expanded = MutableStateFlow(emptySet<String>())

    // Settings are read, not observed: a resume re-reads them so a new day start shows at once.
    private val resumes = MutableStateFlow(0)

    // The list only changes when the logical day does, so minute ticks inside one day don't rebuild it.
    private val clock = combine(ticker.ticks(), resumes) { now, _ ->
        DayClock(now, zones.current(), settings.current().dayStartsAt)
    }.distinctUntilChangedBy { Triple(it.today, it.zone, it.dayStartsAt) }

    init {
        // Every tick, not only on a day turn: the gate may open mid-day (first sync), and generation is
        // idempotent, so a minute of latency is the whole cost. Kept off `state` so list rebuilds stay per-day.
        val activeSeries = tasks.observeTasks()
            .map { rows -> rows.filter { it.isSeries }.map { it.id }.toSet() }
            .distinctUntilChanged()
        viewModelScope.launch {
            combine(ticker.ticks(), resumes, activeSeries) { now, _, _ -> now }
                .collect {
                    val day = DayClock(it, zones.current(), settings.current().dayStartsAt)
                    series.ensureOccurrences(day.today)
                }
        }
    }

    val state: StateFlow<TasksUiState> = combine(
        tasks.observeTasks(),
        tasks.observeAllSteps(),
        clock,
        tab,
        expanded,
    ) { taskRows, steps, day, selected, open ->
        TasksUiState(
            list = TaskListRules.build(taskRows, steps, day.now, day.zone, day.dayStartsAt),
            tab = selected,
            expanded = open,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TasksUiState())

    fun selectTab(tab: TasksTab) {
        saved[TAB_KEY] = tab.name
    }

    fun toggleExpanded(taskId: String) {
        expanded.update { if (taskId in it) it - taskId else it + taskId }
    }

    fun complete(taskId: String, done: Boolean) {
        viewModelScope.launch { tasks.setDone(taskId, done) }
    }

    fun toggleStep(stepId: String) {
        viewModelScope.launch { tasks.toggleStep(stepId) }
    }

    fun reorder(orderedIds: List<String>) {
        viewModelScope.launch { tasks.reorder(orderedIds) }
    }

    fun onResume() {
        resumes.update { it + 1 }
    }

    private companion object {
        const val TAB_KEY = "tasks_tab"
    }
}

package com.verto.ui.inbox

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.verto.data.ZoneProvider
import com.verto.data.repository.InboxRepository
import com.verto.domain.SettingsSource
import com.verto.domain.model.InboxItem
import com.verto.domain.model.InboxSource
import com.verto.domain.model.InboxState
import com.verto.domain.rules.LogicalDay
import com.verto.ui.common.Ticker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

data class InboxUiState(
    val draft: String = "",
    val raw: List<InboxItem> = emptyList(),
    val incubated: List<InboxItem> = emptyList(),
    val showIncubated: Boolean = false,
    /** The logical day "Virar tarefa" dates the new task on; null until the first tick. */
    val today: LocalDate? = null,
)

class InboxViewModel(
    private val inbox: InboxRepository,
    ticker: Ticker,
    zones: ZoneProvider,
    private val settings: SettingsSource,
) : ViewModel() {

    private val draft = MutableStateFlow("")
    private val showIncubated = MutableStateFlow(false)

    // Settings are read on every tick, so a new day start in Ajustes shows without reopening the screen.
    private val today = ticker.ticks()
        .map { now -> LogicalDay.of(now, zones.current(), settings.current().dayStartsAt) }
        .distinctUntilChanged()

    val state: StateFlow<InboxUiState> = combine(inbox.observe(), draft, showIncubated, today) { items, text, show, day ->
        InboxUiState(
            draft = text,
            raw = items.filter { it.state == InboxState.Raw },
            incubated = items.filter { it.state == InboxState.Incubated },
            showIncubated = show,
            today = day,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InboxUiState())

    init {
        viewModelScope.launch { inbox.incubateStale(settings.current()) }
    }

    fun onDraftChange(text: String) {
        draft.value = text
    }

    fun capture() {
        val text = draft.value
        draft.value = ""
        viewModelScope.launch { inbox.capture(text, InboxSource.App) }
    }

    fun incubate(id: String) = setState(id, InboxState.Incubated)

    fun discard(id: String) = setState(id, InboxState.Discarded)

    fun restore(id: String) = setState(id, InboxState.Raw)

    fun toggleIncubated() {
        showIncubated.update { !it }
    }

    private fun setState(id: String, state: InboxState) {
        viewModelScope.launch { inbox.setState(id, state) }
    }
}

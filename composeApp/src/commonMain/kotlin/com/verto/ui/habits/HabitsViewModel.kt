package com.verto.ui.habits

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.verto.data.ZoneProvider
import com.verto.data.repository.HabitRepository
import com.verto.domain.SettingsSource
import com.verto.domain.model.CategoryColor
import com.verto.domain.model.Habit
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
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

data class HabitCard(val habit: Habit, val days: Set<LocalDate>, val doneToday: Boolean) {
    fun daysIn(month: LocalDate): Int = days.count { it.year == month.year && it.month == month.month }
}

/** The open editor: [id] is null for a new habit; [originalName] is the saved name, for the delete prompt. */
data class HabitEditor(
    val id: String?,
    val name: String,
    val color: CategoryColor,
    val originalName: String = name,
    val nameMissing: Boolean = false,
    val confirmingDelete: Boolean = false,
)

data class HabitsUiState(
    val today: LocalDate? = null,
    /** The first day of the month the calendars show. */
    val month: LocalDate = LocalDate(1970, 1, 1),
    val cards: List<HabitCard> = emptyList(),
    val editor: HabitEditor? = null,
) {
    val canGoForward: Boolean get() = today != null && month < firstOf(today)
}

private fun firstOf(day: LocalDate) = LocalDate(day.year, day.month, 1)

class HabitsViewModel(
    private val habits: HabitRepository,
    ticker: Ticker,
    zones: ZoneProvider,
    settings: SettingsSource,
) : ViewModel() {

    // The logical day, so marking at 01:00 still counts for the day she is finishing.
    private val today = ticker.ticks()
        .map { LogicalDay.of(it, zones.current(), settings.current().dayStartsAt) }
        .distinctUntilChanged()

    /** Null follows the current month; a month she browsed to stays put. */
    private val pickedMonth = MutableStateFlow<LocalDate?>(null)
    private val editor = MutableStateFlow<HabitEditor?>(null)

    val state: StateFlow<HabitsUiState> = combine(today, pickedMonth, habits.observeHabits(), habits.observeMarks(), editor) { day, picked, list, marks, open ->
        HabitsUiState(
            today = day,
            month = picked ?: firstOf(day),
            cards = list.map { habit ->
                val days = marks[habit.id].orEmpty()
                HabitCard(habit, days, day in days)
            },
            editor = open,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HabitsUiState())

    fun toggleToday(habitId: String) {
        val day = state.value.today ?: return
        toggle(habitId, day)
    }

    /** A day that hasn't come yet can't have been done. */
    fun toggle(habitId: String, date: LocalDate) {
        val day = state.value.today ?: return
        if (date > day) return
        viewModelScope.launch { habits.toggle(habitId, date) }
    }

    fun previousMonth() {
        val current = state.value
        pickedMonth.value = current.month.minus(1, DateTimeUnit.MONTH)
    }

    fun nextMonth() {
        val current = state.value
        val today = current.today ?: return
        if (!current.canGoForward) return
        val next = current.month.plus(1, DateTimeUnit.MONTH)
        pickedMonth.value = if (next == firstOf(today)) null else next
    }

    fun startNew() {
        editor.value = HabitEditor(id = null, name = "", color = CategoryColor.Orchid)
    }

    fun edit(habit: Habit) {
        editor.value = HabitEditor(habit.id, habit.name, habit.color)
    }

    fun setName(text: String) = editor.update { it?.copy(name = text.take(MAX_NAME_LENGTH), nameMissing = false) }

    fun setColor(color: CategoryColor) = editor.update { it?.copy(color = color) }

    fun cancel() {
        editor.value = null
    }

    fun save() {
        val open = editor.value ?: return
        if (open.name.isBlank()) {
            editor.value = open.copy(nameMissing = true)
            return
        }
        editor.value = null
        viewModelScope.launch { habits.save(open.id, open.name, open.color) }
    }

    fun askDelete() = editor.update { it?.copy(confirmingDelete = true) }

    fun cancelDelete() = editor.update { it?.copy(confirmingDelete = false) }

    fun confirmDelete() {
        val id = editor.value?.id ?: return
        editor.value = null
        viewModelScope.launch { habits.delete(id) }
    }

    private companion object {
        const val MAX_NAME_LENGTH = 30
    }
}

package com.verto.ui.summary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.verto.data.repository.CategoryRepository
import com.verto.data.summary.WeekSummarySource
import com.verto.domain.model.CategoryColor
import com.verto.domain.rules.WeekSummary
import com.verto.ui.common.Ticker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/** One bar of the summary; a null colour is "Sem categoria". */
data class CategoryLine(val name: String, val color: CategoryColor?, val count: Int)

data class WeekSummaryUiState(
    /** The week the list's card offers, or null when there is no card. */
    val cardWeek: LocalDate? = null,
    /** The week whose summary sheet is open. */
    val open: LocalDate? = null,
    val summary: WeekSummary? = null,
    val categoryLines: List<CategoryLine> = emptyList(),
)

class WeekSummaryViewModel(
    private val source: WeekSummarySource,
    private val categories: CategoryRepository,
    ticker: Ticker,
) : ViewModel() {

    private val dismissed = MutableStateFlow(0)
    private val sheet = MutableStateFlow(WeekSummaryUiState())

    // Re-asked every tick: the card appears at Sunday 18:00, not only when the day turns.
    private val card = combine(ticker.ticks(), dismissed) { _, _ -> source.cardWeek() }

    val state: StateFlow<WeekSummaryUiState> = combine(card, sheet) { week, open -> open.copy(cardWeek = week) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WeekSummaryUiState())

    fun open(weekStart: LocalDate) {
        sheet.update { it.copy(open = weekStart) }
        viewModelScope.launch {
            val summary = source.summary(weekStart)
            val live = categories.observeCategories().first().associateBy { it.id }
            // A deleted category's tasks count as uncategorised, as they show in the list.
            val counts = summary.byCategory.entries.groupBy({ live[it.key]?.id }, { it.value }).mapValues { it.value.sum() }
            val lines = counts.map { (id, count) ->
                val category = id?.let(live::get)
                CategoryLine(category?.name ?: "Sem categoria", category?.color, count)
            }.sortedWith(compareByDescending<CategoryLine> { it.count }.thenBy { it.color == null }.thenBy { it.name.lowercase() })
            sheet.update { if (it.open == weekStart) it.copy(summary = summary, categoryLines = lines) else it }
        }
    }

    fun openLatest() = open(source.latestWeek())

    fun close() = sheet.update { WeekSummaryUiState() }

    fun dismiss() {
        val week = state.value.cardWeek ?: return
        viewModelScope.launch {
            source.dismiss(week)
            dismissed.update { it + 1 }
        }
    }
}

package com.verto.ui.settings

import androidx.lifecycle.ViewModel
import com.verto.data.settings.SettingsRepository
import com.verto.ui.common.clockDigits
import com.verto.ui.common.hhmm
import com.verto.ui.common.parseClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.datetime.LocalTime

data class SettingsUiState(
    val dayStartHour: Int,
    val quietStart: String,
    val quietEnd: String,
    val message: String? = null,
)

class SettingsViewModel(private val settings: SettingsRepository) : ViewModel() {

    private val _state = MutableStateFlow(
        settings.current().let {
            SettingsUiState(
                dayStartHour = it.dayStartsAt.hour,
                quietStart = clockDigits(it.quietStart.hhmm()),
                quietEnd = clockDigits(it.quietEnd.hhmm()),
            )
        },
    )
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    fun setDayStartHour(hour: Int) {
        settings.update { it.copy(dayStartsAt = LocalTime(hour, 0)) }
        _state.update { it.copy(dayStartHour = hour) }
    }

    fun setQuietStart(text: String) = changeQuietHours { it.copy(quietStart = clockDigits(text)) }

    fun setQuietEnd(text: String) = changeQuietHours { it.copy(quietEnd = clockDigits(text)) }

    // Saved on every valid edit, like the rest of this screen: leaving with Back must not lose it.
    private fun changeQuietHours(edit: (SettingsUiState) -> SettingsUiState) {
        val next = edit(_state.value)
        val start = parseClock(next.quietStart)
        val end = parseClock(next.quietEnd)
        val message = when {
            next.quietStart.length < 4 || next.quietEnd.length < 4 -> null
            start == null || end == null -> "Use horários como 22:00."
            start == end -> "O silêncio precisa começar e terminar em horários diferentes."
            else -> {
                settings.update { it.copy(quietStart = start, quietEnd = end) }
                "Horário de silêncio salvo."
            }
        }
        _state.value = next.copy(message = message)
    }
}

package com.verto.ui.settings

import androidx.lifecycle.ViewModel
import com.verto.data.reminders.ReminderScheduler
import com.verto.data.settings.SettingsRepository
import com.verto.domain.VertoSettings
import com.verto.domain.model.ReminderPeriod
import com.verto.domain.rules.ReminderRules
import com.verto.ui.common.clockDigits
import com.verto.ui.common.hhmm
import com.verto.ui.common.parseClock
import com.verto.ui.tasks.reminderClock
import com.verto.ui.tasks.reminderName
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.datetime.LocalTime

data class SettingsUiState(
    val dayStartHour: Int,
    val quietStart: String,
    val quietEnd: String,
    val morning: String,
    val afternoon: String,
    val evening: String,
    val message: String? = null,
    // Apart from `message`, so editing one section never wipes the other's feedback.
    val reminderMessage: String? = null,
)

class SettingsViewModel(
    private val settings: SettingsRepository,
    private val reminders: ReminderScheduler,
) : ViewModel() {

    private val _state = MutableStateFlow(
        settings.current().let {
            SettingsUiState(
                dayStartHour = it.dayStartsAt.hour,
                quietStart = clockDigits(it.quietStart.hhmm()),
                quietEnd = clockDigits(it.quietEnd.hhmm()),
                morning = clockDigits(it.morningAt.hhmm()),
                afternoon = clockDigits(it.afternoonAt.hhmm()),
                evening = clockDigits(it.eveningAt.hhmm()),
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
                reminders.reschedule()
                "Horário de silêncio salvo."
            }
        }
        _state.value = next.copy(message = message)
    }

    fun setMorning(text: String) = changeReminderTimes { it.copy(morning = clockDigits(text)) }

    fun setAfternoon(text: String) = changeReminderTimes { it.copy(afternoon = clockDigits(text)) }

    fun setEvening(text: String) = changeReminderTimes { it.copy(evening = clockDigits(text)) }

    // Same autosave as the quiet hours; an incomplete field keeps the old saved value and shows nothing.
    private fun changeReminderTimes(edit: (SettingsUiState) -> SettingsUiState) {
        val next = edit(_state.value)
        val morning = parseClock(next.morning)
        val afternoon = parseClock(next.afternoon)
        val evening = parseClock(next.evening)
        val message = when {
            listOf(next.morning, next.afternoon, next.evening).any { it.length < 4 } -> null
            morning == null || afternoon == null || evening == null -> "Use horários como 09:00."
            !(morning < afternoon && afternoon < evening) -> "Os horários precisam ficar em ordem: manhã, tarde, noite."
            else -> {
                settings.update { it.copy(morningAt = morning, afternoonAt = afternoon, eveningAt = evening) }
                reminders.reschedule()
                quietWarning(settings.current())
            }
        }
        _state.value = next.copy(reminderMessage = message)
    }

    // Same rule as the alarms, so the warning can never promise something they won't do.
    private fun quietWarning(saved: VertoSettings): String? =
        ReminderPeriod.dayParts.mapNotNull { period ->
            val time = saved.timeOf(period)
            when (val effective = ReminderRules.effectiveTime(time, saved)) {
                time -> null
                null -> "${reminderName(period)} cai no silêncio e não vai tocar."
                else -> "${reminderName(period)} cai no silêncio: chega às ${reminderClock(effective)}."
            }
        }.joinToString(" ").ifEmpty { null }
}

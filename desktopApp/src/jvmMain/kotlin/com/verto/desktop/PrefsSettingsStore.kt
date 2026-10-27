package com.verto.desktop

import com.verto.data.settings.SettingsStore
import com.verto.domain.VertoSettings
import kotlinx.datetime.LocalTime
import java.util.prefs.Preferences

/** Ajustes on the Mac, in the user's Java preferences; like the phone, they stay on this device. */
class PrefsSettingsStore(private val prefs: Preferences = Preferences.userRoot().node("com/verto/desktop")) : SettingsStore {

    override fun load(): VertoSettings? {
        val dayStart = prefs.get(DAY_STARTS_AT, null) ?: return null
        val defaults = VertoSettings()
        fun time(key: String, fallback: LocalTime) = LocalTime.parse(prefs.get(key, null) ?: fallback.toString())
        return try {
            defaults.copy(
                dayStartsAt = LocalTime.parse(dayStart),
                quietStart = time(QUIET_START, defaults.quietStart),
                quietEnd = time(QUIET_END, defaults.quietEnd),
                morningAt = time(REMINDER_MORNING, defaults.morningAt),
                afternoonAt = time(REMINDER_AFTERNOON, defaults.afternoonAt),
                eveningAt = time(REMINDER_EVENING, defaults.eveningAt),
            )
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    override fun save(settings: VertoSettings) {
        prefs.put(DAY_STARTS_AT, settings.dayStartsAt.toString())
        prefs.put(QUIET_START, settings.quietStart.toString())
        prefs.put(QUIET_END, settings.quietEnd.toString())
        prefs.put(REMINDER_MORNING, settings.morningAt.toString())
        prefs.put(REMINDER_AFTERNOON, settings.afternoonAt.toString())
        prefs.put(REMINDER_EVENING, settings.eveningAt.toString())
        prefs.flush()
    }

    private companion object {
        const val DAY_STARTS_AT = "day_starts_at"
        const val QUIET_START = "quiet_start"
        const val QUIET_END = "quiet_end"
        const val REMINDER_MORNING = "reminder_morning"
        const val REMINDER_AFTERNOON = "reminder_afternoon"
        const val REMINDER_EVENING = "reminder_evening"
    }
}

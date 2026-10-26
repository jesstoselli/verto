package com.verto.android

import android.content.Context
import com.verto.data.settings.SettingsStore
import com.verto.domain.VertoSettings
import kotlinx.datetime.LocalTime

/** Only the values Ajustes edits are stored; the rest keep their defaults. Included in backups on purpose. */
class PrefsSettingsStore(context: Context) : SettingsStore {

    private val prefs = context.getSharedPreferences("verto_settings", Context.MODE_PRIVATE)

    override fun load(): VertoSettings? {
        if (!prefs.contains(DAY_STARTS_AT)) return null
        val defaults = VertoSettings()
        return try {
            defaults.copy(
                dayStartsAt = LocalTime.parse(prefs.getString(DAY_STARTS_AT, null) ?: return null),
                quietStart = LocalTime.parse(prefs.getString(QUIET_START, null) ?: defaults.quietStart.toString()),
                quietEnd = LocalTime.parse(prefs.getString(QUIET_END, null) ?: defaults.quietEnd.toString()),
                morningAt = LocalTime.parse(prefs.getString(REMINDER_MORNING, null) ?: defaults.morningAt.toString()),
                afternoonAt = LocalTime.parse(prefs.getString(REMINDER_AFTERNOON, null) ?: defaults.afternoonAt.toString()),
                eveningAt = LocalTime.parse(prefs.getString(REMINDER_EVENING, null) ?: defaults.eveningAt.toString()),
            )
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    override fun save(settings: VertoSettings) {
        prefs.edit()
            // Left behind by the removed "Volta depois de um tempo" setting.
            .remove(LEGACY_ABSENCE_DAYS)
            .putString(DAY_STARTS_AT, settings.dayStartsAt.toString())
            .putString(QUIET_START, settings.quietStart.toString())
            .putString(QUIET_END, settings.quietEnd.toString())
            .putString(REMINDER_MORNING, settings.morningAt.toString())
            .putString(REMINDER_AFTERNOON, settings.afternoonAt.toString())
            .putString(REMINDER_EVENING, settings.eveningAt.toString())
            .apply()
    }

    /** True only the first time: the hint about turning notifications on is shown once, ever. */
    fun claimNotificationHint(): Boolean {
        if (prefs.getBoolean(NOTIFICATION_HINT_SHOWN, false)) return false
        prefs.edit().putBoolean(NOTIFICATION_HINT_SHOWN, true).apply()
        return true
    }

    private companion object {
        const val DAY_STARTS_AT = "day_starts_at"
        const val LEGACY_ABSENCE_DAYS = "absence_days"
        const val QUIET_START = "quiet_start"
        const val QUIET_END = "quiet_end"
        const val REMINDER_MORNING = "reminder_morning"
        const val REMINDER_AFTERNOON = "reminder_afternoon"
        const val REMINDER_EVENING = "reminder_evening"
        const val NOTIFICATION_HINT_SHOWN = "notification_hint_shown"
    }
}

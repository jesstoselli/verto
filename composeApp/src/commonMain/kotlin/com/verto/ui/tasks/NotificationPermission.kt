package com.verto.ui.tasks

import androidx.compose.runtime.staticCompositionLocalOf

/** Whether reminders can reach her right now; asked on every save because she can revoke it in the system at any time. */
fun interface NotificationPermission {
    fun granted(): Boolean
}

/** Shows the system permission dialog. The host owns the launcher, so the answer still arrives after the sheet closes. */
fun interface NotificationPermissionRequester {
    fun request()
}

/** Platforms without a runtime notification permission leave the default, which does nothing. */
val LocalNotificationPermissionRequester = staticCompositionLocalOf { NotificationPermissionRequester {} }

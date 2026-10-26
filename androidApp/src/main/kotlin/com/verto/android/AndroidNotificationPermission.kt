package com.verto.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.verto.data.reminders.NotificationsEnabled
import com.verto.ui.tasks.NotificationPermission

/** Before Android 13 notifications need no runtime permission. */
class AndroidNotificationPermission(private val context: Context) : NotificationPermission {
    override fun granted(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
}

/** The permission alone misses notifications turned off for the app in the system settings. */
class AndroidNotificationsEnabled(private val context: Context) : NotificationsEnabled {
    override fun enabled(): Boolean =
        AndroidNotificationPermission(context).granted() && NotificationManagerCompat.from(context).areNotificationsEnabled()
}

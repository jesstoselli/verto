package com.verto.android

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import com.verto.data.reminders.ReminderScheduler
import com.verto.data.sync.SyncScheduler
import com.verto.android.widget.WidgetIntents
import com.verto.ui.App
import com.verto.ui.tasks.LaunchRequest
import com.verto.ui.tasks.LaunchRequests
import com.verto.ui.tasks.LocalNotificationPermissionRequester
import com.verto.ui.tasks.NotificationPermissionRequester
import org.koin.android.ext.android.inject

class MainActivity : ComponentActivity() {

    private val scheduler: SyncScheduler by inject()
    private val reminders: ReminderScheduler by inject()

    // Registered on the activity, not inside the sheet: the sheet closes on save, before she answers.
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Alarms were skipped while notifications were off, and the task was saved before she answered.
        if (granted) reminders.reschedule()
        // A toast, because the sheet that asked is already gone and the task is saved either way.
        if (!granted && PrefsSettingsStore(this).claimNotificationHint()) {
            Toast.makeText(this, NOTIFICATION_HINT, Toast.LENGTH_LONG).show()
        }
    }

    private val notificationRequester = NotificationPermissionRequester {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CompositionLocalProvider(LocalNotificationPermissionRequester provides notificationRequester) { App() }
        }
        // Not on a re-creation: the request was already handed over the first time.
        if (savedInstanceState == null) handleWidget(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWidget(intent)
    }

    private fun handleWidget(intent: Intent?) {
        intent ?: return
        // Reopening from Recents replays the intent that first started the task; it was handled back then.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        when {
            intent.getBooleanExtra(WidgetIntents.EXTRA_NEW_TASK, false) -> LaunchRequests.post(LaunchRequest.NewTask)
            else -> intent.getStringExtra(WidgetIntents.EXTRA_OPEN_TASK)?.let { LaunchRequests.post(LaunchRequest.OpenTask(it)) }
        }
    }

    // Opening the app (or coming back to it) is when fresh data matters most. The upkeep also covers a
    // signed-out phone, whose sync never runs it, and a day that turned while the app sat in the background.
    override fun onStart() {
        super.onStart()
        scheduler.syncNow()
        (application as VertoApplication).runUpkeep()
    }

    private companion object {
        const val NOTIFICATION_HINT = "Pra receber lembretes, libera as notificações do Verto nos ajustes do Android."
    }
}

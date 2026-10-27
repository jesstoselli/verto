package com.verto.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberTrayState
import androidx.compose.ui.window.rememberWindowState
import com.verto.data.DailyUpkeep
import com.verto.data.db.vertoDatabase
import com.verto.data.reminders.NotificationsEnabled
import com.verto.data.reminders.ReminderScheduler
import com.verto.data.remote.TokenStore
import com.verto.data.remote.vertoHttpClient
import com.verto.data.repository.LegacyTaskMigration
import com.verto.data.settings.SettingsStore
import com.verto.data.sync.SyncScheduler
import com.verto.ui.App
import com.verto.ui.di.vertoModule
import com.verto.ui.tasks.LaunchRequest
import com.verto.ui.tasks.LaunchRequests
import com.verto.ui.tasks.NotificationPermission
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.koin.core.context.startKoin
import org.koin.dsl.module
import java.awt.Desktop
import java.awt.desktop.AppReopenedListener
import java.io.File

fun main() {
    val home = File(System.getProperty("user.home"), "Library/Application Support/Verto").apply { mkdirs() }
    val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val koin = startKoin {
        modules(
            module {
                single { vertoDatabase(File(home, "verto.db")) }
                single<TokenStore> { KeychainTokenStore() }
                single<SettingsStore> { PrefsSettingsStore() }
                single<NotificationsEnabled> { NotificationsEnabled { true } }
                single { DesktopReminders(get(), get(), get()) }
                single<ReminderScheduler> { get<DesktopReminders>() }
                // macOS asks for notification permission itself, the first time one is shown.
                single<NotificationPermission> { NotificationPermission { true } }
                single { vertoHttpClient(OkHttp.create()) }
            },
            vertoModule,
        )
    }.koin
    // Same order as the phone: an old database is moved to dated tasks before anything can edit it.
    runCatching { runBlocking { koin.get<LegacyTaskMigration>().run() } }
    val reminders = koin.get<DesktopReminders>()
    reminders.start(background)
    val sync = koin.get<SyncScheduler>().apply { start() }
    val upkeep = koin.get<DailyUpkeep>()
    background.launch { upkeep.run() }

    application {
        var visible by remember { mutableStateOf(true) }
        val tray = rememberTrayState()
        LaunchedEffect(Unit) {
            reminders.notify = { title, body -> tray.sendNotification(Notification(title, body)) }
            // Clicking the Dock icon brings back a window that was closed to the menu bar.
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().addAppEventListener(AppReopenedListener { visible = true })
            }
        }
        fun newTask() {
            visible = true
            LaunchRequests.post(LaunchRequest.NewTask)
        }

        Tray(
            icon = rememberVectorPainter(VertoMark),
            state = tray,
            tooltip = "Verto",
            onAction = { visible = true },
            menu = {
                Item("Nova tarefa", onClick = ::newTask)
                Item("Abrir Verto", onClick = { visible = true })
                Separator()
                Item("Sair", onClick = ::exitApplication)
            },
        )

        // Closing only hides the window: the app stays in the menu bar so its reminders keep coming.
        Window(
            onCloseRequest = { visible = false },
            visible = visible,
            title = "Verto",
            icon = rememberVectorPainter(VertoMark),
            state = rememberWindowState(width = 480.dp, height = 860.dp),
        ) {
            LaunchedEffect(visible) {
                if (visible) {
                    // Coming back to the window is when fresh data matters most, as on the phone.
                    sync.syncNow()
                    background.launch { upkeep.run() }
                    window.toFront()
                }
            }
            MenuBar {
                Menu("Tarefa") {
                    Item("Nova tarefa", shortcut = KeyShortcut(Key.N, meta = true), onClick = ::newTask)
                }
            }
            App()
        }
    }
}

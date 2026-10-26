package com.verto.android

import android.app.Application
import android.util.Log
import com.verto.data.db.vertoDatabase
import com.verto.data.remote.TokenStore
import com.verto.data.remote.vertoHttpClient
import com.verto.data.repository.LegacyTaskMigration
import com.verto.data.settings.SettingsStore
import com.verto.data.sync.SyncScheduler
import com.verto.ui.di.vertoModule
import com.verto.ui.tasks.NotificationPermission
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import com.verto.android.reminders.AlarmReminderScheduler
import com.verto.android.reminders.ReminderNotifications
import com.verto.data.reminders.NotificationsEnabled
import com.verto.data.reminders.ReminderActions
import com.verto.data.reminders.ReminderScheduler
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.dsl.module

class VertoApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val koin = startKoin {
            androidContext(this@VertoApplication)
            modules(
                module {
                    single { vertoDatabase(androidContext()) }
                    single<TokenStore> { PrefsTokenStore(androidContext()) }
                    single<SettingsStore> { PrefsSettingsStore(androidContext()) }
                    single<NotificationsEnabled> { AndroidNotificationsEnabled(androidContext()) }
                    single { ReminderActions(get(), get(), get()) }
                    single { AlarmReminderScheduler(androidContext(), get(), get(), get(), get()) }
                    single<ReminderScheduler> { get<AlarmReminderScheduler>() }
                    single<NotificationPermission> { AndroidNotificationPermission(androidContext()) }
                    single { vertoHttpClient(OkHttp.create()) }
                },
                vertoModule,
            )
        }.koin
        // Blocks on purpose: a save clears the pin flag, so the move to dates must finish before she can edit.
        // It is a one-shot over a handful of rows behind a flag; later launches cost one key lookup.
        // A failure must not crash every launch: the flag stays unset, so the next launch tries again.
        runCatching { runBlocking { koin.get<LegacyTaskMigration>().run() } }
            .onFailure { Log.e(TAG, "Legacy task migration failed; retrying on next launch", it) }
        ReminderNotifications.createChannel(this)
        koin.get<SyncScheduler>().start()
        koin.get<ReminderScheduler>().reschedule()
        SyncWorker.schedule(this)
    }

    private companion object {
        const val TAG = "Verto"
    }
}

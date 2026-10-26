package com.verto.ui.di

import com.verto.data.DailyUpkeep
import com.verto.data.db.VertoDatabase
import com.verto.data.db.inMemoryVertoDatabase
import com.verto.data.reminders.NotificationsEnabled
import com.verto.data.reminders.NoReminders
import com.verto.data.reminders.ReminderActions
import com.verto.data.reminders.ReminderScheduler
import com.verto.data.remote.InMemoryTokenStore
import com.verto.data.remote.TokenStore
import com.verto.data.remote.vertoHttpClient
import com.verto.data.repository.InboxRepository
import com.verto.data.repository.LegacyTaskMigration
import com.verto.data.repository.ReminderRepository
import com.verto.data.repository.SeriesRepository
import com.verto.data.repository.TaskRepository
import com.verto.data.settings.InMemorySettingsStore
import com.verto.data.settings.SettingsStore
import com.verto.data.sync.SyncEngine
import com.verto.data.sync.SyncScheduler
import com.verto.ui.common.Ticker
import com.verto.ui.tasks.NotificationPermission
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertNotNull

/** A missing or mistyped binding only shows up when the app starts; this catches it on the JVM. */
class ModuleGraphTest {

    @Test
    fun everyServiceResolves_withThePlatformBindings() {
        val db = inMemoryVertoDatabase()
        val platform = module {
            single<VertoDatabase> { db }
            single<TokenStore> { InMemoryTokenStore() }
            single<SettingsStore> { InMemorySettingsStore() }
            single<ReminderScheduler> { NoReminders }
            single<NotificationsEnabled> { NotificationsEnabled { true } }
            single<NotificationPermission> { NotificationPermission { true } }
            single { vertoHttpClient(MockEngine { respondError(HttpStatusCode.ServiceUnavailable) }) }
        }
        val koin = koinApplication { modules(platform, vertoModule) }.koin
        try {
            assertNotNull(koin.get<TaskRepository>())
            assertNotNull(koin.get<InboxRepository>())
            assertNotNull(koin.get<SeriesRepository>())
            assertNotNull(koin.get<ReminderRepository>())
            assertNotNull(koin.get<ReminderActions>())
            assertNotNull(koin.get<LegacyTaskMigration>())
            assertNotNull(koin.get<DailyUpkeep>())
            assertNotNull(koin.get<SyncEngine>())
            assertNotNull(koin.get<SyncScheduler>())
            assertNotNull(koin.get<Ticker>())
        } finally {
            koin.close()
            db.close()
        }
    }
}

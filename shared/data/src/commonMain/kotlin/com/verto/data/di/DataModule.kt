package com.verto.data.di

import com.verto.data.DailyUpkeep
import com.verto.data.IdGenerator
import com.verto.data.SystemZone
import com.verto.data.UuidIdGenerator
import com.verto.data.ZoneProvider
import com.verto.data.reminders.ReminderActions
import com.verto.data.remote.AuthSession
import com.verto.data.remote.TokenStore
import com.verto.data.remote.VertoApi
import com.verto.data.repository.CategoryRepository
import com.verto.data.repository.HabitRepository
import com.verto.data.repository.InboxRepository
import com.verto.data.repository.LegacyTaskMigration
import com.verto.data.repository.ReminderRepository
import com.verto.data.repository.SeriesRepository
import com.verto.data.repository.TaskRepository
import com.verto.data.repository.firstSyncGate
import com.verto.data.settings.SettingsRepository
import com.verto.data.sync.LocalStore
import com.verto.data.sync.SyncEngine
import com.verto.data.summary.WeekSummarySource
import com.verto.data.sync.SyncScheduler
import com.verto.data.widget.TodayDigestSource
import com.verto.domain.SettingsSource
import com.verto.domain.rules.LogicalDay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module
import kotlin.time.Clock

/**
 * Everything below the screens: storage, sync and the upkeep that keeps series and reminders current.
 * Expects a VertoDatabase, a TokenStore, a SettingsStore, a ReminderScheduler, a NotificationsEnabled and
 * an HttpClient from the platform module.
 */
val dataModule = module {
    single { SettingsRepository(get()) }
    single<SettingsSource> { get<SettingsRepository>() }
    single<Clock> { Clock.System }
    single<IdGenerator> { UuidIdGenerator }
    single<ZoneProvider> { SystemZone }
    single { LocalStore(get()) }
    singleOf(::InboxRepository)
    singleOf(::CategoryRepository)
    singleOf(::HabitRepository)
    singleOf(::TaskRepository)
    single {
        val tokens = get<TokenStore>()
        firstSyncGate(signedIn = { tokens.load() != null }, store = get())
    }
    singleOf(::SeriesRepository)
    singleOf(::ReminderRepository)
    single { ReminderActions(get(), get(), get()) }
    singleOf(::TodayDigestSource)
    singleOf(::WeekSummarySource)
    single { VertoApi(get()) }
    single { AuthSession(get(), get()) }
    single { LegacyTaskMigration(get(), get(), get(), get()) }
    single {
        val clock = get<Clock>()
        val zones = get<ZoneProvider>()
        val settings = get<SettingsSource>()
        DailyUpkeep(get(), get()) { LogicalDay.of(clock.now(), zones.current(), settings.current().dayStartsAt) }
    }
    single {
        val upkeep = get<DailyUpkeep>()
        SyncEngine(get(), get(), get(), get(), today = upkeep.today, afterPull = { upkeep.run() })
    }
    // Lives as long as the process: syncing must not stop when a screen goes away.
    single { SyncScheduler.of(get(), get(), CoroutineScope(SupervisorJob() + Dispatchers.Default)) }
}

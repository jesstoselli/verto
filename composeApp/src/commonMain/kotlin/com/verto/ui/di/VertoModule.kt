package com.verto.ui.di

import com.verto.data.IdGenerator
import com.verto.data.SystemZone
import com.verto.data.UuidIdGenerator
import com.verto.data.ZoneProvider
import com.verto.data.remote.AuthSession
import com.verto.data.remote.TokenStore
import com.verto.data.remote.VertoApi
import com.verto.data.reminders.ReminderScheduler
import com.verto.data.repository.InboxRepository
import com.verto.data.repository.LegacyTaskMigration
import com.verto.data.repository.ReminderRepository
import com.verto.data.repository.SeriesRepository
import com.verto.data.repository.TaskRepository
import com.verto.data.repository.firstSyncGate
import com.verto.data.settings.SettingsRepository
import com.verto.data.sync.LocalStore
import com.verto.data.sync.SyncEngine
import com.verto.data.sync.SyncScheduler
import com.verto.domain.SettingsSource
import com.verto.domain.rules.LogicalDay
import com.verto.ui.account.AccountViewModel
import com.verto.ui.common.ClockTicker
import com.verto.ui.common.Ticker
import com.verto.ui.inbox.InboxViewModel
import com.verto.ui.settings.SettingsViewModel
import com.verto.ui.tasks.TaskSheetArgs
import com.verto.ui.tasks.TaskSheetViewModel
import com.verto.ui.tasks.TasksViewModel
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.datetime.LocalDate
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/** Expects a VertoDatabase, a TokenStore, a SettingsStore, a ReminderScheduler, a NotificationPermission and an HttpClient from the platform module (androidApp). */
val vertoModule = module {
    single { SettingsRepository(get()) }
    single<SettingsSource> { get<SettingsRepository>() }
    single<Clock> { Clock.System }
    single<IdGenerator> { UuidIdGenerator }
    single<ZoneProvider> { SystemZone }
    single<Ticker> { ClockTicker(get()) }
    single { LocalStore(get()) }
    singleOf(::InboxRepository)
    singleOf(::TaskRepository)
    single {
        val tokens = get<TokenStore>()
        firstSyncGate(signedIn = { tokens.load() != null }, store = get())
    }
    singleOf(::SeriesRepository)
    singleOf(::ReminderRepository)
    single { VertoApi(get()) }
    single { AuthSession(get(), get()) }
    single { LegacyTaskMigration(get(), get(), get(), get()) }
    single {
        val clock = get<Clock>()
        val zones = get<ZoneProvider>()
        val settings = get<SettingsSource>()
        val series = get<SeriesRepository>()
        val reminders = get<ReminderScheduler>()
        val today = { LogicalDay.of(clock.now(), zones.current(), settings.current().dayStartsAt) }
        SyncEngine(get(), get(), get(), clock, today = today, afterPull = {
            series.ensureOccurrences(today())
            reminders.reschedule()
        })
    }
    // Lives as long as the process: syncing must not stop when a screen goes away.
    single { SyncScheduler.of(get(), get(), CoroutineScope(SupervisorJob() + Dispatchers.Default)) }
    viewModelOf(::AccountViewModel)
    viewModelOf(::InboxViewModel)
    viewModelOf(::TasksViewModel)
    viewModel { (args: TaskSheetArgs, today: LocalDate) -> TaskSheetViewModel(args, today, get(), get(), get(), get(), get(), get()) }
    viewModelOf(::SettingsViewModel)
}

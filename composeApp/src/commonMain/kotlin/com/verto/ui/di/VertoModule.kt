package com.verto.ui.di

import com.verto.data.di.dataModule
import com.verto.ui.account.AccountViewModel
import com.verto.ui.common.ClockTicker
import com.verto.ui.common.Ticker
import com.verto.ui.habits.HabitsViewModel
import com.verto.ui.inbox.InboxViewModel
import com.verto.ui.settings.CategoriesViewModel
import com.verto.ui.settings.SettingsViewModel
import com.verto.ui.summary.WeekSummaryViewModel
import com.verto.ui.tasks.TaskSheetArgs
import com.verto.ui.tasks.TaskSheetViewModel
import com.verto.ui.tasks.TasksViewModel
import kotlinx.datetime.LocalDate
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/** The screens: ViewModels and the UI clock, on top of [dataModule]. Also expects a NotificationPermission from the platform. */
val vertoModule = module {
    includes(dataModule)
    single<Ticker> { ClockTicker(get()) }
    viewModelOf(::AccountViewModel)
    viewModelOf(::InboxViewModel)
    viewModelOf(::TasksViewModel)
    viewModel { (args: TaskSheetArgs, today: LocalDate) -> TaskSheetViewModel(args, today, get(), get(), get(), get(), get(), get(), get()) }
    viewModelOf(::SettingsViewModel)
    viewModelOf(::CategoriesViewModel)
    viewModelOf(::WeekSummaryViewModel)
    viewModelOf(::HabitsViewModel)
}

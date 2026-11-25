package com.verto.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.verto.data.DailyUpkeep
import com.verto.data.IdGenerator
import com.verto.data.db.inMemoryVertoDatabase
import com.verto.data.reminders.ReminderScheduler
import com.verto.data.repository.CategoryRepository
import com.verto.data.repository.HabitRepository
import com.verto.data.repository.GenerationGate
import com.verto.data.repository.InboxRepository
import com.verto.data.repository.SeriesRepository
import com.verto.data.repository.TaskRepository
import com.verto.data.settings.InMemorySettingsStore
import com.verto.data.settings.SettingsRepository
import com.verto.data.ZoneProvider
import com.verto.data.summary.WeekSummarySource
import com.verto.data.sync.LocalStore
import com.verto.domain.rules.LogicalDay
import com.verto.ui.common.Ticker
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

class TestClock(var now: Instant) : Clock {
    override fun now(): Instant = now
}

class SequentialIds : IdGenerator {
    private var next = 0
    override fun newId(): String = "id-${++next}"
}

val TestZone: TimeZone = TimeZone.of("America/Sao_Paulo")

fun uiAt(day: Int, hour: Int, minute: Int = 0): Instant =
    LocalDateTime(2026, 10, day, hour, minute).toInstant(TestZone)

class ManualTicker(start: Instant) : Ticker {
    val now = MutableStateFlow(start)
    override fun ticks(): Flow<Instant> = now
}

class UiTestGraph(start: Instant = uiAt(15, 10)) {
    val clock = TestClock(start)
    val ids = SequentialIds()
    val settings = SettingsRepository(InMemorySettingsStore())
    val ticker = ManualTicker(start)
    val db = inMemoryVertoDatabase()
    val store = LocalStore(db)
    val inbox = InboxRepository(store, clock, ids)
    val tasks = TaskRepository(store, clock, ids)
    val categories = CategoryRepository(store, clock, ids)
    val habits = HabitRepository(store, clock, ids)
    /** How many times the reminders were asked to reschedule; a flow so a test can await it without sleeping. */
    val rescheduleCount = MutableStateFlow(0)
    val reschedules: Int get() = rescheduleCount.value
    val scheduler = ReminderScheduler { rescheduleCount.update { it + 1 } }
    /** How many times generation ran, counted at its gate. */
    var generationRuns = 0
    val series = SeriesRepository(store, clock, ids, GenerationGate { generationRuns++; true })
    val upkeep = DailyUpkeep(series, scheduler) { LogicalDay.of(clock.now(), TestZone, settings.current().dayStartsAt) }
    val weekSummary = WeekSummarySource(store, tasks, clock, ZoneProvider { TestZone }, settings)

    /** Moves both the repositories' clock and the screen's ticker. */
    fun advanceTo(instant: Instant) {
        clock.now = instant
        ticker.now.value = instant
    }
}

abstract class ViewModelTest {
    protected val graph = UiTestGraph()
    private val created = mutableListOf<ViewModel>()

    /** Background collectors (series generation) must stop before the DB closes, or they race it. */
    protected fun <T : ViewModel> track(viewModel: T): T = viewModel.also { created += it }

    @BeforeTest
    fun setMain() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        // Joined, not just cancelled: a write still running on Room's thread would hit a closed native DB.
        runBlocking { created.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() } }
        Dispatchers.resetMain()
        graph.db.close()
    }
}

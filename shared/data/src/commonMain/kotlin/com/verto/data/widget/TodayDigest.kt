package com.verto.data.widget

import com.verto.data.ZoneProvider
import com.verto.data.repository.CategoryRepository
import com.verto.data.repository.TaskRepository
import com.verto.domain.SettingsSource
import com.verto.domain.model.CategoryColor
import com.verto.domain.rules.TaskListRules
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate
import kotlin.time.Clock

data class TodayRow(
    val id: String,
    val title: String,
    val urgent: Boolean,
    /** From a day that already passed. */
    val overdue: Boolean,
    /** Null when uncategorised, or when its category was deleted. */
    val color: CategoryColor?,
)

data class TodayDigest(val date: LocalDate, val rows: List<TodayRow>)

/**
 * What the home-screen widget shows: the pending tasks of the logical today, overdue ones first, in the
 * list's own order. Built with the list's rules so the two can never disagree.
 */
class TodayDigestSource(
    private val tasks: TaskRepository,
    private val categories: CategoryRepository,
    private val clock: Clock,
    private val zones: ZoneProvider,
    private val settings: SettingsSource,
) {
    suspend fun current(): TodayDigest = observe().first()

    /** Redraws on any change to tasks, steps or categories; the clock is read at each change. */
    fun observe(): Flow<TodayDigest> = combine(
        tasks.observeTasks(),
        tasks.observeAllSteps(),
        tasks.observeDeletedOccurrences(),
        categories.observeCategories(),
    ) { taskRows, steps, deleted, live ->
        val list = TaskListRules.build(taskRows, steps, clock.now(), zones.current(), settings.current().dayStartsAt, deleted)
        val today = list.days[list.todayIndex].date
        val colors = live.associate { it.id to it.color }
        val rows = list.days
            .filter { it.date <= today }
            .flatMap { day -> day.items.map { it to (day.date < today) } }
            .filter { (item, _) -> item.task.doneAt == null }
            .map { (item, overdue) ->
                TodayRow(item.task.id, item.task.title, item.task.urgent, overdue, item.task.categoryId?.let(colors::get))
            }
        TodayDigest(today, rows)
    }
}

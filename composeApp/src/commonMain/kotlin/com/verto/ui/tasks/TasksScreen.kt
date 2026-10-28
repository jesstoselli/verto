package com.verto.ui.tasks

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.verto.domain.rules.DaySection
import com.verto.domain.rules.TaskItem
import com.verto.domain.rules.TaskList
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.verto.data.sync.SyncPhase
import com.verto.data.sync.SyncScheduler
import com.verto.ui.summary.WeekCard
import com.verto.ui.summary.WeekSummaryHost
import com.verto.ui.summary.WeekSummaryViewModel
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import com.verto.ui.theme.isDarkSurface
import com.verto.ui.theme.swatch
import com.verto.ui.theme.uncategorisedColor
import com.verto.ui.common.FoldedSurface

/** One emitted LazyColumn row; [section] lets the scroll position name the day at the top. */
private sealed interface DayRow {
    val key: String
    val section: Int

    data class Header(override val section: Int, val day: DaySection) : DayRow {
        override val key get() = "header-${day.date}"
    }

    data class Empty(override val section: Int, val day: DaySection) : DayRow {
        override val key get() = "empty-${day.date}"
    }

    data class Card(override val section: Int, val group: String, val item: TaskItem, val overdue: Boolean) : DayRow {
        override val key get() = item.task.id
    }
}

private fun groupOf(date: LocalDate) = "day-$date"
private const val SOMEDAY_GROUP = "someday"
private const val TAIL_KEY = "tail-space"

private fun headerIndexIn(rows: List<DayRow>, section: Int) =
    rows.indexOfFirst { it is DayRow.Header && it.section == section }.coerceAtLeast(0)

/**
 * Room the list end lacks for the row at [from] to reach the top; a week shorter than the screen
 * would otherwise stop short of today's header. Null while part of that stretch is off screen.
 */
private fun tailSpaceNeeded(info: LazyListLayoutInfo, rows: List<DayRow>, from: Int): Int? {
    if (rows.isEmpty()) return null
    val tail = info.visibleItemsInfo.filter { it.index in from until rows.size }
    if (tail.size != rows.size - from) return null
    return (info.viewportSize.height - info.afterContentPadding - tail.sumOf { it.size }).coerceAtLeast(0)
}

private fun dayRows(list: TaskList, reorder: ReorderState): List<DayRow> = buildList {
    list.days.forEachIndexed { index, day ->
        add(DayRow.Header(index, day))
        if (day.items.isEmpty()) {
            add(DayRow.Empty(index, day))
        } else {
            val group = groupOf(day.date)
            reorder.arrange(group, day.items).forEach { add(DayRow.Card(index, group, it, day.overdue && it.task.doneAt == null)) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TasksScreen(
    onOpenSettings: () -> Unit,
    viewModel: TasksViewModel = koinViewModel(),
    week: WeekSummaryViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val weekState by week.state.collectAsStateWithLifecycle()
    val neutral = uncategorisedColor()
    val dark = isDarkSurface()
    val accentOf: (TaskItem) -> Color = { item -> item.task.categoryId?.let { state.categoryColors[it] }?.swatch(dark) ?: neutral }
    LifecycleResumeEffect(viewModel) {
        viewModel.onResume()
        onPauseOrDispose { }
    }
    val list = state.list
    val scope = rememberCoroutineScope()
    val daysState = rememberLazyListState()
    val somedayState = rememberLazyListState()
    val daysReorder = remember(daysState) { ReorderState(daysState) }
    val somedayReorder = remember(somedayState) { ReorderState(somedayState) }
    val onReorder by rememberUpdatedState<(List<String>) -> Unit>(viewModel::reorder)

    val rows = remember(list, daysReorder.snapshot) { list?.let { dayRows(it, daysReorder) }.orEmpty() }
    val today = list?.days?.getOrNull(list.todayIndex)?.date
    // The row at the top edge, not firstVisibleItemIndex: that one may be a card hidden under a pinned header.
    val topDate by remember(rows) {
        derivedStateOf {
            daysState.layoutInfo.visibleItemsInfo
                .filter { it.offset >= 0 }
                .sortedBy { it.offset }
                .firstNotNullOfOrNull { rows.getOrNull(it.index) }
                ?.let { list?.days?.getOrNull(it.section)?.date }
        }
    }
    val currentRows by rememberUpdatedState(rows)
    val todayHeader by rememberUpdatedState(list?.let { headerIndexIn(rows, it.todayIndex) })

    var tailSpace by remember { mutableIntStateOf(0) }
    LaunchedEffect(daysState) {
        snapshotFlow { todayHeader?.let { tailSpaceNeeded(daysState.layoutInfo, currentRows, it) } }
            .filterNotNull()
            .collect { tailSpace = it }
    }

    suspend fun scrollDaysToToday(animated: Boolean) {
        // Rows composed in this pass are not laid out yet; scrolling now would land on the old, shorter list.
        snapshotFlow { currentRows.isNotEmpty() && daysState.layoutInfo.totalItemsCount > currentRows.size }.first { it }
        val target = todayHeader ?: return
        if (animated) daysState.animateScrollToItem(target) else daysState.scrollToItem(target)
        if (daysState.firstVisibleItemIndex == target && daysState.firstVisibleItemScrollOffset == 0) return
        // Stopped short: the tail spacer grows from the layout this scroll produced, so go again once it has.
        withTimeoutOrNull(1_000) {
            snapshotFlow {
                val info = daysState.layoutInfo
                val need = tailSpaceNeeded(info, currentRows, target)
                need != null && info.visibleItemsInfo.any { it.key == TAIL_KEY && it.size == need }
            }.first { it }
        }
        if (animated) daysState.animateScrollToItem(target) else daysState.scrollToItem(target)
    }

    var scrolledToToday by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(list != null) {
        if (list != null && !scrolledToToday) {
            scrollDaysToToday(animated = false)
            scrolledToToday = true
        }
    }
    LaunchedEffect(list) {
        list ?: return@LaunchedEffect
        list.days.forEach { daysReorder.settle(groupOf(it.date), it.items) }
        somedayReorder.settle(SOMEDAY_GROUP, list.someday)
    }

    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    var sheetTaskId by rememberSaveable { mutableStateOf<String?>(null) }
    var sheetDate by rememberSaveable { mutableStateOf<String?>(null) }
    var sheetCount by rememberSaveable { mutableIntStateOf(0) }
    fun openSheet(taskId: String?, date: LocalDate?) {
        sheetTaskId = taskId
        sheetDate = date?.toString()
        sheetCount++
        sheetOpen = true
    }

    // The widget's "+" and its rows land here; today is needed to open the sheet, so wait for the list.
    val launch by LaunchRequests.current.collectAsStateWithLifecycle()
    LaunchedEffect(launch, today) {
        val request = launch ?: return@LaunchedEffect
        if (today == null) return@LaunchedEffect
        when (request) {
            LaunchRequest.NewTask -> openSheet(null, today)
            is LaunchRequest.OpenTask -> openSheet(request.taskId, null)
        }
        LaunchRequests.consume(request)
    }

    var movingId by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.notice) {
        val notice = state.notice ?: return@LaunchedEffect
        val result = snackbar.showSnackbar(
            notice.text,
            actionLabel = if (notice.undoable) "Desfazer" else null,
            // Long enough to reach "Desfazer" after noticing the card is gone.
            duration = if (notice.undoable) SnackbarDuration.Long else SnackbarDuration.Short,
        )
        if (result == SnackbarResult.ActionPerformed) viewModel.undo(notice) else viewModel.noticeShown(notice)
    }
    val firstOverdue = list?.days?.indexOfFirst { it.overdue }?.takeIf { it >= 0 }

    val sync: SyncScheduler = koinInject()
    val syncStatus by sync.status.collectAsStateWithLifecycle()
    // Only a sync she started herself explains a failure; the background ones stay quiet.
    var syncAsked by remember { mutableStateOf(false) }
    LaunchedEffect(syncStatus.phase) {
        if (!syncAsked || syncStatus.phase == SyncPhase.Running) return@LaunchedEffect
        syncAsked = false
        when (syncStatus.phase) {
            SyncPhase.Offline -> snackbar.showSnackbar("Sem internet agora. Tento de novo sozinho.")
            SyncPhase.SessionExpired -> snackbar.showSnackbar("Tua sessão expirou: entra de novo em Ajustes > Conta e sync.")
            else -> Unit
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp, top = 12.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val plansSelected = state.tab == TasksTab.Days
                Text(
                    if (plansSelected) "Planos" else "Sem pressa",
                    style = MaterialTheme.typography.headlineMedium,
                )
                val count = if (plansSelected) list?.overdueCount ?: 0 else list?.somedayPending ?: 0
                if (count > 0) {
                    HeaderCountBadge(
                        count = count,
                        alert = plansSelected,
                        onClick = if (plansSelected) {
                            {
                                viewModel.selectTab(TasksTab.Days)
                                scope.launch { daysState.animateScrollToItem(0) }
                            }
                        } else null,
                    )
                }
                Spacer(Modifier.weight(1f))
                if (plansSelected && topDate != null && today != null && topDate != today) {
                    Text(
                        "Hoje",
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable(role = Role.Button) { scope.launch { scrollDaysToToday(animated = true) } }
                            .padding(horizontal = 8.dp, vertical = 14.dp),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                Text(
                    if (plansSelected) "Sem pressa" else "Ver planos",
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable(role = Role.Button) {
                            viewModel.selectTab(if (plansSelected) TasksTab.Someday else TasksTab.Days)
                        }
                        .padding(horizontal = 8.dp, vertical = 14.dp),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge,
                )
                SyncButton(syncStatus.phase, onClick = {
                    syncAsked = true
                    sync.syncNow()
                })
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        Icons.Filled.Settings,
                        contentDescription = "Ajustes",
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    )
                }
            }
            if (state.tab == TasksTab.Days && weekState.cardWeek != null) {
                // Above the list, not in it: the list's scroll maths count its rows by index.
                WeekCard(
                    onOpen = { weekState.cardWeek?.let(week::open) },
                    onDismiss = week::dismiss,
                    modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp),
                )
            }
            when (state.tab) {
                TasksTab.Days -> LazyColumn(
                    state = daysState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                ) {
                    rows.forEach { row ->
                        when (row) {
                            is DayRow.Header -> stickyHeader(key = row.key) {
                                DayHeaderRow(
                                    row.day,
                                    today,
                                    onBringToToday = if (row.section == firstOverdue) viewModel::bringOverdueToToday else null,
                                )
                            }
                            is DayRow.Empty -> item(key = row.key) {
                                Text(
                                    "Nada marcado.",
                                    Modifier.padding(start = 4.dp, top = 2.dp, bottom = 12.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            is DayRow.Card -> item(key = row.key) {
                                ReorderableCard(
                                    item = row.item,
                                    group = row.group,
                                    groupIds = { list?.days?.getOrNull(row.section)?.items.orEmpty() },
                                    overdue = row.overdue,
                                    today = today,
                                    expanded = row.item.task.id in state.expanded,
                                    reorder = daysReorder,
                                    onDrop = onReorder,
                                    viewModel = viewModel,
                                    onOpen = { openSheet(row.item.task.id, null) },
                                    onMoveAsk = { movingId = row.item.task.id },
                                    accent = accentOf(row.item),
                                )
                            }
                        }
                    }
                    if (rows.isNotEmpty()) {
                        item(key = TAIL_KEY) {
                            Spacer(Modifier.height(with(LocalDensity.current) { tailSpace.toDp() }))
                        }
                    }
                }
                TasksTab.Someday -> {
                    val someday = list?.someday.orEmpty()
                    val arranged = remember(someday, somedayReorder.snapshot) { somedayReorder.arrange(SOMEDAY_GROUP, someday) }
                    if (list != null && someday.isEmpty()) {
                        Text(
                            "Nada sem data por aqui.",
                            Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    LazyColumn(
                        state = somedayState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                    ) {
                        arranged.forEach { item ->
                            item(key = item.task.id) {
                                ReorderableCard(
                                    item = item,
                                    group = SOMEDAY_GROUP,
                                    groupIds = { list?.someday.orEmpty() },
                                    overdue = false,
                                    today = today,
                                    expanded = item.task.id in state.expanded,
                                    reorder = somedayReorder,
                                    onDrop = onReorder,
                                    viewModel = viewModel,
                                    onOpen = { openSheet(item.task.id, null) },
                                    onMoveAsk = { movingId = item.task.id },
                                    accent = accentOf(item),
                                )
                            }
                        }
                    }
                }
            }
        }
        FoldedSurface(
            onClick = {
                val date = when (state.tab) {
                    TasksTab.Someday -> null
                    TasksTab.Days -> {
                        val top = topDate ?: today
                        if (top != null && today != null && top < today) today else top
                    }
                }
                openSheet(null, date)
            },
            onClickLabel = "Nova tarefa",
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp).size(62.dp),
            color = MaterialTheme.colorScheme.primary,
            foldColor = MaterialTheme.colorScheme.secondary,
            foldSize = 13.dp,
            cornerRadius = 7.dp,
        ) {
            // The glyph would be read as "mais"; the button is "Nova tarefa".
            Box(
                Modifier.fillMaxSize().clearAndSetSemantics { contentDescription = "Nova tarefa" },
                contentAlignment = Alignment.Center,
            ) {
                Text("+", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimary)
            }
        }
        // Above the "+" so the two never overlap.
        SnackbarHost(
            snackbar,
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 92.dp),
        )
    }

    val moving = movingId?.let { id -> list?.let { (it.days.flatMap { d -> d.items } + it.someday).firstOrNull { item -> item.task.id == id } } }
    if (moving != null && today != null) {
        MoveSheet(
            today = today,
            current = moving.task.dueDate,
            onPick = { to ->
                movingId = null
                viewModel.move(moving.task.id, to)
            },
            onDismiss = { movingId = null },
        )
    }

    WeekSummaryHost(week)

    if (sheetOpen && today != null) {
        val taskId = sheetTaskId
        TaskSheet(
            args = TaskSheetArgs(taskId = taskId, initialDate = sheetDate?.let(LocalDate::parse)),
            today = today,
            onClose = { sheetOpen = false },
            sheetKey = "${taskId ?: "new"}-$sheetCount",
        )
    }
}

@Composable
private fun HeaderCountBadge(
    count: Int,
    alert: Boolean,
    onClick: (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val coral = coralColors().coral
    Box(
        Modifier
            .padding(start = 8.dp)
            .defaultMinSize(minWidth = 24.dp, minHeight = 24.dp)
            .background(if (alert) coral.copy(alpha = 0.18f) else colors.surfaceVariant, MaterialTheme.shapes.extraSmall)
            .then(
                if (onClick != null) Modifier.clickable(onClickLabel = "$count atrasadas, ir até elas", onClick = onClick)
                else Modifier.semantics { contentDescription = "$count sem data" },
            )
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "$count",
            color = if (alert) coral else colors.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun DayHeaderRow(day: DaySection, today: LocalDate?, onBringToToday: (() -> Unit)? = null) {
    val header = today?.let { dayHeader(day.date, it) } ?: DayHeader(day.date.toString(), "")
    val coral = coralColors().coral
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 8.dp, start = 4.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                header.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (day.overdue) coral else MaterialTheme.colorScheme.onBackground,
            )
            Text(
                header.detail,
                style = MaterialTheme.typography.bodyMedium,
                color = if (day.overdue) coral else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (onBringToToday != null) {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onBringToToday) { Text("Trazer pra hoje", color = coral) }
            }
        }
    }
}

@Composable
private fun LazyItemScope.ReorderableCard(
    item: TaskItem,
    group: String,
    groupIds: () -> List<TaskItem>,
    overdue: Boolean,
    today: LocalDate?,
    expanded: Boolean,
    reorder: ReorderState,
    onDrop: (List<String>) -> Unit,
    viewModel: TasksViewModel,
    onOpen: () -> Unit,
    onMoveAsk: () -> Unit,
    accent: Color,
) {
    val id = item.task.id
    val done = item.task.doneAt != null
    val dragged = reorder.draggedId == id
    val currentGroupIds by rememberUpdatedState(groupIds)
    val currentOnDrop by rememberUpdatedState(onDrop)
    val handle = Modifier.pointerInput(id) {
        detectDragGestures(
            onDragStart = { reorder.start(group, currentGroupIds().map { it.task.id }, id) },
            onDrag = { change, amount ->
                change.consume()
                reorder.drag(amount.y)
            },
            onDragEnd = { reorder.end(currentOnDrop) },
            onDragCancel = { reorder.end(currentOnDrop) },
        )
    }
    val placement = if (dragged) {
        Modifier.zIndex(1f).graphicsLayer {
            translationY = reorder.offset
            shadowElevation = 8.dp.toPx()
        }
    } else {
        // The dragged card follows the finger; animating its placement too would make it jump on each swap.
        Modifier.animateItem()
    }
    // A third of the card, so a slightly diagonal scroll never moves a task by accident.
    val swipe = rememberSwipeToDismissBoxState(positionalThreshold = { it / 3 })
    val currentToday by rememberUpdatedState(today)
    val currentMoveAsk by rememberUpdatedState(onMoveAsk)
    LaunchedEffect(swipe.settledValue) {
        when (swipe.settledValue) {
            SwipeToDismissBoxValue.StartToEnd -> currentToday?.let { viewModel.move(id, it.plus(1, DateTimeUnit.DAY)) }
            // A series occurrence can't move alone; the view model says so instead of opening the picker.
            SwipeToDismissBoxValue.EndToStart -> if (item.task.seriesId != null) viewModel.move(id, null) else currentMoveAsk()
            SwipeToDismissBoxValue.Settled -> return@LaunchedEffect
        }
        swipe.reset()
    }
    SwipeToDismissBox(
        state = swipe,
        modifier = placement.padding(vertical = 4.dp),
        gesturesEnabled = !done && !dragged,
        backgroundContent = { SwipeHint(swipe.dismissDirection) },
    ) {
        TaskCard(
            item = item,
            expanded = expanded,
            overdue = overdue,
            today = today,
            onOpen = onOpen,
            onToggleExpanded = { viewModel.toggleExpanded(id) },
            onComplete = { viewModel.complete(id, it) },
            onToggleStep = viewModel::toggleStep,
            handleModifier = handle,
            accent = accent,
        )
    }
}

/** What letting go will do, revealed under the card as it slides. */
@Composable
private fun RowScope.SwipeHint(direction: SwipeToDismissBoxValue) {
    val (text, alignment) = when (direction) {
        SwipeToDismissBoxValue.StartToEnd -> "Amanhã →" to Alignment.CenterStart
        SwipeToDismissBoxValue.EndToStart -> "← Mover pra…" to Alignment.CenterEnd
        SwipeToDismissBoxValue.Settled -> return
    }
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.small).padding(horizontal = 20.dp),
        contentAlignment = alignment,
    ) {
        Text(text, color = MaterialTheme.colorScheme.onSecondaryContainer, style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * Hand-rolled drag-to-reorder for one group (a day or Sem pressa) at a time. The new order is shown
 * locally while dragging and until the database echoes it back, so the list doesn't flash the old order on drop.
 */
private class ReorderState(private val listState: LazyListState) {
    private var group by mutableStateOf<String?>(null)
    private var order by mutableStateOf<List<String>>(emptyList())
    private var original: List<String> = emptyList()
    private var expectedIndex = -1
    private var awaitingEcho = false

    var draggedId by mutableStateOf<String?>(null)
        private set
    var offset by mutableFloatStateOf(0f)
        private set

    /** Changes whenever the local order does, so rows keyed on it are rebuilt. */
    val snapshot: Any get() = group to order

    fun arrange(group: String, items: List<TaskItem>): List<TaskItem> {
        if (this.group != group) return items
        val byId = items.associateBy { it.task.id }
        return order.mapNotNull { byId[it] }
    }

    fun start(group: String, ids: List<String>, id: String) {
        this.group = group
        order = ids
        original = ids
        draggedId = id
        offset = 0f
        awaitingEcho = false
        expectedIndex = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id }?.index ?: -1
    }

    fun drag(dy: Float) {
        val id = draggedId ?: return
        offset += dy
        val infos = listState.layoutInfo.visibleItemsInfo
        val current = infos.firstOrNull { it.key == id } ?: return
        // Until the list lays out the last swap, its positions are stale and would swap straight back.
        if (current.index != expectedIndex) return
        val at = order.indexOf(id)
        val center = current.offset + offset + current.size / 2f
        val next = order.getOrNull(at + 1)?.let { key -> infos.firstOrNull { it.key == key } }
        val prev = order.getOrNull(at - 1)?.let { key -> infos.firstOrNull { it.key == key } }
        when {
            next != null && center > next.offset + next.size / 2f -> {
                order = order.swapped(at, at + 1)
                offset -= next.size
                expectedIndex = current.index + 1
            }
            prev != null && center < prev.offset + prev.size / 2f -> {
                order = order.swapped(at, at - 1)
                offset += prev.size
                expectedIndex = current.index - 1
            }
        }
    }

    fun end(onDrop: (List<String>) -> Unit) {
        if (draggedId == null) return
        draggedId = null
        offset = 0f
        if (order != original) {
            awaitingEcho = true
            onDrop(order)
        } else {
            group = null
        }
    }

    /** Drops the local order once the data agrees with it, or once the group changed under it. */
    fun settle(group: String, items: List<TaskItem>) {
        if (!awaitingEcho || this.group != group) return
        val ids = items.map { it.task.id }
        if (ids == order || ids.toSet() != order.toSet()) {
            this.group = null
            awaitingEcho = false
        }
    }

    private fun List<String>.swapped(a: Int, b: Int): List<String> =
        toMutableList().also { val t = it[a]; it[a] = it[b]; it[b] = t }
}

/** Hidden when signed out, since there is nothing to sync with; turns while a sync runs. */
@Composable
private fun SyncButton(phase: SyncPhase, onClick: () -> Unit) {
    if (phase == SyncPhase.SignedOut) return
    val running = phase == SyncPhase.Running
    val spin = rememberInfiniteTransition(label = "sync")
    val angle by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "sync-angle")
    IconButton(onClick = onClick, enabled = !running) {
        Icon(
            SyncGlyph,
            contentDescription = if (running) "Sincronizando" else "Sincronizar",
            modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = if (running) angle else 0f },
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
        )
    }
}

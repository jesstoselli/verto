package com.verto.ui.summary

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.verto.domain.rules.WeekSummary
import com.verto.ui.common.FoldedSurface
import com.verto.ui.common.monthNames
import com.verto.ui.common.weekdayNames
import com.verto.ui.tasks.CalmBetta
import com.verto.ui.theme.accent
import com.verto.ui.theme.uncategorisedColor
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.number

/** Shows the summary sheet whenever [viewModel] has a week open. */
@Composable
fun WeekSummaryHost(viewModel: WeekSummaryViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (state.open != null) WeekSummarySheet(state, onClose = viewModel::close)
}

/** The list's quiet invitation, from Sunday evening through Monday. */
@Composable
fun WeekCard(onOpen: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    FoldedSurface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.secondaryContainer,
        foldColor = MaterialTheme.colorScheme.secondary,
        foldSize = 12.dp,
        cornerRadius = 6.dp,
        onClick = onOpen,
        onClickLabel = "Ver tua semana",
    ) {
        Row(Modifier.padding(start = 16.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Tua semana", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                Text("Dá uma olhada no que tu fez.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, contentDescription = "Dispensar", tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WeekSummarySheet(state: WeekSummaryUiState, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val week = state.open ?: return@Column
            Column {
                Text("Tua semana", style = MaterialTheme.typography.headlineSmall)
                Text(weekRange(week), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val summary = state.summary ?: return@Column
            if (summary.tasksDone == 0 && summary.stepsDone == 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(CalmBetta, contentDescription = null, modifier = Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Semana tranquila.", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyLarge)
                }
                return@Column
            }
            Totals(summary)
            if (state.categoryLines.isNotEmpty()) CategoryBars(state.categoryLines)
            summary.busiestDay?.let { day ->
                Text(
                    "${weekdayNames[day.dayOfWeek.isoDayNumber - 1].replaceFirstChar { it.uppercase() }} foi o dia mais cheio: ${summary.busiestCount} feitas.",
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            if (summary.repeats.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Repetidas", style = MaterialTheme.typography.titleSmall)
                    summary.repeats.forEach { line ->
                        Text("${line.title}: ${line.done} de ${line.due}", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun Totals(summary: WeekSummary) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text("${summary.tasksDone}", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold)
        Text(
            if (summary.tasksDone == 1) " tarefa feita" else " tarefas feitas",
            Modifier.padding(bottom = 6.dp),
            style = MaterialTheme.typography.titleMedium,
        )
    }
    if (summary.stepsDone > 0) {
        Text(
            if (summary.stepsDone == 1) "e 1 passo" else "e ${summary.stepsDone} passos",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CategoryBars(lines: List<CategoryLine>) {
    val max = lines.maxOf { it.count }.coerceAtLeast(1)
    val neutral = uncategorisedColor()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        lines.forEach { line ->
            val color = line.color?.accent() ?: neutral
            Column {
                Row {
                    Text(line.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text("${line.count}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
                Box(Modifier.fillMaxWidth().height(10.dp).background(color.copy(alpha = 0.18f), RoundedCornerShape(3.dp))) {
                    Box(Modifier.fillMaxWidth(line.count.toFloat() / max).height(10.dp).background(color, RoundedCornerShape(3.dp)))
                }
            }
        }
    }
}

/** "19 a 25 de outubro", or across months "26 de outubro a 1 de novembro". */
private fun weekRange(start: LocalDate): String {
    val end = LocalDate.fromEpochDays(start.toEpochDays() + 6)
    fun month(date: LocalDate) = monthNames[date.month.number - 1]
    return if (start.month == end.month) {
        "${start.day} a ${end.day} de ${month(end)}"
    } else {
        "${start.day} de ${month(start)} a ${end.day} de ${month(end)}"
    }
}

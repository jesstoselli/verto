package com.verto.ui.habits

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.verto.domain.model.CategoryColor
import com.verto.ui.common.ColorDot
import com.verto.ui.common.FoldedSurface
import com.verto.ui.common.VertoChoice
import com.verto.ui.common.VertoLineField
import com.verto.ui.settings.Swatch
import com.verto.ui.theme.accent
import com.verto.ui.theme.contentOn
import com.verto.ui.theme.fieldText
import kotlinx.datetime.LocalDate
import org.koin.compose.viewmodel.koinViewModel

private val WEEKDAY_INITIALS = listOf("S", "T", "Q", "Q", "S", "S", "D")

@Composable
fun HabitsScreen(viewModel: HabitsViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Text("Hábitos", Modifier.padding(start = 20.dp, top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.headlineMedium)
            MonthBar(state, onPrevious = viewModel::previousMonth, onNext = viewModel::nextMonth)
            if (state.today != null && state.cards.isEmpty()) {
                Text(
                    "Nenhum hábito ainda. Yoga, ler, caminhar: o que tu quiser acompanhar.",
                    Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(state.cards, key = { it.habit.id }) { card ->
                    HabitCardView(
                        card = card,
                        month = state.month,
                        today = state.today,
                        onEdit = { viewModel.edit(card.habit) },
                        onToday = { viewModel.toggleToday(card.habit.id) },
                        onDay = { viewModel.toggle(card.habit.id, it) },
                    )
                }
            }
        }
        FoldedSurface(
            onClick = viewModel::startNew,
            onClickLabel = "Novo hábito",
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp).size(62.dp),
            color = MaterialTheme.colorScheme.primary,
            foldColor = MaterialTheme.colorScheme.secondary,
            foldSize = 13.dp,
            cornerRadius = 7.dp,
        ) {
            Box(Modifier.fillMaxSize().clearAndSetSemantics { contentDescription = "Novo hábito" }, contentAlignment = Alignment.Center) {
                Text("+", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimary)
            }
        }
    }

    state.editor?.let { editor -> HabitEditorDialogs(editor, viewModel) }
}

@Composable
private fun MonthBar(state: HabitsUiState, onPrevious: () -> Unit, onNext: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPrevious) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Mês anterior") }
        Text(
            if (state.today == null) "" else monthTitle(state.month),
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        IconButton(onClick = onNext, enabled = state.canGoForward) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Próximo mês")
        }
    }
}

@Composable
private fun HabitCardView(
    card: HabitCard,
    month: LocalDate,
    today: LocalDate?,
    onEdit: () -> Unit,
    onToday: () -> Unit,
    onDay: (LocalDate) -> Unit,
) {
    val color = card.habit.color.accent()
    FoldedSurface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        foldColor = color.copy(alpha = 0.55f),
        foldSize = 14.dp,
        cornerRadius = 6.dp,
    ) {
        Column(Modifier.padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "Editar ${card.habit.name}", onClick = onEdit).padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ColorDot(color)
                    Text(card.habit.name, style = MaterialTheme.typography.titleMedium)
                }
                VertoChoice(label = if (card.doneToday) "Feito hoje ✓" else "Fiz hoje", selected = card.doneToday, onClick = onToday)
            }
            Row(Modifier.fillMaxWidth()) {
                WEEKDAY_INITIALS.forEach { initial ->
                    Text(
                        initial,
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            monthGrid(month).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { day ->
                        Box(Modifier.weight(1f).aspectRatio(1f).padding(3.dp), contentAlignment = Alignment.Center) {
                            if (day != null) DayCell(day, done = day in card.days, today = day == today, future = today != null && day > today, color = color, onClick = { onDay(day) })
                        }
                    }
                }
            }
            Text(countLine(card.daysIn(month), month), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DayCell(day: LocalDate, done: Boolean, today: Boolean, future: Boolean, color: Color, onClick: () -> Unit) {
    val base = Modifier.fillMaxSize()
        .background(if (done) color else Color.Transparent, CircleShape)
        .then(if (today && !done) Modifier.border(BorderStroke(1.5.dp, color), CircleShape) else Modifier)
    Box(
        (if (future) base.alpha(0.35f) else base.clickable(role = Role.Checkbox, onClick = onClick))
            .semantics { stateDescription = if (done) "feito" else "não marcado" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "${day.day}",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (today) FontWeight.Bold else FontWeight.Normal,
            color = if (done) contentOn(color) else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HabitEditorDialogs(editor: HabitEditor, viewModel: HabitsViewModel) {
    if (editor.confirmingDelete) {
        AlertDialog(
            onDismissRequest = viewModel::cancelDelete,
            title = { Text("Apagar \"${editor.originalName}\"?") },
            text = { Text("Os dias marcados nesse hábito também somem.") },
            confirmButton = {
                TextButton(onClick = viewModel::confirmDelete, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Text("Apagar")
                }
            },
            dismissButton = { TextButton(onClick = viewModel::cancelDelete) { Text("Cancelar") } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = viewModel::cancel,
        title = { Text(if (editor.id == null) "Novo hábito" else "Editar hábito") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                VertoLineField(
                    value = editor.name,
                    onValueChange = viewModel::setName,
                    placeholder = "Yoga, ler...",
                    label = "Nome",
                    textStyle = MaterialTheme.typography.fieldText,
                    singleLine = true,
                    isError = editor.nameMissing,
                    supportingText = if (editor.nameMissing) "Dá um nome pro hábito." else null,
                )
                FlowRow(
                    modifier = Modifier.selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CategoryColor.entries.forEach { color -> Swatch(color, selected = color == editor.color) { viewModel.setColor(color) } }
                }
                if (editor.id != null) {
                    TextButton(onClick = viewModel::askDelete, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                        Text("Apagar hábito")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = viewModel::save) { Text("Salvar") } },
        dismissButton = { TextButton(onClick = viewModel::cancel) { Text("Cancelar") } },
    )
}

package com.verto.ui.tasks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.verto.domain.model.RepeatKind
import com.verto.ui.theme.UrgentCoral
import com.verto.ui.theme.UrgentCoralLight
import com.verto.ui.theme.accent
import com.verto.ui.theme.fieldText
import com.verto.ui.common.ColorDot
import com.verto.ui.common.FoldedSurface
import com.verto.ui.common.VertoChoice
import com.verto.ui.common.VertoLineField
import com.verto.ui.common.VertoPrimaryButton
import com.verto.ui.common.VertoToggle
import kotlinx.datetime.LocalDate
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * [today] is a parameter because callers already know the logical day; the sheet then needs no clock of its own.
 * Callers should open it with a key that changes on every open, so each open gets a fresh ViewModel.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskSheet(
    args: TaskSheetArgs,
    today: LocalDate,
    onClose: () -> Unit,
    sheetKey: String = args.taskId ?: args.fromInboxId ?: "new",
) {
    val viewModel = koinViewModel<TaskSheetViewModel>(key = sheetKey) { parametersOf(args, today) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    var pickingDate by remember { mutableStateOf(false) }
    var pickingTime by remember { mutableStateOf(false) }
    var confirmingDiscard by remember { mutableStateOf(false) }
    val needsConfirmation by rememberUpdatedState(state.isEdit && state.dirty)

    val permissionRequester = LocalNotificationPermissionRequester.current
    LaunchedEffect(state.saved, state.deleted) {
        if (!state.saved && !state.deleted) return@LaunchedEffect
        // Asked here rather than from its own effect: closing the sheet would otherwise cancel it first.
        if (state.askNotificationPermission) {
            viewModel.notificationPermissionAsked()
            permissionRequester.request()
        }
        onClose()
    }

    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { target ->
            if (target == SheetValue.Hidden && needsConfirmation) {
                confirmingDiscard = true
                false
            } else {
                true
            }
        },
    )

    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = {
            Box(
                Modifier.padding(top = 14.dp, bottom = 18.dp).size(width = 42.dp, height = 3.dp)
                    .background(MaterialTheme.colorScheme.primary),
            )
        },
    ) {
        val titleFocus = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        val focusManager = LocalFocusManager.current
        // Only a new task starts typing: opening one to edit is often to check a step or delete it.
        if (args.taskId == null) {
            LaunchedEffect(Unit) {
                titleFocus.requestFocus()
                keyboard?.show()
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            // Only the fields scroll; the save bar below stays above the keyboard however long the form gets.
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                VertoLineField(
                    value = state.title,
                    onValueChange = viewModel::setTitle,
                    textStyle = MaterialTheme.typography.fieldText,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = "O que precisa ser feito?",
                    singleLine = true,
                    isError = state.titleMissing,
                    supportingText = if (state.titleMissing) "Dá um nome pra tarefa." else null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                    focusRequester = titleFocus,
                )

                SectionLabel("Quando")
                val choices = remember(today) { dateChoices(today) }
                val quickDates = remember(choices) { choices.filterIsInstance<DateChoice.On>().map { it.date } }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    choices.forEach { choice ->
                        when (choice) {
                            is DateChoice.On -> VertoChoice(
                                label = choice.label,
                                selected = choice.date in state.dates,
                                onClick = { viewModel.toggleDate(choice.date) },
                            )
                            DateChoice.Pick -> {
                                val picked = state.dates.firstOrNull { it !in quickDates }
                                VertoChoice(
                                    label = pickLabel(picked),
                                    selected = picked != null,
                                    onClick = { pickingDate = true },
                                )
                            }
                            DateChoice.NoDate -> VertoChoice(
                                label = "Sem data",
                                selected = state.dates.isEmpty(),
                                onClick = viewModel::setNoDate,
                            )
                        }
                    }
                }

                if (state.dates.isNotEmpty()) {
                    SectionLabel("Repetir")
                    RepeatChoices(
                        state = state,
                        onPick = viewModel::setRepeat,
                        onEvery = viewModel::setEvery,
                    )
                }

                if (state.categories.isNotEmpty()) {
                    SectionLabel("Categoria")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.categories.forEach { category ->
                            VertoChoice(
                                label = category.name,
                                selected = category.id == state.categoryId,
                                onClick = { viewModel.toggleCategory(category.id) },
                                leading = { ColorDot(category.color.accent()) },
                            )
                        }
                    }
                }

                UrgentRow(urgent = state.urgent, onToggle = viewModel::toggleUrgent)

                if (state.dates.isNotEmpty()) {
                    SectionLabel("Me lembrar")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.reminderTimes.forEach { (period, time) ->
                            VertoChoice(
                                label = reminderName(period),
                                detail = reminderClock(time),
                                selected = period in state.reminders,
                                onClick = { viewModel.toggleReminder(period) },
                            )
                        }
                        VertoChoice(
                            label = state.reminderTime?.let { "⏰ ${reminderClock(it)}" } ?: "⏰ Hora…",
                            selected = state.reminderTime != null,
                            onClick = { pickingTime = true },
                        )
                    }
                    if (state.reminderTime != null) {
                        Text(
                            "Lembro meia hora antes.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                SectionLabel("Passos, se ajudar")
                StepFields(
                    steps = state.steps,
                    onChange = viewModel::setStep,
                    onAddAfter = viewModel::addStepAfter,
                    onRemove = viewModel::removeStep,
                    onMove = viewModel::moveStep,
                )

                VertoLineField(
                    value = state.notes,
                    onValueChange = viewModel::setNotes,
                    textStyle = MaterialTheme.typography.fieldText,
                    modifier = Modifier.fillMaxWidth(),
                    label = "Notas, se precisar",
                    placeholder = "Anotações livres",
                    minLines = 2,
                )

                if (state.isEdit) {
                    TextButton(
                        onClick = viewModel::delete,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text("Excluir tarefa") }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.saveError?.let { message ->
                    Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
                VertoPrimaryButton(label = "Salvar", onClick = viewModel::save)
            }
        }
    }

    if (pickingTime) {
        ReminderTimePicker(
            initial = state.reminderTime,
            onPick = {
                pickingTime = false
                viewModel.setReminderTime(it)
            },
            onDismiss = { pickingTime = false },
        )
    }
    if (pickingDate) {
        DueDatePicker(
            initial = state.dates.maxOrNull(),
            onPick = {
                viewModel.pickDate(it)
                pickingDate = false
            },
            onDismiss = { pickingDate = false },
        )
    }

    if (state.confirmDelete) {
        AlertDialog(
            onDismissRequest = viewModel::cancelDelete,
            title = { Text("Excluir só esse dia ou parar de repetir?") },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(onClick = viewModel::deleteOnlyThisDay) { Text("Só esse dia") }
                    TextButton(
                        onClick = viewModel::stopRepeating,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text("Parar de repetir") }
                    TextButton(onClick = viewModel::cancelDelete) { Text("Cancelar") }
                }
            },
        )
    }

    if (confirmingDiscard) {
        AlertDialog(
            onDismissRequest = { confirmingDiscard = false },
            title = { Text("Descartar as mudanças?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmingDiscard = false
                    onClose()
                }) { Text("Descartar") }
            },
            dismissButton = { TextButton(onClick = { confirmingDiscard = false }) { Text("Continuar editando") } },
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun RepeatChoices(state: TaskSheetState, onPick: (RepeatKind?) -> Unit, onEvery: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        VertoChoice(label = "Não repetir", selected = !state.weekly, onClick = { onPick(null) })
        RepeatKind.entries.forEach { kind ->
            VertoChoice(
                label = if (kind == RepeatKind.EveryNDays && state.weekly && state.repeatKind == kind) "A cada ${state.every} dias" else repeatName(kind),
                selected = state.weekly && state.repeatKind == kind,
                onClick = { onPick(kind) },
            )
        }
    }
    if (state.weekly && state.repeatKind == RepeatKind.EveryNDays) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("A cada", style = MaterialTheme.typography.bodyLarge)
            IconButton(onClick = { onEvery(state.every - 1) }, enabled = state.every > MIN_EVERY) { Text("−", style = MaterialTheme.typography.titleLarge) }
            Text("${state.every}", style = MaterialTheme.typography.titleMedium)
            IconButton(onClick = { onEvery(state.every + 1) }, enabled = state.every < MAX_EVERY) { Text("+", style = MaterialTheme.typography.titleLarge) }
            Text("dias", style = MaterialTheme.typography.bodyLarge)
        }
    }
    if (state.earliestDayOnly) {
        Text(
            "Vale só o dia mais cedo que tu marcou.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun UrgentRow(urgent: Boolean, onToggle: () -> Unit) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val coral: Color = if (dark) UrgentCoral else UrgentCoralLight
    FoldedSurface(
        modifier = Modifier.fillMaxWidth(),
        foldColor = if (urgent) coral else MaterialTheme.colorScheme.outlineVariant,
        foldSize = 9.dp,
        cornerRadius = 4.dp,
        color = if (urgent) coral.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainer,
        onClick = onToggle,
        onClickLabel = "Urgente",
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Urgente", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            VertoToggle(checked = urgent, onToggle = onToggle, accent = coral)
        }
    }
}

@Composable
private fun StepFields(
    steps: List<String>,
    onChange: (Int, String) -> Unit,
    onAddAfter: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val requesters = remember(steps.size) { List(steps.size) { FocusRequester() } }
    var focusIndex by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(focusIndex, steps.size) {
        val target = focusIndex ?: return@LaunchedEffect
        requesters.getOrNull(target)?.requestFocus()
        focusIndex = null
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        steps.forEachIndexed { index, title ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                VertoLineField(
                    value = title,
                    onValueChange = { onChange(index, it) },
                    textStyle = MaterialTheme.typography.fieldText,
                    modifier = Modifier.weight(1f),
                    leading = { Text("${index + 1}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary) },
                    placeholder = "O que fazer",
                    singleLine = true,
                    focusRequester = requesters[index],
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = {
                        // Enter on a filled last step opens the next one; on an empty last step it just moves on.
                        if (index == steps.lastIndex && title.isNotBlank()) {
                            onAddAfter(index)
                            focusIndex = index + 1
                        } else {
                            focusManager.moveFocus(FocusDirection.Next)
                        }
                    }),
                )
                IconButton(onClick = { onMove(index, index - 1) }, enabled = index > 0) {
                    Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Subir")
                }
                IconButton(onClick = { onMove(index, index + 1) }, enabled = index < steps.lastIndex) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Descer")
                }
                IconButton(onClick = { onRemove(index) }) {
                    Icon(Icons.Filled.Close, contentDescription = "Remover")
                }
            }
        }
        TextButton(onClick = {
            onAddAfter(steps.lastIndex)
            focusIndex = steps.size
        }) { Text("Adicionar passo") }
    }
}

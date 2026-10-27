package com.verto.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.verto.ui.common.ClockMask
import com.verto.ui.common.EditorScaffold
import com.verto.ui.common.EditorSection
import com.verto.ui.common.Hint
import com.verto.ui.common.VertoChoice
import com.verto.ui.common.VertoLineField
import com.verto.ui.common.VertoSecondaryButton
import com.verto.ui.summary.WeekSummaryHost
import com.verto.ui.summary.WeekSummaryViewModel
import org.koin.compose.viewmodel.koinViewModel
import com.verto.ui.theme.fieldText

@Composable
fun SettingsScreen(
    onOpenAccount: () -> Unit,
    onClose: () -> Unit,
    viewModel: SettingsViewModel = koinViewModel(),
    week: WeekSummaryViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    EditorScaffold(title = "Ajustes", onBack = onClose) {
        EditorSection("Tua semana", hint = "O que tu fez na última semana, sem cobrança.") {
            VertoSecondaryButton(label = "Ver tua semana", onClick = week::openLatest)
        }
        CategoriesSection()
        EditorSection("Virada do dia", hint = "Antes desse horário ainda conta como ontem.") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                (0..6).forEach { hour ->
                    VertoChoice(
                        label = "0$hour:00",
                        selected = state.dayStartHour == hour,
                        onClick = { viewModel.setDayStartHour(hour) },
                    )
                }
            }
        }
        EditorSection("Horário de silêncio", hint = "Quando o Verto tiver notificações, elas ficam quietas nesse intervalo.") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                VertoLineField(
                    value = state.quietStart,
                    onValueChange = viewModel::setQuietStart,
                    placeholder = "22:00",
                    modifier = Modifier.weight(1f),
                    label = "De",
                    textStyle = MaterialTheme.typography.fieldText,
                    singleLine = true,
                    visualTransformation = ClockMask,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                VertoLineField(
                    value = state.quietEnd,
                    onValueChange = viewModel::setQuietEnd,
                    placeholder = "08:00",
                    modifier = Modifier.weight(1f),
                    label = "Até",
                    textStyle = MaterialTheme.typography.fieldText,
                    singleLine = true,
                    visualTransformation = ClockMask,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
            state.message?.let { Hint(it) }
        }
        EditorSection("Lembretes", hint = "Os horários de manhã, tarde e noite em que o Verto te lembra das tarefas.") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                VertoLineField(
                    value = state.morning,
                    onValueChange = viewModel::setMorning,
                    placeholder = "09:00",
                    modifier = Modifier.weight(1f),
                    label = "Manhã",
                    textStyle = MaterialTheme.typography.fieldText,
                    singleLine = true,
                    visualTransformation = ClockMask,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                VertoLineField(
                    value = state.afternoon,
                    onValueChange = viewModel::setAfternoon,
                    placeholder = "14:00",
                    modifier = Modifier.weight(1f),
                    label = "Tarde",
                    textStyle = MaterialTheme.typography.fieldText,
                    singleLine = true,
                    visualTransformation = ClockMask,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                VertoLineField(
                    value = state.evening,
                    onValueChange = viewModel::setEvening,
                    placeholder = "19:00",
                    modifier = Modifier.weight(1f),
                    label = "Noite",
                    textStyle = MaterialTheme.typography.fieldText,
                    singleLine = true,
                    visualTransformation = ClockMask,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
            state.reminderMessage?.let { Hint(it) }
        }
        EditorSection("Conta e sync", hint = "Login, sair e quando foi a última sincronização.") {
            VertoSecondaryButton(label = "Abrir Conta e sync", onClick = onOpenAccount)
        }
    }
    WeekSummaryHost(week)
}

package com.verto.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.verto.ui.common.EditorSection
import com.verto.ui.common.ClockMask
import com.verto.ui.common.EditorScaffold
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import com.verto.ui.theme.fieldText

@Composable
fun AnchorEditorScreen(
    anchorId: String?,
    onClose: () -> Unit,
    viewModel: AnchorEditorViewModel = koinViewModel(parameters = { parametersOf(AnchorEditorArgs(anchorId)) }),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.closed) { if (state.closed) onClose() }

    EditorScaffold(title = if (state.id == null) "Nova âncora" else "Âncora", onBack = onClose) {
        if (!state.loaded) return@EditorScaffold
        EditorSection(
            title = "Um momento do dia",
            hint = "A âncora puxa suas rotinas, como “Acordei” ou “Cheguei em casa”.",
        ) {
            OutlinedTextField(
                value = state.name,
                textStyle = MaterialTheme.typography.fieldText,
                onValueChange = viewModel::setName,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Nome") },
                singleLine = true,
            )
            Text("Janela de horário", style = MaterialTheme.typography.titleSmall)
            Text(
                "Se você não tocar na âncora, ela dispara quando a janela abre.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = state.start,
                    onValueChange = viewModel::setStart,
                    modifier = Modifier.weight(1f),
                    textStyle = MaterialTheme.typography.fieldText,
                    label = { Text("De") },
                    placeholder = { Text("12:00") },
                    singleLine = true,
                    visualTransformation = ClockMask,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                OutlinedTextField(
                    value = state.end,
                    onValueChange = viewModel::setEnd,
                    modifier = Modifier.weight(1f),
                    textStyle = MaterialTheme.typography.fieldText,
                    label = { Text("Até") },
                    placeholder = { Text("14:00") },
                    singleLine = true,
                    visualTransformation = ClockMask,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
        }
        state.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(onClick = viewModel::save, modifier = Modifier.fillMaxWidth()) { Text("Salvar") }
        if (state.id != null) {
            TextButton(onClick = viewModel::delete) { Text("Apagar âncora") }
        }
    }
}

package com.verto.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.verto.domain.model.CategoryColor
import com.verto.ui.common.ColorDot
import com.verto.ui.common.EditorSection
import com.verto.ui.common.FoldedSurface
import com.verto.ui.common.Hint
import com.verto.ui.common.VertoLineField
import com.verto.ui.common.VertoSecondaryButton
import com.verto.ui.theme.accent
import com.verto.ui.theme.contentOn
import com.verto.ui.theme.fieldText
import com.verto.ui.theme.label
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun CategoriesSection(viewModel: CategoriesViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    EditorSection("Categorias", hint = "A cor da categoria aparece na faixa e na dobra de cada tarefa.") {
        if (state.categories.isEmpty()) {
            Hint("Nenhuma ainda. Trabalho, Casa, Saúde: o que fizer sentido pra ti.")
        }
        state.categories.forEach { category ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable(role = Role.Button, onClickLabel = "Editar ${category.name}") { viewModel.edit(category) }
                    .semantics { stateDescription = category.color.label() },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ColorDot(category.color.accent())
                Text(category.name, style = MaterialTheme.typography.bodyLarge)
            }
        }
        VertoSecondaryButton(label = "Nova categoria", onClick = viewModel::startNew)
    }

    state.editor?.let { editor ->
        if (editor.confirmingDelete) {
            AlertDialog(
                onDismissRequest = viewModel::cancelDelete,
                title = { Text("Apagar \"${editor.originalName}\"?") },
                text = { Text("As tarefas dessa categoria ficam sem categoria. Nada é apagado.") },
                confirmButton = {
                    TextButton(
                        onClick = viewModel::confirmDelete,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text("Apagar") }
                },
                dismissButton = { TextButton(onClick = viewModel::cancelDelete) { Text("Cancelar") } },
            )
        } else {
            CategoryEditorDialog(
                editor = editor,
                onName = viewModel::setName,
                onColor = viewModel::setColor,
                onSave = viewModel::save,
                onDelete = viewModel::askDelete,
                onDismiss = viewModel::cancel,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryEditorDialog(
    editor: CategoryEditor,
    onName: (String) -> Unit,
    onColor: (CategoryColor) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editor.id == null) "Nova categoria" else "Editar categoria") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                VertoLineField(
                    value = editor.name,
                    onValueChange = onName,
                    placeholder = "Trabalho, Casa...",
                    label = "Nome",
                    textStyle = MaterialTheme.typography.fieldText,
                    singleLine = true,
                    isError = editor.nameMissing,
                    supportingText = if (editor.nameMissing) "Dá um nome pra categoria." else null,
                )
                FlowRow(
                    modifier = Modifier.selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CategoryColor.entries.forEach { color ->
                        Swatch(color, selected = color == editor.color) { onColor(color) }
                    }
                }
                if (editor.id != null) {
                    TextButton(
                        onClick = onDelete,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text("Apagar categoria") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onSave) { Text("Salvar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
internal fun Swatch(color: CategoryColor, selected: Boolean, onClick: () -> Unit) {
    val fill = color.accent()
    FoldedSurface(
        modifier = Modifier
            .size(48.dp)
            .semantics {
                contentDescription = color.label()
                role = Role.RadioButton
                this.selected = selected
            },
        foldColor = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
        foldSize = if (selected) 10.dp else 0.dp,
        color = fill,
        cornerRadius = 6.dp,
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.onSurface) else null,
        onClick = onClick,
        onClickLabel = color.label(),
    ) {
        if (selected) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = contentOn(fill), modifier = Modifier.size(22.dp))
            }
        }
    }
}

package com.verto.ui.tasks

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.verto.domain.rules.TaskItem
import kotlinx.datetime.LocalDate
import com.verto.ui.common.FoldedSurface
import com.verto.ui.common.VertoCheck
import com.verto.ui.theme.OnUrgentCoral
import com.verto.ui.theme.OnUrgentCoralLight
import com.verto.ui.theme.UrgentCoral
import com.verto.ui.theme.UrgentCoralLight

/** The pale coral fails contrast on light surfaces, so each theme gets its own pair. */
data class CoralColors(val coral: Color, val onCoral: Color)

@Composable
fun coralColors(): CoralColors =
    if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) {
        CoralColors(UrgentCoral, OnUrgentCoral)
    } else {
        CoralColors(UrgentCoralLight, OnUrgentCoralLight)
    }

fun stepsLine(item: TaskItem): String? = when {
    item.steps.isEmpty() -> null
    item.stepsLeft == 0 -> "tudo feito"
    else -> "${item.stepsLeft} de ${item.steps.size} passos faltando"
}

@Composable
fun TaskCard(
    item: TaskItem,
    expanded: Boolean,
    overdue: Boolean,
    today: LocalDate?,
    onOpen: () -> Unit,
    onToggleExpanded: () -> Unit,
    onComplete: (Boolean) -> Unit,
    onToggleStep: (String) -> Unit,
    handleModifier: Modifier,
    modifier: Modifier = Modifier,
    /** The category's colour, or the neutral one: drawn on the fold and the progress stripe. */
    accent: Color,
) {
    val task = item.task
    val done = task.doneAt != null
    val notes = task.notes?.takeIf { it.isNotBlank() }
    val hasDetails = item.steps.isNotEmpty() || notes != null
    val coral = coralColors()
    FoldedSurface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (done) 0.58f else 1f),
        foldColor = accent.copy(alpha = if (done) 0.22f else 0.55f),
        foldSize = 14.dp,
        cornerRadius = 6.dp,
        border = if (overdue) BorderStroke(1.dp, coral.coral.copy(alpha = 0.35f)) else null,
    ) {
        Row(Modifier.height(IntrinsicSize.Min).alpha(if (done) 0.68f else 1f)) {
            ProgressStripe(item.progress, muted = done, accent = accent)
            Column(Modifier.weight(1f)) {
                Row(
                    Modifier.fillMaxWidth().padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // The glyph stays small; the box around it is a full touch target so a drag lands on the first try.
                    Box(
                        handleModifier
                            .size(48.dp)
                            .semantics { contentDescription = "Arrastar pra reordenar" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("⋮⋮", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                    }
                    Column(
                        Modifier
                            .weight(1f)
                            .clickable(onClickLabel = "Editar tarefa", onClick = onOpen)
                            .padding(vertical = 12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                task.title,
                                modifier = Modifier.weight(1f, fill = false),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyLarge,
                                textDecoration = if (done) TextDecoration.LineThrough else null,
                                color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                            )
                            if (notes != null) {
                                Icon(
                                    NoteGlyph,
                                    contentDescription = "Tem notas",
                                    modifier = Modifier.padding(start = 6.dp).size(14.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (item.repeating) {
                                Icon(
                                    Icons.Filled.Refresh,
                                    contentDescription = "Repete toda semana",
                                    modifier = Modifier.padding(start = 6.dp).size(14.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        // Without today the label can't be worded, and a wrong day name would be worse than none.
                        if (item.missed != null && today != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    SadBetta,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    missedLabel(item.missed!!, today),
                                    modifier = Modifier.padding(start = 4.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        stepsLine(item)?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (task.urgent) {
                        // Spacing keeps the tag off the title even when the title is cut short.
                        Text(
                            "Urgente",
                            modifier = Modifier
                                .padding(start = 8.dp)
                                .background(coral.coral, RoundedCornerShape(2.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            color = coral.onCoral,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    if (hasDetails) {
                        IconButton(onClick = onToggleExpanded) {
                            Icon(
                                if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                contentDescription = when {
                                    item.steps.isEmpty() -> if (expanded) "Esconder notas" else "Mostrar notas"
                                    else -> if (expanded) "Esconder passos" else "Mostrar passos"
                                },
                            )
                        }
                    }
                    CompleteButton(done = done, onClick = { onComplete(!done) })
                }
                if (expanded && hasDetails) {
                    Column(Modifier.padding(start = 20.dp, end = 12.dp, bottom = 8.dp)) {
                        item.steps.forEach { step ->
                            val checked = step.doneAt != null
                            Row(
                                Modifier.fillMaxWidth().clickable { onToggleStep(step.id) },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                VertoCheck(checked = checked, onCheckedChange = { onToggleStep(step.id) })
                                Text(
                                    step.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    textDecoration = if (checked) TextDecoration.LineThrough else null,
                                )
                            }
                        }
                        if (notes != null) {
                            val linkColor = MaterialTheme.colorScheme.primary
                            Text(
                                remember(notes, linkColor) { notesWithLinks(notes, linkColor) },
                                modifier = Modifier.padding(
                                    start = if (item.steps.isEmpty()) 8.dp else 12.dp,
                                    top = if (item.steps.isEmpty()) 0.dp else 4.dp,
                                    bottom = 4.dp,
                                ),
                                maxLines = 6,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgressStripe(progress: Float, muted: Boolean, accent: Color) {
    Box(
        Modifier
            .width(6.dp)
            .fillMaxHeight()
            // The track carries the category colour, so a task with nothing done still shows which one it is;
            // it stays well below the full-colour fill so progress still reads.
            .background(accent.copy(alpha = if (muted) 0.12f else 0.75f)),
    ) {
        if (progress > 0f) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(progress.coerceIn(0f, 1f))
                    .background(accent.copy(alpha = if (muted) 0.3f else 1f)),
            )
        }
    }
}

@Composable
private fun CompleteButton(done: Boolean, onClick: () -> Unit) {
    VertoCheck(
        checked = done,
        onCheckedChange = { onClick() },
        modifier = Modifier.padding(start = 4.dp).semantics {
            contentDescription = if (done) "Desconcluir" else "Concluir"
        },
    )
}

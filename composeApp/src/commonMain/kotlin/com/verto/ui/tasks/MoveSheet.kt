package com.verto.ui.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.verto.ui.common.VertoChoice
import kotlinx.datetime.LocalDate

/** The day pills of the task sheet, for moving one task without opening it. Null is "Sem pressa". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoveSheet(today: LocalDate, current: LocalDate?, onPick: (LocalDate?) -> Unit, onDismiss: () -> Unit) {
    var pickingDate by remember { mutableStateOf(false) }
    val choices = remember(today) { dateChoices(today) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
            Text("Mover pra…", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                choices.forEach { choice ->
                    when (choice) {
                        is DateChoice.On -> VertoChoice(
                            label = choice.label,
                            selected = choice.date == current,
                            onClick = { onPick(choice.date) },
                        )
                        DateChoice.Pick -> VertoChoice(label = pickLabel(null), selected = false, onClick = { pickingDate = true })
                        DateChoice.NoDate -> VertoChoice(label = "Sem pressa", selected = current == null, onClick = { onPick(null) })
                    }
                }
            }
        }
    }
    if (pickingDate) {
        DueDatePicker(
            initial = current,
            onPick = {
                pickingDate = false
                onPick(it)
            },
            onDismiss = { pickingDate = false },
        )
    }
}

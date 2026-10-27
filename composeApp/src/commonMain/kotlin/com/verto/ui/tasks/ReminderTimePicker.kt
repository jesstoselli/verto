package com.verto.ui.tasks

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import kotlinx.datetime.LocalTime

/** Picks the time of a timed reminder; "Tirar" clears one already set. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderTimePicker(initial: LocalTime?, onPick: (LocalTime?) -> Unit, onDismiss: () -> Unit) {
    val picker = rememberTimePickerState(
        initialHour = initial?.hour ?: 9,
        initialMinute = initial?.minute ?: 0,
        is24Hour = true,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Que horas?") },
        text = { TimePicker(state = picker) },
        confirmButton = {
            TextButton(onClick = { onPick(LocalTime(picker.hour, picker.minute)) }) { Text("Ok") }
        },
        dismissButton = {
            Row {
                if (initial != null) TextButton(onClick = { onPick(null) }) { Text("Tirar") }
                TextButton(onClick = onDismiss) { Text("Cancelar") }
            }
        },
    )
}

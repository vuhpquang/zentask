package com.vuhpquang.zentask.android.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/** A clock time, in minutes after midnight. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeDialog(title: String, minutes: Int, close: () -> Unit, pick: (Int) -> Unit) {
    val state = rememberTimePickerState(initialHour = minutes / 60, initialMinute = minutes % 60, is24Hour = true)
    AlertDialog(
        onDismissRequest = close,
        title = { Text(title) },
        text = { TimePicker(state) },
        confirmButton = { TextButton(onClick = { pick(state.hour * 60 + state.minute); close() }) { Text("OK") } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
    )
}

/** "Start reminding" values (habit encoding): every day / a weekday / a day of the month / the month's first weekday. */
internal fun remindFromChoices(monthly: Boolean): List<Int?> =
    listOf<Int?>(null) + (if (monthly) (1..7).map { com.vuhpquang.zentask.model.Habit.REMIND_FIRST_WEEKDAY + it } else emptyList()) +
        (1..(if (monthly) 31 else 7))

internal fun remindFromLabel(monthly: Boolean, d: Int?, none: String = "Every day"): String = when {
    d == null -> none
    monthly && d > com.vuhpquang.zentask.model.Habit.REMIND_FIRST_WEEKDAY ->
        "From the first " + DayOfWeek.of(d - com.vuhpquang.zentask.model.Habit.REMIND_FIRST_WEEKDAY).getDisplayName(TextStyle.FULL, Locale.getDefault())
    monthly -> "From day $d"
    else -> "From " + DayOfWeek.of(d).getDisplayName(TextStyle.FULL, Locale.getDefault())
}

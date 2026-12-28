package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.model.Place
import com.vuhpquang.zentask.tasks.PlaceWindow
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/** Place condition of a task or habit, as stored: mode (null = or) and the AND window. */
data class PlaceCondition(val mode: String?, val from: String?, val to: String?) {
    val isAnd get() = mode == Place.MODE_AND

    /** "18:00–22:00" for AND (defaults filled in), null for or. */
    fun windowText(defaultFrom: Int): String? = if (!isAnd) null else
        (from ?: PlaceWindow.text(defaultFrom)) + "–" + (to ?: "23:59")
}

/**
 * "Remind when": time or place, whichever comes first (that day), or only at the place inside a window.
 * [defaultFrom] = minutes after midnight shown when From is unset (the item's reminder time).
 */
@Composable
fun PlaceConditionEditor(value: PlaceCondition, defaultFrom: Int, change: (PlaceCondition) -> Unit) {
    var picking by remember { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Remind when", style = MaterialTheme.typography.labelLarge)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf(Place.MODE_OR to "Time or place", Place.MODE_AND to "Place, in hours").forEachIndexed { i, (mode, label) ->
                SegmentedButton(selected = (value.mode ?: Place.MODE_OR) == mode, onClick = { change(value.copy(mode = mode)) },
                    shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(label) }
            }
        }
        Text(
            if (value.isAnd) "Only when you arrive or leave between these times. Already there when they start also reminds."
            else "Whichever comes first reminds you; the other stays quiet for the rest of that day.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (value.isAnd) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picking = "from" }) { Text("From " + (value.from ?: PlaceWindow.text(defaultFrom))) }
                OutlinedButton(onClick = { picking = "to" }) { Text("To " + (value.to ?: "23:59")) }
            }
        }
    }
    picking?.let { which ->
        val current = PlaceWindow.minutes(if (which == "from") value.from else value.to) ?: if (which == "from") defaultFrom else 23 * 60 + 59
        TimeDialog(if (which == "from") "From" else "To", current, close = { picking = null }) { m ->
            val text = PlaceWindow.text(m)
            change(if (which == "from") value.copy(from = text) else value.copy(to = text))
        }
    }
}

/** An explicit From must be before To (a default From that isn't falls back to midnight, see LocationPlanner.inWindow). */
fun placeWindowValid(c: PlaceCondition): Boolean {
    if (!c.isAnd) return true
    val from = PlaceWindow.minutes(c.from) ?: return true
    return from < (PlaceWindow.minutes(c.to) ?: (23 * 60 + 59))
}

/** The task's version: a dialog from the Location chip, saved on Save. */
@Composable
fun PlaceConditionDialog(initial: PlaceCondition, defaultFrom: Int, close: () -> Unit, save: (PlaceCondition) -> Unit) {
    var value by remember { mutableStateOf(initial) }
    val valid = placeWindowValid(value)
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Location reminder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PlaceConditionEditor(value, defaultFrom) { value = it }
                if (!valid) Text("The start must be before the end.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { save(value); close() }) { Text("Save") } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
    )
}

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

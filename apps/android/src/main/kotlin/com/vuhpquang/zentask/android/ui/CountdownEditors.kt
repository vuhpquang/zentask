package com.vuhpquang.zentask.android.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.model.Countdown
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val PALETTE = listOf("#5B5FE9", "#8B5CF6", "#EC4899", "#EF4444", "#F59E0B", "#10B981", "#06B6D4", "#64748B")
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorRow(selected: String, pick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (hex in PALETTE) {
            val c = ZenColors.hex(hex) ?: Color.Gray
            Box(
                Modifier.size(28.dp).clip(CircleShape).background(c)
                    // A 0 dp border still draws a hairline in Compose: only add it when selected.
                    .then(if (hex.equals(selected, ignoreCase = true)) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                    .clickable { pick(hex) },
            )
        }
    }
}

fun fmtNumber(v: Double) = if (v % 1.0 == 0.0) v.toLong().toString() else "%.1f".format(v)

/** Create or edit a countdown; birthdays and anniversaries repeat every year. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun CountdownEditorDialog(app: ZenApp, editing: Countdown?, close: () -> Unit) {
    var name by remember { mutableStateOf(editing?.name.orEmpty()) }
    var type by remember { mutableStateOf(editing?.type ?: "COUNTDOWN") }
    var color by remember { mutableStateOf(editing?.color ?: PALETTE[0]) }
    var showInCalendar by remember { mutableStateOf(editing?.showInCalendar ?: true) }
    var date by remember {
        mutableStateOf(editing?.date?.takeIf { it > 0 }?.let { LocalDate.of(it / 10_000, it / 100 % 100, it % 100) } ?: LocalDate.now().plusDays(7))
    }
    var pickingDate by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val defaults = remember { com.vuhpquang.zentask.notify.NotificationPlanner.defaultCountdownReminders(app.core.notificationPrefs()) }
    var reminders by remember { mutableStateOf(editing?.reminders) }
    var addDays by remember { mutableStateOf(1) }
    val types = listOf("COUNTDOWN" to "Countdown", "BIRTHDAY" to "Birthday", "ANNIVERSARY" to "Anniversary", "HOLIDAY" to "Holiday")
    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (editing == null) "New countdown" else "Edit countdown") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((t, label) in types) FilterChip(selected = type == t, onClick = { type = t }, label = { Text(label) })
                }
                ColorRow(color) { color = it }
                OutlinedButton(onClick = { pickingDate = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(date.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy")))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Show in calendar", Modifier.weight(1f))
                    Switch(checked = showInCalendar, onCheckedChange = { showInCalendar = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Reminders", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                    if (reminders != null) TextButton(onClick = { reminders = null }) { Text("Use defaults") }
                }
                val shown = reminders ?: defaults
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (r in shown) {
                        InputChip(selected = false, onClick = { reminders = shown - r },
                            label = { Text(com.vuhpquang.zentask.notify.NotificationPlanner.countdownReminderTitle(r)) },
                            trailingIcon = { Icon(Icons.Filled.Close, "Remove", Modifier.size(18.dp)) })
                    }
                }
                if (shown.isEmpty()) Text("No reminders", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (addDays == 0) "On the day" else "$addDays day${if (addDays == 1) "" else "s"} before", Modifier.weight(1f))
                    TextButton(onClick = { if (addDays > 0) addDays-- }) { Text("−") }
                    TextButton(onClick = { if (addDays < 365) addDays++ }) { Text("+") }
                    AssistChip(onClick = {
                        TimePickerDialog(context, { _, h, m ->
                            val r = com.vuhpquang.zentask.notify.NotificationPlanner.countdownReminder(addDays, h * 60 + m)
                            if (r !in shown) reminders = shown + r
                        }, 9, 0, true).show()
                    }, label = { Text("Add") }, leadingIcon = { Icon(Icons.Filled.Notifications, null) })
                }
                if (reminders == null) Text("Using the defaults from Settings → Notifications", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                val stamp = date.year * 10_000 + date.monthValue * 100 + date.dayOfMonth
                val repeat = if (type == "COUNTDOWN") editing?.repeat?.takeIf { editing.type == "COUNTDOWN" } ?: "none" else "yearly"
                val a = app.core.countdownActions
                if (editing == null) {
                    val c = a.create(name = name, date = stamp, type = type, repeat = repeat, color = color, icon = null, note = "", showInCalendar = showInCalendar)
                    reminders?.let { a.setReminders(c.id, it) }
                } else {
                    a.update(editing, name = name, date = stamp, type = type, repeat = repeat, color = color, icon = editing.icon, note = editing.note, showInCalendar = showInCalendar)
                    if (reminders != editing.reminders) a.setReminders(editing.id, reminders)
                }
                close()
            }) { Text(if (editing == null) "Create" else "Save") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
    )
    if (pickingDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    pickingDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickingDate = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
}

/** Long-press menu on a countdown card. */
@Composable
fun CountdownActionsDialog(app: ZenApp, countdown: Countdown, close: () -> Unit) {
    var editing by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    if (editing) {
        CountdownEditorDialog(app, countdown) { editing = false; close() }
        return
    }
    if (confirmDelete) {
        Confirm("Delete \"${countdown.name}\"?", "It's deleted on every device.", "Delete",
            onConfirm = { app.core.countdownActions.delete(countdown.id); close() }, onDismiss = { confirmDelete = false })
        return
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(countdown.name) },
        text = {
            Column {
                TextButton(onClick = { editing = true }) { Icon(Icons.Filled.Edit, null); Text("  Edit") }
                TextButton(onClick = {
                    if (countdown.archivedAt == null) app.core.countdownActions.archive(countdown.id) else app.core.countdownActions.unarchive(countdown.id)
                    close()
                }) { Icon(Icons.Filled.Archive, null); Text(if (countdown.archivedAt == null) "  Archive" else "  Restore") }
                TextButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, null); Text("  Delete") }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("Close") } },
    )
}

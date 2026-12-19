package com.vuhpquang.zentask.android.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.model.Project
import com.vuhpquang.zentask.tasks.TaskFilter
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** What the card remembers between openings (owner's rule: typed input is never lost). Prefs `zentask.quickadd`. */
private class Draft(c: Context) {
    private val prefs = c.getSharedPreferences("zentask.quickadd", Context.MODE_PRIVATE)
    var text: String = prefs.getString("text", "").orEmpty()
    var projectId: String? = prefs.getString("projectId", null)
    var priority: Int = prefs.getInt("priority", 0)
    var tags: List<String> = prefs.getStringSet("tags", emptySet()).orEmpty().sorted()
    var date: LocalDate? = prefs.getString("date", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    fun save() = prefs.edit().putString("text", text).putString("projectId", projectId).putInt("priority", priority)
        .putStringSet("tags", tags.toSet()).putString("date", date?.toString()).apply()

    fun clear() = prefs.edit().clear().apply()
}

/** The chips a draft brings back: none without text (an empty card starts clean), and never a day already past. */
internal data class RestoredChips(val listId: String?, val priority: Int, val tags: List<String>, val date: LocalDate?)

internal fun restoreChips(text: String, listId: String?, priority: Int, tags: List<String>, date: LocalDate?, today: LocalDate): RestoredChips =
    if (text.isBlank()) RestoredChips(null, 0, emptyList(), null)
    else RestoredChips(listId, priority, tags, date?.takeIf { !it.isBefore(today) })

/**
 * The floating quick-add card: a field, then Date / Priority / Tags / List / "…" chips, a mic and Add. Typed
 * quick-add words (`tomorrow 9am #work !high ~list`) still work and win over the chips. Tapping outside closes
 * and keeps the draft; the arrow opens the full app with the text.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickAddCard(app: ZenApp, projectId: String?, today: Boolean, close: () -> Unit, expand: (String) -> Unit, listening: (Boolean) -> Unit = {}) {
    val context = LocalContext.current
    val draft = remember { Draft(context) }
    // The restored draft keeps the cursor at its end.
    var field by remember { mutableStateOf(TextFieldValue(draft.text, TextRange(draft.text.length))) }
    val text = field.text
    // A "+ List" icon picks its list; the Today widget's "+" picks today; otherwise what was left with the text.
    val restored = remember { restoreChips(draft.text, draft.projectId, draft.priority, draft.tags, draft.date, LocalDate.now()) }
    var listId by remember { mutableStateOf(projectId ?: restored.listId) }
    var priority by remember { mutableStateOf(restored.priority) }
    var tags by remember { mutableStateOf(restored.tags) }
    var date by remember { mutableStateOf(if (today) LocalDate.now() else restored.date) }
    var menu by remember { mutableStateOf<String?>(null) }
    var pickingDate by remember { mutableStateOf(false) }
    val index by app.index.collectAsState()
    val projects = index?.projects.orEmpty().filter { !it.closed && !it.deleted }
    val parsed = remember(text, projects) { app.core.parseQuickAdd(text, projects, emptySet()) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    var added by remember { mutableStateOf(false) }
    fun keep() { if (added) return; draft.text = text; draft.projectId = listId; draft.priority = priority; draft.tags = tags; draft.date = date; draft.save() }
    // Saved as it changes, so leaving with Home or a notification keeps it too.
    LaunchedEffect(text, listId, priority, tags, date) { keep() }
    fun dismiss() { keep(); close() }
    fun add() {
        if (parsed.title.isBlank()) return
        val list = parsed.projectId ?: listId ?: Project.INBOX_ID
        val task = app.core.quickAdd(text, TaskFilter.InProject(list), projects, emptySet()) ?: return
        val a = app.core.actions
        if (parsed.priority == null && priority != 0) a.setPriority(task.id, priority)
        if (tags.isNotEmpty()) a.setTags(task.id, (parsed.tags + tags).distinct())
        if (parsed.due == null) date?.let { a.setDue(task.id, it.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(), true) }
        added = true
        draft.clear()
        close()
    }

    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        listening(false)
        val said = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (r.resultCode == Activity.RESULT_OK && !said.isNullOrBlank()) {
            val joined = listOf(text.trimEnd(), said).filter { it.isNotEmpty() }.joinToString(" ")
            field = TextFieldValue(joined, TextRange(joined.length))
        }
    }

    BackHandler { dismiss() }
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { dismiss() },
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 3.dp, shadowElevation = 6.dp,
            modifier = Modifier.statusBarsPadding().padding(12.dp).fillMaxWidth().widthIn(max = 600.dp).align(Alignment.TopCenter)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        ) {
            Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 4.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    TextField(
                        value = field, onValueChange = { field = it },
                        placeholder = { Text("What would you like to do?") },
                        minLines = 3, maxLines = 6,
                        modifier = Modifier.weight(1f).focusRequester(focus),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { add() }),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                        ),
                    )
                    IconButton(onClick = { keep(); expand(text) }) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, "Open in ZenTask", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (parsed.tokens.isNotEmpty()) {
                    Text(parsed.tokens.joinToString("  ·  ") { it.label }, style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 16.dp, bottom = 4.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                        // Date
                        Box {
                            ChipButton(Icons.Filled.CalendarToday, date?.let(::dayLabel), active = date != null) { menu = "date" }
                            DropdownMenu(expanded = menu == "date", onDismissRequest = { menu = null }) {
                                val now = LocalDate.now()
                                for ((label, d) in listOf("Today" to now, "Tomorrow" to now.plusDays(1), "Next week" to now.plusDays((8 - now.dayOfWeek.value).toLong()))) {
                                    DropdownMenuItem(text = { Text(label) }, onClick = { date = d; menu = null })
                                }
                                DropdownMenuItem(text = { Text("Pick a date…") }, onClick = { menu = null; pickingDate = true })
                                if (date != null) DropdownMenuItem(text = { Text("No date") }, onClick = { date = null; menu = null })
                            }
                        }
                        // Priority
                        Box {
                            IconButton(onClick = { menu = "priority" }) {
                                Icon(Icons.Filled.Flag, "Priority", tint = if (priority == 0) MaterialTheme.colorScheme.onSurfaceVariant else ZenColors.priority(priority, MaterialTheme.colorScheme.primary))
                            }
                            DropdownMenu(expanded = menu == "priority", onDismissRequest = { menu = null }) {
                                for ((label, p) in listOf("High" to 5, "Medium" to 3, "Low" to 1, "None" to 0)) {
                                    DropdownMenuItem(text = { Text(label) }, onClick = { priority = p; menu = null }, leadingIcon = {
                                        Icon(Icons.Filled.Flag, null, tint = if (p == 0) MaterialTheme.colorScheme.onSurfaceVariant else ZenColors.priority(p, MaterialTheme.colorScheme.primary))
                                    })
                                }
                            }
                        }
                        // Tags
                        Box {
                            ChipButton(Icons.Filled.Tag, tags.takeIf { it.isNotEmpty() }?.joinToString(" ") { "#$it" }, active = tags.isNotEmpty()) { menu = "tags" }
                            DropdownMenu(expanded = menu == "tags", onDismissRequest = { menu = null }) {
                                val all = index?.tags.orEmpty().filter { !it.deleted }
                                if (all.isEmpty()) DropdownMenuItem(text = { Text("No tags yet. Type #name") }, onClick = { menu = null }, enabled = false)
                                for (t in all) {
                                    val on = t.name in tags
                                    DropdownMenuItem(text = { Text("#" + t.label.ifBlank { t.name }) }, onClick = { tags = if (on) tags - t.name else tags + t.name },
                                        trailingIcon = { if (on) Icon(Icons.Filled.Check, null) })
                                }
                            }
                        }
                        // List
                        Box {
                            val current = projects.firstOrNull { it.id == listId }
                            ChipButton(Icons.AutoMirrored.Filled.List, current?.name ?: "Inbox", active = current != null) { menu = "list" }
                            DropdownMenu(expanded = menu == "list", onDismissRequest = { menu = null }) {
                                DropdownMenuItem(text = { Text("Inbox") }, onClick = { listId = null; menu = null })
                                for (p in projects) DropdownMenuItem(text = { Text(p.name) }, onClick = { listId = p.id; menu = null })
                            }
                        }
                        // More: templates
                        Box {
                            IconButton(onClick = { menu = "more" }) { Icon(Icons.Filled.MoreHoriz, "More", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                            DropdownMenu(expanded = menu == "more", onDismissRequest = { menu = null }) {
                                val templates = remember(index) { app.core.templateActions.list() }
                                if (templates.isEmpty()) DropdownMenuItem(text = { Text("No templates yet") }, onClick = { menu = null }, enabled = false)
                                for (t in templates) DropdownMenuItem(text = { Text("From template: ${t.name}") }, onClick = {
                                    app.core.templateActions.use(t.id, TaskFilter.InProject(listId ?: Project.INBOX_ID), listId)
                                    added = true; draft.clear(); close()
                                })
                            }
                        }
                    }
                    IconButton(onClick = {
                        runCatching {
                            listening(true)
                            speech.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM))
                        }
                    }) { Icon(Icons.Filled.Mic, "Speak", tint = MaterialTheme.colorScheme.primary) }
                    IconButton(onClick = { add() }, enabled = parsed.title.isNotBlank()) {
                        Icon(Icons.AutoMirrored.Filled.Send, "Add", tint = if (parsed.title.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f))
                    }
                }
            }
        }
    }

    if (pickingDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = (date ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(onDismissRequest = { pickingDate = false }, confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { date = java.time.Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                pickingDate = false
            }) { Text("OK") }
        }, dismissButton = { TextButton(onClick = { pickingDate = false }) { Text("Cancel") } }) { DatePicker(state) }
    }
}

private fun dayLabel(d: LocalDate): String {
    val now = LocalDate.now()
    return when (d) {
        now -> "Today"
        now.plusDays(1) -> "Tomorrow"
        else -> d.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    }
}

/** An icon button that shows its value next to the icon once set (Today, #work, Works). */
@Composable
private fun ChipButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String?, active: Boolean, onClick: () -> Unit) {
    val tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    if (label == null) {
        IconButton(onClick = onClick) { Icon(icon, null, tint = tint) }
    } else {
        TextButton(onClick = onClick) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
            Spacer(Modifier.size(6.dp))
            // Long list names / tag sets are cut so the row's other buttons stay in view.
            Text(label, color = tint, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 104.dp))
        }
    }
}

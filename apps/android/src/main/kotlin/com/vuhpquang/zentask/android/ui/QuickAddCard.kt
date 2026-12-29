package com.vuhpquang.zentask.android.ui

import android.app.TimePickerDialog
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.handwriting.handwritingHandler
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.vuhpquang.zentask.android.Telemetry
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.model.Project
import com.vuhpquang.zentask.model.Task
import com.vuhpquang.zentask.model.TaskTemplate
import com.vuhpquang.zentask.tasks.Durations
import com.vuhpquang.zentask.tasks.QuickAdd
import com.vuhpquang.zentask.tasks.QuickAddSuggest
import com.vuhpquang.zentask.tasks.SmartList
import com.vuhpquang.zentask.tasks.TaskFilter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val zone: ZoneId get() = ZoneId.systemDefault()

/** What the card starts with, from where it was opened (Today, a list, a tag, an empty calendar slot). */
data class AddStart(val day: LocalDate? = null, val minute: Int? = null, val listId: String? = null, val tag: String? = null, /** The pen is writing its text already. */ val written: Boolean = false) {
    companion object {
        fun of(pick: ListPick): AddStart = when (pick) {
            is ListPick.InProject -> AddStart(listId = pick.id)
            is ListPick.WithTag -> AddStart(tag = pick.name)
            ListPick.Smart(SmartList.TODAY) -> AddStart(day = LocalDate.now())
            ListPick.Smart(SmartList.TOMORROW) -> AddStart(day = LocalDate.now().plusDays(1))
            else -> AddStart()
        }
    }
}

/**
 * What the card remembers between openings (owner's rule: typed input is never lost). Prefs `zentask.quickadd`; what is written
 * over the lock screen has prefs of its own, so a draft from the app never shows there.
 */
private class Draft(c: Context, locked: Boolean) {
    private val prefs = c.getSharedPreferences(if (locked) "zentask.quicknote" else "zentask.quickadd", Context.MODE_PRIVATE)
    var text: String = prefs.getString("text", "").orEmpty().replace('\n', ' ')
    var projectId: String? = prefs.getString("projectId", null)
    var priority: Int = prefs.getInt("priority", 0)
    var tags: List<String> = prefs.getStringSet("tags", emptySet()).orEmpty().sorted()
    var date: LocalDate? = prefs.getString("date", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    var minute: Int? = prefs.getInt("minute", -1).takeIf { it >= 0 }
    var length: Int? = prefs.getInt("length", 0).takeIf { it > 0 }

    fun save() = prefs.edit().putString("text", text).putString("projectId", projectId).putInt("priority", priority)
        .putStringSet("tags", tags.toSet()).putString("date", date?.toString()).putInt("minute", minute ?: -1).putInt("length", length ?: 0).apply()

    fun clear() = prefs.edit().clear().apply()
}

/** The tiles a draft brings back: none without text (an empty card starts clean), and never a day already past. */
internal data class RestoredChips(val listId: String?, val priority: Int, val tags: List<String>, val date: LocalDate?)

internal fun restoreChips(text: String, listId: String?, priority: Int, tags: List<String>, date: LocalDate?, today: LocalDate): RestoredChips =
    if (text.isBlank()) RestoredChips(null, 0, emptyList(), null)
    else RestoredChips(listId, priority, tags, date?.takeIf { !it.isBefore(today) })

/** The add card over a screen of the app; the added task gets a snackbar with Undo there. */
@Composable
fun AddTaskDialog(app: ZenApp, start: AddStart, snackbar: SnackbarHostState, scope: CoroutineScope, openTask: (String) -> Unit, close: () -> Unit) {
    LaunchedEffect(Unit) { Telemetry.feature("quick_add") }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // The card draws its own scrim, so it looks the same here and over the home screen.
        (androidx.compose.ui.platform.LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.setDimAmount(0f)
        AddTaskCard(app, start, close, added = { task ->
            scope.launch {
                if (snackbar.undo("Added “${task.title.take(40)}”")) { app.core.actions.trash(task.id); app.core.actions.deleteForever(task.id) }
            }
        }, open = openTask)
    }
}

/** Shows [text] with an Undo button; true when it was tapped. A newer message replaces the one showing. */
suspend fun SnackbarHostState.undo(text: String): Boolean {
    currentSnackbarData?.dismiss()
    return showSnackbar(text, "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed
}

/** Where the add card sits. */
enum class AddLook {
    /** Floating just above the keyboard. */
    Card,
    /** The "Add a task" row at the top of a list in a wide window: always there, it grows its tiles once it is used. */
    Row,
    /** A whole page to write on with a pen ([NoteActivity]). */
    Page,
}

/**
 * The floating add card just above the keyboard, the same in the app and over the home screen: the task, then When / Length /
 * List / Priority tiles. Typing `~` offers lists, `!` priorities, `#` tags in a list above the card; a tile opens its
 * options in the same place. Typed words win over the tiles. A tap outside closes and keeps the draft.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTaskCard(
    app: ZenApp, start: AddStart, close: () -> Unit, added: (Task) -> Unit, open: (String) -> Unit,
    look: AddLook = AddLook.Card, ask: Int = 0, private: Boolean = false,
) {
    val context = LocalContext.current
    val row = look == AddLook.Row
    val draft = remember {
        Draft(context, private).also { d ->
            if (private) return@also
            // Text left in the old in-app sheet, or over the lock screen, moves here once.
            if (d.text.isBlank() && app.view.quickAddDraft.isNotBlank()) d.text = app.view.quickAddDraft
            app.view.quickAddDraft = ""
            if (d.text.isBlank()) Draft(context, true).let { note -> if (note.text.isNotBlank()) { d.text = note.text; d.date = note.date; d.minute = note.minute; d.length = note.length; d.priority = note.priority; d.save(); note.clear() } }
        }
    }
    // The restored draft keeps the cursor at its end.
    var field by remember { mutableStateOf(TextFieldValue(draft.text, TextRange(draft.text.length))) }
    val text = field.text
    // Where the card was opened wins over what was left with the text.
    val restored = remember { restoreChips(draft.text, draft.projectId, draft.priority, draft.tags, draft.date, LocalDate.now()) }
    var listId by remember { mutableStateOf(start.listId ?: restored.listId) }
    var priority by remember { mutableStateOf(restored.priority) }
    var tags by remember { mutableStateOf((restored.tags + listOfNotNull(start.tag)).distinct()) }
    var date by remember { mutableStateOf(start.day ?: restored.date) }
    var minute by remember { mutableStateOf(if (start.day != null) start.minute else draft.minute.takeIf { restored.date != null }) }
    var length by remember { mutableStateOf(draft.length.takeIf { text.isNotBlank() }) }
    /** The open list: when, length, list, priority, more, templates. */
    var menu by remember { mutableStateOf<String?>(null) }
    var pickingDate by remember { mutableStateOf(false) }
    val known by app.index.collectAsState()
    // Nothing that is already in ZenTask shows over the lock screen: no lists, no tags.
    val index = known.takeIf { !private }
    val projects = remember(index) { index?.projects.orEmpty().filter { !it.closed && !it.deleted && it.trashedAt == null } }
    val parsed = remember(text, projects) { app.core.parseQuickAdd(text, projects, emptySet()) }
    val dayMillis = date?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()
    val time = remember(parsed, dayMillis, minute) { app.core.addTime(parsed, dayMillis, minute) }
    val at = time.at?.let { Instant.ofEpochMilli(it).atZone(zone) }
    val timed = at != null && !time.allDay
    val minutes = length ?: remember { app.core.timelinePrefs().dropMinutes }
    val focus = remember { FocusRequester() }
    // The row waits to be used, or asked for ([ask] counts the times "+" was).
    // A page a pen can write on doesn't cover itself with the keyboard.
    val pen = look == AddLook.Page && penWrites()
    LaunchedEffect(ask) { if (if (row) ask > 0 else !pen) focus.requestFocus() }
    var focused by remember { mutableStateOf(false) }
    val keys = androidx.compose.ui.platform.LocalFocusManager.current
    /** The text before several letters came at once: written with a pen, or pasted. */
    var before by remember { mutableStateOf<TextFieldValue?>(null) }

    var sent by remember { mutableStateOf(false) }
    fun keep() {
        if (sent) return
        draft.text = text; draft.projectId = listId; draft.priority = priority; draft.tags = tags; draft.date = date; draft.minute = minute; draft.length = length
        draft.save()
    }
    // Saved as it changes, so leaving with Home or a notification keeps it too.
    // The row is there without being used: showing a list must not write that list's day into a draft from elsewhere.
    var opened by remember { mutableStateOf(false) }
    LaunchedEffect(text, listId, priority, tags, date, minute, length) { if (opened || !row) keep() else opened = true }
    fun dismiss() { keep(); close() }
    /** The row stays for the next task, as it was when it was opened. */
    fun fresh() {
        field = TextFieldValue(""); listId = start.listId; priority = 0; tags = listOfNotNull(start.tag); date = start.day; minute = start.minute; length = null
        menu = null; before = null; sent = false
    }
    // Something else may have finished the draft meanwhile (the card over the home screen).
    if (row) androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        val kept = Draft(context, private)
        if (kept.text.isBlank() && field.text.isNotBlank()) fresh() else if (kept.text != field.text) field = TextFieldValue(kept.text, TextRange(kept.text.length))
        onPauseOrDispose { }
    }
    fun send(openIt: Boolean, another: Boolean = false) {
        if (sent) return
        // Over the lock screen a list's name stays plain text while writing, and still counts here. Nothing on screen may tell
        // whether there was such a list: a line that is only its name is added as it stands, and [NoteActivity] doesn't repeat the title.
        val words = if (!private) parsed
            else app.core.parseQuickAdd(text, known?.projects.orEmpty().filter { !it.closed && !it.deleted && it.trashedAt == null }, emptySet()).takeIf { it.title.isNotBlank() } ?: parsed
        val task = app.core.addTask(words, dayMillis, minute, minutes, listId, priority, tags, "") ?: return
        sent = true
        draft.clear()
        if (row || another) fresh() else close()
        if (openIt) open(task.id) else added(task)
    }
    fun setText(t: String) { field = TextFieldValue(t, TextRange(t.length)) }
    /** A value picked in a tile replaces the words typed for it. */
    fun strip(kind: QuickAdd.Kind) = setText(QuickAddSuggest.strip(text, parsed, kind))
    fun setWhen(d: LocalDate?, m: Int?) { strip(QuickAdd.Kind.DATE); date = d; minute = m; menu = null }
    fun pickTime() {
        val from = if (timed) at!!.hour * 60 + at.minute else nextQuarter(15)
        val day = at?.toLocalDate() ?: LocalDate.now()
        TimePickerDialog(context, { _, h, m -> setWhen(day, h * 60 + m) }, from / 60, from % 60, true).show()
    }

    val token = QuickAddSuggest.token(text.take(field.selection.start))
    val choices = if (menu == null && token != null) QuickAddSuggest.choices(token, projects, index?.tags.orEmpty()).filter { !private || it.kind == QuickAdd.Kind.PRIORITY } else emptyList()
    fun choose(c: QuickAddSuggest.Choice) {
        val t = token ?: return
        val rest = QuickAddSuggest.remove(text, t)
        field = TextFieldValue(rest, TextRange((t.start).coerceAtMost(rest.length)))
        when (c.kind) {
            QuickAdd.Kind.LIST -> listId = c.id
            QuickAdd.Kind.PRIORITY -> priority = c.priority
            else -> tags = (tags + c.id).distinct()
        }
    }

    fun typed(v: TextFieldValue) {
        if (v.text != text) {
            menu = null
            if (v.text.length > text.length + 1) before = field else if (v.text.length < text.length) before = null
        }
        when {
            '\n' !in v.text -> field = v
            // Return on a hardware keyboard takes the first suggestion, or adds the task.
            v.text.length == text.length + 1 -> if (choices.isNotEmpty()) choose(choices.first()) else send(openIt = false)
            // Pasted lines: a title is one line.
            else -> field = v.copy(text = v.text.replace('\n', ' '))
        }
    }

    val primary = MaterialTheme.colorScheme.primary
    val list = parsed.projectId ?: listId ?: Project.INBOX_ID
    val shownPriority = parsed.priority ?: priority
    val project = projects.firstOrNull { it.id == list }
    val listName = project?.name ?: "Inbox"

    val input: @Composable (place: Modifier, size: androidx.compose.ui.unit.TextUnit, lines: Int, hint: String) -> Unit = { place, size, lines, hint ->
        val style = LocalTextStyle.current.copy(fontSize = size, lineHeight = size * 1.37f, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
        val dateWash = MaterialTheme.colorScheme.primaryContainer
        val flagWash = Zen.priority(shownPriority, primary).copy(alpha = 0.18f)
        BasicTextField(
            value = field, onValueChange = { typed(it) },
            modifier = place.focusRequester(focus).onFocusChanged { focused = it.isFocused }.then(if (start.written) Modifier.handwritingHandler() else Modifier),
            textStyle = style, cursorBrush = SolidColor(primary), maxLines = lines,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { send(openIt = false) }),
            visualTransformation = remember(parsed, dateWash, flagWash) { Highlight(parsed, dateWash, flagWash) },
            decorationBox = { inner ->
                if (text.isEmpty()) Text(hint, style = style, color = Zen.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                inner()
            },
        )
    }
    val tagRow: @Composable () -> Unit = {
        if ((tags + parsed.tags).isNotEmpty()) {
            Row(Modifier.padding(start = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (t in (tags + parsed.tags).distinct().take(4)) {
                    // A tap takes a picked tag off; typed ones are edited in the text.
                    Text("#$t", style = MaterialTheme.typography.labelLarge, color = primary, maxLines = 1,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f))
                            .clickable(onClickLabel = "Remove tag") { tags = tags - t }.padding(horizontal = 8.dp, vertical = 5.dp))
                }
            }
        }
    }
    val options: @Composable (room: Modifier) -> Unit = { room ->
        // Suggestions for the word being typed, or a tile's options: always the same place, above the card.
        if (menu != null || choices.isNotEmpty() && (!row || focused)) Panel(room) {
            when (menu) {
                null -> choices.forEachIndexed { i, c ->
                    OptionRow(if (c.isNew) "Create #${c.label}" else if (c.kind == QuickAdd.Kind.TAG) "#${c.label}" else c.label, on = i == 0, icon = {
                        when (c.kind) {
                            QuickAdd.Kind.LIST -> Swatch(ZenColors.hex(c.color) ?: primary, 12.dp)
                            QuickAdd.Kind.PRIORITY -> PriorityFlag(c.priority)
                            else -> Icon(if (c.isNew) Icons.Filled.Add else Icons.Filled.Tag, null, Modifier.size(20.dp), tint = ZenColors.hex(c.color) ?: primary)
                        }
                    }) { choose(c) }
                }
                "when" -> {
                    val today = LocalDate.now()
                    val m = if (timed) at!!.hour * 60 + at.minute else null
                    val shown = at?.toLocalDate()
                    for ((label, d) in listOf("Today" to today, "Tomorrow" to today.plusDays(1), "Next week" to today.plusDays((8 - today.dayOfWeek.value).toLong()))) {
                        OptionRow(label, on = shown == d, detail = d.format(DateTimeFormatter.ofPattern("EEE d MMM")), icon = { Icon(Icons.Filled.CalendarToday, null, Modifier.size(20.dp), tint = primary) }) { setWhen(d, m) }
                    }
                    OptionRow("Pick a date…", on = false, icon = { Icon(Icons.Filled.CalendarToday, null, Modifier.size(20.dp), tint = primary) }) { menu = null; pickingDate = true }
                    OptionRow(if (timed) "Change time…" else "Set a time…", on = false, detail = m?.let(Durations::clock), icon = { Icon(Icons.Outlined.Schedule, null, Modifier.size(20.dp), tint = primary) }) { pickTime() }
                    if (timed) OptionRow("No time", on = false) { setWhen(shown, null) }
                    if (at != null) OptionRow("No date", on = false) { setWhen(null, null) }
                }
                "length" -> for (l in (listOf(15, 30, 45, 60, 90, 120) + minutes).distinct().sorted()) {
                    OptionRow(Durations.label(l), on = l == minutes, icon = { Icon(Icons.Outlined.Schedule, null, Modifier.size(20.dp), tint = primary) }) { length = l; menu = null }
                }
                "list" -> for ((id, name, color) in listOf(Triple(Project.INBOX_ID, "Inbox", projects.firstOrNull { it.id == Project.INBOX_ID }?.color)) + liveLists(index).map { Triple(it.id, it.name, it.color) }) {
                    OptionRow(name, on = id == list, icon = { Swatch(ZenColors.hex(color) ?: primary, 12.dp) }) { strip(QuickAdd.Kind.LIST); listId = id; menu = null }
                }
                "priority" -> for ((label, p) in PRIORITY_NAMES) {
                    OptionRow(label, on = p == shownPriority, icon = { PriorityFlag(p) }) { strip(QuickAdd.Kind.PRIORITY); priority = p; menu = null }
                }
                "templates" -> TemplateRows(app, index) { t ->
                    val made = app.core.templateActions.use(t.id, TaskFilter.InProject(list), list)
                    sent = true
                    keep()
                    if (row) fresh() else close()
                    made?.let(added)
                }
                else -> {
                    OptionRow("Tags", on = false, icon = { Icon(Icons.Filled.Tag, null, Modifier.size(20.dp), tint = primary) }) {
                        menu = null
                        setText(if (text.isEmpty() || text.endsWith(" ")) "$text#" else "$text #")
                    }
                    OptionRow("Templates", on = false, icon = { Icon(Icons.Filled.NoteAdd, null, Modifier.size(20.dp), tint = primary) }) { menu = "templates" }
                    OptionRow("Open full task", on = false, enabled = parsed.title.isNotBlank(), icon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(20.dp), tint = primary) }) { send(openIt = true) }
                }
            }
        }
    }
    val more: @Composable () -> Unit = {
        IconButton(onClick = { menu = if (menu == "more") null else "more" }) { Icon(Icons.Filled.MoreHoriz, "More: tags, templates, open full task", tint = Zen.secondary) }
    }
    val sendButton: @Composable (Dp) -> Unit = { size ->
        val ready = parsed.title.isNotBlank()
        Box(
            Modifier.size(size).clip(RoundedCornerShape(14.dp)).background(if (ready) primary else Zen.chip).clickable(enabled = ready) { send(openIt = false) },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.ArrowUpward, "Add task", tint = if (ready) Zen.onAccent else Zen.secondary) }
    }
    fun toggle(m: String) { menu = if (menu == m) null else m }
    val whenTiles: @Composable RowScope.(day: Float) -> Unit = { day ->
        Tile("When", at?.let { whenLabel(it.toLocalDate(), if (timed) it.hour * 60 + it.minute else null) } ?: "No date", menu == "when", { toggle("when") }, day) {
            Icon(Icons.Filled.CalendarToday, null, Modifier.size(18.dp), tint = primary)
        }
        // A length needs a time: without one the tile asks for it first.
        Tile("Length", if (timed) Durations.label(minutes) else "–", menu == "length", { if (timed) toggle("length") else pickTime() }) {
            Icon(Icons.Outlined.Schedule, null, Modifier.size(18.dp), tint = primary)
        }
    }
    val listTiles: @Composable RowScope.() -> Unit = {
        if (!private) Tile("List", listName, menu == "list", { toggle("list") }) { Swatch(ZenColors.hex(project?.color) ?: primary, 12.dp) }
        Tile("Priority", PRIORITY_NAMES.firstOrNull { it.second == shownPriority }?.first ?: "None", menu == "priority", { toggle("priority") }) { PriorityFlag(shownPriority) }
    }
    val tiles: @Composable (oneRow: Boolean) -> Unit = { oneRow ->
        if (oneRow) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { whenTiles(1.4f); listTiles() }
        else {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { whenTiles(1f) }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listTiles() }
        }
    }
    val undo: @Composable () -> Unit = {
        before?.let { was -> Hint("Undo") { IconButton(onClick = { field = was; before = null }) { Icon(Icons.AutoMirrored.Filled.Undo, "Undo", tint = Zen.secondary) } } }
    }

    BackHandler(enabled = !row || focused || menu != null) { if (menu != null) menu = null else if (row) keys.clearFocus() else dismiss() }
    when (look) {
        AddLook.Row -> AddRow(focused || text.isNotBlank() || menu != null, focused, { focus.requestFocus() }, input, tagRow, options, { undo(); more(); sendButton(44.dp) }, tiles)
        AddLook.Page -> AddPage(::dismiss, input, tagRow, options, { undo(); KeyboardButton(focus); if (!private) more() }, parsed.title.isNotBlank(), { send(openIt = false, another = true) }, { send(openIt = false) }, tiles)
        AddLook.Card -> Box(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { if (menu != null) menu = null else dismiss() },
        ) {
            Column(
                Modifier.align(Alignment.BottomCenter).statusBarsPadding().navigationBarsPadding().imePadding().padding(8.dp).widthIn(max = 600.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                options(Modifier.weight(1f, fill = false))
                Surface(
                    shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 6.dp,
                    modifier = Modifier.fillMaxWidth().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { menu = null },
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.heightIn(min = 60.dp), verticalAlignment = Alignment.Top) {
                            input(Modifier.weight(1f).padding(start = 10.dp, top = 9.dp, bottom = 6.dp), 19.sp, 4, "What would you like to do?")
                            more()
                            sendButton(48.dp)
                        }
                        tagRow()
                        tiles(false)
                    }
                }
            }
        }
    }

    if (pickingDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = (at?.toLocalDate() ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(onDismissRequest = { pickingDate = false }, confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { setWhen(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate(), if (timed) at!!.hour * 60 + at.minute else null) }
                pickingDate = false
            }) { Text("OK") }
        }, dismissButton = { TextButton(onClick = { pickingDate = false }) { Text("Cancel") } }) { DatePicker(state) }
    }
}

/**
 * "Add a task" at the top of a list: quiet until it is used, then the same fields as the card. The field is there all along, so
 * a pen can write straight into the row.
 */
@Composable
private fun AddRow(
    used: Boolean, focused: Boolean, focus: () -> Unit, input: @Composable (Modifier, androidx.compose.ui.unit.TextUnit, Int, String) -> Unit, tags: @Composable () -> Unit,
    options: @Composable (Modifier) -> Unit, buttons: @Composable () -> Unit, tiles: @Composable (Boolean) -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    val primary = MaterialTheme.colorScheme.primary
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            Modifier.fillMaxWidth().clip(shape).background(if (used) MaterialTheme.colorScheme.surfaceContainer else Zen.chip)
                .then(if (used) Modifier.border(if (focused) 2.dp else 1.dp, if (focused) primary else Zen.border, shape) else Modifier)
                .clickable(remember { MutableInteractionSource() }, null, onClick = focus),
        ) {
            Row(Modifier.heightIn(min = if (used) 60.dp else 48.dp).padding(start = 14.dp, end = if (used) 8.dp else 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Add, null, Modifier.size(22.dp), tint = if (used) primary else Zen.secondary)
                input(Modifier.weight(1f).padding(start = 12.dp, top = 10.dp, bottom = 10.dp), 17.sp, 4, "Add a task")
                if (used) buttons() else if (penWrites()) Icon(Icons.Outlined.Draw, "You can write here with the pen", Modifier.size(20.dp), tint = Zen.secondary)
            }
            if (used) androidx.compose.foundation.layout.BoxWithConstraints(Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp)) {
                val wide = maxWidth >= 520.dp
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { tags(); tiles(wide) }
            }
        }
        options(Modifier)
    }
}

/** Text on the lines of the page: its line height ([PAGE_TEXT] × 1.37) is the lines' own at the usual font size. */
private val PAGE_TEXT = 40.sp

/** The keyboard, for a page that starts without it. */
@Composable
private fun KeyboardButton(focus: FocusRequester) {
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    Hint("Keyboard") { IconButton(onClick = { focus.requestFocus(); keyboard?.show() }) { Icon(Icons.Outlined.Keyboard, "Keyboard", tint = Zen.secondary) } }
}

/** A page to write one task on: the whole of it takes the pen; what was read and its tiles are below. */
@Composable
private fun AddPage(
    close: () -> Unit, input: @Composable (Modifier, androidx.compose.ui.unit.TextUnit, Int, String) -> Unit, tags: @Composable () -> Unit,
    options: @Composable (Modifier) -> Unit, buttons: @Composable () -> Unit, ready: Boolean, another: () -> Unit, save: () -> Unit, tiles: @Composable (Boolean) -> Unit,
) {
    val line = Zen.border
    val tall = LocalRoom.current.height >= 480.dp
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 24.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = close) { Icon(Icons.Filled.Close, "Close") }
                Text("Add a task", Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                buttons()
            }
            val gap = 56.dp
            Box(Modifier.weight(1f).fillMaxWidth().drawBehind {
                var y = gap.toPx()
                while (y < size.height) { drawLine(line, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), 1.dp.toPx()); y += gap.toPx() }
            }) { input(Modifier.fillMaxSize().padding(top = 8.dp), PAGE_TEXT, 12, "") }
            options(if (tall) Modifier else Modifier.weight(1f, fill = false))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { tags() }
                Hint("Save and write another") {
                    androidx.compose.material3.FilledTonalIconButton(onClick = another, enabled = ready, modifier = Modifier.size(52.dp), shape = RoundedCornerShape(14.dp)) { Icon(Icons.Filled.Add, "Save and write another") }
                }
                androidx.compose.material3.Button(onClick = save, enabled = ready, modifier = Modifier.height(52.dp), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Filled.Check, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Save", style = MaterialTheme.typography.titleMedium)
                }
            }
            androidx.compose.foundation.layout.BoxWithConstraints { val wide = maxWidth >= 520.dp; Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { tiles(wide) } }
        }
    }
}

private val PRIORITY_NAMES = listOf("High" to 5, "Medium" to 3, "Low" to 1, "None" to 0)

private fun whenLabel(d: LocalDate, minute: Int?): String {
    val now = LocalDate.now()
    val day = when (d) {
        now -> "Today"
        now.plusDays(1) -> "Tomorrow"
        else -> d.format(DateTimeFormatter.ofPattern(if (d.year == now.year) "EEE d MMM" else "d MMM yyyy"))
    }
    return if (minute == null) day else "$day ${Durations.clock(minute)}"
}

/** Washes the words the parser recognised (dates, ~list and #tag in the accent, !priority in its colour). */
private class Highlight(private val parsed: QuickAdd, private val wash: Color, private val flagWash: Color) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val spans = parsed.tokens.filter { it.end <= text.length }
            .map { AnnotatedString.Range(SpanStyle(background = if (it.kind == QuickAdd.Kind.PRIORITY) flagWash else wash), it.start, it.end) }
        return TransformedText(AnnotatedString(text.text, spans), OffsetMapping.Identity)
    }
}

@Composable
private fun Panel(modifier: Modifier, content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 6.dp, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()).padding(6.dp)) { content() }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OptionRow(
    label: String, on: Boolean, detail: String? = null, enabled: Boolean = true, icon: @Composable () -> Unit = {}, onLong: (() -> Unit)? = null, pick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).then(if (on) Modifier.background(MaterialTheme.colorScheme.primaryContainer) else Modifier)
            .combinedClickable(enabled = enabled, onLongClick = onLong, onClick = pick).heightIn(min = 46.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(22.dp), contentAlignment = Alignment.Center) { icon() }
        Spacer(Modifier.width(12.dp))
        val ink = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
        Text(label, Modifier.weight(1f), color = if (enabled) ink else ink.copy(alpha = 0.38f), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = Zen.secondary)
    }
}

/** Saved templates; a long press deletes one. */
@Composable
private fun TemplateRows(app: ZenApp, index: Any?, use: (TaskTemplate) -> Unit) {
    var deleting by remember { mutableStateOf<TaskTemplate?>(null) }
    val templates = remember(index, deleting) { app.core.templateActions.list() }
    if (templates.isEmpty()) OptionRow("No templates yet. Save one from a task’s … menu", on = false, enabled = false) {}
    for (t in templates) {
        OptionRow(t.name.ifBlank { t.title }, on = false, icon = { Icon(Icons.Filled.NoteAdd, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary) }, onLong = { deleting = t }) { use(t) }
    }
    deleting?.let { t ->
        Confirm("Delete template \"${t.name}\"?", "Tasks already made from it stay.", "Delete",
            onConfirm = { app.core.templateActions.delete(t.id); deleting = null }, onDismiss = { deleting = null })
    }
}

@Composable
private fun PriorityFlag(p: Int) =
    Icon(if (p == 0) Icons.Outlined.Flag else Icons.Filled.Flag, null, Modifier.size(20.dp), tint = Zen.priority(p, Zen.secondary))

/** One value of the new task: icon, small label, the value. */
@Composable
private fun androidx.compose.foundation.layout.RowScope.Tile(label: String, value: String, open: Boolean, onClick: () -> Unit, weight: Float = 1f, icon: @Composable () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.weight(weight).heightIn(min = 48.dp).clip(shape).background(Zen.chip.copy(alpha = 0.6f))
            .then(if (open) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(20.dp), contentAlignment = Alignment.Center) { icon() }
        Spacer(Modifier.width(9.dp))
        Column {
            Text(label, style = MaterialTheme.typography.bodySmall, color = Zen.secondary)
            Text(value, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.vuhpquang.zentask.android.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.QuestionAnswer
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.habits.HabitIcons
import com.vuhpquang.zentask.habits.HabitKinds
import com.vuhpquang.zentask.habits.HabitStacks
import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.habits.isAvoid
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.model.Place
import com.vuhpquang.zentask.notify.RuleText
import com.vuhpquang.zentask.tasks.PlaceWindow
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.util.Locale

private val KINDS = listOf(
    Triple(Habit.KIND_BUILD, "Build", Icons.Outlined.CheckCircle), Triple(Habit.KIND_QUIT, "Quit", Icons.Outlined.Shield), Triple(Habit.KIND_LIMIT, "Limit", Icons.Outlined.Speed),
    Triple(Habit.KIND_CHORE, "Chore", Icons.Outlined.CleaningServices), Triple(Habit.KIND_GOAL, "Goal", Icons.Outlined.TrackChanges), Triple(Habit.KIND_TRACK, "Track", Icons.Outlined.MonitorHeart),
)

private class EditorWorld(val habit: Habit?, val habits: List<Habit>, val home: String?, val names: Map<String, String>)

/** New habit ([id] null, starting from a preset) or an existing one. Nothing is saved before Create or Save. */
@Composable
fun HabitEditorScreen(app: ZenApp, id: String?, close: () -> Unit, /** The part of the day a new one belongs to. */ part: String? = null) {
    val world = loaded(id) {
        val rows = app.core.habits.rows()
        EditorWorld(rows.firstOrNull { it.habit.id == id }?.habit, rows.filter { !it.archived && it.habit.id != id }.map { it.habit },
            app.core.placeActions.list().firstOrNull { it.kind == Place.KIND_HOME }?.id, app.core.habits.ruleNames())
    } ?: return
    if (id != null && world.habit == null) { LaunchedEffect(Unit) { close() }; return }
    val context = LocalContext.current
    val presets = remember(world) {
        val t = LocalDate.now()
        val time = context.getSharedPreferences("zentask", Context.MODE_PRIVATE).getString(HABIT_REMINDER_KEY, "").orEmpty().ifEmpty { null }
        val instead = world.habits.firstOrNull { it.kind == Habit.KIND_BUILD }?.id
        KINDS.associate { (k, _, _) -> k to HabitPresets.of(k, kotlinx.datetime.LocalDate(t.year, t.monthValue, t.dayOfMonth), world.home, time, instead) }
    }
    val before = remember(world) { world.habit?.let(HabitDraft::of) }
    var draft by remember(world) { mutableStateOf(before ?: presets.getValue(Habit.KIND_BUILD).first().draft) }
    var icons by remember { mutableStateOf(false) }
    val pages = rememberPageStack("habit")
    val shown = draft.on(world.habit ?: Habit(id = ""))
    if (icons) IconSheet(HabitIcons.idFor(shown), HabitIcons.toneFor(shown), { icons = false }, { draft = draft.copy(tone = it) }) { picked ->
        draft = draft.copy(iconId = picked, tone = draft.tone ?: HabitIcons.toneFor(shown)); icons = false
    }
    PageHost(pages) {
        if (key == "rule") {
            val subject = RuleSubject(draft.name.ifBlank { "New habit" }, RuleFor.Habit, id) { HabitIcon(HabitIcons.idFor(shown), HabitIcons.toneFor(shown), 40.dp, emoji = shown.icon) }
            RuleEditorScreen(app, subject, draft.reminder, ::back) { draft = draft.copy(reminder = it); back() }
            return@PageHost
        }
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                PageBar(if (id == null) "New habit" else "Edit habit", close, making = true) {
                    BarButton(if (id == null) "Create" else "Save", enabled = draft.ready) { save(app, world.habit, before, draft, part); close() }
                }
            },
        ) { padding ->
            Column(Modifier.padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 2.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                val own = id != null || presets.values.flatten().none { it.name == draft.name }
                Tiles(KINDS, 3) { (kind, title, icon) ->
                    PickTile(kind == draft.kind, 52, { draft = draft.turn(kind, presets.getValue(kind), own) }, Arrangement.Center) {
                        Icon(icon, null, Modifier.size(20.dp), tint = if (kind == draft.kind) MaterialTheme.colorScheme.onPrimaryContainer else Zen.secondary)
                        Spacer(Modifier.width(8.dp))
                        Text(title, style = HabitText.label)
                    }
                }
                if (id == null) Tiles(presets.getValue(draft.kind), 2) { p ->
                    PickTile(p.name == draft.name, 60, { draft = p.draft }, Arrangement.Start) {
                        Spacer(Modifier.width(9.dp))
                        HabitIcon(p.draft.iconId, p.draft.tone ?: "violet", 40.dp)
                        Column(Modifier.padding(start = 10.dp, end = 6.dp)) {
                            Text(p.name, style = HabitText.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(p.line, style = HabitText.line, color = Zen.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.clip(RoundedCornerShape(18.dp)).clickable(onClickLabel = "Change") { icons = true }.semantics { contentDescription = "Icon and colour" }) {
                        HabitIcon(HabitIcons.idFor(shown), HabitIcons.toneFor(shown), 60.dp, emoji = shown.icon, radius = 18.dp)
                        Box(Modifier.align(Alignment.BottomEnd).size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainer).border(1.dp, Zen.border, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.Edit, null, Modifier.size(14.dp), tint = Zen.secondary)
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    OutlinedTextField(
                        draft.name, { draft = draft.copy(name = it) }, singleLine = true, modifier = Modifier.weight(1f).semantics { contentDescription = "Name" },
                        textStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), shape = RoundedCornerShape(14.dp), placeholder = { Text("Name") },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer, focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer),
                    )
                }
                HabitCard { Column(Modifier.padding(start = 16.dp, end = 10.dp, top = 4.dp, bottom = 4.dp)) { KindRows(draft, shown, world, { pages.open("rule") }) { draft = it } } }
            }
        }
    }
}

/** Creates the habit, or writes what changed: the fields, then its stack and its reminder rule by their own actions. */
private fun save(app: ZenApp, habit: Habit?, before: HabitDraft?, draft: HabitDraft, part: String?) {
    val shape = draft.on(habit ?: Habit(id = ""))
    val h = habit ?: app.core.habitActions.create(shape.name, shape.icon, shape.color, shape.type, shape.goal, shape.step, shape.unit, shape.repeatRule ?: HabitDraft.DAILY)
    app.core.habitActions.edit(h, draft.on(h).let { if (part != null && habit == null && !draft.avoid) it.copy(dayPart = part) else it })
    val after = if (draft.kind == Habit.KIND_BUILD) draft.after else null
    if (after != h.after) app.core.habits.link(h.id, after)
    if (!draft.avoid && (draft.reminder != before?.reminder || before.avoid)) app.core.habits.setHabitRule(h.id, draft.reminder)
}

@Composable
private fun <T> Tiles(items: List<T>, columns: Int, tile: @Composable RowScope.(T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (line in items.chunked(columns)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (i in line) tile(i)
            repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** A tile that is on or off: the accent's wash and edge when on. */
@Composable
fun RowScope.PickTile(on: Boolean, height: Int, pick: () -> Unit, arrange: Arrangement.Horizontal, content: @Composable RowScope.() -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.weight(1f).heightIn(min = height.dp).clip(shape).background(if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer)
            .border(if (on) 1.5.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else Zen.border, shape).selectable(on, role = Role.RadioButton, onClick = pick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = arrange,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface) { content() }
    }
}

// MARK: Rows

@Composable
private fun KindRows(d: HabitDraft, shown: Habit, world: EditorWorld, openRule: () -> Unit, change: (HabitDraft) -> Unit) {
    val remind = @Composable {
        FieldRow(Icons.Outlined.NotificationsNone, "Remind me") { ValuePill(if (d.reminder.cards.isEmpty()) "Never" else RuleText.short(d.reminder, world.names), onClick = openRule) }
    }
    val repeat = @Composable {
        FieldRow(Icons.Outlined.Repeat, "Repeat") {
            DialogPill(HabitWords.schedule(shown)) { close -> RepeatDialog(Repeat.of(d.repeat), counted = d.kind == Habit.KIND_CHORE && d.fromLast, close) { change(d.copy(repeat = it.rule())) } }
        }
    }
    when (d.kind) {
        Habit.KIND_QUIT -> { InsteadRow(d, world, change); WaitRow(d, change); AskRow(d, change) }
        Habit.KIND_LIMIT -> {
            FieldRow(Icons.Outlined.Speed, "At most") {
                DialogPill(HabitWords.atMost(d.goal, d.unit, d.week)) { close -> NumberDialog("At most", d, close, period = true, step = true, change = change) }
            }
            InsteadRow(d, world, change); WaitRow(d, change); AskRow(d, change)
        }
        Habit.KIND_CHORE -> {
            repeat()
            FieldRow(Icons.Outlined.Schedule, "Count from") {
                fun count(last: Boolean) = change(d.copy(fromLast = last, repeat = Repeat.counted(d.repeat, last, LocalDate.now().dayOfWeek.value)))
                Choice(if (d.fromLast) "Last time done" else "Fixed day", listOf("Last time done" to { count(true) }, "Fixed day" to { count(false) }))
            }
            remind()
        }
        Habit.KIND_GOAL -> {
            FieldRow(Icons.Outlined.TrackChanges, "Reach") { DialogPill(HabitWords.amount(d.goal, d.unit)) { close -> NumberDialog("Reach", d, close, change = change) } }
            FieldRow(Icons.Outlined.CalendarToday, "By") {
                DialogPill(d.endDate?.let(Stamp::date)?.let { "${HabitWords.day(it)} ${it.year}" } ?: "No date") { close -> EndDialog(d.endDate, close) { change(d.copy(endDate = it)) } }
            }
            remind()
        }
        Habit.KIND_TRACK -> {
            FieldRow(Icons.Outlined.MonitorHeart, "Record") { DialogPill(if (d.unit.isBlank()) "Number" else "Number, ${d.unit}") { close -> TextDialog("Unit", d.unit, close) { change(d.copy(unit = it)) } } }
            repeat(); remind()
        }
        else -> {
            repeat()
            FieldRow(Icons.Outlined.Flag, "Goal") { DialogPill(HabitWords.goal(shown)) { close -> NumberDialog("Goal", d, close, tick = true, step = true, change = change) } }
            FieldRow(Icons.Outlined.Link, "After") { AfterPill(d, world) { change(d.copy(after = it)) } }
            remind()
            FieldRow(Icons.Outlined.Spa, "Tiny version") { DialogPill(d.tiny.ifBlank { "None" }) { close -> TextDialog("Tiny version", d.tiny, close) { change(d.copy(tiny = it)) } } }
        }
    }
}

@Composable
private fun FieldRow(icon: ImageVector, title: String, value: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(20.dp), tint = Zen.secondary)
        Text(title, style = HabitText.body.copy(fontWeight = FontWeight.Medium), modifier = Modifier.padding(start = 13.dp, end = 12.dp), maxLines = 1)
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End), content = value)
    }
}

/** A value whose dialog opens on a tap. */
@Composable
private fun DialogPill(text: String, dialog: @Composable (() -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ValuePill(text) { open = true }
    if (open) dialog { open = false }
}

@Composable
private fun Choice(text: String, options: List<Pair<String, () -> Unit>>, leading: (@Composable () -> Unit)? = null, icon: @Composable (Int) -> Unit = {}) {
    var open by remember { mutableStateOf(false) }
    Box {
        ValuePill(text, leading = leading) { open = true }
        DropdownMenu(open, { open = false }) {
            options.forEachIndexed { i, (t, act) -> DropdownMenuItem(text = { Text(t) }, leadingIcon = { icon(i) }, onClick = { open = false; act() }) }
        }
    }
}

@Composable
private fun SmallIcon(h: Habit) = HabitIcon(HabitIcons.idFor(h), HabitIcons.toneFor(h), 25.dp, emoji = h.icon)

/** What the habit follows: a moment of the day, another habit, or nothing. */
@Composable
private fun AfterPill(d: HabitDraft, world: EditorWorld, change: (String?) -> Unit) {
    val habits = world.habits.filter { !it.isAvoid && it.kind != Habit.KIND_GOAL }
    val moment = HabitStacks.moment(d.after)
    val habit = world.habits.firstOrNull { it.id == d.after }
    Choice(
        moment?.name ?: habit?.name ?: "Nothing",
        listOf("Nothing" to { change(null) }) + HabitStacks.MOMENTS.map { m -> m.name to { change(m.key) } } + habits.map { h -> h.name to { change(h.id) } },
        leading = if (moment != null) ({ HabitIcon(moment.iconId, moment.tone, 25.dp) }) else habit?.let { h -> { SmallIcon(h) } },
    ) { i ->
        if (i in 1..HabitStacks.MOMENTS.size) HabitStacks.MOMENTS[i - 1].let { HabitIcon(it.iconId, it.tone, 25.dp) } else habits.getOrNull(i - 1 - HabitStacks.MOMENTS.size)?.let { SmallIcon(it) }
    }
}

@Composable
private fun InsteadRow(d: HabitDraft, world: EditorWorld, change: (HabitDraft) -> Unit) {
    val habits = world.habits.filter { it.kind == Habit.KIND_BUILD }
    val now = world.habits.firstOrNull { it.id == d.insteadId }
    FieldRow(Icons.Outlined.SwapHoriz, "Do instead") {
        Choice(now?.name ?: "Nothing", listOf("Nothing" to { change(d.copy(insteadId = null)) }) + habits.map { h -> h.name to { change(d.copy(insteadId = h.id)) } },
            leading = now?.let { h -> { SmallIcon(h) } }) { i -> habits.getOrNull(i - 1)?.let { SmallIcon(it) } }
    }
}

@Composable
private fun WaitRow(d: HabitDraft, change: (HabitDraft) -> Unit) = FieldRow(Icons.Outlined.Timer, "Wait first") {
    Choice("${d.wait} min", HabitKinds.WAITS.map { m -> "$m min" to { change(d.copy(wait = m)) } })
}

@Composable
private fun AskRow(d: HabitDraft, change: (HabitDraft) -> Unit) = FieldRow(Icons.Outlined.QuestionAnswer, "Ask me at") {
    var last by remember { mutableStateOf(d.askAt ?: "22:00") }
    d.askAt?.let { t ->
        DialogPill(t) { close -> TimeDialog("Ask me at", PlaceWindow.minutes(t) ?: (22 * 60), close) { last = PlaceWindow.text(it); change(d.copy(askAt = last)) } }
    }
    Switch(d.askAt != null, { change(d.copy(askAt = if (it) last else null)) }, Modifier.semantics { contentDescription = "Ask me" })
}

// MARK: Dialogs

/** Days of the week, every few days, or so many times a week or month. [counted] = from the last time done: only every few days. */
@Composable
private fun RepeatDialog(start: Repeat, counted: Boolean, close: () -> Unit, save: (Repeat) -> Unit) {
    var value by remember { mutableStateOf(start) }
    AlertDialog(
        onDismissRequest = close, title = { Text("Repeat") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (!counted) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(value is Repeat.Days, { if (value !is Repeat.Days) value = Repeat.Days(Repeat.ALL_DAYS) }, label = { Text("Days") })
                    FilterChip(value is Repeat.Every, { if (value !is Repeat.Every) value = Repeat.Every(2) }, label = { Text("Every few days") })
                    FilterChip(value is Repeat.Week, { if (value !is Repeat.Week) value = Repeat.Week(3) }, label = { Text("A week") })
                    FilterChip(value is Repeat.Month, { if (value !is Repeat.Month) value = Repeat.Month(1) }, label = { Text("A month") })
                }
                when (val v = value) {
                    is Repeat.Days -> if (counted) Stepper("Every day", { value = Repeat.Every(2) }, null) else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (d in DayOfWeek.entries) FilterChip(d.value in v.days, {
                            val next = if (d.value in v.days) v.days - d.value else v.days + d.value
                            if (next.isNotEmpty()) value = Repeat.Days(next)
                        }, label = { Text(d.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)) })
                    }
                    is Repeat.Every -> Stepper(if (v.days == 1) "Every day" else if (v.days % 7 == 0) (if (v.days == 7) "Every week" else "Every ${v.days / 7} weeks") else "Every ${v.days} days",
                        if (v.days < 90) ({ value = Repeat.Every(v.days + 1) }) else null, if (v.days > (if (counted) 1 else 2)) ({ value = Repeat.Every(v.days - 1) }) else null)
                    is Repeat.Week -> Stepper(if (v.times == 1) "Once a week" else "${v.times} times a week", if (v.times < 7) ({ value = Repeat.Week(v.times + 1) }) else null, if (v.times > 1) ({ value = Repeat.Week(v.times - 1) }) else null)
                    is Repeat.Month -> Stepper(if (v.times == 1) "Once a month" else "${v.times} times a month", if (v.times < 31) ({ value = Repeat.Month(v.times + 1) }) else null, if (v.times > 1) ({ value = Repeat.Month(v.times - 1) }) else null)
                }
            }
        },
        // A rule this dialog can't show is only replaced when something was changed here.
        confirmButton = { TextButton(onClick = { if (value != start) save(value); close() }) { Text("OK") } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
    )
}

@Composable
private fun Stepper(text: String, more: (() -> Unit)?, less: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = HabitText.name, modifier = Modifier.weight(1f))
        TextButton(onClick = { less?.invoke() }, enabled = less != null, modifier = Modifier.semantics { contentDescription = "Less" }) { Text("−", style = MaterialTheme.typography.titleLarge) }
        TextButton(onClick = { more?.invoke() }, enabled = more != null, modifier = Modifier.semantics { contentDescription = "More" }) { Text("+", style = MaterialTheme.typography.titleLarge) }
    }
}

/** An amount and its unit. [tick] offers "done or not", [step] what a tap adds, [period] day or week. */
@Composable
private fun NumberDialog(title: String, d: HabitDraft, close: () -> Unit, tick: Boolean = false, step: Boolean = false, period: Boolean = false, change: (HabitDraft) -> Unit) {
    var amount by remember { mutableStateOf(d.amount || !tick) }
    var goal by remember { mutableStateOf(fmtNumber(d.goal)) }
    var unit by remember { mutableStateOf(d.unit) }
    var tap by remember { mutableStateOf(fmtNumber(d.step)) }
    var week by remember { mutableStateOf(d.week) }
    fun number(t: String) = t.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }
    AlertDialog(
        onDismissRequest = close, title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (tick) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!amount, { amount = false }, label = { Text("Done or not") })
                    FilterChip(amount, { amount = true }, label = { Text("Amount") })
                }
                if (amount) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(goal, { goal = it }, Modifier.weight(1f), label = { Text("Amount") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                        OutlinedTextField(unit, { unit = it }, Modifier.weight(1f), label = { Text("Unit") }, singleLine = true)
                    }
                    if (step) OutlinedTextField(tap, { tap = it }, Modifier.fillMaxWidth(), label = { Text("Each tap adds") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                }
                if (period) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!week, { week = false }, label = { Text("A day") })
                    FilterChip(week, { week = true }, label = { Text("A week") })
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !amount || number(goal) != null && (!step || number(tap) != null), onClick = {
                change(if (amount) d.copy(amount = true, goal = number(goal)!!, unit = unit.trim(), step = if (step) number(tap)!! else d.step, week = week) else d.copy(amount = false, goal = 1.0, unit = "", step = 1.0))
                close()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
    )
}

@Composable
private fun TextDialog(title: String, start: String, close: () -> Unit, save: (String) -> Unit) {
    var text by remember { mutableStateOf(start) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    AlertDialog(
        onDismissRequest = close, title = { Text(title) },
        text = { OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true) },
        confirmButton = { TextButton(onClick = { save(text.trim()); close() }) { Text("OK") } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
    )
}

@Composable
private fun EndDialog(stamp: Int?, close: () -> Unit, save: (Int?) -> Unit) {
    val start = stamp?.let { LocalDate.of(it / 10_000, it / 100 % 100, it % 100) } ?: LocalDate.now().plusMonths(3)
    val state = rememberDatePickerState(initialSelectedDateMillis = start.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(
        onDismissRequest = close,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { ms -> Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate().let { save(it.year * 10_000 + it.monthValue * 100 + it.dayOfMonth) } }
                close()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = { save(null); close() }) { Text("No date") } },
    ) { DatePicker(state) }
}

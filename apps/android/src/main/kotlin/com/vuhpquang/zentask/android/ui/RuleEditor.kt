@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LaptopMac
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Timelapse
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.Telemetry
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.habits.HabitRow
import com.vuhpquang.zentask.model.Place
import com.vuhpquang.zentask.model.Task
import com.vuhpquang.zentask.notify.ReminderRule
import com.vuhpquang.zentask.notify.RuleKind
import com.vuhpquang.zentask.notify.RuleLine
import com.vuhpquang.zentask.notify.RuleText
import com.vuhpquang.zentask.tasks.PlaceWindow
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/** The habit or task a rule is being written for. */
class RuleSubject(val name: String, val kind: RuleFor, val habitId: String?, val icon: (@Composable () -> Unit)?) {
    companion object {
        fun of(row: HabitRow) = RuleSubject(row.habit.name, RuleFor.Habit, row.habit.id) { HabitIcon(row, 40.dp) }
        fun of(task: Task) = RuleSubject(
            task.title.ifBlank { "Untitled" },
            if (task.startDate == null && task.dueDate == null) RuleFor.TaskNoDate else if (task.isAllDay) RuleFor.TaskAllDay else RuleFor.TaskTimed, null, null,
        )
    }
}

private class RuleWorld(val places: List<Place>, val habits: List<Pair<String, String>>, val names: Map<String, String>)

private val RuleSaver = Saver<ReminderRule, String>({ it.encode() }, { ReminderRule.parse(it) })

/** Remind me: the rule in words, a card per "or", a line per "and", and how to notify. Nothing is saved before Save. */
@Composable
fun RuleEditorScreen(app: ZenApp, subject: RuleSubject, initial: ReminderRule, close: () -> Unit, save: (ReminderRule) -> Unit) {
    var rule by rememberSaveable(stateSaver = RuleSaver) { mutableStateOf(initial) }
    /** Where the sheet adds to: a card's index, -1 for a new card, null = closed. */
    var adding by remember { mutableStateOf<Int?>(null) }
    val pages = rememberPageStack("rule")
    // Places may have been added or renamed on the page over this one.
    val world = loaded(pages.top.key) {
        RuleWorld(app.core.placeActions.list(), app.core.habits.rows().filter { !it.archived && it.habit.id != subject.habitId }.map { it.habit.id to it.habit.name }, app.core.habits.ruleNames())
    } ?: return
    LaunchedEffect(Unit) { Telemetry.feature("reminder_rule") }
    val managePlaces = { pages.open("places") }
    PageHost(pages) {
        if (key == "places") { PlacesScreen(app, ::back); return@PageHost }
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = { PageBar("Remind me", close, making = true) { BarButton("Save", enabled = RuleEdit.valid(rule)) { save(rule) } } },
        ) { padding ->
            Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 16.dp)) {
                Row(Modifier.padding(horizontal = 4.dp).padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    subject.icon?.let { it(); Spacer(Modifier.width(12.dp)) }
                    Text(subject.name, style = HabitText.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                HabitCard(Modifier.padding(bottom = 14.dp)) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        if (rule.cards.isEmpty()) Text("No reminder", style = HabitText.body, color = Zen.secondary)
                        rule.cards.forEachIndexed { i, c -> Sentence(if (i == 0) "when" else "or", c, world.names) }
                    }
                }
                rule.cards.forEachIndexed { i, c ->
                    if (i > 0) Row(Modifier.height(38.dp), verticalAlignment = Alignment.CenterVertically) {
                        HorizontalDivider(Modifier.weight(1f), color = Zen.border)
                        Text("or", Modifier.padding(horizontal = 14.dp), style = HabitText.label, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        HorizontalDivider(Modifier.weight(1f), color = Zen.border)
                    }
                    HabitCard {
                        Column(Modifier.padding(start = 14.dp, top = 6.dp, bottom = 4.dp)) {
                            c.forEachIndexed { j, l ->
                                LineRow(if (j == 0) "when" else "and", l, world, managePlaces, remove = { rule = RuleEdit.remove(rule, i, j) }) { v -> rule = RuleEdit.set(rule, i, j, v) }
                            }
                            if (RuleEdit.choices(c, subject.kind).isNotEmpty()) Row(
                                Modifier.padding(start = 32.dp).height(48.dp).clip(RoundedCornerShape(12.dp)).clickable { adding = i }.padding(start = 10.dp, end = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Filled.Add, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(9.dp))
                                Text("And", style = HabitText.label, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
                Row(
                    Modifier.padding(top = if (rule.cards.isEmpty()) 0.dp else 14.dp).fillMaxWidth().height(56.dp).clip(RoundedCornerShape(16.dp)).dashedBorder(MaterialTheme.colorScheme.outline, 16.dp, 1.5.dp).clickable { adding = -1 },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(Icons.Filled.Add, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(9.dp))
                    Text(if (rule.cards.isEmpty()) "When" else "Or when", style = HabitText.label, color = MaterialTheme.colorScheme.primary)
                }
                if (rule.cards.isNotEmpty()) HabitCard(Modifier.padding(top = 14.dp)) {
                    Row(Modifier.heightIn(min = 60.dp).padding(start = 16.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.NotificationsNone, null, Modifier.size(21.dp), tint = Zen.secondary)
                        Text("Notify me", style = HabitText.body, modifier = Modifier.padding(start = 13.dp).weight(1f))
                        MenuPill(THEN.firstOrNull { it.first == rule.then }?.second ?: "once", THEN.map { (k, t) -> t to { rule = rule.copy(then = k) } })
                    }
                }
            }
        }
    }
    adding?.let { at ->
        val card = rule.cards.getOrNull(at)
        AddSheet(if (card == null) (if (rule.cards.isEmpty()) "When" else "Or when") else "And also", RuleEdit.choices(card.orEmpty(), subject.kind), world, { adding = null }, { adding = null; managePlaces() }) { kind ->
            rule = RuleEdit.add(rule, if (card == null) null else at, RuleEdit.line(kind, world.places.firstOrNull()?.id, world.habits.firstOrNull()?.first))
            adding = null
        }
    }
}

private val THEN = listOf(ReminderRule.ONCE to "once", ReminderRule.NAG to "every 30 min", ReminderRule.LOUD to "like an alarm")

private fun ruleIcon(k: String): ImageVector = when (k) {
    RuleKind.TIME, RuleKind.LEAD -> Icons.Outlined.Schedule
    RuleKind.EVERY -> Icons.Outlined.Repeat
    RuleKind.SPAN -> Icons.Outlined.Timer
    RuleKind.BEFORE -> Icons.Outlined.Timelapse
    RuleKind.DAYS -> Icons.Outlined.CalendarToday
    RuleKind.PLACE -> Icons.Outlined.Place
    RuleKind.AT -> Icons.Outlined.Home
    RuleKind.MAC -> Icons.Outlined.LaptopMac
    RuleKind.POWER -> Icons.Outlined.Bolt
    RuleKind.UNDONE -> Icons.Outlined.CheckCircle
    else -> Icons.Outlined.Link
}

private fun kindTitle(k: String): String = when (k) {
    RuleKind.TIME -> "At a time"
    RuleKind.EVERY -> "Every few hours"
    RuleKind.SPAN -> "Before, after, between"
    RuleKind.DAYS -> "Days of the week"
    RuleKind.BEFORE -> "Before it starts"
    RuleKind.LEAD -> "On the day or before"
    RuleKind.PLACE -> "Arrive or leave"
    RuleKind.AT -> "While I am there"
    RuleKind.MAC -> "I open the Mac"
    RuleKind.UNDONE -> "Still not done"
    else -> "Another habit is done"
}

/** One card in words, the parts that matter on a coloured tile. Read out as one sentence. */
@Composable
private fun Sentence(join: String, card: List<RuleLine>, names: Map<String, String>) {
    val parts = RuleText.parts(card, names)
    val ink = MaterialTheme.colorScheme.onSurface
    Row(Modifier.clearAndSetSemantics { contentDescription = "$join " + parts.joinToString("") { it.text } }) {
        Text(join, Modifier.width(52.dp).padding(vertical = 4.dp), style = HabitText.body, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (p in parts) {
                if (p.tone.isEmpty()) { for (w in p.text.split(' ').filter { it.isNotEmpty() }) Text(w, Modifier.padding(vertical = 4.dp), style = HabitText.body, color = ink); continue }
                val (tile, on) = when (p.tone) {
                    "time" -> artTone("violet").let { it.tile to it.ink }
                    "place" -> Zen.goodSoft to Zen.good
                    "state" -> artTone("amber").let { it.tile to it.ink }
                    else -> artTone("blue").let { it.tile to it.ink }
                }
                Text(p.text, Modifier.padding(vertical = 3.dp).clip(RoundedCornerShape(7.dp)).background(tile).padding(horizontal = 7.dp, vertical = 1.dp), style = HabitText.name, color = on)
            }
        }
    }
}

/** A value with its choices in a menu. */
@Composable
private fun MenuPill(text: String, options: List<Pair<String, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    Box {
        ValuePill(text) { open = true }
        DropdownMenu(open, { open = false }) { for ((t, act) in options) DropdownMenuItem(text = { Text(t) }, onClick = { open = false; act() }) }
    }
}

/** A clock time with the time dialog. */
@Composable
private fun TimePill(value: String, title: String, set: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ValuePill(value) { open = true }
    if (open) TimeDialog(title, PlaceWindow.minutes(value) ?: (9 * 60), { open = false }) { set(PlaceWindow.text(it)) }
}

@Composable
private fun RuleWord(text: String) = Text(text, Modifier.padding(vertical = 13.dp), style = HabitText.body)

@Composable
private fun LineRow(join: String, l: RuleLine, world: RuleWorld, managePlaces: () -> Unit, remove: () -> Unit, set: (List<String>) -> Unit) {
    val v = l.v
    fun placeName(id: String?) = world.places.firstOrNull { it.id == id }?.name ?: world.names[id] ?: "a place"
    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
        Text(join, Modifier.width(44.dp).padding(top = 14.dp), style = MaterialTheme.typography.bodyMedium, color = Zen.secondary)
        Icon(ruleIcon(l.k), null, Modifier.padding(top = 14.dp).size(20.dp), tint = Zen.secondary)
        Spacer(Modifier.width(10.dp))
        FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            when (l.k) {
                RuleKind.TIME -> { RuleWord("It is"); TimePill(v.firstOrNull().orEmpty(), "Time") { set(listOf(it)) } }
                RuleKind.EVERY -> { RuleWord("Every"); MenuPill(if (v.firstOrNull() == "1") "hour" else "${v.firstOrNull()} hours", listOf(1, 2, 3, 4, 6, 8, 12).map { n -> (if (n == 1) "hour" else "$n hours") to { set(listOf("$n")) } }) }
                RuleKind.SPAN -> { RuleWord("The time is"); SpanPill(v, set) }
                RuleKind.DAYS -> { RuleWord("It is"); DaysPill(v, set) }
                RuleKind.BEFORE -> {
                    val m = v.firstOrNull()?.toIntOrNull() ?: 0
                    MenuPill(if (m == 0) "when" else ReminderRule.leadText(m) + " before", listOf(0, 5, 10, 15, 30, 60, 120, 1440).map { n -> (if (n == 0) "when" else ReminderRule.leadText(n) + " before") to { set(listOf("$n")) } })
                    RuleWord("it starts")
                }
                RuleKind.LEAD -> {
                    RuleWord("It is")
                    MenuPill(RuleText.leadDay(v.firstOrNull().orEmpty()), listOf("0", "1", "2", "3", "7").map { d -> RuleText.leadDay(d) to { set(listOf(d, v.getOrNull(1) ?: "09:00")) } })
                    RuleWord("at")
                    TimePill(v.getOrNull(1) ?: "09:00", "Time") { set(listOf(v.firstOrNull() ?: "0", it)) }
                }
                RuleKind.PLACE -> {
                    RuleWord("I")
                    MenuPill(if (v.firstOrNull() == Place.LEAVE) "leave" else "arrive at", listOf("arrive at" to { set(listOf(Place.ARRIVE, v.getOrNull(1).orEmpty())) }, "leave" to { set(listOf(Place.LEAVE, v.getOrNull(1).orEmpty())) }))
                    MenuPill(placeName(v.getOrNull(1)), world.places.map { p -> p.name to { set(listOf(v.firstOrNull() ?: Place.ARRIVE, p.id)) } } + ("Places…" to managePlaces))
                }
                RuleKind.AT -> { RuleWord("I am at"); MenuPill(placeName(v.firstOrNull()), world.places.map { p -> p.name to { set(listOf(p.id)) } } + ("Places…" to managePlaces)) }
                RuleKind.MAC -> {
                    RuleWord("I open the Mac")
                    MenuPill(if (v.firstOrNull() == RuleKind.MAC_ANY) "any time" else "first today", listOf("first today" to { set(listOf(RuleKind.MAC_FIRST)) }, "any time" to { set(listOf(RuleKind.MAC_ANY)) }))
                }
                RuleKind.POWER -> {
                    RuleWord("My phone")
                    MenuPill(if (v.firstOrNull() == RuleKind.POWER_LOW) "drops below 20%" else "starts charging",
                        listOf("starts charging" to { set(listOf(RuleKind.POWER_CHARGING)) }, "drops below 20%" to { set(listOf(RuleKind.POWER_LOW)) }))
                }
                RuleKind.UNDONE -> RuleWord("It is still not done")
                RuleKind.AFTER -> { MenuPill(world.names[v.firstOrNull()] ?: "a habit", world.habits.map { (id, n) -> n to { set(listOf(id)) } }); RuleWord("is done") }
                else -> RuleWord("Something newer than this version")
            }
            if (RuleEdit.backwards(l)) Text("The start must be before the end", style = HabitText.line, color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth())
        }
        IconButton(onClick = remove) { Icon(Icons.Filled.Close, "Remove", Modifier.size(19.dp), tint = Zen.secondary) }
    }
}

/** Before, after or between: picks which, then its times. */
@Composable
private fun SpanPill(v: List<String>, set: (List<String>) -> Unit) {
    val from = v.getOrNull(0).orEmpty()
    val to = v.getOrNull(1).orEmpty()
    // 0 = closed, 1 before, 2 after, 3 and 4 the two ends of between.
    var step by remember { mutableIntStateOf(0) }
    var start by remember { mutableStateOf("") }
    MenuPill(ReminderRule.spanText(v), listOf("after…" to { step = 2 }, "before…" to { step = 1 }, "between…" to { step = 3 }))
    if (step == 0) return
    val (title, value) = when (step) { 1 -> "Before" to to.ifEmpty { "12:00" }; 2 -> "After" to from.ifEmpty { "18:00" }; 3 -> "From" to from.ifEmpty { "09:00" }; else -> "To" to to.ifEmpty { "18:00" } }
    androidx.compose.runtime.key(step) {
        // OK moves on first; the dialog's own close must not undo that.
        var picked by remember { mutableStateOf(false) }
        TimeDialog(title, PlaceWindow.minutes(value) ?: 540, { if (!picked) step = 0 }) {
            picked = true
            val t = PlaceWindow.text(it)
            when (step) {
                1 -> { set(listOf("", t)); step = 0 }
                2 -> { set(listOf(t, "")); step = 0 }
                3 -> { start = t; step = 4 }
                else -> { set(listOf(start, t)); step = 0 }
            }
        }
    }
}

@Composable
private fun DaysPill(v: List<String>, set: (List<String>) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ValuePill(ReminderRule.daysText(v)) { open = true }
    if (open) AlertDialog(
        onDismissRequest = { open = false }, title = { Text("Days") },
        text = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (d in DayOfWeek.entries) FilterChip("${d.value}" in v, { set(RuleEdit.toggleDay(v, d.value)) }, label = { Text(d.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)) })
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Done") } },
    )
}

/** "Or when" and "And also": the conditions to pick from. */
@Composable
private fun AddSheet(title: String, groups: List<Pair<String, List<String>>>, world: RuleWorld, close: () -> Unit, addPlace: () -> Unit, pick: (String) -> Unit) {
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
            for ((group, kinds) in groups) {
                Text(group, style = HabitText.label, color = Zen.secondary, modifier = Modifier.padding(start = 4.dp, top = 9.dp, bottom = 6.dp))
                for (k in kinds) {
                    // Needs something to pick from: a place can be added right here, a habit can't.
                    val noPlace = (k == RuleKind.PLACE || k == RuleKind.AT) && world.places.isEmpty()
                    val missing = if (k == RuleKind.AFTER && world.habits.isEmpty()) "No habits" else null
                    val color = if (missing == null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline
                    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(RoundedCornerShape(12.dp)).clickable(enabled = missing == null) { if (noPlace) addPlace() else pick(k) }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(ruleIcon(k), null, Modifier.size(21.dp), tint = if (missing == null) Zen.secondary else color)
                        Text(kindTitle(k), style = HabitText.body.copy(fontWeight = FontWeight.Medium), color = color, modifier = Modifier.padding(start = 16.dp).weight(1f))
                        if (missing != null) Text(missing, style = HabitText.line, color = color)
                        if (noPlace) Text("Add a place", style = HabitText.label, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

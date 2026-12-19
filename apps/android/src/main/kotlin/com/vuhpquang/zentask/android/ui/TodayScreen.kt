package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.habits.HabitRow
import com.vuhpquang.zentask.tasks.ScheduleItem
import com.vuhpquang.zentask.tasks.SmartList
import com.vuhpquang.zentask.tasks.TaskRow
import com.vuhpquang.zentask.tasks.TodayBoard
import com.vuhpquang.zentask.tasks.isDone
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private fun hm(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm"))

/** Settings → Habits: today's habits at the top of Today (prefs `zentask`, key `today.showHabits`). */
const val SHOW_HABITS_KEY = "today.showHabits"

/**
 * The Today tab (spec 2026-12-19 §3): today's habits, the Schedule (events and timed tasks in time order), then one card
 * with the tasks without a time and the overdue ones (an icon moves those to today). "+" opens quick add.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(app: ZenApp, openTask: (String) -> Unit, openSearch: () -> Unit, openProgress: () -> Unit = {}) {
    val index by app.index.collectAsState()
    val revision by app.revision.collectAsState()
    val board = loaded(index, revision) { index?.let { app.core.todayBoard(it) } }
    val progress = loaded(index, revision) { index?.let { app.core.progress(it, null) } }
    var adding by remember { mutableStateOf(false) }
    var planning by remember { mutableStateOf(false) }
    val quickAddAsked by app.quickAdd.collectAsState()
    LaunchedEffect(quickAddAsked) { if (quickAddAsked) { adding = true; app.quickAdd.value = false } }
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("zentask", android.content.Context.MODE_PRIVATE) }
    val showHabits = remember(revision) { prefs.getBoolean(SHOW_HABITS_KEY, true) }
    val plan = remember { context.getSharedPreferences("zentask.plan", android.content.Context.MODE_PRIVATE) }
    var planDismissed by remember { mutableStateOf(plan.getInt("lastShown", 0) == app.core.todayStamp()) }
    val planCount = remember(index) { index?.let { app.core.dayPlan(it).sumOf { s -> s.rows.size } } ?: 0 }
    fun dismissPlan() { planDismissed = true; plan.edit().putInt("lastShown", app.core.todayStamp()).apply() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = { AddFab("Add task") { adding = true } },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(key = "header") { Header(board, openSearch) { planning = true } }
            progress?.let { p -> item(key = "progress") { Column { ProgressStrip(p, openProgress); Spacer(Modifier.size(8.dp)) } } }
            if (!planDismissed && planCount > 0) item(key = "plan") {
                CardBox(Modifier.padding(bottom = 8.dp)) {
                    Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.WbTwilight, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Plan your day", fontWeight = FontWeight.SemiBold)
                            Text("$planCount overdue or upcoming tasks to pick from", style = MaterialTheme.typography.bodySmall, color = Zen.secondary)
                        }
                        TextButton(onClick = { planning = true }) { Text("Plan") }
                        IconButton(onClick = { dismissPlan() }) { Icon(Icons.Filled.Close, "Not today") }
                    }
                }
            }
            if (board != null) {
                if (showHabits && board.habits.isNotEmpty()) item(key = "habits") { HabitsStrip(app, board) }
                item(key = "schedule") { Schedule(app, board, openTask) }
                item(key = "rest") { AnyTimeAndOverdue(app, board, openTask) }
                if (board.picks.isNotEmpty()) item(key = "picks") { PickForToday(app, board, openTask) }
                item(key = "done") { DoneToday(app, board, openTask) }
                if (board.countdowns.isNotEmpty()) item(key = "countdowns") { CountdownsSoon(board) }
            }
        }
    }
    // "New record" once a day while today makes the longest streak so far.
    var celebrated by remember { mutableStateOf(prefs.getInt("progress.celebrated", 0)) }
    progress?.let { p ->
        if (p.isRecord && celebrated != app.core.todayStamp()) {
            RecordDialog(p) { celebrated = app.core.todayStamp(); prefs.edit().putInt("progress.celebrated", celebrated).apply() }
        }
    }
    if (adding) QuickAddSheet(app, index, com.vuhpquang.zentask.android.ui.ListPick.Smart(SmartList.TODAY)) { adding = false }
    index?.let { idx -> if (planning) PlanDayDialog(app, idx) { planning = false; dismissPlan() } }
}

@Composable
private fun Header(board: TodayBoard?, openSearch: () -> Unit, plan: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text("Today", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            val date = LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, d MMM"))
            val parts = buildList {
                add(date)
                if (board != null) {
                    if (board.eventCount > 0) add(plural(board.eventCount, "event"))
                    add(plural(board.taskCount, "task"))
                }
            }
            Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = Zen.secondary)
        }
        IconButton(onClick = plan) { Icon(Icons.Filled.WbTwilight, "Plan my day") }
        IconButton(onClick = openSearch) { Icon(Icons.Filled.Search, "Search") }
    }
}

fun plural(n: Int, noun: String) = "$n $noun${if (n == 1) "" else "s"}"

@Composable
private fun HabitsStrip(app: ZenApp, board: TodayBoard) {
    Column {
        Caption(if (board.habitsLeft > 0) "Habits · ${board.habitsLeft} left" else "Habits · all done")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
            items(board.habits, key = { it.habit.id }) { row -> HabitTile(app, row) }
        }
        Spacer(Modifier.size(8.dp))
    }
}

@Composable
private fun HabitTile(app: ZenApp, row: HabitRow) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.width(112.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceContainer).border(1.dp, Zen.border, shape)
            .clickable { app.core.habitCheckIn(row.habit.id, app.core.todayStamp()) }
            .padding(vertical = 14.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HabitRing(row.doneToday, 36.dp)
        Spacer(Modifier.size(10.dp))
        Text(row.habit.name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Schedule(app: ZenApp, board: TodayBoard, openTask: (String) -> Unit) {
    Column {
        Caption("Schedule")
        CardBox {
            if (board.schedule.isEmpty() && board.allDay.isEmpty()) {
                CardRow { Text("Nothing scheduled", color = Zen.secondary) }
            }
            for (e in board.allDay) {
                CardRow {
                    Text("All day", style = MaterialTheme.typography.bodySmall, color = Zen.secondary, modifier = Modifier.width(52.dp))
                    ColorBar(ZenColors.hex(e.color) ?: MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Text(e.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            for (item in board.schedule) ScheduleLine(app, item, openTask)
        }
        Spacer(Modifier.size(8.dp))
    }
}

@Composable
private fun ScheduleLine(app: ZenApp, item: ScheduleItem, openTask: (String) -> Unit) {
    val task = item.row?.task
    val bar = task?.takeIf { it.priority > 0 }?.let { ZenColors.priority(it.priority, MaterialTheme.colorScheme.primary) }
        ?: ZenColors.hex(item.color) ?: MaterialTheme.colorScheme.primary
    val meta = when {
        item.row != null -> item.row!!.projectName.takeIf { it != "Inbox" }.orEmpty()
        item.location.isNotEmpty() -> item.location
        item.end - item.start >= 60 * 60_000 -> "until " + hm(item.end)
        else -> ""
    }
    CardRow(onClick = task?.let { { openTask(it.id) } }) {
        Text(hm(item.start), style = MaterialTheme.typography.bodyMedium, color = Zen.secondary, modifier = Modifier.width(52.dp))
        ColorBar(bar, height = if (meta.isEmpty()) 20.dp else 32.dp)
        Spacer(Modifier.width(12.dp))
        if (task != null) {
            CheckCircleButton(task) { toggleComplete(app, task) }
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(
                item.title.ifEmpty { "Untitled" }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textDecoration = if (task?.isDone == true) TextDecoration.LineThrough else null,
            )
            if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = Zen.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun AnyTimeAndOverdue(app: ZenApp, board: TodayBoard, openTask: (String) -> Unit) {
    val index by app.index.collectAsState()
    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Any time", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Zen.secondary)
            if (board.overdue.isNotEmpty()) {
                Text(" · ", style = MaterialTheme.typography.labelLarge, color = Zen.secondary)
                Text("Overdue ${board.overdue.size}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Zen.overdue)
            }
            Spacer(Modifier.weight(1f))
            if (board.overdue.isNotEmpty()) {
                IconButton(onClick = { index?.let { app.core.moveOverdueToToday(it) } }) {
                    Icon(Icons.Filled.EditCalendar, "Move all to today", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        CardBox {
            if (board.anyTime.isEmpty() && board.overdue.isEmpty()) CardRow { Text("No tasks without a time", color = Zen.secondary) }
            for (row in board.anyTime) TaskLine(app, row, null, openTask)
            for (row in board.overdue) {
                val day = index?.let { app.core.taskDayMillis(it, row.task) }
                TaskLine(app, row, day?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate().format(DateTimeFormatter.ofPattern("d MMM")) }, openTask)
            }
        }
    }
}

@Composable
private fun TaskLine(app: ZenApp, row: TaskRow, overdueDate: String?, openTask: (String) -> Unit) {
    val task = row.task
    CardRow(onClick = { openTask(task.id) }) {
        CheckCircleButton(task) { toggleComplete(app, task) }
        Spacer(Modifier.width(14.dp))
        Text(
            task.title.ifEmpty { "Untitled" }, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            textDecoration = if (task.isDone) TextDecoration.LineThrough else null,
        )
        if (overdueDate != null) Text(overdueDate, style = MaterialTheme.typography.bodyMedium, color = Zen.overdue)
    }
}

/** Suggestions when today is light: coming up, important without a date, Inbox; the sun puts one on today. */
@Composable
private fun PickForToday(app: ZenApp, board: TodayBoard, openTask: (String) -> Unit) {
    val index by app.index.collectAsState()
    Column(Modifier.padding(top = 8.dp)) {
        Caption("Pick for today")
        CardBox {
            for (section in board.picks) {
                Text(section.title, style = MaterialTheme.typography.labelMedium, color = Zen.secondary, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
                for (row in section.rows) {
                    val task = row.task
                    CardRow(onClick = { openTask(task.id) }) {
                        CheckCircleButton(task) { toggleComplete(app, task) }
                        Spacer(Modifier.width(14.dp))
                        Text(task.title.ifEmpty { "Untitled" }, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        index?.let { app.core.taskDayMillis(it, task) }?.let { day ->
                            val d = Instant.ofEpochMilli(day).atZone(ZoneId.systemDefault()).toLocalDate()
                            Text(if (d.isBefore(LocalDate.now().plusDays(7))) d.format(DateTimeFormatter.ofPattern("EEE")) else d.format(DateTimeFormatter.ofPattern("d MMM")),
                                style = MaterialTheme.typography.bodySmall, color = Zen.secondary)
                        }
                        IconButton(onClick = { app.core.planToday(listOf(task.id)) }) {
                            Icon(Icons.Filled.WbSunny, "Do it today", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

/** What got done today; the ring undoes. */
@Composable
private fun DoneToday(app: ZenApp, board: TodayBoard, openTask: (String) -> Unit) {
    Column(Modifier.padding(top = 8.dp)) {
        Caption(if (board.doneToday.isEmpty()) "Done today" else "Done today · ${board.doneToday.size}", color = if (board.doneToday.isEmpty()) Zen.secondary else ZenColors.done)
        CardBox {
            if (board.doneToday.isEmpty()) CardRow { Text("Nothing yet. Finish one to keep your streak", color = Zen.secondary) }
            for (task in board.doneToday.take(6)) {
                CardRow(onClick = { openTask(task.id) }) {
                    CheckCircleButton(task) { toggleComplete(app, task) }
                    Spacer(Modifier.width(14.dp))
                    Text(task.title.ifEmpty { "Untitled" }, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        textDecoration = TextDecoration.LineThrough, color = Zen.secondary)
                    task.completedAt?.let { Text(hm(it), style = MaterialTheme.typography.bodySmall, color = Zen.secondary) }
                }
            }
            if (board.doneToday.size > 6) CardRow { Text("and ${board.doneToday.size - 6} more", color = Zen.secondary) }
        }
    }
}

/** The next countdowns: name and days left. */
@Composable
private fun CountdownsSoon(board: TodayBoard) {
    Column(Modifier.padding(top = 8.dp)) {
        Caption("Countdowns")
        CardBox {
            for (card in board.countdowns) {
                val c = card.countdown
                CardRow {
                    Box(Modifier.size(28.dp).clip(androidx.compose.foundation.shape.CircleShape).background((ZenColors.hex(c.color) ?: MaterialTheme.colorScheme.primary).copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center) {
                        Text(c.icon?.takeIf { it.length <= 2 } ?: c.name.take(1), style = MaterialTheme.typography.labelMedium)
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(c.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(when (card.daysLeft) { 0 -> "today"; 1 -> "tomorrow"; else -> "in ${card.daysLeft} days" },
                        style = MaterialTheme.typography.bodyMedium, color = if (card.daysLeft <= 1) Color(0xFFB8641E) else Zen.secondary,
                        fontWeight = if (card.daysLeft <= 1) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
    }
}

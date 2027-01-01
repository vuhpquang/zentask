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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import com.vuhpquang.zentask.tasks.Durations
import com.vuhpquang.zentask.tasks.SuggestedSlot
import com.vuhpquang.zentask.tasks.TaskSuggestions
import com.vuhpquang.zentask.tasks.TimelineSuggest
import kotlinx.coroutines.launch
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
import com.vuhpquang.zentask.habits.isAvoid
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.vuhpquang.zentask.tasks.ScheduleItem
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
fun TodayScreen(app: ZenApp, openTask: (String) -> Unit, openSearch: () -> Unit, openProgress: () -> Unit = {}, openTimeline: () -> Unit = {}) {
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
    val showHabits = remember(revision, LocalPageActive.current) { prefs.getBoolean(SHOW_HABITS_KEY, true) }
    val plan = remember { context.getSharedPreferences("zentask.plan", android.content.Context.MODE_PRIVATE) }
    var planDismissed by remember { mutableStateOf(plan.getInt("lastShown", 0) == app.core.todayStamp()) }
    val planCount = remember(index) { index?.let { app.core.dayPlan(it).sumOf { s -> s.rows.size } } ?: 0 }
    fun dismissPlan() { planDismissed = true; plan.edit().putInt("lastShown", app.core.todayStamp()).apply() }

    val slots by app.suggested.collectAsState()
    LaunchedEffect(board) { board?.let { b -> app.suggested.value = TimelineSuggest.stillOpen(app.suggested.value, b) } }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    /** Gives tasks their times, with Undo. */
    fun place(times: List<Triple<String, Long, Long>>) {
        val before = times.mapNotNull { (id, start, end) -> app.core.placeOnTimeline(id, start, end) }
        if (before.isEmpty()) return
        val text = if (times.size == 1) "Added at ${hm(times[0].second)} – ${hm(times[0].third)}" else "Added ${plural(before.size, "task")} to the timeline"
        scope.launch { if (snackbar.undo(text)) before.forEach { app.core.actions.restoreDates(it) } }
    }
    fun accept(list: List<SuggestedSlot>) {
        val ids = list.map { it.taskId }.toSet()
        app.suggested.value = app.suggested.value.filter { it.taskId !in ids }
        place(list.map { Triple(it.taskId, it.start, it.end) })
    }
    /** The task a time is being chosen for (a suggestion, or a row's clock). */
    var timing by remember { mutableStateOf<TaskRow?>(null) }
    val suggest: (() -> Unit)? = if (board == null || slots.isNotEmpty() || board.anyTime.isEmpty()) null else ({
        val found = app.core.suggestTimes(board)
        app.suggested.value = found
        if (found.isEmpty()) scope.launch { snackbar.showSnackbar("No free time left today for these tasks") }
    })
    // Nightgrain's best hours: one task is suggested for them, once a day. It doesn't join [slots], which hide the "+".
    val hours by app.hours.today.collectAsState()
    var bestAnswered by remember { mutableStateOf(plan.getInt("bestHours", 0) == app.core.todayStamp()) }
    val best = remember(board, hours, bestAnswered, slots) {
        val window = hours?.takeIf { it.suggest && it.date == LocalDate.now() }?.best
        val slot = if (board == null || window == null || bestAnswered || slots.isNotEmpty()) null else app.core.suggestInside(board, window.start, window.end)
        BestHours(hours?.takeIf { it.date == LocalDate.now() }, slot) { bestAnswered = true; plan.edit().putInt("bestHours", app.core.todayStamp()).apply() }
    }
    val planCard: @Composable () -> Unit = {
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

    PerLayout { wide -> if (wide) TodayWide(
        app, board, progress, slots, showHabits, planCard.takeIf { !planDismissed && planCount > 0 }, snackbar, adding, { adding = it },
        openTask, openProgress, openTimeline, plan = { planning = true }, suggest = suggest, pickTime = { timing = it }, accept = ::accept, best = best,
    ) else Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        // Out of the way of "Add all" while suggested times wait for an answer.
        floatingActionButton = { AddButton("Add task", shown = slots.isEmpty()) { adding = true } },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(key = "header") { Header(app, board, openSearch) { planning = true } }
            progress?.let { p -> item(key = "progress") { Column { ProgressStrip(p, openProgress); Spacer(Modifier.size(8.dp)) } } }
            if (!planDismissed && planCount > 0) item(key = "plan") {
                planCard()
            }
            if (board != null) {
                if (showHabits && board.habits.any { !it.habit.isAvoid }) item(key = "habits") { HabitsStrip(app, board) }
                item(key = "schedule") { Schedule(app, board, slots, openTask, pickTime = { timing = it.row }, accept = ::accept, best = best) }
                if (board.renewals.isNotEmpty()) item(key = "renewals") { Renewals(app, board.renewals, snackbar) }
                item(key = "rest") {
                    AnyTimeAndOverdue(app, board, openTask, pickTime = { timing = it }, suggest = suggest)
                }
                if (board.suggestions.isNotEmpty()) item(key = "picks") { Suggestions(app, board, openTask) { timing = it } }
                item(key = "done") { DoneToday(app, board, openTask) }
                if (board.countdowns.isNotEmpty()) item(key = "countdowns") { CountdownsSoon(board) }
            }
        }
    } }
    // "New record" once a day while today makes the longest streak so far.
    var celebrated by remember { mutableStateOf(prefs.getInt("progress.celebrated", 0)) }
    progress?.let { p ->
        if (p.isRecord && celebrated != app.core.todayStamp()) {
            RecordDialog(p) { celebrated = app.core.todayStamp(); prefs.edit().putInt("progress.celebrated", celebrated).apply() }
        }
    }
    if (adding && !LocalRoom.current.rail) AddTaskDialog(app, AddStart(day = LocalDate.now()), snackbar, scope, openTask) { adding = false }
    timing?.let { row ->
        val b = board ?: return@let
        val slot = slots.firstOrNull { it.taskId == row.task.id } ?: best.slot?.takeIf { it.taskId == row.task.id }
        val color = ZenColors.hex(index?.projects?.firstOrNull { it.id == row.task.projectId }?.color) ?: MaterialTheme.colorScheme.primary
        TimeSheet(app, row, b, slot, slots.filter { it.taskId != row.task.id }, color, close = { timing = null }) { start, end ->
            timing = null
            if (best.slot?.taskId == row.task.id) best.answer()
            app.suggested.value = app.suggested.value.filter { it.taskId != row.task.id }
            place(listOf(Triple(row.task.id, start, end)))
        }
    }
    index?.let { idx -> if (planning) PlanDayDialog(app, idx) { planning = false; dismissPlan() } }
}

@Composable
private fun Header(app: ZenApp, board: TodayBoard?, openSearch: () -> Unit, plan: () -> Unit) {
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
        SyncButton(app)
        IconButton(onClick = openSearch) { Icon(Icons.Filled.Search, "Search") }
    }
}

fun plural(n: Int, noun: String) = "$n $noun${if (n == 1) "" else "s"}"

@Composable
private fun HabitsStrip(app: ZenApp, board: TodayBoard) {
    var typing by remember { mutableStateOf<HabitRow?>(null) }
    typing?.let { HabitAmountDialog(app, it, it.todayStamp) { typing = null } }
    Column {
        Caption(if (board.habitsLeft > 0) "Habits · ${board.habitsLeft} left" else "Habits · all done")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
            items(board.habits.filter { !it.habit.isAvoid }, key = { it.habit.id }) { row -> HabitTile(row) { if (HabitWords.asksAmount(row.habit)) typing = row else app.checkIn(row.habit.id) } }
        }
        Spacer(Modifier.size(8.dp))
    }
}

@Composable
private fun HabitTile(row: HabitRow, check: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.width(112.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceContainer).border(1.dp, Zen.border, shape)
            .clickable(onClickLabel = if (row.doneToday) "Undo" else "Check in", onClick = check).semantics(mergeDescendants = true) { if (row.doneToday) stateDescription = "Done" }
            .padding(vertical = 14.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HabitDayIcon(row, 42.dp)
        Spacer(Modifier.size(10.dp))
        Text(row.habit.name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun Schedule(app: ZenApp, board: TodayBoard, slots: List<SuggestedSlot>, openTask: (String) -> Unit, pickTime: (SuggestedSlot) -> Unit, accept: (List<SuggestedSlot>) -> Unit, best: BestHours) {
    Column {
        Caption("Schedule")
        CardBox {
            if (board.schedule.isEmpty() && board.allDay.isEmpty() && slots.isEmpty() && best.marks.isEmpty() && best.slot == null) {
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
            // Suggested times sit between the day's own lines, in time order.
            val lines = (best.marks.map { it.window.start to it } + board.schedule.map { it.start to it } + (slots + listOfNotNull(best.slot)).map { it.start to it }).sortedBy { it.first }
            for ((_, line) in lines) when (line) {
                is ScheduleItem -> ScheduleLine(app, line, openTask)
                is Mark -> MarkLine(line)
                best.slot -> best.slot?.let { slot -> SlotLine(slot, pickTime = { pickTime(slot) }, dismiss = best.answer, accept = { best.answer(); accept(listOf(slot)) }) }
                is SuggestedSlot -> SlotLine(line, pickTime = { pickTime(line) }, dismiss = { app.suggested.value = slots - line }, accept = { accept(listOf(line)) })
            }
            if (slots.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(top = 4.dp), color = Zen.border)
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(plural(slots.size, "suggested time"), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { app.suggested.value = emptyList() }) { Text("Not now", fontWeight = FontWeight.SemiBold) }
                    Button(onClick = { accept(slots) }) { Text(if (slots.size == 1) "Add" else "Add all ${slots.size}", color = Zen.onAccent, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
        Spacer(Modifier.size(8.dp))
    }
}

/** A suggested time: the time opens the picker, ✕ = not now, ✓ = add. */
@Composable
private fun SlotLine(slot: SuggestedSlot, pickTime: () -> Unit, dismiss: () -> Unit, accept: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    val ink = MaterialTheme.colorScheme.onPrimaryContainer
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp).clip(shape).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
            .dashedBorder(MaterialTheme.colorScheme.primary, 10.dp).clickable(onClickLabel = "Choose another time", onClick = pickTime).padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(slot.row.task.title.ifEmpty { "Untitled" }, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${hm(slot.start)} – ${hm(slot.end)}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = ink)
                Icon(Icons.Filled.KeyboardArrowDown, null, tint = ink, modifier = Modifier.size(18.dp))
            }
        }
        IconButton(onClick = dismiss) { Icon(Icons.Filled.Close, "Not now", tint = Zen.secondary, modifier = Modifier.size(20.dp)) }
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primary).clickable(onClick = accept),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.Check, "Add at this time", tint = Zen.onAccent, modifier = Modifier.size(20.dp)) }
    }
}

@Composable
private fun ScheduleLine(app: ZenApp, item: ScheduleItem, openTask: (String) -> Unit) {
    val task = item.row?.task
    val bar = task?.takeIf { it.priority > 0 }?.let { Zen.priority(it.priority, MaterialTheme.colorScheme.primary) }
        ?: ZenColors.hex(item.color) ?: MaterialTheme.colorScheme.primary
    val meta = item.row?.projectName?.takeIf { it != "Inbox" } ?: item.location
    TaskCardRow(app, task, task?.let { { openTask(it.id) } }) { hovered, more ->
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
        if (hovered && task != null) RowActions(app, task, more = more)
        else if (item.end > item.start) {
            Text(Durations.label(((item.end - item.start) / 60_000).toInt()), style = MaterialTheme.typography.bodySmall, color = Zen.secondary, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
private fun AnyTimeAndOverdue(app: ZenApp, board: TodayBoard, openTask: (String) -> Unit, pickTime: (TaskRow) -> Unit, suggest: (() -> Unit)?) {
    val index by app.index.collectAsState()
    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Any time", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Zen.secondary)
            if (board.overdue.isNotEmpty()) {
                Text(" · ", style = MaterialTheme.typography.labelLarge, color = Zen.secondary)
                Text("Overdue ${board.overdue.size}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Zen.overdue)
            }
            Spacer(Modifier.weight(1f))
            if (suggest != null) TextButton(onClick = suggest) {
                Icon(Icons.Filled.AutoAwesome, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Suggest times", fontWeight = FontWeight.SemiBold)
            }
            if (board.overdue.isNotEmpty()) {
                IconButton(onClick = { index?.let { app.core.moveOverdueToToday(it) } }) {
                    Icon(Icons.Filled.EditCalendar, "Move all to today", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        CardBox {
            if (board.anyTime.isEmpty() && board.overdue.isEmpty()) CardRow { Text("No tasks without a time", color = Zen.secondary) }
            for (row in board.anyTime) TaskLine(app, row, null, openTask) { pickTime(row) }
            for (row in board.overdue) {
                val day = index?.let { app.core.taskDayMillis(it, row.task) }
                TaskLine(app, row, day?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate().format(DateTimeFormatter.ofPattern("d MMM")) }, openTask) { pickTime(row) }
            }
        }
    }
}

@Composable
internal fun TaskLine(app: ZenApp, row: TaskRow, overdueDate: String?, openTask: (String) -> Unit, pickTime: (() -> Unit)?) {
    val task = row.task
    TaskCardRow(app, task, { openTask(task.id) }) { hovered, more ->
        CheckCircleButton(task) { toggleComplete(app, task) }
        Spacer(Modifier.width(14.dp))
        Text(
            task.title.ifEmpty { "Untitled" }, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            textDecoration = if (task.isDone) TextDecoration.LineThrough else null,
        )
        if (hovered) { RowActions(app, task, more = more); return@TaskCardRow }
        if (overdueDate != null) Text(overdueDate, style = MaterialTheme.typography.bodyMedium, color = Zen.overdue, modifier = Modifier.padding(start = 8.dp))
        if (pickTime != null) ClockButton(pickTime)
    }
}

/** Opens the "choose a time" sheet; sits in the row's end padding. */
@Composable
private fun ClockButton(onClick: () -> Unit, modifier: Modifier = Modifier.offset(x = 12.dp)) {
    IconButton(onClick = onClick, modifier = modifier) { Icon(Icons.Outlined.Schedule, "Choose a time today", tint = MaterialTheme.colorScheme.primary) }
}

/** Which lists Suggestions shows (synced; also in Settings → Timeline). The menu stays open while ticking. */
@Composable
private fun SuggestionListsButton(app: ZenApp) {
    val index by app.index.collectAsState()
    val revision by app.revision.collectAsState()
    var open by remember { mutableStateOf(false) }
    var prefs by remember(revision) { mutableStateOf(app.core.timelinePrefs()) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.Tune, "Choose which lists are suggested", tint = Zen.secondary) }
        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text("Suggest tasks from", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), fontWeight = FontWeight.SemiBold)
            for ((id, name, _) in timelineLists(index)) {
                val on = prefs.suggestsFrom(id)
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(name) },
                    leadingIcon = { androidx.compose.material3.Checkbox(checked = on, onCheckedChange = null) },
                    onClick = { prefs = prefs.withSuggestions(id, !on); app.core.setTimelinePrefs(prefs) },
                )
            }
        }
    }
}

/** Open tasks without a date, from every list, a few at a time: the clock picks a time today, the sun puts one on today. */
@Composable
internal fun Suggestions(app: ZenApp, board: TodayBoard, openTask: (String) -> Unit, pickTime: (TaskRow) -> Unit) {
    var listId by remember { mutableStateOf(app.view.suggestionList) }
    var turn by remember { mutableIntStateOf(0) }
    val lists = board.suggestionLists
    val chosen = lists.firstOrNull { it.id == listId }
    val rows = TaskSuggestions.page(board.suggestions, chosen?.id, turn)
    fun choose(id: String) { listId = id; app.view.suggestionList = id; turn = 0 }
    Column(Modifier.padding(top = 8.dp)) {
        Caption("Suggestions") {
            if ((chosen?.count ?: board.suggestions.size) > rows.size) {
                IconButton(onClick = { turn += 1 }) { Icon(Icons.Filled.Sync, "Show others", tint = MaterialTheme.colorScheme.primary) }
            }
            SuggestionListsButton(app)
        }
        if (lists.size > 1) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                item(key = "all") { Pill("All", on = chosen == null) { choose("") } }
                items(lists, key = { it.id }) { l -> Pill(l.name, on = chosen?.id == l.id) { choose(l.id) } }
            }
        }
        CardBox {
            for (row in rows) {
                val task = row.task
                TaskCardRow(app, task, { openTask(task.id) }) { _, _ ->
                    CheckCircleButton(task) { toggleComplete(app, task) }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                        Text(task.title.ifEmpty { "Untitled" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Swatch(ZenColors.hex(lists.firstOrNull { it.id == task.projectId }?.color) ?: MaterialTheme.colorScheme.primary, 9.dp)
                            Spacer(Modifier.width(6.dp))
                            Text(row.projectName, style = MaterialTheme.typography.bodySmall, color = Zen.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    ClockButton({ pickTime(row) }, Modifier.offset(x = 12.dp))
                    IconButton(onClick = { app.core.planToday(listOf(task.id)) }, modifier = Modifier.offset(x = 12.dp)) {
                        Icon(Icons.Outlined.WbSunny, "Do it today", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

/** What got done today; the ring undoes. */
@Composable
internal fun DoneToday(app: ZenApp, board: TodayBoard, openTask: (String) -> Unit) {
    Column(Modifier.padding(top = 8.dp)) {
        Caption(if (board.doneToday.isEmpty()) "Done today" else "Done today · ${board.doneToday.size}", color = if (board.doneToday.isEmpty()) Zen.secondary else Zen.done)
        CardBox {
            if (board.doneToday.isEmpty()) CardRow { Text("Nothing yet. Finish one to keep your streak", color = Zen.secondary) }
            for (task in board.doneToday.take(6)) {
                TaskCardRow(app, task, { openTask(task.id) }) { _, _ ->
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
internal fun CountdownsSoon(board: TodayBoard) {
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

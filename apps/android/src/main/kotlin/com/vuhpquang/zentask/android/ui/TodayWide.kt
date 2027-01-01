package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.Area
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.habits.HabitRow
import com.vuhpquang.zentask.habits.isAvoid
import com.vuhpquang.zentask.tasks.DailyProgress
import com.vuhpquang.zentask.tasks.SuggestedSlot
import com.vuhpquang.zentask.tasks.TaskRow
import com.vuhpquang.zentask.tasks.TodayBoard
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Today in a wide window (approved canvas XBWk2WuujkLzvBKWHhGkGZ): the day on the left with "Add a task" on top, its timeline
 * on the right. An open task takes the timeline's place; from [Room.THREE] on there is a third column for it, which shows
 * Progress until a task is picked, like the Mac.
 */
@Composable
internal fun TodayWide(
    app: ZenApp, board: TodayBoard?, progress: DailyProgress?, slots: List<SuggestedSlot>, showHabits: Boolean, planCard: (@Composable () -> Unit)?, snackbar: SnackbarHostState,
    adding: Boolean, setAdding: (Boolean) -> Unit, openTask: (String) -> Unit, openProgress: () -> Unit, openTimeline: () -> Unit, plan: () -> Unit, suggest: (() -> Unit)?, pickTime: (TaskRow) -> Unit, accept: (List<SuggestedSlot>) -> Unit, best: BestHours,
) {
    val room = LocalRoom.current
    val desk = LocalDesk.current
    val list = rememberLazyListState()
    // "+" on the rail (and the widgets' "+") goes to the row that is already here.
    var ask by remember { mutableIntStateOf(0) }
    LaunchedEffect(adding) { if (adding) { list.scrollToItem(0); ask++; setAdding(false) } }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background, snackbarHost = { SnackbarHost(snackbar, Modifier.width(560.dp)) },
        floatingActionButton = { AddButton("Add task") { setAdding(true) } },
    ) { padding ->
        Row(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                val width = maxWidth - 48.dp
                LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    item(key = "header") {
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Today", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                                Text(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM")), style = MaterialTheme.typography.bodyMedium, color = Zen.secondary)
                            }
                            // Three columns have the whole of Progress on the right.
                            if (progress != null && !room.three) ProgressPill(progress, openProgress)
                        }
                    }
                    item(key = "add") {
                        AddTaskCard(app, AddStart(day = LocalDate.now()), close = {}, added = { t -> desk?.say("Added “${t.title.take(40)}”") { app.core.actions.trash(t.id); app.core.actions.deleteForever(t.id) } },
                            open = openTask, look = AddLook.Row, ask = ask)
                        Spacer(Modifier.size(8.dp))
                    }
                    if (planCard != null) item(key = "plan") { planCard() }
                    if (board != null) {
                        val habits = board.habits.filter { !it.habit.isAvoid }
                        if (showHabits && habits.isNotEmpty()) item(key = "habits") { HabitsGrid(app, board, habits, if (width >= 640.dp) 3 else if (width >= 460.dp) 2 else 0) }
                        item(key = "schedule") { Schedule(app, board, slots, openTask, pickTime = { pickTime(it.row) }, accept = accept, best = best) }
                        if (board.renewals.isNotEmpty()) item(key = "renewals") { Renewals(app, board.renewals, snackbar) }
                        // The timeline is where a task gets a time; without it the rows have their clock.
                        item(key = "rest") { Rest(app, board, width >= 560.dp, openTask, plan, suggest, pickTime.takeIf { !room.panes }) }
                        if (board.suggestions.isNotEmpty()) item(key = "picks") { Suggestions(app, board, openTask, pickTime) }
                        item(key = "done") { DoneToday(app, board, openTask) }
                        if (board.countdowns.isNotEmpty()) item(key = "countdowns") { CountdownsSoon(board) }
                    }
                }
            }
            if (room.panes) {
                VerticalDivider(color = Zen.border)
                TodayTimeline(app, Modifier.width(if (room.three) (room.width * 0.25f).coerceIn(300.dp, 380.dp) else room.pane(Area.Today)).fillMaxHeight(), openTimeline)
            }
            if (room.three) {
                VerticalDivider(color = Zen.border)
                Box(Modifier.width(room.pane(Area.Today)).fillMaxHeight()) { ProgressScreen(app, null) }
            }
        }
    }
}

/** A chore whose command the Mac still has to run. */
private fun onMac(row: HabitRow) = HabitWords.hasScript(row.habit) && !row.doneToday

/** Today's habits as cards, [columns] to a row; 0 = too narrow for names, so one card with the icons over their checks. */
@Composable
private fun HabitsGrid(app: ZenApp, board: TodayBoard, habits: List<HabitRow>, columns: Int) {
    var typing by remember { mutableStateOf<HabitRow?>(null) }
    typing?.let { HabitAmountDialog(app, it, it.todayStamp) { typing = null } }
    fun check(row: HabitRow) { if (HabitWords.asksAmount(row.habit)) typing = row else app.checkIn(row.habit.id) }
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Caption(if (board.habitsLeft > 0) "Habits · ${board.habitsLeft} left" else "Habits · all done")
        if (columns == 0) Column(
            Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceContainer).border(1.dp, Zen.border, shape).padding(top = 10.dp, bottom = 2.dp),
        ) {
            for (line in habits.chunked(7)) Row {
                for (row in line) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Hint(row.habit.name) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            HabitIcon(row, 34.dp)
                            if (onMac(row)) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { MacMark() } else HabitCheck(row) { check(row) }
                        }
                    }
                }
                if (habits.size > 7) repeat(7 - line.size) { Spacer(Modifier.weight(1f)) }
            }
        } else for (line in habits.chunked(columns)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (row in line) Row(
                    Modifier.weight(1f).heightIn(min = 60.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceContainer).border(1.dp, Zen.border, shape)
                        .clickable(onClickLabel = if (row.doneToday) "Undo" else "Check in") { check(row) }.padding(start = 12.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HabitIcon(row, 36.dp)
                    HabitNames(row, HabitWords.line(row), Modifier.weight(1f).padding(start = 10.dp))
                    if (onMac(row)) Box(Modifier.width(48.dp), contentAlignment = Alignment.Center) { MacMark() } else HabitCheck(row) { check(row) }
                }
                repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Any time and Overdue: two cards side by side when there is room and something in both. */
@Composable
private fun Rest(app: ZenApp, board: TodayBoard, two: Boolean, openTask: (String) -> Unit, plan: () -> Unit, suggest: (() -> Unit)?, pickTime: ((TaskRow) -> Unit)?) {
    val index by app.index.collectAsState()
    val primary = MaterialTheme.colorScheme.primary
    val anyTime: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            Caption("Any time") {
                if (suggest != null) Hint("Suggest times") { IconButton(onClick = suggest) { Icon(Icons.Filled.AutoAwesome, "Suggest times", Modifier.size(20.dp), tint = primary) } }
                Hint("Plan my day") { IconButton(onClick = plan) { Icon(Icons.Filled.WbTwilight, "Plan my day", tint = primary) } }
            }
            CardBox {
                if (board.anyTime.isEmpty()) CardRow { Text("No tasks without a time", color = Zen.secondary) }
                for (row in board.anyTime) TaskLine(app, row, null, openTask, pickTime?.let { { it(row) } })
            }
        }
    }
    val overdue: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            Caption("Overdue · ${board.overdue.size}", color = Zen.overdue) {
                Hint("Move all to today") { IconButton(onClick = { index?.let { app.core.moveOverdueToToday(it) } }) { Icon(Icons.Filled.EditCalendar, "Move all to today", tint = primary) } }
            }
            CardBox {
                for (row in board.overdue) {
                    val day = index?.let { app.core.taskDayMillis(it, row.task) }
                    TaskLine(app, row, day?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate().format(DateTimeFormatter.ofPattern("d MMM")) }, openTask, pickTime?.let { { it(row) } })
                }
            }
        }
    }
    when {
        board.overdue.isEmpty() -> anyTime(Modifier)
        two -> Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { anyTime(Modifier.weight(1f)); overdue(Modifier.weight(1f)) }
        else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { anyTime(Modifier); overdue(Modifier) }
    }
}

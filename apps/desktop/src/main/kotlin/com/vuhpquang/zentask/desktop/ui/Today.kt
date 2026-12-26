package com.vuhpquang.zentask.desktop.ui

import androidx.compose.foundation.layout.fillMaxSize

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vuhpquang.zentask.ZenTaskCore
import com.vuhpquang.zentask.habits.CountdownCard
import com.vuhpquang.zentask.habits.HabitRow
import com.vuhpquang.zentask.model.Task
import com.vuhpquang.zentask.model.TaskStatus
import com.vuhpquang.zentask.tasks.DailyProgress
import com.vuhpquang.zentask.tasks.ScheduleItem
import com.vuhpquang.zentask.tasks.TaskIndex
import com.vuhpquang.zentask.tasks.TaskRow
import com.vuhpquang.zentask.tasks.TodayBoard
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JTextStyle
import java.util.Locale

/** What the Today area shows, loaded from the core after each change. */
data class TodayData(val index: TaskIndex, val board: TodayBoard, val progress: DailyProgress)

/**
 * The Today area (Mac `TodayView`): header, habits, Schedule, Any time | Overdue, Suggestions, Done today | Countdowns,
 * and the Progress column on the right. Layout, sizes and captions follow the Mac app.
 */
@Composable
fun TodayArea(core: ZenTaskCore, data: TodayData, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    val board = data.board
    Row(modifier.fillMaxSize()) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(Zen.colors.window)
                .verticalScroll(rememberScrollState())
                .padding(start = 32.dp, end = 32.dp, top = 28.dp, bottom = 32.dp),
        ) {
            Column(Modifier.widthIn(max = Zen.Today.maxWidth).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Zen.Card.sectionGap)) {
                Header(board, onAdd)
                if (board.habits.isNotEmpty()) HabitsStrip(core, board.habits)
                Schedule(core, board)
                Row(horizontalArrangement = Arrangement.spacedBy(Zen.Space.l), verticalAlignment = Alignment.Top) {
                    AnyTime(core, data, Modifier.weight(1f))
                    if (board.overdue.isNotEmpty()) Overdue(core, data, Modifier.weight(1f))
                }
                if (board.suggestions.isNotEmpty()) Suggestions(core, board)
                Row(horizontalArrangement = Arrangement.spacedBy(Zen.Space.l), verticalAlignment = Alignment.Top) {
                    DoneToday(core, board.doneToday, Modifier.weight(1f))
                    if (board.countdowns.isNotEmpty()) Countdowns(board.countdowns, Modifier.weight(1f))
                }
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(Zen.colors.line))
        ProgressPanel(core, data.progress, Modifier.width(Zen.Today.detailWidth).fillMaxHeight())
    }
}

@Composable
private fun Header(board: TodayBoard, onAdd: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Today", color = Zen.colors.text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text(subtitle(board), color = Zen.colors.secondary, fontSize = 12.sp)
        }
        Box(Modifier.padding(top = 4.dp)) { AddButton("New task", onAdd) }
    }
}

private fun subtitle(board: TodayBoard): String {
    val date = java.time.LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault()))
    val parts = mutableListOf(date)
    if (board.eventCount > 0) parts.add(plural(board.eventCount.toInt(), "event"))
    parts.add(plural(board.taskCount.toInt(), "task"))
    return parts.joinToString(" · ")
}

private fun plural(n: Int, noun: String) = "$n $noun${if (n == 1) "" else "s"}"

/* ------------------------------------------------------------------ Habits */

@Composable
private fun HabitsStrip(core: ZenTaskCore, habits: List<HabitRow>) {
    Column(verticalArrangement = Arrangement.spacedBy(Zen.Card.captionGap)) {
        CardCaption("Habits")
        // Three cards to a row at the Mac's default width; the rest wrap.
        habits.chunked(3).forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(Zen.Space.m)) {
                line.forEach { row ->
                    HabitCard(row, Modifier.weight(1f)) { core.habitCheckIn(row.habit.id, core.todayStamp()) }
                }
                repeat(3 - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun HabitCard(row: HabitRow, modifier: Modifier, onCheck: () -> Unit) {
    Row(
        modifier
            .clip(RoundedCornerShape(Zen.Card.radius))
            .background(Zen.colors.card)
            .padding(horizontal = Zen.Space.m, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HabitRing(row.doneToday, Zen.Today.habitRing, onCheck)
        Spacer(Modifier.width(Zen.Space.m))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Zen.Space.xxs)) {
            Text(row.habit.name, color = Zen.colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(habitLine(row), color = Zen.colors.secondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** "Every day · best 12 days", "Done today · 4 days in a row" (the Mac's `HabitText.line`). */
internal fun habitLine(row: HabitRow): String {
    val unit = row.stats.unit
    val single = unit.dropLast(1)
    fun n(v: Int): String = "$v ${if (v == 1) single else unit}"
    if (row.doneToday) {
        val period = when (unit) {
            "weeks" -> "this week"
            "months" -> "this month"
            else -> "today"
        }
        return if (row.stats.currentStreak > 1) "Done $period · ${n(row.stats.currentStreak)} in a row" else "Done $period"
    }
    return if (row.stats.longestStreak > 0) "${row.schedule} · best ${n(row.stats.longestStreak)}" else row.schedule
}

/* ---------------------------------------------------------------- Schedule */

@Composable
private fun Schedule(core: ZenTaskCore, board: TodayBoard) {
    Column(verticalArrangement = Arrangement.spacedBy(Zen.Card.captionGap)) {
        CardCaption("Schedule")
        CardBox {
            if (board.schedule.isEmpty() && board.allDay.isEmpty()) EmptyLine("Nothing scheduled")
            board.allDay.forEach { entry ->
                ScheduleLine("All day", colorOf(entry.color), entry.title, entry.location, null, false, core)
            }
            board.schedule.forEach { item -> ScheduleRow(core, item) }
        }
    }
}

@Composable
private fun ScheduleRow(core: ZenTaskCore, item: ScheduleItem) {
    val task = item.row?.task
    val bar = if (task != null && task.priority > 0) priorityColor(task.priority) else colorOf(item.color)
    val lengthMin = if (item.end > item.start) ((item.end - item.start) / 60_000).toInt() else 0
    val place = item.row?.let { if (it.projectName == "Inbox") "" else it.projectName } ?: item.location
    val meta = listOf(place, if (lengthMin > 0) durationLabel(lengthMin) else "").filter { it.isNotEmpty() }.joinToString(" · ")
    ScheduleLine(clock(item.start), bar, item.title, meta, task, false, core)
}

@Composable
private fun ScheduleLine(time: String, bar: Color?, title: String, meta: String, task: Task?, selected: Boolean, core: ZenTaskCore) {
    Row(
        Modifier.fillMaxWidth().height(Zen.Card.rowHeight).padding(horizontal = Zen.Card.rowPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(time, color = Zen.colors.secondary, fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.width(Zen.Today.timeColumn))
        Box(Modifier.width(Zen.Today.bar).height(18.dp).clip(RoundedCornerShape(1.5.dp)).background(bar ?: Zen.colors.secondary.copy(alpha = 0.3f)))
        Spacer(Modifier.width(Zen.Space.m))
        if (task != null) {
            TaskRing(task.status == TaskStatus.COMPLETED, task.priority) { toggle(core, task) }
            Spacer(Modifier.width(Zen.Space.s))
        }
        Text(
            titleOrUntitled(title),
            color = Zen.colors.text,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            textDecoration = if (task?.status == TaskStatus.COMPLETED) TextDecoration.LineThrough else null,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.weight(1f))
        if (meta.isNotEmpty()) Text(meta, color = Zen.colors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/* ---------------------------------------------------------- Any time, Overdue */

@Composable
private fun AnyTime(core: ZenTaskCore, data: TodayData, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Zen.Card.captionGap)) {
        CardCaption("Any time")
        CardBox {
            if (data.board.anyTime.isEmpty()) EmptyLine("No tasks without a time")
            data.board.anyTime.forEach { row -> TaskLine(core, row, date = null) }
        }
    }
}

@Composable
private fun Overdue(core: ZenTaskCore, data: TodayData, modifier: Modifier) {
    val rows = data.board.overdue
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Zen.Card.captionGap)) {
        CardCaption("Overdue · ${rows.size}", color = Zen.colors.overdue) {
            IconButton(Icons.Outlined.CalendarMonth, "Move all to today", tint = Zen.colors.accent) {
                core.moveOverdueToToday(data.index)
            }
        }
        CardBox {
            rows.forEach { row -> TaskLine(core, row, date = dayLabel(core, data.index, row.task)) }
        }
    }
}

@Composable
private fun TaskLine(core: ZenTaskCore, row: TaskRow, date: String?) {
    val task = row.task
    Row(
        Modifier.fillMaxWidth().height(Zen.Card.rowHeight).padding(horizontal = Zen.Card.rowPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TaskRing(task.status == TaskStatus.COMPLETED, task.priority) { toggle(core, task) }
        Spacer(Modifier.width(Zen.Space.m))
        Text(
            titleOrUntitled(task.title),
            color = Zen.colors.text,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (date != null) Text(date, color = Zen.colors.overdue, fontSize = 12.sp, maxLines = 1)
    }
}

private fun dayLabel(core: ZenTaskCore, index: TaskIndex, task: Task): String? =
    core.taskDayMillis(index, task)?.let { millis ->
        Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
            .format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))
    }

/* -------------------------------------------------------------- Suggestions */

@Composable
private fun Suggestions(core: ZenTaskCore, board: TodayBoard) {
    Column(verticalArrangement = Arrangement.spacedBy(Zen.Card.captionGap)) {
        CardCaption("Suggestions")
        CardBox {
            board.suggestions.take(6).forEach { row ->
                val task = row.task
                Row(
                    Modifier.fillMaxWidth().height(Zen.Card.rowHeight).padding(start = Zen.Card.rowPadding, end = Zen.Space.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TaskRing(task.status == TaskStatus.COMPLETED, task.priority) { toggle(core, task) }
                    Spacer(Modifier.width(Zen.Space.m))
                    Text(titleOrUntitled(task.title), color = Zen.colors.text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(row.projectName, color = Zen.colors.secondary, fontSize = 12.sp, maxLines = 1)
                    Spacer(Modifier.width(Zen.Space.s))
                    IconButton(Icons.Outlined.WbSunny, "Do it today", tint = Zen.colors.accent) { core.planToday(listOf(task.id)) }
                }
            }
        }
    }
}

/* ---------------------------------------------------------- Done, Countdowns */

@Composable
private fun DoneToday(core: ZenTaskCore, done: List<Task>, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Zen.Card.captionGap)) {
        CardCaption(
            if (done.isEmpty()) "Done today" else "Done today · ${done.size}",
            color = if (done.isEmpty()) Zen.colors.secondary else Zen.colors.done,
        )
        CardBox {
            if (done.isEmpty()) EmptyLine("Nothing yet. Finish one to keep your streak")
            done.take(6).forEach { task ->
                Row(
                    Modifier.fillMaxWidth().height(Zen.Card.rowHeight).padding(horizontal = Zen.Card.rowPadding),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TaskRing(true, task.priority) { toggle(core, task) }
                    Spacer(Modifier.width(Zen.Space.m))
                    Text(
                        titleOrUntitled(task.title),
                        color = Zen.colors.secondary,
                        fontSize = 13.sp,
                        textDecoration = TextDecoration.LineThrough,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    task.completedAt?.let { Text(clock(it), color = Zen.colors.secondary, fontSize = 10.sp) }
                }
            }
            if (done.size > 6) EmptyLine("and ${done.size - 6} more")
        }
    }
}

@Composable
private fun Countdowns(cards: List<CountdownCard>, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Zen.Card.captionGap)) {
        CardCaption("Countdowns")
        CardBox {
            cards.forEach { card ->
                Row(
                    Modifier.fillMaxWidth().height(Zen.Card.rowHeight).padding(horizontal = Zen.Card.rowPadding),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(22.dp).clip(CircleShape).background(Zen.colors.accent.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(Zen.colors.accent))
                    }
                    Spacer(Modifier.width(Zen.Space.m))
                    Text(card.countdown.name, color = Zen.colors.text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    val soon = card.daysLeft <= 1
                    Text(
                        when (card.daysLeft) {
                            0 -> "today"
                            1 -> "tomorrow"
                            else -> "in ${card.daysLeft} days"
                        },
                        color = if (soon) Zen.colors.flameInk else Zen.colors.secondary,
                        fontSize = 12.sp,
                        fontWeight = if (soon) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

/* ------------------------------------------------------------------ helpers */

/** Completes an open task, or reopens a done one, through the shared actions; the core's change feed refreshes the area. */
internal fun toggle(core: ZenTaskCore, task: Task) {
    if (task.status == TaskStatus.COMPLETED) core.actions.uncomplete(task.id) else core.actions.complete(task.id)
}

private fun colorOf(hex: String?): Color? = hex?.let {
    runCatching {
        val v = it.removePrefix("#").toLong(16)
        Color(red = ((v shr 16) and 0xFF) / 255f, green = ((v shr 8) and 0xFF) / 255f, blue = (v and 0xFF) / 255f)
    }.getOrNull()
}

/** "14:00" in the system's short time style. */
internal fun clock(ms: Long): String =
    Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalTime()
        .format(DateTimeFormatter.ofPattern("HH:mm"))

/** "15 min", "1 h", "1 h 30 min" (the Mac's `Durations` labels). */
internal fun durationLabel(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h == 0 -> "$m min"
        m == 0 -> "$h h"
        else -> "$h h $m min"
    }
}

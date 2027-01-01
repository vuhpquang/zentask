package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.calendar.CalendarDay
import com.vuhpquang.zentask.calendar.CalendarEntry
import com.vuhpquang.zentask.calendar.CalendarViewOptions
import com.vuhpquang.zentask.habits.HabitRow
import com.vuhpquang.zentask.tasks.TaskIndex
import com.vuhpquang.zentask.tasks.TaskRow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private fun startOf(d: LocalDate) = d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
private fun dateOf(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()

/**
 * The Calendar in a wide window (approved canvas XBWk2WuujkLzvBKWHhGkGZ), like the Mac: on the left the month, the day's
 * habits and what has no time yet; on the right the days, where tasks are dragged to. Without room for the left column the month
 * is behind the title and "Not scheduled" lies along the bottom.
 */
@Composable
internal fun CalendarWide(
    app: ZenApp, mode: CalMode, setMode: (CalMode) -> Unit, title: String, year: String, selected: LocalDate, select: (LocalDate) -> Unit, shift: (Int) -> Unit, days: List<CalendarDay>, options: CalendarViewOptions,
    habits: List<HabitRow>, check: (HabitRow) -> Unit, unscheduled: List<TaskRow>, showOptions: () -> Unit, onEvent: (CalendarEntry) -> Unit, adding: AddStart?, onEmpty: (AddStart) -> Unit, onSpan: (String, Long, Long) -> Unit,
) {
    val index by app.index.collectAsState()
    val left = LocalRoom.current.sidebar
    val week = if (mode == CalMode.WEEK) selected.minusDays(selected.dayOfWeek.value - 1L) else null
    Row(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (left) {
            Column(
                Modifier.width(264.dp).fillMaxHeight().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                MiniMonth(app, selected, week, options.showLunar, select)
                if (habits.isNotEmpty()) {
                    Caption("Habits · ${selected.format(DateTimeFormatter.ofPattern("EEE d"))}", modifier = Modifier.padding(top = 10.dp))
                    HabitIcons(habits, check)
                }
                if (unscheduled.isNotEmpty()) {
                    Caption("Not scheduled · ${unscheduled.size}", modifier = Modifier.padding(top = 10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { for (row in unscheduled) UnscheduledCard(app, index, row, Modifier.fillMaxWidth()) }
                }
            }
            VerticalDivider(color = Zen.border)
        }
        Column(Modifier.weight(1f).fillMaxHeight().statusBarsPadding()) {
            Header(app, mode, setMode, title, year, selected, week, select, shift, options, showOptions, left)
            if (!left && habits.isNotEmpty() && mode.days > 0) Box(Modifier.padding(start = 16.dp, bottom = 6.dp)) { HabitIcons(habits, check) }
            Box(Modifier.weight(1f).fillMaxWidth().swipePages(shift)) {
                when (mode) {
                    CalMode.MONTH -> WideMonth(app, index, days, selected, options, onEvent) { select(it); setMode(CalMode.DAY) }
                    CalMode.LIST -> Reading { ListView(app, days, LocalDesk.current?.snackbar ?: remember { SnackbarHostState() }, onEvent) }
                    else -> TimeGrid(app, days, options, onEvent, onEmpty, adding = adding, onSpan = onSpan)
                }
            }
            if (!left && unscheduled.isNotEmpty() && mode != CalMode.LIST) Column(Modifier.fillMaxWidth().background(Zen.sidebar)) {
                HorizontalDivider(color = Zen.border)
                Caption("Not scheduled · ${unscheduled.size}", modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                LazyRow(Modifier.navigationBarsPadding().padding(bottom = 12.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(unscheduled, key = { it.task.id }) { UnscheduledCard(app, index, it, Modifier.width(200.dp)) }
                }
            }
        }
    }
}

@Composable
private fun Header(
    app: ZenApp, mode: CalMode, setMode: (CalMode) -> Unit, title: String, year: String, selected: LocalDate, week: LocalDate?, select: (LocalDate) -> Unit, shift: (Int) -> Unit, options: CalendarViewOptions, showOptions: () -> Unit, left: Boolean,
) = BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp)) {
    val roomy = maxWidth >= if (left) 640.dp else 690.dp // the title is also a menu without the left column
    val slim = maxWidth < 560.dp
    val name = if (maxWidth >= 740.dp) title + year else title
    Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
      Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f, fill = false)) {
            var month by remember { mutableStateOf(false) }
            Row(Modifier.clip(RoundedCornerShape(12.dp)).then(if (left) Modifier else Modifier.clickable(onClickLabel = "Month") { month = true }).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!left) Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.padding(start = 2.dp), tint = Zen.secondary)
            }
            DropdownMenu(month, { month = false }) { Box(Modifier.width(264.dp).padding(horizontal = 14.dp)) { MiniMonth(app, selected, week, options.showLunar) { month = false; select(it) } } }
        }
        IconButton(onClick = { shift(-1) }, Modifier.padding(start = 6.dp)) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous") }
        Box(
            Modifier.height(36.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainer).border(1.dp, Zen.border, RoundedCornerShape(12.dp)).clickable { select(LocalDate.now()) }.padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) { Text("Today", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold) }
        IconButton(onClick = { shift(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next") }
      }
        if (roomy) Hint("View options") { IconButton(onClick = showOptions) { Icon(Icons.Filled.Tune, "View options", tint = Zen.secondary) } }
        if (!slim) Segments(listOf(CalMode.DAY, CalMode.WEEK, CalMode.MONTH).map { Triple(it, it.title, null) }, mode, Modifier.width(210.dp), setMode)
        Box {
            var more by remember { mutableStateOf(false) }
            if (slim) TextButton(onClick = { more = true }) { Text(mode.title) } else IconButton(onClick = { more = true }) { Icon(Icons.Filled.MoreVert, "More views") }
            DropdownMenu(more, { more = false }) {
                for (m in if (slim) CalMode.entries else listOf(CalMode.THREE, CalMode.LIST)) DropdownMenuItem(text = { Text(m.title) }, onClick = { more = false; setMode(m) },
                    trailingIcon = { if (m == mode) Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary) })
                if (!roomy) DropdownMenuItem(text = { Text("View options") }, leadingIcon = { Icon(Icons.Filled.Tune, null) }, onClick = { more = false; showOptions() })
            }
        }
    }
}

/** A month to move around with: a day tapped is the day shown, and a task can be dropped on one. */
@Composable
private fun MiniMonth(app: ZenApp, selected: LocalDate, week: LocalDate?, lunar: Boolean, select: (LocalDate) -> Unit) {
    val desk = LocalDesk.current
    val today = LocalDate.now()
    var month by remember(selected.withDayOfMonth(1)) { mutableStateOf(selected.withDayOfMonth(1)) }
    val first = month.minusDays(month.dayOfWeek.value - 1L)
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(month.format(DateTimeFormatter.ofPattern("LLLL yyyy")), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            IconButton(onClick = { month = month.minusMonths(1) }, Modifier.size(40.dp)) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month") }
            IconButton(onClick = { month = month.plusMonths(1) }, Modifier.size(40.dp)) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month") }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            for (i in 1..7) Text(java.time.DayOfWeek.of(i).getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault()), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium, color = Zen.secondary)
        }
        for (w in 0L until 6L) {
            val monday = first.plusWeeks(w)
            Row(Modifier.fillMaxWidth().then(if (monday == week) Modifier.background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(10.dp)) else Modifier)) {
                for (i in 0L until 7L) {
                    val d = monday.plusDays(i)
                    var over by remember(d) { mutableStateOf(false) }
                    val shape = RoundedCornerShape(10.dp)
                    val ink = when { d == today -> Zen.onAccent; d.month == month.month -> MaterialTheme.colorScheme.onSurface; else -> Zen.secondary }
                    Column(
                        Modifier.weight(1f).height(if (lunar) 38.dp else 32.dp).dropPlace({ over = it != null }) { t, _ -> over = false; desk?.toDay(t, d) }.clip(shape)
                            .then(if (over || (week == null && d == selected && d != today)) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
                            .clickable { select(d) },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Box(Modifier.size(24.dp, 22.dp).then(if (d == today) Modifier.background(MaterialTheme.colorScheme.primary, CircleShape) else Modifier), contentAlignment = Alignment.Center) {
                            Text("${d.dayOfMonth}", fontSize = 14.sp, lineHeight = 18.sp, fontWeight = if (d == today) FontWeight.Bold else FontWeight.Medium, color = ink)
                        }
                        if (lunar) Text(app.core.lunarLabel(startOf(d)), fontSize = 10.sp, lineHeight = 12.sp, color = Zen.secondary)
                    }
                }
            }
        }
    }
}

/** The day's habits by icon; a tap checks one in. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HabitIcons(habits: List<HabitRow>, check: (HabitRow) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
    for (h in habits) Hint(h.habit.name) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = h.habit.name) { check(h) }, contentAlignment = Alignment.Center) { HabitDayIcon(h, 32.dp) }
    }
}

/** Something to do that has no time yet: drag it to one. */
@Composable
private fun UnscheduledCard(app: ZenApp, index: TaskIndex?, row: TaskRow, modifier: Modifier) {
    val shape = RoundedCornerShape(12.dp)
    val task = row.task
    TaskSpot(app, task, modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainer).border(1.dp, Zen.border, shape), open = { app.openTask.value = task.id }) { _, _ ->
        Row(Modifier.fillMaxWidth().heightIn(min = 42.dp).padding(horizontal = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            CheckCircleButton(task) { toggleComplete(app, task) }
            Text(task.title.ifEmpty { "Untitled" }, Modifier.weight(1f).padding(horizontal = 9.dp), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (row.overdue) index?.let { app.core.taskDayMillis(it, task) }?.let { Text(dateOf(it).format(DateTimeFormatter.ofPattern("d MMM")), Modifier.padding(end = 8.dp), style = MaterialTheme.typography.labelMedium, color = Zen.overdue) }
            Swatch(ZenColors.hex(index?.projects?.firstOrNull { it.id == task.projectId }?.color) ?: MaterialTheme.colorScheme.primary, 8.dp)
        }
    }
}

/** The all-day row over the hours: a task dropped here keeps the day and loses its time. */
@Composable
internal fun WideAllDay(app: ZenApp, index: TaskIndex?, days: List<CalendarDay>, gutter: androidx.compose.ui.unit.Dp, onEvent: (CalendarEntry) -> Unit) {
    val desk = LocalDesk.current ?: return
    if (desk.held == null && days.none { it.allDay.isNotEmpty() }) return
    Row(Modifier.fillMaxWidth().heightIn(min = 30.dp, max = 116.dp).verticalScroll(rememberScrollState()).padding(bottom = 4.dp)) {
        Text("All day", style = MaterialTheme.typography.labelSmall, color = Zen.secondary, modifier = Modifier.width(gutter).padding(top = 6.dp, start = 4.dp))
        for (d in days) {
            var over by remember(d.dayStart) { mutableStateOf(false) }
            Column(
                Modifier.weight(1f).heightIn(min = 26.dp).dropPlace({ over = it != null }) { t, _ -> over = false; desk.allDay(t, dateOf(d.dayStart)) }
                    .then(if (over) Modifier.background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(8.dp)).dashedBorder(MaterialTheme.colorScheme.primary, 8.dp) else Modifier).padding(horizontal = 1.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) { for (e in d.allDay) WideChip(app, index, e, onEvent) }
        }
    }
}

@Composable
private fun WideChip(app: ZenApp, index: TaskIndex?, e: CalendarEntry, onEvent: (CalendarEntry) -> Unit) {
    val t = blockTone(entryColor(e))
    TaskSpot(app, if (e.kind == "task") index?.task(e.id) else null, Modifier.fillMaxWidth().alpha(if (e.done || e.kind == "repeat") 0.6f else 1f).clip(RoundedCornerShape(6.dp)).background(t.fill), wash = false, open = { openEntry(app, e, onEvent) }) { _, _ ->
        Row(Modifier.height(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(3.dp).fillMaxHeight().background(t.bar))
            Text(
                e.title.ifEmpty { "Untitled" }, Modifier.weight(1f).padding(horizontal = 5.dp), color = t.ink, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium,
                textDecoration = if (e.struck) TextDecoration.LineThrough else null,
            )
        }
    }
}

@Composable
private fun WideMonth(app: ZenApp, index: TaskIndex?, days: List<CalendarDay>, selected: LocalDate, options: CalendarViewOptions, onEvent: (CalendarEntry) -> Unit, openDay: (LocalDate) -> Unit) {
    val desk = LocalDesk.current
    val today = LocalDate.now()
    BoxWithConstraints(Modifier.fillMaxSize().navigationBarsPadding()) {
        // What fits under the date in one cell; with more, the last line counts them.
        val lines = (((maxHeight - 24.dp) / 6 - 30.dp) / 22.dp).toInt().coerceAtLeast(1)
        Column {
            Row(Modifier.fillMaxWidth().height(24.dp)) {
                for (i in 1..7) Text(java.time.DayOfWeek.of(i).getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium, color = Zen.secondary)
            }
            for (week in 0 until 6) Row(Modifier.fillMaxWidth().weight(1f)) {
                for (col in 0 until 7) {
                    val d = days.getOrNull(week * 7 + col) ?: continue
                    val date = dateOf(d.dayStart)
                    var over by remember(d.dayStart) { mutableStateOf(false) }
                    val entries = d.allDay + d.timed.map { it.entry }
                    Column(
                        Modifier.weight(1f).fillMaxHeight().dropPlace({ over = it != null }) { t, _ -> over = false; desk?.toDay(t, date) }
                            .then(if (over) Modifier.background(MaterialTheme.colorScheme.primaryContainer).border(2.dp, MaterialTheme.colorScheme.primary) else if (date == today) Modifier.background(Zen.selected).border(0.5.dp, Zen.border) else Modifier.border(0.5.dp, Zen.border))
                            .clickable { openDay(date) }.padding(3.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(Modifier.height(24.dp).padding(start = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(Modifier.size(24.dp).then(if (date == today) Modifier.background(MaterialTheme.colorScheme.primary, CircleShape) else Modifier), contentAlignment = Alignment.Center) {
                                Text("${date.dayOfMonth}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                                    color = when { date == today -> Zen.onAccent; date.month == selected.month -> MaterialTheme.colorScheme.onSurface; else -> Zen.secondary.copy(alpha = 0.7f) })
                            }
                            if (options.showLunar) Text(app.core.lunarLabel(d.dayStart), style = MaterialTheme.typography.labelSmall, color = Zen.secondary)
                        }
                        val shown = if (entries.size <= lines) entries else entries.take(lines - 1)
                        for (e in shown) WideChip(app, index, e, onEvent)
                        if (entries.size > shown.size) Text("+${entries.size - shown.size}", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelSmall, color = Zen.secondary)
                    }
                }
            }
        }
    }
}

/** A finger pulled sideways turns the page; a pen or mouse picks things up instead. */
@Composable
private fun Modifier.swipePages(shift: (Int) -> Unit): Modifier {
    val turn by rememberUpdatedState(shift)
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (down.type != PointerType.Touch) return@awaitEachGesture
            var far = 0f
            val start = awaitHorizontalTouchSlopOrCancellation(down.id) { c, over -> c.consume(); far = over } ?: return@awaitEachGesture
            if (horizontalDrag(start.id) { far += it.positionChange().x; it.consume() } && abs(far) > 72.dp.toPx()) turn(if (far < 0) 1 else -1)
        }
    }
}

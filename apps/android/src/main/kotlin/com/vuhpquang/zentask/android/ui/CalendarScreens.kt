package com.vuhpquang.zentask.android.ui

import androidx.compose.material.icons.filled.KeyboardArrowUp
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Tune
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.calendar.CalendarDay
import com.vuhpquang.zentask.calendar.CalendarEntry
import com.vuhpquang.zentask.habits.isAvoid
import com.vuhpquang.zentask.calendar.CalendarViewOptions
import kotlinx.coroutines.delay
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.rememberCoroutineScope
import com.vuhpquang.zentask.tasks.Durations
import com.vuhpquang.zentask.tasks.MinuteSpan
import com.vuhpquang.zentask.tasks.SpanDrag
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Event
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.material.icons.filled.Sync
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val zone: ZoneId get() = ZoneId.systemDefault()
private fun midnight(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
private fun hm(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm"))

/** Height of one hour in the time grid, in dp: default and pinch limits. */
private const val DEFAULT_HOUR_DP = 56f
private const val MIN_HOUR_DP = 28f
private const val MAX_HOUR_DP = 160f
private val GUTTER = 44.dp
private const val SWIPE_DISTANCE = 120f

/** Day / 3 days / Week / Month / List, as on the Mac. */
internal enum class CalMode(val title: String, val days: Int) { DAY("Day", 1), THREE("3 days", 3), WEEK("Week", 7), MONTH("Month", 0), LIST("List", 0) }

/** Working hours the grid opens on (Settings → Calendar), shared with nothing: per device. */
private fun workStart(context: Context): Int = context.getSharedPreferences("zentask.calendar", Context.MODE_PRIVATE).getInt("workStart", 8)

/** Colour of an entry: tasks by priority (or their list, per the view options), the rest by their own colour. */
@Composable
fun entryColor(e: CalendarEntry): Color = when (e.kind) {
    "task", "repeat", "checklist" -> ZenColors.hex(e.color) ?: Zen.priority(e.priority, ZenColors.noPriority)
    "focus" -> ZenColors.violet
    CalendarEntry.SUBSCRIPTION -> if (e.sub?.needs == true) Zen.overdue else ZenColors.violet
    else -> ZenColors.hex(e.color) ?: MaterialTheme.colorScheme.primary
}

/** Done and crossed out; a subscription that is paid goes on. */
internal val CalendarEntry.struck: Boolean get() = done && kind != CalendarEntry.SUBSCRIPTION

/** Checks a habit in on [stamp]; one that logs a number opens instead. */
private fun checkInOn(app: ZenApp, habitId: String, stamp: Int) {
    val h = app.core.habitRows().firstOrNull { it.habit.id == habitId }?.habit ?: return
    if (HabitWords.asksAmount(h)) app.openArea.value = com.vuhpquang.zentask.android.HABIT_PAGE + HabitPage.one(habitId) else app.checkIn(habitId, stamp)
}

/** What a tap on an entry does: open its task, toggle a habit; events show their details. */
internal fun openEntry(app: ZenApp, e: CalendarEntry, showEvent: (CalendarEntry) -> Unit) {
    when (e.kind) {
        "task" -> app.openTask.value = e.id
        "repeat", "checklist" -> e.taskId?.let { app.openTask.value = it }
        "habit" -> checkInOn(app, e.id.substringBeforeLast("@"), e.id.substringAfterLast("@").toIntOrNull() ?: return)
        CalendarEntry.SUBSCRIPTION -> e.sub?.let { app.openArea.value = com.vuhpquang.zentask.android.SUB_PAGE + SubPage.one(it.subId) }
        else -> showEvent(e)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarScreen(app: ZenApp, openSearch: () -> Unit) {
    val revision by app.revision.collectAsState()
    var modeName by rememberSaveable { mutableStateOf(app.view.calendarMode) }
    val mode = CalMode.entries.firstOrNull { it.name == modeName } ?: CalMode.WEEK
    var anchor by rememberSaveable { mutableLongStateOf(app.view.calendarDay) }
    LaunchedEffect(anchor) { app.view.calendarDay = anchor }
    val selected = LocalDate.ofEpochDay(anchor)
    var options by remember(revision) { mutableStateOf(app.core.calendarView()) }
    var showOptions by remember { mutableStateOf(false) }
    var modeMenu by remember { mutableStateOf(false) }
    var event by remember { mutableStateOf<CalendarEntry?>(null) }
    var newAt by remember { mutableStateOf<AddStart?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val first = when (mode) {
        CalMode.WEEK -> selected.minusDays((selected.dayOfWeek.value - 1).toLong())
        CalMode.MONTH -> selected.withDayOfMonth(1).let { it.minusDays((it.dayOfWeek.value - 1).toLong()) }
        CalMode.LIST -> selected
        else -> selected
    }
    val count = when (mode) { CalMode.MONTH -> 42; CalMode.LIST -> 14; else -> mode.days }
    val days = loaded(revision, first, count) { app.core.calendarDays(midnight(first), count) } ?: emptyList()
    fun shift(dir: Int) {
        anchor = when (mode) {
            CalMode.MONTH -> selected.plusMonths(dir.toLong()).toEpochDay()
            CalMode.LIST -> selected.plusDays(14L * dir).toEpochDay()
            else -> selected.plusDays(mode.days.toLong() * dir).toEpochDay()
        }
    }
    val title = when (mode) {
        CalMode.DAY -> selected.format(DateTimeFormatter.ofPattern("EEE, d MMM"))
        CalMode.MONTH -> selected.format(DateTimeFormatter.ofPattern("MMM yyyy"))
        else -> {
            val last = first.plusDays((count - 1).toLong())
            if (first.month == last.month) "${first.dayOfMonth}–${last.dayOfMonth} ${last.format(DateTimeFormatter.ofPattern("MMM"))}"
            else "${first.format(DateTimeFormatter.ofPattern("d MMM"))} – ${last.format(DateTimeFormatter.ofPattern("d MMM"))}"
        }
    }

    val index by app.index.collectAsState()
    // A task picked in "Not scheduled": the next tap on an empty slot gives it that time.
    var placing by remember { mutableStateOf<com.vuhpquang.zentask.model.Task?>(null) }
    var trayOpen by remember { mutableStateOf(false) }
    val board = loaded(index, revision) { index?.let { app.core.todayBoard(it) } }
    val unscheduled = board?.let { it.overdue + it.anyTime }.orEmpty()
    val stamp = selected.year * 10_000 + selected.monthValue * 100 + selected.dayOfMonth
    val dayHabits = loaded(revision, stamp) { app.core.habitRowsOn(stamp).filter { !it.archived && !it.habit.isAvoid && (it.dueToday || it.doneToday) } }.orEmpty()
    val desk = LocalDesk.current
    val onSpan = { id: String, start: Long, end: Long ->
        app.core.placeOnTimeline(id, start, end)?.let { before ->
            val undo = { app.core.actions.restoreDates(before); Unit }
            if (desk != null) desk.say(spanText(start, end), undo) else scope.launch { if (snackbar.undo(spanText(start, end))) undo() }
        }
        Unit
    }
    if (desk != null) {
        val last = first.plusDays((count - 1).toLong())
        val year = if (mode != CalMode.MONTH && last.year != LocalDate.now(zone).year) " ${last.year}" else ""
        AddButton("New task") { newAt = AddStart(day = selected) }
        CalendarWide(
            app, mode, { modeName = it.name; if (it != CalMode.DAY || mode != CalMode.MONTH) app.view.calendarMode = it.name }, title, year, selected, { anchor = it.toEpochDay() }, ::shift, days, options,
            dayHabits, { checkInOn(app, it.habit.id, stamp) }, unscheduled, { showOptions = true }, onEvent = { event = it }, adding = newAt, onEmpty = { newAt = it }, onSpan = onSpan,
        )
    } else Scaffold(containerColor = MaterialTheme.colorScheme.background, snackbarHost = { SnackbarHost(snackbar) }, floatingActionButton = {
        AddButton("New task", shown = placing == null) { newAt = AddStart(day = selected) }
    }, bottomBar = {
        if (mode != CalMode.MONTH && mode != CalMode.LIST && (unscheduled.isNotEmpty() || placing != null)) {
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).border(1.dp, Zen.border)
                    .clickable { if (placing == null) trayOpen = true }.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val p = placing
                if (p != null) {
                    Text("Tap a time for “${p.title}”", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.primary)
                    TextButton(onClick = { placing = null }) { Text("Cancel") }
                } else {
                    Text("Not scheduled · ${unscheduled.size}", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    Icon(Icons.Filled.KeyboardArrowUp, "Show")
                }
            }
        }
    }, topBar = {
        TopAppBar(
            colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold) },
            actions = {
                IconButton(onClick = { shift(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous") }
                TextButton(onClick = { anchor = LocalDate.now(zone).toEpochDay() }) { Text("Today") }
                IconButton(onClick = { shift(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next") }
                Box {
                    TextButton(onClick = { modeMenu = true }) { Text(mode.title) }
                    DropdownMenu(expanded = modeMenu, onDismissRequest = { modeMenu = false }) {
                        for (m in CalMode.entries) DropdownMenuItem(text = { Text(m.title) }, onClick = { modeName = m.name; app.view.calendarMode = m.name; modeMenu = false })
                    }
                }
                // The bar is full: search, sync and view options share the "…" menu here.
                Box {
                    var more by remember { mutableStateOf(false) }
                    val sync = rememberSync(app)
                    IconButton(onClick = { more = true }) { Icon(Icons.Filled.MoreVert, "Search, sync, view options") }
                    DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                        DropdownMenuItem(text = { Text("Search") }, leadingIcon = { Icon(Icons.Filled.Search, null) }, onClick = { more = false; openSearch() })
                        DropdownMenuItem(text = { Text("Sync now") }, leadingIcon = { Icon(Icons.Filled.Sync, null) }, onClick = { more = false; sync() })
                        DropdownMenuItem(text = { Text("View options") }, leadingIcon = { Icon(Icons.Filled.Tune, null) }, onClick = { more = false; showOptions = true })
                    }
                }
            },
        )
    }) { padding ->
        var drag by remember { mutableStateOf(0f) }
        Box(
            Modifier.padding(padding).fillMaxSize().pointerInput(mode, anchor) {
                detectHorizontalDragGestures(
                    onDragStart = { drag = 0f },
                    onDragEnd = { if (abs(drag) > SWIPE_DISTANCE) shift(if (drag < 0) 1 else -1); drag = 0f },
                    onHorizontalDrag = { _, d -> drag += d },
                )
            },
        ) {
            Column {
                if (mode != CalMode.MONTH && mode != CalMode.LIST && dayHabits.isNotEmpty()) {
                    androidx.compose.foundation.lazy.LazyRow(
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        item { Text("Habits", style = MaterialTheme.typography.labelLarge, color = Zen.secondary) }
                        items(dayHabits.size) { i ->
                            val h = dayHabits[i]
                            Row(
                                Modifier.clip(RoundedCornerShape(16.dp)).background(if (h.doneToday) Zen.doneDay else MaterialTheme.colorScheme.surfaceContainer)
                                    .border(1.dp, Zen.border, RoundedCornerShape(16.dp))
                                    .clickable { checkInOn(app, h.habit.id, stamp) }.padding(start = 5.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                HabitDayIcon(h, 26.dp)
                                Spacer(Modifier.width(6.dp))
                                Text(h.habit.name, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                            }
                        }
                    }
                }
                when (mode) {
                    CalMode.MONTH -> MonthView(app, days, selected, options) { anchor = it.toEpochDay(); modeName = CalMode.DAY.name }
                    CalMode.LIST -> ListView(app, days, snackbar) { event = it }
                    else -> TimeGrid(app, days, options, onEvent = { event = it }, onEmpty = { at ->
                        val p = placing
                        if (p != null) { app.core.actions.setDue(p.id, midnight(at.day!!) + at.minute!! * 60_000L, false); placing = null }
                        else newAt = at
                    }, onSpan = onSpan)
                }
            }
        }
    }
    if (trayOpen) NotScheduledSheet(app, unscheduled, close = { trayOpen = false }) { placing = it; trayOpen = false }
    if (showOptions) ViewOptionsSheet(app, options, close = { showOptions = false }) { options = it; app.core.setCalendarView(it) }
    event?.let { e -> EventDialog(e) { event = null } }
    newAt?.let { start -> AddTaskDialog(app, start, desk?.snackbar ?: snackbar, scope, { app.openTask.value = it }) { newAt = null } }
}

// MARK: Time grid

/** Today's hours beside the day's lists in a wide window: tasks are dropped here to give them a time. */
@Composable
internal fun TodayTimeline(app: ZenApp, modifier: Modifier = Modifier, openSettings: () -> Unit) {
    val revision by app.revision.collectAsState()
    val today = LocalDate.now(zone)
    val day = loaded(revision, today) { app.core.calendarDays(midnight(today), 1) }.orEmpty()
    val desk = LocalDesk.current ?: return
    var event by remember { mutableStateOf<CalendarEntry?>(null) }
    var newAt by remember { mutableStateOf<AddStart?>(null) }
    Column(modifier) {
        ColumnTitle("Timeline") { Hint("Timeline settings") { IconButton(onClick = openSettings) { Icon(Icons.Filled.Tune, "Timeline settings", tint = Zen.secondary) } } }
        Box(Modifier.padding(end = 12.dp)) {
            TimeGrid(app, day, remember(revision) { app.core.calendarView() }, onEvent = { event = it }, onEmpty = { newAt = it }, headers = false, adding = newAt) { id, start, end ->
                app.core.placeOnTimeline(id, start, end)?.let { before -> desk.say(spanText(start, end)) { app.core.actions.restoreDates(before) } }
            }
        }
    }
    event?.let { e -> EventDialog(e) { event = null } }
    newAt?.let { start -> AddTaskDialog(app, start, desk.snackbar, rememberCoroutineScope(), { app.openTask.value = it }) { newAt = null } }
}

private fun spanText(start: Long, end: Long) = "${hm(start)} – ${hm(end)} · ${Durations.label(((end - start) / 60_000).toInt())}"

/** [onEmpty] = a tap on an empty half hour, or the pen writing there; [adding] = the slot a task is being written for. */
@Composable
internal fun TimeGrid(
    app: ZenApp, days: List<CalendarDay>, options: CalendarViewOptions, onEvent: (CalendarEntry) -> Unit, onEmpty: (AddStart) -> Unit, headers: Boolean = true, adding: AddStart? = null, onSpan: (String, Long, Long) -> Unit,
) {
    val context = LocalContext.current
    val desk = LocalDesk.current
    val index by app.index.collectAsState()
    val shared by app.hours.today.collectAsState()
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val today = LocalDate.now(zone)
    // Pinch to zoom the hours (kept per device); the point under the fingers stays put.
    val prefs = remember { context.getSharedPreferences("zentask.calendar", Context.MODE_PRIVATE) }
    var hourDp by remember { mutableFloatStateOf(prefs.getFloat("hourHeight", DEFAULT_HOUR_DP).coerceIn(MIN_HOUR_DP, MAX_HOUR_DP)) }
    var pendingScroll by remember { mutableStateOf<Int?>(null) }
    val hourHeight = hourDp.dp
    LaunchedEffect(hourDp) { pendingScroll?.let { scroll.scrollTo(it.coerceAtLeast(0)); pendingScroll = null } }
    // Open on the working hours, with room for the first hour's label.
    LaunchedEffect(Unit) {
        // Beside Today's lists late in the day: the hours still to come.
        val from = if (headers) workStart(context) else java.time.LocalTime.now(zone).hour.let { h -> if (h > workStart(context) + 5) h - 2 else workStart(context) }
        scroll.scrollTo(with(density) { (hourHeight * from - 12.dp).roundToPx() })
    }
    // A task held long enough is being edited: handles on its block, its times in the gutter. A tap elsewhere ends it.
    var editing by remember { mutableStateOf<Editing?>(null) }
    /** The block whose edge a mouse or pen is pulling. */
    var sizing by remember { mutableStateOf<Editing?>(null) }
    androidx.activity.compose.BackHandler(editing != null && LocalPageActive.current) { editing = null }
    LaunchedEffect(days) {
        // The reloaded day has the saved time (or the one Undo brought back); a task that moved away ends the editing.
        sizing = null
        editing = editing?.let { e -> days.firstOrNull { it.dayStart == e.dayStart }?.timed?.firstOrNull { it.entry.id == e.id }?.let { e.copy(span = MinuteSpan(it.startMinute, it.endMinute)) } }
    }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); now = System.currentTimeMillis() } }
    val view = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    if (desk != null) LaunchedEffect(desk.held != null) {
        // A task held near the top or bottom edge brings the hours beyond it.
        while (desk.held != null) {
            withFrameNanos { }
            val box = view[0]?.takeIf { it.isAttached }?.boundsInWindow() ?: continue
            if (!box.contains(desk.pointer)) continue
            val edge = with(density) { 40.dp.toPx() }
            val by = when { desk.pointer.y < box.top + edge -> -1; desk.pointer.y > box.bottom - edge -> 1; else -> 0 } * edge / 6
            if (by != 0f && scroll.scrollBy(by) != 0f) desk.move(desk.pointer)
        }
    }
    Column(Modifier.fillMaxSize()) {
        // Day headers and the all-day row.
        if (headers && desk != null) WideDays(app, days, today, options)
        else if (headers) Row(Modifier.fillMaxWidth().padding(start = GUTTER)) {
            for (d in days) {
                val date = Instant.ofEpochMilli(d.dayStart).atZone(zone).toLocalDate()
                val isToday = date == today
                Column(Modifier.weight(1f).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(date.format(DateTimeFormatter.ofPattern("EEE")), style = MaterialTheme.typography.labelSmall,
                        color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    Box(
                        Modifier.size(30.dp).clip(CircleShape).background(if (isToday) MaterialTheme.colorScheme.primary else Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("${date.dayOfMonth}", fontWeight = FontWeight.SemiBold,
                            color = if (isToday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                    }
                    if (options.showLunar && days.size <= 3) {
                        Text(app.core.lunarLabel(d.dayStart), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (headers && desk != null) WideAllDay(app, index, days, GUTTER, onEvent)
        else if (headers && days.any { it.allDay.isNotEmpty() }) {
            Row(Modifier.fillMaxWidth().heightIn(max = 110.dp).verticalScroll(rememberScrollState())) {
                Text("All day", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(GUTTER).padding(top = 4.dp, start = 4.dp))
                for (d in days) {
                    Column(Modifier.weight(1f).padding(horizontal = 1.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        for (e in d.allDay) EntryChip(e, compact = days.size > 3) { openEntry(app, e, onEvent) }
                    }
                }
            }
        }
        if (headers) HorizontalDivider()
        Box(
            Modifier.fillMaxSize().onGloballyPositioned { view[0] = it }
                .pointerInput(Unit) {
                    // Two fingers zoom; one finger is left to the scroll, taps and the day swipe.
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        var zoomed = false
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.count { it.pressed } >= 2) {
                                val zoom = event.calculateZoom()
                                if (zoom != 1f) {
                                    val old = hourDp
                                    val new = (old * zoom).coerceIn(MIN_HOUR_DP, MAX_HOUR_DP)
                                    val focusY = event.calculateCentroid(useCurrent = true).y
                                    pendingScroll = ((scroll.value + focusY) * (new / old) - focusY).toInt()
                                    hourDp = new
                                    zoomed = true
                                }
                                event.changes.forEach { it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                        if (zoomed) prefs.edit().putFloat("hourHeight", hourDp).apply()
                    }
                }
                .verticalScroll(scroll),
        ) {
            Row(Modifier.fillMaxWidth().height(hourHeight * 24)) {
                Box(Modifier.width(GUTTER)) {
                  Column {
                    for (h in 0 until 24) {
                        Box(Modifier.height(hourHeight).fillMaxWidth()) {
                            if (h > 0) Text("%02d:00".format(h), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.offset(y = (-7).dp).padding(start = 4.dp))
                        }
                    }
                  }
                  editing?.span?.let { s ->
                    // The end label steps down when a short block would put both on the same line.
                    val y = hourHeight * (s.start / 60f) - 10.dp
                    TimeTag(Durations.clock(s.start), y)
                    TimeTag(Durations.clock(s.end), maxOf(hourHeight * (s.end / 60f) - 10.dp, y + 22.dp))
                  }
                }
                for (d in days) {
                    /** Where a task dragged over this day would start, in minutes. */
                    var ghost by remember(d.dayStart) { mutableStateOf<Int?>(null) }
                    BoxWithConstraints(
                        Modifier.weight(1f).fillMaxHeight()
                            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            .pointerInput(d.dayStart) {
                                detectTapGestures { pos ->
                                    if (editing != null) { editing = null; return@detectTapGestures }
                                    // Snap to the half hour that was tapped.
                                    onEmpty(emptyAt(d.dayStart, pos.y / hourHeight.toPx()))
                                }
                            }
                            .then(if (desk == null) Modifier else Modifier.hourDrop(desk, d.dayStart, hourHeight) { ghost = it }),
                    ) {
                        val colWidth = maxWidth
                        if (desk != null && headers && days.size > 1 && isToday(d)) Box(Modifier.fillMaxSize().background(Zen.selected))
                        // Under the blocks, so a pen that starts on a block moves it and one that starts between them writes.
                        if (desk != null) Box(Modifier.fillMaxSize().hourWrites(d.dayStart, hourHeight) { if (editing == null) onEmpty(it) })
                        for (h in 1 until 24) {
                            HorizontalDivider(Modifier.offset(y = hourHeight * h), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                        shared?.takeIf { it.mark && it.date == Instant.ofEpochMilli(d.dayStart).atZone(zone).toLocalDate() }?.let { HourBands(it, d.timed.map { p -> MinuteSpan(p.startMinute, maxOf(p.endMinute, p.startMinute + 20)) }, hourHeight) }
                        for (p in d.timed) {
                            if (editing?.id == p.entry.id && editing?.dayStart == d.dayStart) continue // drawn last, with its handles
                            if (desk != null) {
                                val own = MinuteSpan(p.startMinute, p.endMinute)
                                val span = sizing?.takeIf { it.id == p.entry.id && it.dayStart == d.dayStart }?.span ?: own
                                val w = colWidth / p.columns
                                WideBlock(
                                    app, desk, index?.task(p.entry.taskId ?: p.entry.id), p.entry, span, sizing != null, Modifier.offset(x = w * p.column, y = hourHeight * (span.start / 60f)), w - 2.dp, hourHeight, options,
                                    movable = editable(p.entry, d), hold = { editing = Editing(p.entry.id, d.dayStart, own) }, size = { sizing = Editing(p.entry.id, d.dayStart, it) },
                                    sized = { sizing?.let { e -> if (e.span != own) onSpan(e.id, d.dayStart + e.span.start * 60_000L, d.dayStart + e.span.end * 60_000L) else sizing = null } },
                                ) { if (editing != null) editing = null else openEntry(app, p.entry, onEvent) }
                                continue
                            }
                            val top = hourHeight * (p.startMinute / 60f)
                            val height = (hourHeight * ((p.endMinute - p.startMinute).coerceAtLeast(20) / 60f)) - 2.dp
                            val w = colWidth / p.columns
                            Box(Modifier.offset(x = w * p.column, y = top).width(w - 2.dp).height(height)) {
                                val own = MinuteSpan(p.startMinute, p.endMinute)
                                // Events are read-only; repeats and checklist items belong to another task.
                                Block(p.entry, height, options, onLong = if (!editable(p.entry, d)) null else ({
                                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    editing = Editing(p.entry.id, d.dayStart, own)
                                })) { if (editing != null) editing = null else openEntry(app, p.entry, onEvent) }
                            }
                        }
                        if (Instant.ofEpochMilli(d.dayStart).atZone(zone).toLocalDate() == today) {
                            val minutes = Instant.ofEpochMilli(now).atZone(zone).toLocalTime().let { it.hour * 60 + it.minute }.toFloat()
                            Box(Modifier.offset(y = hourHeight * (minutes / 60f)).fillMaxWidth().height(2.dp).background(Zen.high))
                            if (desk != null) Box(Modifier.offset(x = (-4).dp, y = hourHeight * (minutes / 60f) - 3.dp).size(8.dp).background(Zen.high, CircleShape))
                        }
                        adding?.minute?.takeIf { desk != null && adding.day == Instant.ofEpochMilli(d.dayStart).atZone(zone).toLocalDate() }?.let { DropGhost(d.dayStart, it, 30, hourHeight, tag = days.size > 1) }
                        ghost?.let { start -> desk?.held?.let { task -> DropGhost(d.dayStart, start, desk.lengthOf(task), hourHeight, tag = days.size > 1) } }
                        editing?.takeIf { it.dayStart == d.dayStart }?.let { e ->
                            val p = d.timed.firstOrNull { it.entry.id == e.id } ?: return@let
                            val w = colWidth / p.columns
                            SpanEditor(e.span, hourHeight, w * p.column, w - 2.dp, change = { editing = e.copy(span = it) }, commit = {
                                editing?.let { done -> if (done.span != MinuteSpan(p.startMinute, p.endMinute)) onSpan(done.id, d.dayStart + done.span.start * 60_000L, d.dayStart + done.span.end * 60_000L) }
                            }) {
                                Block(p.entry, hourHeight * (e.span.minutes / 60f), options, time = "${Durations.clock(e.span.start)} – ${Durations.clock(e.span.end)}") {}
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun isToday(d: CalendarDay) = Instant.ofEpochMilli(d.dayStart).atZone(zone).toLocalDate() == LocalDate.now(zone)

/** Events are read-only; repeats and checklist items belong to another task. */
private fun editable(e: CalendarEntry, d: CalendarDay) = e.kind == "task" && !e.done && e.start >= d.dayStart && e.end <= d.dayStart + 86_400_000L

/** The half hour at [hours] from the top of the day. */
private fun emptyAt(dayStart: Long, hours: Float) = AddStart(day = Instant.ofEpochMilli(dayStart).atZone(zone).toLocalDate(), minute = (hours * 60).toInt().coerceIn(0, 1439) / 30 * 30)

/** A day of the grid takes tasks dragged from anywhere, and what the pen writes on an empty hour. */
@Composable
private fun Modifier.hourDrop(desk: TaskDesk, dayStart: Long, hourHeight: Dp, ghost: (Int?) -> Unit): Modifier {
    val at = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    val hour by androidx.compose.runtime.rememberUpdatedState(with(LocalDensity.current) { hourHeight.toPx() })
    val day = Instant.ofEpochMilli(dayStart).atZone(zone).toLocalDate()
    fun minute(p: androidx.compose.ui.geometry.Offset): Int = at[0]?.takeIf { it.isAttached }?.let { ((it.windowToLocal(p).y / hour * 4).toInt() * 15).coerceIn(0, 24 * 60 - 15) } ?: 0
    return onGloballyPositioned { at[0] = it }
        .dropPlace({ p -> ghost(p?.let(::minute)) }) { task, p -> ghost(null); desk.toTime(task, day, minute(p)) }
}

/** The pen writing on an empty half hour of a day. */
@Composable
private fun Modifier.hourWrites(dayStart: Long, hourHeight: Dp, write: (AddStart) -> Unit): Modifier {
    val hour by androidx.compose.runtime.rememberUpdatedState(with(LocalDensity.current) { hourHeight.toPx() })
    var down by remember { mutableFloatStateOf(0f) }
    return pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.pressed && !it.previousPressed }?.let { down = it.position.y } } }
        .penWritesTo { write(emptyAt(dayStart, down / hour).copy(written = true)) }
}

/** Where a dragged task would go: a dashed block, its time above it. */
@Composable
private fun DropGhost(dayStart: Long, start: Int, length: Int, hourHeight: Dp, tag: Boolean) {
    val primary = MaterialTheme.colorScheme.primary
    val top = hourHeight * (start / 60f)
    Box(Modifier.offset(y = top).fillMaxWidth().height(hourHeight * (length.coerceAtLeast(20) / 60f)).padding(end = 2.dp).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f), RoundedCornerShape(BLOCK_RADIUS)).dashedBorder(primary, BLOCK_RADIUS))
    Text(
        (if (tag) Instant.ofEpochMilli(dayStart).atZone(zone).format(DateTimeFormatter.ofPattern("EEE ")) else "") + Durations.clock(start), color = Zen.onAccent, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = Modifier.offset(y = if (start < 30) top + 4.dp else top - 26.dp).clip(CircleShape).background(primary).padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

/** The days over the grid of a wide window, one line each: Tue 29 21 (the last one lunar). */
@Composable
private fun WideDays(app: ZenApp, days: List<CalendarDay>, today: LocalDate, options: CalendarViewOptions) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = GUTTER, bottom = 4.dp)) {
      // A narrow column has no room for the lunar day; the month on the left (or behind the title) has it.
      val lunar = options.showLunar && maxWidth / days.size.coerceAtLeast(1) >= 104.dp
      Row {
        for (d in days) {
            val date = Instant.ofEpochMilli(d.dayStart).atZone(zone).toLocalDate()
            val now = date == today
            Row(Modifier.weight(1f).height(36.dp), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                Text(date.format(DateTimeFormatter.ofPattern("EEE")), style = MaterialTheme.typography.bodyMedium, color = Zen.secondary, maxLines = 1)
                Box(Modifier.size(30.dp).clip(CircleShape).background(if (now) MaterialTheme.colorScheme.primary else Color.Transparent), contentAlignment = Alignment.Center) {
                    Text("${date.dayOfMonth}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = if (now) Zen.onAccent else MaterialTheme.colorScheme.onSurface)
                }
                if (lunar) Text(app.core.lunarLabel(d.dayStart), style = MaterialTheme.typography.labelMedium, color = Zen.secondary, maxLines = 1)
            }
        }
      }
    }
}

/**
 * A block of the grid in a wide window. With a mouse or a hovering pen over it a task shows its outline, edges to pull and its
 * time; it can be dragged to another time or day, and has the task menu. A finger holds it to change its time, as on a phone.
 */
@Composable
private fun WideBlock(
    app: ZenApp, desk: TaskDesk, task: com.vuhpquang.zentask.model.Task?, e: CalendarEntry, span: MinuteSpan, pulling: Boolean, modifier: Modifier, width: Dp, hourHeight: Dp, options: CalendarViewOptions,
    movable: Boolean, hold: () -> Unit, size: (MinuteSpan) -> Unit, sized: () -> Unit, open: () -> Unit,
) {
    val height = (hourHeight * (span.minutes.coerceAtLeast(20) / 60f)) - 2.dp
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    // Its edges and time lie over the blocks around it.
    var raised by remember { mutableStateOf(false) }
    // Pulling an edge leaves the block for a moment, and the bar must not go away then.
    var pulled by remember { mutableStateOf(false) }
    TaskSpot(app, task.takeIf { e.kind == "task" }, modifier.zIndex(if (raised) 1f else 0f).width(width).height(height), drag = movable, wash = false,
        hold = { if (movable) { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); hold() } }, open = open) { hovered, _ ->
        BlockFace(e, height, width, options, if (span.minutes >= 20 || pulling) "${Durations.clock(span.start)} – ${Durations.clock(span.end)}" else Durations.clock(span.start))
        val marked = (hovered || pulled) && movable && desk.held == null
        androidx.compose.runtime.SideEffect { raised = marked }
        if (marked) {
            Text(
                "${Durations.clock(span.start)} – ${Durations.clock(span.end)}", color = Zen.onAccent, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                modifier = Modifier.align(Alignment.BottomCenter).offset(y = 34.dp).wrapContentSize(Alignment.TopCenter, unbounded = true).clip(CircleShape).background(MaterialTheme.colorScheme.primary).padding(horizontal = 10.dp, vertical = 3.dp),
            )
            Box(Modifier.fillMaxSize().border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(BLOCK_RADIUS)))
            EdgePill("Start time", Modifier.align(Alignment.TopCenter).offset(y = (-9).dp), span, hourHeight, size, sized, { pulled = it }) { s, d -> SpanDrag.start(s, d) }
            EdgePill("End time", Modifier.align(Alignment.BottomCenter).offset(y = 9.dp), span, hourHeight, size, sized, { pulled = it }) { s, d -> SpanDrag.end(s, d) }
        }
    }
}

@Composable
private fun BlockFace(e: CalendarEntry, height: Dp, width: Dp, options: CalendarViewOptions, time: String) {
    val color = entryColor(e)
    val modern = options.itemStyle == "modern"
    val t = blockTone(color)
    val text = if (modern) MaterialTheme.colorScheme.onSurface else t.ink
    val tall = height >= 40.dp
    // A narrow column has room for the start only.
    val short = time.substringBefore(" –")
    Row(Modifier.fillMaxSize().alpha(if (e.done || e.kind == "repeat") 0.6f else 1f).clip(RoundedCornerShape(BLOCK_RADIUS)).background(if (modern) color.copy(alpha = 0.2f) else t.fill)) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(if (modern) color else t.bar))
        val narrow = width < 64.dp
        Column(Modifier.padding(horizontal = if (narrow) 4.dp else 6.dp, vertical = if (tall) 4.dp else 1.dp), verticalArrangement = if (tall) Arrangement.Top else Arrangement.Center) {
            Row(if (tall) Modifier else Modifier.weight(1f), verticalAlignment = if (tall) Alignment.Top else Alignment.CenterVertically) {
                if (!narrow) Box(Modifier.padding(end = 5.dp).height(17.dp), contentAlignment = Alignment.Center) {
                    when (e.kind) {
                        "task" -> Box(Modifier.size(12.dp).border(1.3.dp, text, CircleShape))
                        "repeat" -> Icon(Icons.Filled.Repeat, null, Modifier.size(13.dp), tint = text)
                        "event" -> Icon(Icons.Outlined.Event, null, Modifier.size(13.dp), tint = text)
                        else -> {}
                    }
                }
                Text(e.title.ifEmpty { "Untitled" }, Modifier.weight(1f), color = text, fontSize = if (height < 18.dp) 11.sp else 13.sp, lineHeight = if (height < 18.dp) 14.sp else 17.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = if (height < 58.dp) 1 else 2, overflow = TextOverflow.Ellipsis, textDecoration = if (e.done) TextDecoration.LineThrough else null)
                if (!tall && width >= 200.dp && height >= 18.dp) Text(short, color = text.copy(alpha = 0.85f), fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1)
            }
            if (tall) Text(if (width >= 120.dp) time else short, color = text.copy(alpha = 0.85f), fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1)
        }
    }
}

/** The task whose time is being changed, and the time shown for it. */
private data class Editing(val id: String, val dayStart: Long, val span: MinuteSpan)

/** A time of the block being edited, on the hour gutter. */
@Composable
private fun TimeTag(text: String, y: Dp) {
    Text(text, color = Zen.onAccent, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, textAlign = TextAlign.Center,
        modifier = Modifier.offset(y = y).width(GUTTER - 2.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primary).padding(vertical = 3.dp))
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Block(e: CalendarEntry, height: Dp, options: CalendarViewOptions, time: String = hm(e.start), onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    val color = entryColor(e)
    val modern = options.itemStyle == "modern"
    // Classic: a solid pastel with deep text (Tone); Modern: a tint with a coloured edge. Done items fade.
    // Classic (round 4): a pale tinted fill, a stronger left bar, deep ink; tasks start with a small ring.
    val t = blockTone(color)
    val fill = if (modern) color.copy(alpha = 0.2f) else t.fill
    val text = if (modern) MaterialTheme.colorScheme.onSurface else t.ink
    Row(Modifier.fillMaxSize().alpha(if (e.done) 0.6f else 1f).clip(RoundedCornerShape(6.dp)).background(fill)
        .then(if (onLong != null) Modifier.combinedClickable(onLongClickLabel = "Change its time", onLongClick = onLong, onClick = onClick) else if (e.kind == "task" && time != hm(e.start)) Modifier else Modifier.clickable(onClick = onClick))) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(if (modern) color else t.bar))
        Column(Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (e.kind == "task") {
                    Box(Modifier.size(9.dp).border(1.2.dp, text, CircleShape))
                    Spacer(Modifier.width(3.dp))
                }
                Text(
                    e.title.ifEmpty { "Untitled" }, color = text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, lineHeight = 13.sp,
                    maxLines = if (height < 40.dp) 1 else 3, overflow = TextOverflow.Ellipsis,
                    textDecoration = if (e.done) TextDecoration.LineThrough else null,
                )
            }
            if (height >= 40.dp) Text(time, color = text.copy(alpha = 0.85f), fontSize = 10.sp)
        }
    }
}

@Composable
private fun EntryChip(e: CalendarEntry, compact: Boolean, onClick: () -> Unit) {
    val t = blockTone(entryColor(e))
    Row(Modifier.fillMaxWidth().alpha(if (e.done) 0.6f else 1f).clip(RoundedCornerShape(4.dp)).background(t.fill).clickable(onClick = onClick)) {
        Box(Modifier.width(3.dp).height(if (compact) 14.dp else 18.dp).background(t.bar))
        Text(
            e.title.ifEmpty { "Untitled" }, color = t.ink, fontSize = if (compact) 10.sp else 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontWeight = FontWeight.Medium, textDecoration = if (e.struck) TextDecoration.LineThrough else null,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
        )
    }
}

// MARK: Month

@Composable
private fun MonthView(app: ZenApp, days: List<CalendarDay>, selected: LocalDate, options: CalendarViewOptions, openDay: (LocalDate) -> Unit) {
    val today = LocalDate.now(zone)
    Column(Modifier.fillMaxSize().padding(horizontal = 4.dp)) {
        Row(Modifier.fillMaxWidth()) {
            for (i in 0 until 7) {
                Text(java.time.DayOfWeek.of(i + 1).getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()),
                    Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        for (week in 0 until 6) {
            Row(Modifier.fillMaxWidth().weight(1f)) {
                for (col in 0 until 7) {
                    val d = days.getOrNull(week * 7 + col) ?: continue
                    val date = Instant.ofEpochMilli(d.dayStart).atZone(zone).toLocalDate()
                    val inMonth = date.month == selected.month
                    val entries = d.allDay + d.timed.map { it.entry }
                    Column(
                        Modifier.weight(1f).fillMaxHeight().border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            .clickable { openDay(date) }.padding(2.dp),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(20.dp).clip(CircleShape).background(if (date == today) MaterialTheme.colorScheme.primary else Color.Transparent),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("${date.dayOfMonth}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = when {
                                    date == today -> MaterialTheme.colorScheme.onPrimary
                                    inMonth -> MaterialTheme.colorScheme.onSurface
                                    else -> MaterialTheme.colorScheme.outline
                                })
                            }
                            if (options.showLunar) {
                                Text(app.core.lunarLabel(d.dayStart), fontSize = 8.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 2.dp))
                            }
                        }
                        // Three fit; with more, two and a "+N" line.
                        val shown = if (entries.size <= 3) entries else entries.take(2)
                        for (e in shown) {
                            val t = tone(entryColor(e))
                            Text(e.title, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Clip, color = t.ink,
                                textDecoration = if (e.struck) TextDecoration.LineThrough else null,
                                modifier = Modifier.fillMaxWidth().alpha(if (e.done) 0.6f else 1f).clip(RoundedCornerShape(3.dp)).background(t.fill).padding(horizontal = 2.dp))
                        }
                        if (entries.size > shown.size) Text("+${entries.size - shown.size}", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

// MARK: List

@Composable
internal fun ListView(app: ZenApp, days: List<CalendarDay>, snackbar: SnackbarHostState, onEvent: (CalendarEntry) -> Unit) {
    val today = LocalDate.now(zone)
    val subs = rememberSubTaps(app, snackbar)
    val withItems = days.filter { it.allDay.isNotEmpty() || it.timed.isNotEmpty() }
    if (withItems.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Nothing planned in these two weeks", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        return
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        for (d in withItems) {
            val date = Instant.ofEpochMilli(d.dayStart).atZone(zone).toLocalDate()
            item(key = "h${d.dayStart}") {
                Text(
                    when (date) { today -> "Today"; today.plusDays(1) -> "Tomorrow"; else -> date.format(DateTimeFormatter.ofPattern("EEEE, d MMM")) },
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp),
                    color = if (date == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }
            items(d.allDay + d.timed.map { it.entry }, key = { "${d.dayStart}:${it.id}" }) { e ->
                if (e.kind == CalendarEntry.SUBSCRIPTION) Box(Modifier.padding(start = 56.dp, top = 3.dp, bottom = 3.dp)) { RenewalEntry(app, e, subs) } else ListRow(e) { openEntry(app, e, onEvent) }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun ListRow(e: CalendarEntry, onClick: () -> Unit) {
    val color = entryColor(e)
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(if (e.allDay) "All day" else hm(e.start), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(56.dp))
        Row(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(color.copy(alpha = 0.16f)).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(4.dp).height(44.dp).background(color))
            Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                if (!e.allDay && e.kind == "event") Text("${hm(e.start)} – ${hm(e.end)}", style = MaterialTheme.typography.labelSmall, color = color)
                Text((if (e.done) "✓ " else "") + e.title.ifEmpty { "Untitled" }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, textDecoration = if (e.done) TextDecoration.LineThrough else null)
            }
        }
    }
}

// MARK: Dialogs

@Composable
private fun EventDialog(e: CalendarEntry, close: () -> Unit) {
    AlertDialog(
        onDismissRequest = close,
        title = { Text(e.title.ifEmpty { "Untitled" }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val date = Instant.ofEpochMilli(e.start).atZone(zone).toLocalDate().format(DateTimeFormatter.ofPattern("EEEE, d MMM yyyy"))
                Text(if (e.allDay) "$date · All day" else "$date · ${hm(e.start)} – ${hm(e.end)}")
                if (e.location.isNotBlank()) Text(e.location, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (e.kind == "event") Text("From your calendar (read-only)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("Close") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ViewOptionsSheet(app: ZenApp, options: CalendarViewOptions, close: () -> Unit, save: (CalendarViewOptions) -> Unit) {
    var o by remember { mutableStateOf(options) }
    var subs by remember { mutableStateOf(app.core.subscriptions.prefs().calendar) }
    fun set(n: CalendarViewOptions) { o = n; save(n) }
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("View options", style = MaterialTheme.typography.titleLarge)
            Text("Task colour", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = o.colorBy == "priority", onClick = { set(o.copy(colorBy = "priority")) }, label = { Text("By priority") })
                FilterChip(selected = o.colorBy == "list", onClick = { set(o.copy(colorBy = "list")) }, label = { Text("By list") })
            }
            Text("Style", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = o.itemStyle != "modern", onClick = { set(o.copy(itemStyle = "classic")) }, label = { Text("Classic") })
                FilterChip(selected = o.itemStyle == "modern", onClick = { set(o.copy(itemStyle = "modern")) }, label = { Text("Modern") })
            }
            Text("Show", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
            OptionSwitch("Completed tasks", o.showCompleted) { set(o.copy(showCompleted = it)) }
            OptionSwitch("Checklist items", o.showChecklist) { set(o.copy(showChecklist = it)) }
            OptionSwitch("All repeat cycles", o.showRepeats) { set(o.copy(showRepeats = it)) }
            OptionSwitch("Habits", o.showHabits) { set(o.copy(showHabits = it)) }
            OptionSwitch("Focus records", o.showFocus) { set(o.copy(showFocus = it)) }
            OptionSwitch("Countdowns", o.showCountdowns) { set(o.copy(showCountdowns = it)) }
            // Kept with the subscriptions, not in the view's own options.
            OptionSwitch("Subscriptions", subs) { on -> subs = on; app.core.subscriptions.run { setPrefs(prefs().copy(calendar = on)) } }
            OptionSwitch("Vietnamese lunar dates", o.showLunar) { set(o.copy(showLunar = it)) }
            Text("Synced with the Mac.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun OptionSwitch(title: String, on: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = change)
    }
}

/** "Not scheduled": today's tasks without a time and overdue ones; picking one asks for a time on the grid. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotScheduledSheet(app: ZenApp, rows: List<com.vuhpquang.zentask.tasks.TaskRow>, close: () -> Unit, place: (com.vuhpquang.zentask.model.Task) -> Unit) {
    val index by app.index.collectAsState()
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = close, containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Caption("Not scheduled · ${rows.size}")
            Text("Pick a task, then tap a time on the calendar.", style = MaterialTheme.typography.bodySmall, color = Zen.secondary,
                modifier = Modifier.padding(bottom = 8.dp))
            CardBox {
                for (row in rows) {
                    val day = index?.let { app.core.taskDayMillis(it, row.task) }
                    CardRow(onClick = { place(row.task) }) {
                        Swatch(ZenColors.hex(index?.projects?.firstOrNull { it.id == row.task.projectId }?.color) ?: MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text(row.task.title.ifEmpty { "Untitled" }, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (row.overdue && day != null) {
                            Text(Instant.ofEpochMilli(day).atZone(zone).toLocalDate().format(DateTimeFormatter.ofPattern("d MMM")),
                                style = MaterialTheme.typography.bodySmall, color = Zen.overdue)
                        } else {
                            Text("today", style = MaterialTheme.typography.bodySmall, color = Zen.secondary)
                        }
                    }
                }
            }
        }
    }
}

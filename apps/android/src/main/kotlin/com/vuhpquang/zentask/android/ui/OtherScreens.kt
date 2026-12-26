@file:OptIn(ExperimentalMaterial3Api::class)

package com.vuhpquang.zentask.android.ui

import com.vuhpquang.zentask.appearance.ThemePalette
import com.vuhpquang.zentask.appearance.ThemePalettes
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.calendar.CalendarEntry
import com.vuhpquang.zentask.focus.PomodoroPlan
import com.vuhpquang.zentask.model.FocusRecord
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.sync.SyncStatus
import com.vuhpquang.zentask.tasks.isDone
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Switch
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SyncProblem
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloat
import kotlinx.coroutines.flow.first
import androidx.compose.material.icons.filled.Search
import java.time.Instant
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.border
import com.vuhpquang.zentask.habits.HabitRow
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val zone: ZoneId get() = ZoneId.systemDefault()
private fun midnight(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
private fun hm(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm"))

// MARK: Habits

@Composable
fun HabitsScreen(app: ZenApp, openSearch: () -> Unit) {
    val revision by app.revision.collectAsState()
    var showArchived by remember { mutableStateOf(false) }
    val all = loaded(revision) { app.core.habitRows() } ?: emptyList()
    val rows = all.filter { it.archived == showArchived }
    var openId by remember { mutableStateOf<String?>(null) }
    all.firstOrNull { it.habit.id == openId }?.let { row -> HabitDetailSheet(app, row) { openId = null } }
    val today = app.core.todayStamp()
    val todayDate = LocalDate.of(today / 10_000, today / 100 % 100, today % 100)
    val days = (6 downTo 0).map { todayDate.minusDays(it.toLong()) }
    var creating by remember { mutableStateOf(false) }
    if (creating) HabitEditorDialog(app, null) { creating = false }
    val due = all.filter { !it.archived && (it.dueToday || it.doneToday) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = { AddFab("New habit") { creating = true } },
    ) { padding ->
        LazyColumn(Modifier.padding(top = padding.calculateTopPadding()).padding(horizontal = 16.dp), contentPadding = PaddingValues(bottom = 96.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(if (showArchived) "Archived habits" else "Habits", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        if (!showArchived && due.isNotEmpty()) {
                            Text("${due.count { it.doneToday }} of ${due.size} done today", style = MaterialTheme.typography.bodyMedium, color = Zen.secondary)
                        }
                    }
                    if (showArchived || all.any { it.archived }) {
                        TextButton(onClick = { showArchived = !showArchived }) { Text(if (showArchived) "Active" else "Archived") }
                    }
                    SyncButton(app)
                    IconButton(onClick = openSearch) { Icon(Icons.Filled.Search, "Search") }
                }
            }
            if (rows.isEmpty()) item { Text(if (showArchived) "No archived habits" else "No habits yet. Tap + to add one; habits from TickTick and the Mac app show up here too.", color = Zen.secondary, modifier = Modifier.padding(vertical = 24.dp)) }
            val groups = if (showArchived) listOf("" to rows) else listOf(
                "Every day" to rows.filter { "FREQ=DAILY" in it.habit.repeatRule.orEmpty() },
                "Each week" to rows.filter { "FREQ=WEEKLY" in it.habit.repeatRule.orEmpty() },
                "Each month" to rows.filter { "FREQ=MONTHLY" in it.habit.repeatRule.orEmpty() },
                "Other" to rows.filter { r -> listOf("FREQ=DAILY", "FREQ=WEEKLY", "FREQ=MONTHLY").none { it in r.habit.repeatRule.orEmpty() } },
            ).filter { it.second.isNotEmpty() }
            for ((title, group) in groups) {
                item(key = "h:$title") {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { Caption(title.ifEmpty { "Habits" }) }
                        for (d in days) {
                            Text(if (d == todayDate) "Today" else d.format(DateTimeFormatter.ofPattern("EEEEE")), style = MaterialTheme.typography.labelSmall,
                                color = if (d == todayDate) MaterialTheme.colorScheme.primary else Zen.secondary, maxLines = 1,
                                modifier = Modifier.width(if (d == todayDate) 36.dp else 26.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                        Spacer(Modifier.width(12.dp))
                    }
                }
                item(key = "g:$title") {
                    CardBox {
                        for (row in group) HabitLine(app, row, days, todayDate) { openId = row.habit.id }
                    }
                }
            }
        }
    }
}

/** A habit: today's ring, name and its line, then the last seven days (done green, missed red ring, today accent). */
@Composable
private fun HabitLine(app: ZenApp, row: HabitRow, days: List<LocalDate>, today: LocalDate, open: () -> Unit) {
    val daily = "FREQ=DAILY" in row.habit.repeatRule.orEmpty()
    val created = Instant.ofEpochMilli(row.habit.createdAt).atZone(zone).toLocalDate()
    Row(Modifier.fillMaxWidth().clickable(onClick = open).padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        HabitRing(row.doneToday, 30.dp, Modifier.clickable { app.core.habitCheckIn(row.habit.id, app.core.todayStamp()) })
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(row.habit.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            val line = if (row.doneToday) "Done today" + (if (row.stats.currentStreak > 1) " · ${row.stats.currentStreak} ${row.stats.unit} in a row" else "")
                else row.schedule + (if (row.habit.type == Habit.TYPE_REAL) " · ${fmt(row.todayValue)}/${fmt(row.habit.goal)} ${row.habit.unit}" else "")
            Text(line, style = MaterialTheme.typography.bodySmall, color = if (row.doneToday) Zen.done else Zen.secondary, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        for (d in days) {
            val stamp = d.year * 10_000 + d.monthValue * 100 + d.dayOfMonth
            val done = stamp in row.doneStamps
            val missed = !done && d != today && daily && !d.isBefore(created)
            Box(Modifier.width(if (d == today) 36.dp else 26.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(18.dp).clip(CircleShape)
                        .then(
                            when {
                                done -> Modifier.background(Zen.done)
                                d == today -> Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                missed -> Modifier.border(1.5.dp, Zen.missedRing, CircleShape)
                                else -> Modifier.border(1.5.dp, Zen.border, CircleShape)
                            },
                        )
                        .clickable { app.core.habitCheckIn(row.habit.id, stamp) },
                )
            }
        }
    }
}

private fun fmt(v: Double) = if (v % 1.0 == 0.0) v.toLong().toString() else "%.1f".format(v)

@Composable
private fun Ring(progress: Float, modifier: Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    val track = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier) {
        val stroke = 3.dp.toPx()
        val inset = stroke / 2
        drawArc(track, 0f, 360f, false, Offset(inset, inset), Size(size.width - stroke, size.height - stroke), style = Stroke(stroke))
        drawArc(color, -90f, 360f * progress.coerceIn(0f, 1f), false, Offset(inset, inset), Size(size.width - stroke, size.height - stroke), style = Stroke(stroke, cap = StrokeCap.Round))
    }
}

// MARK: Countdown

@Composable
fun CountdownScreen(app: ZenApp, back: (() -> Unit)? = null) {
    back?.let { androidx.activity.compose.BackHandler(onBack = it) }
    val revision by app.revision.collectAsState()
    var showArchived by remember { mutableStateOf(false) }
    val allCards = loaded(revision) { app.core.countdownCards() } ?: return
    val cards = allCards.filter { (it.countdown.archivedAt != null) == showArchived }
    var creating by remember { mutableStateOf(false) }
    var acting by remember { mutableStateOf<com.vuhpquang.zentask.model.Countdown?>(null) }
    if (creating) CountdownEditorDialog(app, null) { creating = false }
    acting?.let { c -> CountdownActionsDialog(app, c) { acting = null } }
    Scaffold(
        topBar = {
            TopAppBar(title = { Text(if (showArchived) "Archived countdowns" else "Countdown") }, navigationIcon = {
                back?.let { IconButton(onClick = it) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }
            }, actions = {
                if (showArchived || allCards.any { it.countdown.archivedAt != null }) {
                    TextButton(onClick = { showArchived = !showArchived }) { Text(if (showArchived) "Active" else "Archived") }
                }
            })
        },
        floatingActionButton = { FloatingActionButton(onClick = { creating = true }) { Icon(Icons.Filled.Add, "New countdown") } },
    ) { padding ->
        if (cards.isEmpty()) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { Text(if (showArchived) "No archived countdowns" else "No countdowns yet", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            return@Scaffold
        }
        LazyVerticalGrid(GridCells.Adaptive(160.dp), Modifier.padding(padding).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(cards, key = { it.countdown.id }) { card ->
                val t = tone(ZenColors.hex(card.countdown.color) ?: MaterialTheme.colorScheme.primary)
                val ink = t.ink
                val date = Instant.ofEpochMilli(card.dateMillis).atZone(zone).toLocalDate()
                Column(
                    Modifier.aspectRatio(1.1f).clip(RoundedCornerShape(16.dp)).clickable { acting = card.countdown }
                        .background(Brush.verticalGradient(listOf(t.fill, t.fillStrong))).padding(14.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(card.countdown.name, color = ink, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.Bottom) {
                        if (card.daysLeft != 0) Text("${kotlin.math.abs(card.daysLeft)}", color = ink, fontSize = 40.sp, fontWeight = FontWeight.Bold)
                        Text(
                            when {
                                card.daysLeft == 0 -> "Today"
                                card.daysLeft == 1 -> " day left"
                                card.daysLeft == -1 -> " day ago"
                                card.daysLeft > 0 -> " days left"
                                else -> " days ago"
                            },
                            color = ink, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 8.dp),
                            fontSize = if (card.daysLeft == 0) 32.sp else 14.sp,
                        )
                    }
                    Text(date.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy")) + if (card.years > 0) " · ${card.years}" else "", color = ink, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

// MARK: Focus

/** Pomodoro (25 minutes, then a break) or a stopwatch; finished sessions are saved and synced. */
@Composable
fun FocusScreen(app: ZenApp, back: (() -> Unit)? = null) {
    back?.let { androidx.activity.compose.BackHandler(onBack = it) }
    val revision by app.revision.collectAsState()
    val stats = loaded(revision) { app.core.focusStats() } ?: return
    val stopwatch by app.focusStopwatch.collectAsState()
    val startedAt by app.focusStartedAt.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val running = startedAt > 0
    LaunchedEffect(running) { while (running) { now = System.currentTimeMillis(); delay(1000) } }
    val elapsed = if (running) ((now - startedAt) / 1000).coerceAtLeast(0) else 0
    val length = app.pomoMillis / 1000
    Scaffold(topBar = { TopAppBar(title = { Text("Focus") }, navigationIcon = {
        back?.let { IconButton(onClick = it) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }
    }) }) { padding ->
        LazyColumn(Modifier.padding(padding).padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            item {
                SingleChoiceSegmentedButtonRow(Modifier.padding(vertical = 8.dp)) {
                    SegmentedButton(selected = !stopwatch, onClick = { app.setFocusStopwatch(false) }, shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text("Pomo") }
                    SegmentedButton(selected = stopwatch, onClick = { app.setFocusStopwatch(true) }, shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text("Stopwatch") }
                }
                Box(Modifier.size(260.dp).padding(16.dp), contentAlignment = Alignment.Center) {
                    Ring(if (stopwatch) (if (running) 1f else 0f) else (elapsed.toFloat() / length).coerceAtMost(1f), Modifier.fillMaxSize())
                    val shown = if (stopwatch) elapsed else (length - elapsed).coerceAtLeast(0)
                    Text("%02d:%02d".format(shown / 60, shown % 60), fontSize = 52.sp, fontWeight = FontWeight.Light)
                }
                FocusTaskPicker(app)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (!running) {
                        Button(onClick = { now = System.currentTimeMillis(); app.startFocus() }) { Text("Start") }
                    } else {
                        OutlinedButton(onClick = { app.stopFocus() }) { Text(if (stopwatch) "Stop and save" else "Stop") }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatCard("Today's pomos", "${stats.todayPomos}", Modifier.weight(1f))
                    StatCard("Today's focus", durationText(stats.todayMinutes), Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatCard("Total pomos", "${stats.totalPomos}", Modifier.weight(1f))
                    StatCard("Total focus", durationText(stats.totalMinutes), Modifier.weight(1f))
                }
            }
            for (d in stats.days.take(14)) {
                item(key = d.date.toString()) {
                    val date = java.time.LocalDate.of(d.date.year, d.date.month.ordinal + 1, d.date.day)
                    val today = LocalDate.now(zone)
                    Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 4.dp)) {
                        Text(when (date) { today -> "Today"; today.minusDays(1) -> "Yesterday"; else -> date.format(DateTimeFormatter.ofPattern("EEE, d MMM")) },
                            style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Text(durationText(d.minutes), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(d.records, key = { it.id }) { r -> FocusRecordRow(app, r) }
            }
        }
    }
}

@Composable
private fun StatCard(title: String, value: String, modifier: Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}

// MARK: Settings

/** Prefs `zentask`: the reminder a new habit starts with ("HH:mm"; empty = none). */
const val HABIT_REMINDER_KEY = "habits.defaultReminder"

/**
 * Settings (spec 2026-12-19 §3): one list of plain rows, each showing its current value, grouped as Everyday, Layout and
 * look, App; a row opens its page. Back from a page returns here.
 */
@Composable
fun SettingsScreen(app: ZenApp, close: () -> Unit) {
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    val signedIn by app.signedIn.collectAsState()
    val status by app.syncStatus.collectAsState()
    val mode by app.themeMode.collectAsState()
    val lightId by app.themeLight.collectAsState()
    val darkId by app.themeDark.collectAsState()
    val hidden by app.hiddenTabs.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("zentask", android.content.Context.MODE_PRIVATE) }
    val back = { if (page?.startsWith("timeline:") == true) page = "timeline" else if (page != null) page = null else close() }
    val index by app.index.collectAsState()
    androidx.activity.compose.BackHandler(onBack = back)
    val title = page?.takeIf { it.startsWith("timeline:") }?.removePrefix("timeline:")?.let { id ->
        if (id == ALL_LISTS) "All lists" else index?.projects?.firstOrNull { it.id == id }?.name ?: "Inbox"
    } ?: when (page) {
        "timeline" -> "Timeline"
        "account" -> "Account & sync"; "reminders" -> "Reminders"; "calendar" -> "Calendar"; "habits" -> "Habits"
        "tabs" -> "Bottom tabs"; "look" -> "Look"; "about" -> "About & updates"; else -> "Settings"
    }
    Scaffold(containerColor = MaterialTheme.colorScheme.background, topBar = {
        TopAppBar(
            colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            title = { Text(title, fontWeight = FontWeight.Bold) },
            navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
        )
    }) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val hoursOf = page?.takeIf { it.startsWith("timeline:") }?.removePrefix("timeline:")
            if (hoursOf != null) TimelineHoursPage(app, hoursOf)
            else when (page) {
                "account" -> AccountPage(app)
                "reminders" -> NotificationsSection(app)
                "calendar" -> CalendarSettingsSection()
                "timeline" -> TimelineSettingsPage(app) { page = "timeline:$it" }
                "habits" -> HabitSettingsPage(app)
                "tabs" -> TabsSection(app)
                "look" -> {
                    Caption("Appearance")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        for ((key, label) in listOf("system" to "Follow system", "light" to "Light", "dark" to "Dark")) {
                            FilterChip(selected = mode == key, onClick = { app.setThemeMode(key) }, label = { Text(label) })
                        }
                    }
                    Text("Follow system switches between your light and dark colours with the phone.",
                        style = MaterialTheme.typography.bodySmall, color = Zen.secondary)
                    Caption("Light colours", modifier = Modifier.padding(top = 10.dp))
                    PaletteGrid(ThemePalettes.light, lightId) { app.setThemeLight(it) }
                    Caption("Dark colours", modifier = Modifier.padding(top = 10.dp))
                    PaletteGrid(ThemePalettes.dark, darkId) { app.setThemeDark(it) }
                }
                "about" -> { UpdatesSection(app.updater); UsageDataSection(); AboutSection(app.updater.currentVersion) }
                else -> {
                    CardBox {
                        SettingsRow(Icons.Filled.Refresh, MaterialTheme.colorScheme.primary, if (signedIn) "Signed in" else "Not signed in",
                            if (signedIn) syncText(status) else "Sign in to sync with the Mac") { page = "account" }
                    }
                    Caption("Everyday", modifier = Modifier.padding(top = 10.dp))
                    CardBox {
                        val n = remember(page) { app.core.notificationPrefs() }
                        SettingsRow(Icons.Filled.Notifications, Zen.high, "Reminders",
                            listOfNotNull("Tasks".takeIf { n.tasks }, "habits".takeIf { n.habits }, "countdowns".takeIf { n.countdowns }).joinToString(", ").ifEmpty { "Off" }) { page = "reminders" }
                        SettingsRow(Icons.Filled.CalendarMonth, Zen.medium, "Calendar", "Day and week views, start hour") { page = "calendar" }
                        SettingsRow(Icons.Filled.Schedule, MaterialTheme.colorScheme.primary, "Timeline", "Task length, when to suggest times") { page = "timeline" }
                        val showOnToday = remember(page) { prefs.getBoolean(SHOW_HABITS_KEY, true) }
                        SettingsRow(Icons.Filled.Check, Zen.done, "Habits", if (showOnToday) "On Today" else "Not on Today") { page = "habits" }
                        SettingsRow(Icons.Filled.Place, Zen.low, "Places", "For location reminders") { app.showPlaces.value = true }
                    }
                    Caption("Layout and look", modifier = Modifier.padding(top = 10.dp))
                    CardBox {
                        SettingsRow(Icons.Filled.ViewAgenda, Zen.low, "Bottom tabs",
                            com.vuhpquang.zentask.android.Area.entries.filter { it.name !in hidden || it == com.vuhpquang.zentask.android.Area.Today }.joinToString(" · ") { it.title }) { page = "tabs" }
                        SettingsRow(Icons.Filled.Palette, ZenColors.violet, "Look", when (mode) {
                            "light" -> "Light · ${ThemePalettes.light(lightId).name}"
                            "dark" -> "Dark · ${ThemePalettes.dark(darkId).name}"
                            else -> "Follow system · ${ThemePalettes.light(lightId).name} / ${ThemePalettes.dark(darkId).name}"
                        }) { page = "look" }
                    }
                    Caption("App", modifier = Modifier.padding(top = 10.dp))
                    CardBox {
                        val update by app.updater.state.collectAsState()
                        SettingsRow(Icons.Filled.Info, ZenColors.noPriority, "About & updates",
                            "Version ${app.updater.currentVersion}" + ((update as? com.vuhpquang.zentask.android.AppUpdater.State.Available)?.let { " · ${it.update.version} available" } ?: "")) { page = "about" }
                    }
                }
            }
        }
    }
}

/** A settings row: a tinted icon tile, the name, its current value under it, and a chevron. */
@Composable
private fun SettingsRow(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, title: String, value: String, onClick: () -> Unit) {
    CardRow(onClick = onClick) {
        Box(Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).background(tint.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(value, style = MaterialTheme.typography.bodySmall, color = Zen.secondary, maxLines = 2)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Zen.secondary)
    }
}

@Composable
private fun AccountPage(app: ZenApp) {
    val signedIn by app.signedIn.collectAsState()
    val status by app.syncStatus.collectAsState()
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Text("Your ZenTask server keeps the phone and the Mac in step.", color = Zen.secondary)
    if (signedIn) {
        Text(syncText(status))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { app.syncNow() }) { Icon(Icons.Filled.Refresh, null); Text(" Sync now") }
            OutlinedButton(onClick = { app.signOut() }) { Text("Sign out") }
        }
    } else {
        OutlinedTextField(password, { password = it; error = null }, label = { Text("Server password") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(enabled = password.isNotEmpty() && !busy, onClick = {
            busy = true
            scope.launch { error = app.signIn(password); busy = false; if (error == null) password = "" }
        }) { Text(if (busy) "Signing in…" else "Sign in") }
    }
}

/** Settings → Habits: where habits show and the reminder time a new habit starts with. */
@Composable
private fun HabitSettingsPage(app: ZenApp) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("zentask", android.content.Context.MODE_PRIVATE) }
    var onToday by remember { mutableStateOf(prefs.getBoolean(SHOW_HABITS_KEY, true)) }
    var options by remember { mutableStateOf(app.core.calendarView()) }
    var reminder by remember { mutableStateOf(prefs.getString(HABIT_REMINDER_KEY, "").orEmpty()) }
    var picking by remember { mutableStateOf(false) }
    CardBox {
        CardRow {
            Text("Show habits at the top of Today", Modifier.weight(1f))
            Switch(checked = onToday, onCheckedChange = { onToday = it; prefs.edit().putBoolean(SHOW_HABITS_KEY, it).apply() })
        }
        CardRow {
            Text("Show habits on the calendar", Modifier.weight(1f))
            Switch(checked = options.showHabits, onCheckedChange = { options = options.copy(showHabits = it); app.core.setCalendarView(options) })
        }
        Box {
            CardRow(onClick = { picking = true }) {
                Text("Reminder time for new habits", Modifier.weight(1f))
                Text(reminder.ifEmpty { "None" }, color = Zen.secondary)
            }
            DropdownMenu(expanded = picking, onDismissRequest = { picking = false }) {
                DropdownMenuItem(text = { Text("None") }, onClick = { reminder = ""; prefs.edit().putString(HABIT_REMINDER_KEY, "").apply(); picking = false })
                for (h in 6..23) {
                    val t = "%02d:00".format(h)
                    DropdownMenuItem(text = { Text(t) }, onClick = { reminder = t; prefs.edit().putString(HABIT_REMINDER_KEY, t).apply(); picking = false })
                }
            }
        }
    }
    Text("A new habit starts with this reminder; change it on the habit any time. Archived habits are under Habits → Archived.",
        style = MaterialTheme.typography.bodySmall, color = Zen.secondary, modifier = Modifier.padding(horizontal = 4.dp))
}

/** Settings → Updates: version, check, download and install the newer APK. */
@Composable
private fun UpdatesSection(updater: com.vuhpquang.zentask.android.AppUpdater) {
    val state by updater.state.collectAsState()
    val scope = rememberCoroutineScope()
    Text("Updates", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
    Text("ZenTask ${updater.currentVersion}", color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (updater.managedByDepot) {
        Text("Updates are managed by App Depot", color = MaterialTheme.colorScheme.onSurfaceVariant)
        val ctx = androidx.compose.ui.platform.LocalContext.current
        updater.depotLaunchIntent()?.let { launch ->
            Button(onClick = { ctx.startActivity(launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }) { Text("Open App Depot") }
        }
        return
    }
    when (val s = state) {
        is com.vuhpquang.zentask.android.AppUpdater.State.Available -> {
            Text("Version ${s.update.version} is available", color = MaterialTheme.colorScheme.primary)
            Button(onClick = { scope.launch { updater.install() } }) { Text("Update now") }
        }
        is com.vuhpquang.zentask.android.AppUpdater.State.Downloading -> {
            Text("Downloading… ${s.percent}%", color = MaterialTheme.colorScheme.onSurfaceVariant)
            androidx.compose.material3.LinearProgressIndicator(progress = { s.percent / 100f }, modifier = Modifier.fillMaxWidth())
        }
        com.vuhpquang.zentask.android.AppUpdater.State.Installing ->
            Text("Installing… ZenTask closes when it's done; open it again from the notification.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        com.vuhpquang.zentask.android.AppUpdater.State.NeedsPermission -> {
            Text("Allow ZenTask to install apps in the screen that opened, then come back.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = { scope.launch { updater.install() } }) { Text("Update now") }
        }
        com.vuhpquang.zentask.android.AppUpdater.State.Checking -> Text("Checking…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        else -> {
            when (s) {
                com.vuhpquang.zentask.android.AppUpdater.State.UpToDate -> Text("ZenTask is up to date", color = MaterialTheme.colorScheme.onSurfaceVariant)
                is com.vuhpquang.zentask.android.AppUpdater.State.Failed -> Text(s.message, color = MaterialTheme.colorScheme.error)
                else -> {}
            }
            OutlinedButton(onClick = { scope.launch { updater.check() } }) { Text("Check for updates") }
        }
    }
}

/** Settings → About & updates → Privacy: the Pulse switch (on by default; off deletes what is queued). */
@Composable
private fun UsageDataSection() {
    var on by remember { mutableStateOf(com.vuhpquang.zentask.android.Telemetry.isEnabled) }
    Text("Privacy", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
    CardBox {
        CardRow {
            Text("Share anonymous usage data", Modifier.weight(1f))
            Switch(checked = on, onCheckedChange = { on = it; com.vuhpquang.zentask.android.Telemetry.setEnabled(it) })
        }
    }
    Text("Sends app launches, updates and the features you use to pulse.vuhpquang.com. No names, tasks or content, and no IP address is stored.",
        style = MaterialTheme.typography.bodySmall, color = Zen.secondary, modifier = Modifier.padding(horizontal = 4.dp))
}

fun syncText(status: SyncStatus): String = when (status) {
    is SyncStatus.Idle -> "Waiting to sync"
    is SyncStatus.Syncing -> "Syncing…"
    is SyncStatus.Synced -> "Synced " + hm(status.at)
    is SyncStatus.Failed -> "Sync failed: ${status.message}"
    else -> "Sync"
}

// MARK: Search

/** One search result that isn't a task: a tab, a tool, a list, a smart list or a tag. */
private class Place(val key: String, val title: String, val detail: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val tint: Color?, val go: () -> Unit)

/** One field over tabs, lists, smart lists, tags and tasks (title and notes); accents and "đ" are ignored. */
@Composable
fun SearchScreen(app: ZenApp, open: (String) -> Unit, openSettings: () -> Unit, close: () -> Unit) {
    val index by app.index.collectAsState()
    val hidden by app.hiddenTabs.collectAsState()
    var query by remember { mutableStateOf("") }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    androidx.activity.compose.BackHandler(onBack = close)
    val fold = { s: String -> java.text.Normalizer.normalize(s.replace("đ", "d").replace("Đ", "d"), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase() }
    val q = fold(query.trim())
    val hits = remember(index, q) {
        if (q.isEmpty()) emptyList() else index?.allTasks.orEmpty().filter { it.trashedAt == null && (fold(it.title).contains(q) || fold(it.content).contains(q)) }.take(80)
    }
    val places = remember(index, q, hidden) {
        if (q.isEmpty()) return@remember emptyList<Place>()
        fun list(pick: ListPick) = { app.openList.value = pick.key }
        buildList {
            for (a in com.vuhpquang.zentask.android.Area.entries) if ((a.name !in hidden || a == com.vuhpquang.zentask.android.Area.Today) && fold(a.title).startsWith(q)) {
                add(Place("a:${a.name}", a.title, "Go to", a.icon, null) { app.openArea.value = a.name; close() })
            }
            for (t in com.vuhpquang.zentask.android.Tool.entries) if (t.name !in hidden && fold(t.title).startsWith(q)) {
                add(Place("o:${t.name}", t.title, "Go to", t.icon, null,
                    if (t == com.vuhpquang.zentask.android.Tool.Matrix) list(ListPick.Matrix) else ({ app.openArea.value = "tool:${t.name}" })))
            }
            if ("settings".startsWith(q)) add(Place("a:settings", "Settings", "Go to", Icons.Outlined.Settings, null, openSettings))
            for (p in liveLists(index)) if (fold(p.name).contains(q)) add(Place("p:${p.id}", p.name, "List", Icons.AutoMirrored.Filled.List, ZenColors.hex(p.color), list(ListPick.InProject(p.id))))
            for (f in index?.filters.orEmpty()) if (!f.deleted && fold(f.name).contains(q)) add(Place("f:${f.id}", f.name, "Smart list", Icons.Filled.FilterList, null, list(ListPick.Custom(f.id))))
            for (t in index?.tags.orEmpty()) if (!t.deleted && (fold(t.name).contains(q) || fold(t.label).contains(q))) {
                add(Place("t:${t.name}", "#" + t.label.ifBlank { t.name }, "Tag", Icons.Filled.Tag, ZenColors.hex(t.color), list(ListPick.WithTag(t.name))))
            }
        }
    }
    Scaffold(topBar = {
        TopAppBar(
            title = {
                TextField(query, { query = it }, placeholder = { Text("Search tasks, lists, tags and tabs") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus))
            },
            navigationIcon = { IconButton(onClick = close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
        )
    }) { padding ->
        LazyColumn(Modifier.padding(padding)) {
            items(places, key = { it.key }) { p ->
                Row(Modifier.fillMaxWidth().clickable(onClick = p.go).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(p.icon, null, tint = p.tint ?: MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(14.dp))
                    Text(p.title, Modifier.weight(1f), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(p.detail, style = MaterialTheme.typography.labelMedium, color = Zen.secondary)
                }
            }
            items(hits, key = { it.id }) { t ->
                Column(Modifier.fillMaxWidth().clickable { open(t.id) }.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(t.title, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(listName(index, t.projectId) + if (t.isDone) " · completed" else "", style = MaterialTheme.typography.labelMedium, color = Zen.secondary)
                }
            }
            if (q.isNotEmpty() && places.isEmpty() && hits.isEmpty()) item { Text("Nothing found", Modifier.padding(16.dp), color = Zen.secondary) }
        }
    }
}

/** Sync now, in every tab's header: turns while syncing, red when the last sync failed, then says how it went. */
@Composable
fun SyncButton(app: ZenApp) {
    val status by app.syncStatus.collectAsState()
    val signedIn by app.signedIn.collectAsState()
    val syncing = status is SyncStatus.Syncing
    val warning = status is SyncStatus.Failed || !signedIn
    val sync = rememberSync(app)
    val turn = if (!syncing) 0f else {
        val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "sync")
        t.animateFloat(0f, -360f, androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(1_000, easing = androidx.compose.animation.core.LinearEasing)), label = "turn").value
    }
    IconButton(onClick = sync) {
        Icon(if (warning) Icons.Filled.SyncProblem else Icons.Filled.Sync, if (warning) "Sync now, needs attention" else "Sync now",
            tint = if (warning) Zen.high else androidx.compose.material3.LocalContentColor.current, modifier = Modifier.graphicsLayer { rotationZ = turn })
    }
}

/** Syncs and shows the result in a toast. */
@Composable
fun rememberSync(app: ZenApp): () -> Unit {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    fun say(text: String) = android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
    return {
        if (!app.signedIn.value) say("Sign in to sync: Settings → Account & sync")
        else scope.launch {
            app.syncNow()
            // The old result stays until the sync starts, and a repeated failure looks the same: wait for the start, then the end.
            kotlinx.coroutines.withTimeoutOrNull(2_000) { app.syncStatus.first { it is SyncStatus.Syncing } }
            val result = kotlinx.coroutines.withTimeoutOrNull(20_000) {
                app.syncStatus.first { it is SyncStatus.Synced || it is SyncStatus.Failed }
            }
            say(when (result) {
                is SyncStatus.Synced -> "Synced"
                is SyncStatus.Failed -> if (result.kind == com.vuhpquang.zentask.sync.SyncErrorKind.NETWORK) "Offline. Changes are saved and will sync later" else syncText(result)
                else -> syncText(app.syncStatus.value)
            })
        }
    }
}

/**
 * Reads data off the main thread whenever [keys] change (a data revision, a week…), keeping the previous
 * value on screen while the next one loads. Null only before the first load.
 */
@Composable
internal fun <T> loaded(vararg keys: Any?, load: () -> T): T? =
    androidx.compose.runtime.produceState<T?>(null, *keys) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { load() }
    }.value

// MARK: New habit / countdown

/** A habit: yes/no or an amount a day (goal + unit), every day or on weekdays. Details are edited on the Mac. */

/** 45m, 1h, 2h 5m. */
fun durationText(minutes: Int): String = when {
    minutes < 60 -> "${minutes}m"
    minutes % 60 == 0 -> "${minutes / 60}h"
    else -> "${minutes / 60}h ${minutes % 60}m"
}

/** Settings → Look: the palettes for one appearance, two to a row; each tile is a tiny window in its colours. */
@Composable
private fun PaletteGrid(palettes: List<ThemePalette>, selected: String, pick: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (pair in palettes.chunked(2)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (p in pair) PaletteTile(p, p.id == selected, Modifier.weight(1f)) { pick(p.id) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PaletteTile(p: ThemePalette, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    fun hex(s: String) = ZenColors.hex(s) ?: Color.Gray
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else Zen.border, shape)
            .clickable(onClickLabel = "Use ${p.name}", onClick = onClick)
            .semantics { this.selected = selected }
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(8.dp)).border(1.dp, Zen.border, RoundedCornerShape(8.dp))) {
            Box(Modifier.width(14.dp).fillMaxHeight().background(hex(p.sidebar)))
            Box(Modifier.weight(1f).fillMaxHeight().background(hex(p.window)).padding(8.dp)) {
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(5.dp)).background(hex(p.card)).padding(start = 8.dp), contentAlignment = Alignment.CenterStart) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(hex(p.accent)))
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(p.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            if (selected) Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        }
    }
}

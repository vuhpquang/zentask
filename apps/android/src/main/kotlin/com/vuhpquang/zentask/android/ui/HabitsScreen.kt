@file:OptIn(ExperimentalFoundationApi::class)

package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.LaptopMac
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material.icons.outlined.ViewWeek
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.outlined.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.habits.DayColumn
import com.vuhpquang.zentask.habits.DayItem
import com.vuhpquang.zentask.habits.DayState
import com.vuhpquang.zentask.habits.HabitDayBoard
import com.vuhpquang.zentask.habits.HabitRow
import com.vuhpquang.zentask.habits.HabitStacks
import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.habits.isAvoid
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.notify.ReminderRule
import com.vuhpquang.zentask.notify.RuleText
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The Habits tab's views; names are kept in `habits.view`. */
enum class HabitsView(val key: String, val title: String, val icon: ImageVector) {
    List("list", "List", Icons.Outlined.ViewAgenda),
    Day("day", "Day", Icons.Outlined.ViewWeek),
    Gallery("gallery", "Gallery", Icons.Outlined.GridView);

    companion object { fun of(key: String) = entries.firstOrNull { it.key == key } ?: List }
}

/** Everything the Habits tab draws, read together off the main thread. */
class HabitsState(
    val rows: List<HabitRow>,
    val archived: Int,
    val day: HabitDayBoard,
    val coins: Int,
    /** Habit id → what its Day card says. */
    val dayLines: Map<String, HabitLine>,
    /** Every habit there is, archived ones too. */
    val ids: Set<String>,
) {
    val due: Int = day.columns.sumOf { it.total }
    val done: Int = day.columns.sumOf { it.done }
}

internal val HM = DateTimeFormatter.ofPattern("HH:mm")

fun habitsState(app: ZenApp): HabitsState {
    val all = app.core.habits.rows()
    val live = all.filter { !it.archived }
    val day = app.core.habits.day(live)
    val names = app.core.habits.ruleNames()
    val lines = day.columns.flatMap { it.items }.filter { it.row != null }.associate { item ->
        val h = item.row!!.habit
        val reminds = ReminderRule.of(h).takeIf { it.cards.isNotEmpty() }?.let { RuleText.short(it, names) }
        item.id to HabitWords.dayLine(item, item.row!!.doneAt?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalTime().format(HM) }, h.after?.let { id -> names[id] }, reminds)
    }
    return HabitsState(live, all.size - live.size, day, app.core.habits.coins(), lines, all.mapTo(HashSet()) { it.habit.id })
}

/** The time, updated on the minute. */
@Composable
fun clock(): LocalTime = produceState(LocalTime.now()) {
    while (true) { delay(60_000L - System.currentTimeMillis() % 60_000L); value = LocalTime.now() }
}.value

/** What the habit rows and cards can ask for. */
class HabitTaps(val open: (HabitRow) -> Unit, val check: (HabitRow) -> Unit, val add: (HabitRow) -> Unit, val wait: (HabitRow) -> Unit, val arrange: () -> Unit)

@Composable
fun HabitsScreen(app: ZenApp, openSearch: () -> Unit, openRewards: (() -> Unit)?, closeBeside: () -> Unit = {}, openPage: (String) -> Unit) {
    val revision by app.revision.collectAsState()
    val time = clock()
    // The parts of the day move on without a change in the data.
    val s = loaded(revision, HabitStacks.partAt(time.hour * 60 + time.minute), LocalDate.now()) { habitsState(app) }
    var view by remember { mutableStateOf(HabitsView.of(app.view.habitsView)) }
    var typing by remember { mutableStateOf<HabitRow?>(null) }
    typing?.let { r -> HabitAmountDialog(app, r) { typing = null } }
    val room = LocalRoom.current
    val taps = HabitTaps(
        // With columns the habit shows on the right, instead of whatever was open there.
        open = { if (room.panes) { app.view.habitPick = it.habit.id; app.habitPicked.value = it.habit.id; closeBeside() } else openPage(HabitPage.one(it.habit.id)) },
        check = { if (HabitWords.asksAmount(it.habit)) typing = it else app.checkIn(it.habit.id) },
        add = { app.checkIn(it.habit.id) },
        wait = { openPage(HabitPage.wait(it.habit.id)) },
        arrange = { openPage(HabitPage.ARRANGE) },
    )
    if (room.rail) {
        HabitsWide(app, s, time, view, { view = it; app.view.habitsView = it.key }, taps, openRewards, openPage)
        return
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = { AddButton("New habit") { openPage(HabitPage.NEW) } },
    ) { padding ->
        Column(Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Habits", style = HabitText.title)
                    if (s != null && s.due > 0) Text("${s.done} of ${s.due} done today", style = MaterialTheme.typography.bodyMedium, color = Zen.secondary)
                }
                CoinPill(s?.coins ?: 0, Modifier.padding(horizontal = 4.dp), openRewards)
                IconButton(onClick = { openPage(HabitPage.REVIEW) }) { Icon(Icons.Outlined.BarChart, "Review", tint = Zen.secondary) }
                IconButton(onClick = openSearch) { Icon(Icons.Outlined.Search, "Search", tint = Zen.secondary) }
            }
            Segments(HabitsView.entries.map { Triple(it, it.title, it.icon) }, view, Modifier.padding(horizontal = 16.dp).padding(bottom = 10.dp)) { view = it; app.view.habitsView = it.key }
            when {
                s == null -> {}
                s.rows.isEmpty() -> Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Text("No habits yet", style = HabitText.body, color = Zen.secondary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp))
                    ArchivedRow(s.archived) { openPage(HabitPage.ARCHIVED) }
                }
                view == HabitsView.List -> HabitList(s, taps) { openPage(HabitPage.ARCHIVED) }
                view == HabitsView.Day -> HabitDay(s, time, taps)
                else -> HabitGallery(s, taps)
            }
        }
    }
}

/** Today's amount for a goal or something tracked. */
@Composable
fun HabitAmountDialog(app: ZenApp, row: HabitRow, stamp: Int = app.core.todayStamp(), close: () -> Unit) {
    val logged = row.values[stamp]
    AmountDialog(row.habit.name, row.habit.unit, logged ?: row.habit.goal.takeIf { row.habit.kind != Habit.KIND_TRACK && row.habit.kind != Habit.KIND_GOAL }, close,
        clear = if (logged != null) ({ app.core.habitClear(row.habit.id, stamp) }) else null) { app.setAmount(row, stamp, it) }
}

// MARK: List

internal val GROUPS = listOf(
    Triple(Habit.KIND_BUILD, "Build", Icons.Outlined.CheckCircle), Triple(Habit.KIND_CHORE, "Chores", Icons.Outlined.CleaningServices),
    Triple(Habit.KIND_QUIT, "Quit", Icons.Outlined.Shield), Triple(Habit.KIND_LIMIT, "Limit", Icons.Outlined.Speed),
    Triple(Habit.KIND_GOAL, "Goals", Icons.Outlined.TrackChanges), Triple(Habit.KIND_TRACK, "Track", Icons.Outlined.MonitorHeart),
)

/** The habits of one kind; a kind from a newer version is shown like something to build. */
internal fun HabitsState.of(kind: String): List<HabitRow> = rows.filter { it.habit.kind == kind || kind == Habit.KIND_BUILD && GROUPS.none { g -> g.first == it.habit.kind } }

@Composable
private fun HabitList(s: HabitsState, taps: HabitTaps, openArchived: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((kind, title, icon) in GROUPS) {
            val rows = s.of(kind)
            if (rows.isEmpty()) continue
            item(key = kind) {
                Column {
                    IconCaption(title, icon)
                    HabitCard { for (r in rows) HabitListRow(r, taps) }
                }
            }
        }
        item(key = "archived") { ArchivedRow(s.archived, openArchived) }
    }
}

@Composable
internal fun ArchivedRow(count: Int, open: () -> Unit) {
    if (count > 0) Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = open).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Archived", style = HabitText.label, color = Zen.secondary, modifier = Modifier.weight(1f))
        Text("$count", style = HabitText.label, color = Zen.secondary)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Zen.secondary)
    }
}

/** A card with its rows edge to edge. */
@Composable
fun HabitCard(modifier: Modifier = Modifier, /** Shown beside it right now. */ picked: Boolean = false, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceContainer).border(if (picked) 2.dp else 1.dp, if (picked) MaterialTheme.colorScheme.primary else Zen.border, shape), content = content)
}

@Composable
private fun HabitListRow(row: HabitRow, taps: HabitTaps) {
    val h = row.habit
    Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).clickable { taps.open(row) }.padding(start = 6.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        when {
            h.isAvoid -> Text(HabitWords.number(row), Modifier.width(48.dp), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), textAlign = TextAlign.Center, maxLines = 1,
                color = if (HabitWords.strip(row).tone == HabitLine.Mood.Slip) Zen.slipInk else Zen.good)
            HabitWords.hasScript(h) -> Box(Modifier.width(48.dp), contentAlignment = Alignment.Center) { if (row.doneToday) CheckMark(CheckLook.Done, 1f) else MacMark() }
            else -> HabitCheck(row) { taps.check(row) }
        }
        HabitIcon(row, 40.dp, Modifier.padding(start = 2.dp, end = 12.dp))
        HabitNames(row, HabitWords.line(row), Modifier.weight(1f))
        when (h.kind) {
            Habit.KIND_QUIT, Habit.KIND_LIMIT -> HabitAction(row, taps)
            Habit.KIND_CHORE -> DueText(row)
            Habit.KIND_GOAL, Habit.KIND_TRACK -> {}
            else -> DayDots(row, Modifier.padding(start = 8.dp))
        }
    }
}

/** "Runs on the Mac": a phone never runs a script. */
@Composable
fun MacMark(size: androidx.compose.ui.unit.Dp = 22.dp) = Icon(Icons.Outlined.LaptopMac, "Runs on the Mac", Modifier.size(size), tint = Zen.secondary)

@Composable
fun HabitNames(row: HabitRow, line: HabitLine, modifier: Modifier = Modifier, small: Boolean = false) {
    Column(modifier) {
        Text(row.habit.name, style = if (small) HabitText.label else HabitText.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(line.text, style = HabitText.line, color = mood(line.tone), fontWeight = if (line.tone == HabitLine.Mood.Slip) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (HabitWords.look(row) == CheckLook.Missed && !row.habit.treat) BonusChip(HabitWords.coins(row))
        }
    }
}

@Composable
internal fun DueText(row: HabitRow, modifier: Modifier = Modifier) {
    val due = row.due ?: return
    val now = due.daysLeft <= 0 && !row.doneToday
    Text(HabitWords.due(due.stamp, due.daysLeft), style = HabitText.label, color = if (now) MaterialTheme.colorScheme.onPrimaryContainer else Zen.secondary, modifier = modifier.padding(start = 8.dp, end = 4.dp))
}

/** Quit: wait it out. Limit: log a step. */
@Composable
private fun HabitAction(row: HabitRow, taps: HabitTaps) {
    val h = row.habit
    if (h.kind == Habit.KIND_QUIT) HabitWords.wait(h).let { m -> RowPill("$m min", Icons.Outlined.Timer, accent = true, says = "Wait $m min") { taps.wait(row) } }
    else RowPill(HabitWords.add(h), says = "Add ${HabitWords.amount(h.step, h.unit)}") { taps.add(row) }
}

// MARK: Day

internal class PartLook(val title: String, val hours: String, val icon: ImageVector, val tone: String)

internal fun partLook(part: String) = when (part) {
    HabitStacks.MORNING -> PartLook("Morning", "until 12:00", Icons.Outlined.WbTwilight, "amber")
    HabitStacks.AFTERNOON -> PartLook("Afternoon", "12:00 to 18:00", Icons.Outlined.WbSunny, "blue")
    else -> PartLook("Evening", "from 18:00", Icons.Outlined.Bedtime, "violet")
}

/** The icon and name of a part of the day; shared with Arrange. */
@Composable
fun PartHeader(part: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.(ToneColors) -> Unit) {
    val look = partLook(part)
    val t = artTone(look.tone)
    Row(modifier.fillMaxWidth().height(46.dp).padding(start = 10.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(t.main), contentAlignment = Alignment.Center) {
            Icon(look.icon, null, Modifier.size(20.dp), tint = if (Zen.dark) t.tile else Color.White)
        }
        Spacer(Modifier.width(11.dp))
        Text(look.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = t.ink)
        trailing(t)
    }
}

@Composable
fun partTone(part: String): ToneColors = artTone(partLook(part).tone)

@Composable
internal fun HabitDay(s: HabitsState, time: LocalTime, taps: HabitTaps) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 3.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (s.day.strip.isNotEmpty()) item(key = "strip") {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(s.day.strip, key = { it.habit.id }) { r ->
                    // One alone has the width to itself; more of them show that the row goes on.
                    val shape = RoundedCornerShape(16.dp)
                    Row(
                        (if (s.day.strip.size == 1) Modifier.fillParentMaxWidth() else Modifier.width(280.dp)).height(56.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceContainer)
                            .border(1.dp, Zen.border, shape).clickable { taps.open(r) }.padding(start = 10.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        HabitIcon(r, 38.dp)
                        Spacer(Modifier.width(11.dp))
                        HabitNames(r, HabitWords.strip(r), Modifier.weight(1f))
                        HabitAction(r, taps)
                    }
                }
            }
        }
        items(s.day.columns, key = { it.part }) { c -> PartPanel(c, c.part == HabitStacks.partAt(time.hour * 60 + time.minute), time, s.dayLines, taps) }
        if (s.day.week.isNotEmpty()) item(key = "week") {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                IconCaption("This week", Icons.Outlined.CalendarToday)
                for (r in s.day.week) WeekCard(r, taps)
            }
        }
    }
}

@Composable
private fun PartPanel(c: DayColumn, now: Boolean, time: LocalTime, lines: Map<String, HabitLine>, taps: HabitTaps) {
    val t = partTone(c.part)
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(shape).background(t.tile)
            .border(if (now) 2.5.dp else 1.dp, if (now) MaterialTheme.colorScheme.primary else Zen.border, shape),
    ) {
        PartHeader(c.part) { tone ->
            Spacer(Modifier.width(10.dp))
            Text(if (now) "now ${time.format(HM)}" else partLook(c.part).hours, style = HabitText.line, color = tone.ink, modifier = Modifier.weight(1f))
            if (c.total > 0) Text("${c.done}/${c.total}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = tone.ink)
        }
        if (c.items.isNotEmpty()) Column(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp)) {
            c.items.forEachIndexed { i, item ->
                if (i > 0 && !item.linked) Spacer(Modifier.height(6.dp))
                if (item.linked) Box(Modifier.padding(start = 28.dp).size(3.dp, 10.dp).background(t.ink.copy(alpha = 0.35f)))
                val row = item.row
                if (row == null) MomentLine(item, t) else DayCard(row, lines[item.id] ?: HabitWords.line(row), taps)
            }
        }
    }
}

/** What a stack starts with; nothing to check in. */
@Composable
fun MomentLine(item: DayItem, t: ToneColors) {
    val m = item.moment ?: return
    Row(Modifier.height(28.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        HabitIcon(m.iconId, m.tone, 28.dp, round = true)
        Spacer(Modifier.width(9.dp))
        Text(m.name, style = MaterialTheme.typography.labelLarge, color = t.ink)
    }
}

@Composable
private fun DayCard(row: HabitRow, line: HabitLine, taps: HabitTaps) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 54.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceContainer).border(1.dp, Zen.border, shape)
            .combinedClickable(onLongClickLabel = "Arrange", onLongClick = taps.arrange) { taps.open(row) }.padding(start = 10.dp, end = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HabitIcon(row, 38.dp)
        Spacer(Modifier.width(11.dp))
        HabitNames(row, line, Modifier.weight(1f))
        if (HabitWords.hasScript(row.habit)) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { if (row.doneToday) CheckMark(CheckLook.Done, 1f) else MacMark() }
        else HabitCheck(row) { taps.check(row) }
    }
}

@Composable
internal fun WeekCard(r: HabitRow, taps: HabitTaps, modifier: Modifier = Modifier) {
    HabitCard(modifier) {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable { taps.open(r) }.padding(start = 10.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            HabitIcon(r, 38.dp)
            Spacer(Modifier.width(11.dp))
            HabitNames(r, HabitWords.line(r), Modifier.weight(1f))
            if (HabitWords.hasScript(r.habit)) MacMark(20.dp)
            if (r.due != null) DueText(r, Modifier.padding(end = 6.dp)) else HabitCheck(r) { taps.check(r) }
        }
    }
}

// MARK: Gallery

private const val HEAT_WEEKS = 16

@Composable
internal fun HabitGallery(s: HabitsState, taps: HabitTaps, card: androidx.compose.ui.unit.Dp = 160.dp, picked: String? = null) {
    // 16 weeks of days per habit: worked out once per change, off the main thread.
    val heat = loaded(s) { s.rows.associate { it.habit.id to heatDays(it) } }.orEmpty()
    LazyVerticalGrid(GridCells.Adaptive(card), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(s.rows, key = { it.habit.id }) { r -> GalleryCard(r, heat[r.habit.id].orEmpty(), taps, r.habit.id == picked) }
    }
}

/** Monday of 15 weeks ago to Sunday of this one, a [DayState] each; days to come are [DayState.NONE]. */
fun heatDays(row: HabitRow): List<Int> {
    val today = LocalDate.of(row.todayStamp / 10_000, row.todayStamp / 100 % 100, row.todayStamp % 100)
    val first = today.minusDays((today.dayOfWeek.value - 1).toLong()).minusWeeks((HEAT_WEEKS - 1).toLong())
    return (0 until HEAT_WEEKS * 7).map { i ->
        val d = first.plusDays(i.toLong())
        if (d > today) DayState.NONE else row.day(d.year * 10_000 + d.monthValue * 100 + d.dayOfMonth).let { if (it == DayState.NONE) DayState.OFF else it }
    }
}

@Composable
private fun GalleryCard(row: HabitRow, heat: List<Int>, taps: HabitTaps, picked: Boolean) {
    val h = row.habit
    HabitCard(picked = picked) {
        Column(Modifier.clickable { taps.open(row) }.padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 14.dp)) {
            Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                LevelRing(row, 52.dp)
                Spacer(Modifier.weight(1f))
                when {
                    h.kind == Habit.KIND_QUIT -> IconButton(onClick = { taps.wait(row) }) { Icon(Icons.Outlined.Timer, "Wait ${HabitWords.wait(h)} min", tint = MaterialTheme.colorScheme.onPrimaryContainer) }
                    h.kind == Habit.KIND_LIMIT -> RowPill(HabitWords.add(h), says = "Add ${HabitWords.amount(h.step, h.unit)}", modifier = Modifier.padding(end = 8.dp)) { taps.add(row) }
                    HabitWords.hasScript(h) -> if (row.doneToday) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { CheckMark(CheckLook.Done, 1f) } else { MacMark(19.dp); DueText(row, Modifier.padding(end = 8.dp)) }
                    else -> HabitCheck(row) { taps.check(row) }
                }
            }
            val (number, unit) = HabitWords.gallery(row)
            Text(h.name, style = HabitText.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp, end = 10.dp))
            Row(Modifier.padding(end = 10.dp)) {
                Text(number, style = HabitText.number(MaterialTheme.typography.headlineMedium), modifier = Modifier.alignByBaseline(), maxLines = 1)
                Text(unit, style = HabitText.line, color = Zen.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp).alignByBaseline())
            }
            HeatMap(heat, Modifier.padding(top = 8.dp, end = 10.dp))
        }
    }
}

@Composable
private fun HeatMap(days: List<Int>, modifier: Modifier = Modifier) {
    val done = Zen.done; val part = Zen.heatHigh; val clean = Zen.heatMid; val slip = Zen.slip; val off = Zen.track
    Canvas(modifier.fillMaxWidth().height(68.dp).semantics { contentDescription = "Last $HEAT_WEEKS weeks" }) {
        val gap = 2.dp.toPx()
        val w = (size.width - gap * (HEAT_WEEKS - 1)) / HEAT_WEEKS
        val hgt = (size.height - gap * 6) / 7
        days.forEachIndexed { i, state ->
            val color = when (state) {
                DayState.NONE -> return@forEachIndexed
                DayState.DONE -> done; DayState.PARTIAL -> part; DayState.CLEAN -> clean; DayState.SLIPPED -> slip
                else -> off
            }
            drawRoundRect(color, Offset((i / 7) * (w + gap), (i % 7) * (hgt + gap)), Size(w, hgt), CornerRadius(gap, gap))
        }
    }
}

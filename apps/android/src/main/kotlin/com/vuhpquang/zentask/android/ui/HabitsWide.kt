package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.Area
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.habits.DayColumn
import com.vuhpquang.zentask.habits.HabitRow
import com.vuhpquang.zentask.habits.HabitStacks
import com.vuhpquang.zentask.habits.isAvoid
import com.vuhpquang.zentask.model.Habit
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Below this the parts of the day are under each other, as on a phone. */
private val COLUMNS = 560.dp

/**
 * Habits in a wide window (approved canvas XBWk2WuujkLzvBKWHhGkGZ), like the Mac: the list, the day in three columns or the
 * gallery, and with room for it the picked habit's details, always there, on the right.
 */
@Composable
internal fun HabitsWide(app: ZenApp, s: HabitsState?, time: LocalTime, view: HabitsView, setView: (HabitsView) -> Unit, taps: HabitTaps, openRewards: (() -> Unit)?, openPage: (String) -> Unit) {
    val room = LocalRoom.current
    val asked by app.habitPicked.collectAsState()
    AddButton("New habit") { openPage(HabitPage.NEW) }
    val picked = if (room.panes && s != null) asked.takeIf { it in s.ids } ?: GROUPS.firstNotNullOfOrNull { g -> s.of(g.first).firstOrNull() }?.habit?.id else null
    Row(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxHeight().statusBarsPadding()) {
            val width = maxWidth
            Column {
                Header(s?.coins ?: 0, width, view, setView, openRewards) { openPage(HabitPage.REVIEW) }
                when {
                    s == null -> {}
                    s.rows.isEmpty() -> Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                        Text("No habits yet", style = HabitText.body, color = Zen.secondary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp))
                        ArchivedRow(s.archived) { openPage(HabitPage.ARCHIVED) }
                    }
                    view == HabitsView.List -> WideList(s, taps, picked, if (width >= 640.dp) 38.dp else if (width >= COLUMNS) 32.dp else 24.dp) { openPage(HabitPage.ARCHIVED) }
                    view == HabitsView.Gallery -> HabitGallery(s, taps, 190.dp, picked)
                    width >= COLUMNS -> WideDay(app, s, time, taps, picked) { openPage(HabitPage.newIn(it)) }
                    else -> HabitDay(s, time, taps)
                }
            }
        }
        if (room.panes) {
            VerticalDivider(color = Zen.border)
            MaterialTheme(colorScheme = sheetColors(), typography = MaterialTheme.typography) {
                CompositionLocalProvider(LocalPagePlace provides PagePlace.Pane) {
                    Box(Modifier.width(room.pane(Area.Habits)).fillMaxHeight().background(MaterialTheme.colorScheme.background)) {
                        if (picked != null) HabitDetailScreen(app, picked, openPage, { app.view.habitPick = ""; app.habitPicked.value = "" }, column = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(coins: Int, width: Dp, view: HabitsView, setView: (HabitsView) -> Unit, openRewards: (() -> Unit)?, review: () -> Unit) {
    val slim = width < COLUMNS
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Habits", style = HabitText.title, maxLines = 1)
            if (!slim) Text(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM")), style = MaterialTheme.typography.bodyMedium, color = Zen.secondary, maxLines = 1)
        }
        CoinPill(coins, Modifier.padding(horizontal = 10.dp), openRewards)
        Segments(HabitsView.entries.map { Triple(it, it.title, it.icon.takeIf { width >= 680.dp }) }, view, Modifier.width(if (width >= 680.dp) 296.dp else 204.dp), setView)
        Hint("Review") { IconButton(onClick = review, Modifier.padding(start = 4.dp)) { Icon(Icons.Outlined.BarChart, "Review", tint = Zen.secondary) } }
    }
}

// MARK: List

@Composable
private fun WideList(s: HabitsState, taps: HabitTaps, picked: String?, day: Dp, openArchived: () -> Unit) {
    val today = LocalDate.now()
    val dotted = GROUPS.firstOrNull { (kind) -> kind != Habit.KIND_CHORE && kind != Habit.KIND_GOAL && s.of(kind).isNotEmpty() }?.first
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((kind, title, icon) in GROUPS) {
            val rows = s.of(kind)
            if (rows.isEmpty()) continue
            item(key = kind) {
                Column {
                    IconCaption(title, icon) {
                        // The names of the days once, over the first dots.
                        if (kind == dotted) Row(Modifier.padding(end = 8.dp)) {
                            for (i in 6 downTo 0) Text(
                                if (i > 0 || day < 38.dp) today.minusDays(i.toLong()).format(DateTimeFormatter.ofPattern(if (day < 30.dp) "EEEEE" else "EEE")) else "Today", Modifier.width(day), textAlign = TextAlign.Center, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible,
                                style = MaterialTheme.typography.labelMedium, fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Medium, color = if (i == 0) MaterialTheme.colorScheme.onPrimaryContainer else Zen.secondary,
                            )
                        }
                    }
                    HabitCard { for (r in rows) WideHabitRow(r, taps, r.habit.id == picked, day) }
                }
            }
        }
        item(key = "archived") { ArchivedRow(s.archived, openArchived) }
    }
}

@Composable
private fun WideHabitRow(row: HabitRow, taps: HabitTaps, picked: Boolean, day: Dp) {
    val h = row.habit
    Row(
        Modifier.fillMaxWidth().then(if (picked) Modifier.background(Zen.selected) else Modifier).clickable { taps.open(row) }.heightIn(min = 56.dp).padding(start = 8.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            h.isAvoid -> Text(HabitWords.number(row), Modifier.width(48.dp), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), textAlign = TextAlign.Center, maxLines = 1,
                color = if (HabitWords.strip(row).tone == HabitLine.Mood.Slip) Zen.slipInk else Zen.good)
            HabitWords.hasScript(h) -> Box(Modifier.width(48.dp), contentAlignment = Alignment.Center) { if (row.doneToday) CheckMark(CheckLook.Done, 1f) else MacMark() }
            else -> HabitCheck(row) { taps.check(row) }
        }
        HabitIcon(row, 36.dp, Modifier.padding(start = 2.dp, end = 12.dp))
        HabitNames(row, HabitWords.line(row), Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        val due = row.due
        when {
            h.kind == Habit.KIND_CHORE -> if (due != null) {
                val now = due.daysLeft <= 0 && !row.doneToday
                Bar(due.share.toFloat(), if (row.doneToday) Zen.done else if (due.daysLeft < 0) Zen.slip else if (now) MaterialTheme.colorScheme.primary else Zen.secondary)
                Text(HabitWords.due(due.stamp, due.daysLeft), Modifier.width(76.dp).padding(end = 4.dp), style = HabitText.label, textAlign = TextAlign.End, maxLines = 1, color = if (now) MaterialTheme.colorScheme.onPrimaryContainer else Zen.secondary)
            }
            h.kind == Habit.KIND_GOAL -> {
                val share = if (h.goal > 0) (row.total / h.goal).coerceIn(0.0, 1.0) else 0.0
                Bar(share.toFloat(), Zen.done)
                Text("${HabitWords.percent(share)}%", Modifier.width(76.dp).padding(end = 4.dp), style = HabitText.label, textAlign = TextAlign.End, color = if (share >= 1) Zen.good else Zen.secondary)
            }
            else -> Row {
                val shape = if (h.isAvoid) RoundedCornerShape(6.dp) else CircleShape
                for (state in row.lastDays(7)) Box(Modifier.width(day), contentAlignment = Alignment.Center) { Box(Modifier.size(if (day < 30.dp) 14.dp else 20.dp).then(dayMark(state, shape, 2.dp, 1.5.dp))) }
            }
        }
    }
}

/** How far along something is. */
@Composable
private fun Bar(share: Float, color: Color) {
    Box(Modifier.width(112.dp).height(6.dp).clip(CircleShape).background(Zen.track)) { Box(Modifier.fillMaxHeight().fillMaxWidth(share.coerceIn(0f, 1f)).clip(CircleShape).background(color)) }
}

// MARK: Day

@Composable
private fun WideDay(app: ZenApp, s: HabitsState, time: LocalTime, taps: HabitTaps, picked: String?, add: (String) -> Unit) {
    Column(Modifier.fillMaxSize().padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (s.day.strip.isNotEmpty()) LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val few = s.day.strip.size <= 2
            items(s.day.strip, key = { it.habit.id }) { r ->
                HabitCard((if (few) Modifier.fillParentMaxWidth(1f / s.day.strip.size - if (s.day.strip.size == 2) 0.01f else 0f) else Modifier.width(300.dp)), picked = r.habit.id == picked) {
                    Row(Modifier.heightIn(min = 58.dp).clickable { taps.open(r) }.padding(start = 12.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        HabitIcon(r, 36.dp)
                        HabitNames(r, HabitWords.strip(r), Modifier.weight(1f).padding(horizontal = 11.dp))
                        if (r.habit.kind == Habit.KIND_QUIT) RowPill(if (r.slippedToday) "Undo slip" else "I slipped") { app.core.habits.run { if (r.slippedToday) clean(r.habit.id, r.todayStamp) else slip(r.habit.id, r.todayStamp) } }
                        else RowPill(HabitWords.add(r.habit), says = "Add ${HabitWords.amount(r.habit.step, r.habit.unit)}") { taps.add(r) }
                    }
                }
            }
        }
        Row(Modifier.weight(1f).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (c in s.day.columns) PartColumn(c, c.part == HabitStacks.partAt(time.hour * 60 + time.minute), time, s.dayLines, taps, picked, Modifier.weight(1f)) { add(c.part) }
        }
        if (s.day.week.isNotEmpty()) Column {
            IconCaption("This week", Icons.Outlined.CalendarToday, Modifier.padding(horizontal = 20.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { items(s.day.week, key = { it.habit.id }) { WeekCard(it, taps, Modifier.width(300.dp)) } }
        }
    }
}

@Composable
private fun PartColumn(c: DayColumn, now: Boolean, time: LocalTime, lines: Map<String, HabitLine>, taps: HabitTaps, picked: String?, modifier: Modifier, add: () -> Unit) {
    val t = partTone(c.part)
    val look = partLook(c.part)
    val shape = RoundedCornerShape(20.dp)
    Column(modifier.fillMaxHeight().clip(shape).background(t.tile).border(if (now) 2.dp else 1.dp, if (now) MaterialTheme.colorScheme.primary else Zen.border, shape)) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(look.icon, null, Modifier.size(24.dp), tint = t.ink)
            Column(Modifier.weight(1f).padding(start = 11.dp)) {
                Text(look.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = t.ink, maxLines = 1)
                Text(if (now) "now ${time.format(HM)}" else look.hours, style = HabitText.line, color = t.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (c.total > 0) Text("${c.done}/${c.total}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = t.ink)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 8.dp).padding(bottom = 8.dp)) {
            c.items.forEachIndexed { i, item ->
                if (i > 0 && !item.linked) Spacer(Modifier.height(8.dp))
                if (item.linked) Box(Modifier.padding(start = 26.dp).size(3.dp, 12.dp).background(t.ink.copy(alpha = 0.35f)))
                val row = item.row
                if (row == null) MomentLine(item, t) else HabitCard(picked = row.habit.id == picked) {
                    Row(Modifier.heightIn(min = 58.dp).combinedClickable(onLongClickLabel = "Arrange", onLongClick = taps.arrange) { taps.open(row) }.padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        HabitIcon(row, 32.dp)
                        HabitNames(row, lines[item.id] ?: HabitWords.line(row), Modifier.weight(1f).padding(start = 9.dp), small = true)
                        if (HabitWords.hasScript(row.habit)) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { if (row.doneToday) CheckMark(CheckLook.Done, 1f) else MacMark() }
                        else HabitCheck(row) { taps.check(row) }
                    }
                }
            }
            Hint("New habit") { IconButton(onClick = add, Modifier.fillMaxWidth().padding(top = 4.dp)) { Icon(Icons.Filled.Add, "New habit", tint = t.ink) } }
        }
    }
}

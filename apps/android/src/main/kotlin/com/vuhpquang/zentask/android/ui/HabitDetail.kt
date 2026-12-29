package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DragIndicator
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.habits.DayState
import com.vuhpquang.zentask.habits.HabitRow
import com.vuhpquang.zentask.habits.HabitStacks
import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.habits.isAvoid
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.notify.ReminderRule
import com.vuhpquang.zentask.notify.RuleText
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private class DetailState(val row: HabitRow, val after: String?, val instead: String?, val reminds: String?, val lastRun: Long?)

private fun detail(app: ZenApp, id: String): DetailState? {
    val row = app.core.habits.rows().firstOrNull { it.habit.id == id } ?: return null
    val h = row.habit
    val names = app.core.habits.ruleNames()
    val rule = ReminderRule.of(h)
    val reminds = when {
        h.isAvoid -> h.reminders.firstOrNull()?.let { "Asks at $it" }
        rule.cards.isEmpty() -> null
        else -> RuleText.short(rule, names)
    }
    val lastRun = if (!HabitWords.hasScript(h)) null
        else row.doneStamps.maxOrNull()?.let(Stamp::date)?.let { HabitWords.checkedAt(app.core.habitActions.checkin(id, it)) }
    return DetailState(row, h.after?.let { HabitStacks.moment(it)?.name ?: names[it] }, h.insteadId?.let { names[it] }, reminds, lastRun)
}

/** One habit: how it is going, what it is tied to, and its month, where past days are put right. */
@Composable
fun HabitDetailScreen(app: ZenApp, id: String, go: (String) -> Unit, close: () -> Unit, /** Always there, beside the habits. */ column: Boolean = false) {
    val revision by app.revision.collectAsState()
    val s = loaded(revision, id) { detail(app, id) } ?: return
    val row = s.row
    val h = row.habit
    var month by rememberSaveable(id) { mutableStateOf(YearMonth.now().toString()) }
    var typingFor by remember { mutableStateOf<Int?>(null) }
    var deleting by remember { mutableStateOf(false) }
    typingFor?.let { stamp -> HabitAmountDialog(app, row, stamp) { typingFor = null } }
    if (deleting) Confirm("Delete \"${h.name}\"?", "The habit and all its check-ins are deleted on every device. Archive it instead to keep its history.", "Delete",
        onConfirm = { app.core.habitActions.delete(h.id); close() }, onDismiss = { deleting = false })
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            @Composable fun actions() {
                if (column && !row.archived && !h.isAvoid && !row.doneToday && !row.skippedToday && row.dueToday) Hint("Skip today") {
                    IconButton(onClick = { app.core.habits.skip(h.id, row.todayStamp) }) { Icon(Icons.Outlined.SkipNext, "Skip today", tint = Zen.secondary) }
                }
                IconButton(onClick = { go(HabitPage.edit(id)) }) { Icon(Icons.Outlined.Edit, "Edit", tint = Zen.secondary) }
                MoreMenu(app, row, go, close) { deleting = true }
            }
            if (column) Row(Modifier.fillMaxWidth().statusBarsPadding().height(64.dp).padding(end = 4.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) { actions() }
            else PageBar("", close) { actions() }
        },
        // The check is in the list beside it; waiting and slipping are only here.
        bottomBar = { if (!row.archived && (!column || h.isAvoid)) Footer(app, row, go) { typingFor = row.todayStamp } },
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                LevelRing(row, 76.dp)
                Spacer(Modifier.width(20.dp))
                Column(Modifier.weight(1f)) {
                    Text(h.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(HabitWords.rule(h), style = HabitText.body, color = Zen.secondary)
                }
            }
            if (h.isAvoid) HabitCard {
                Row(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                    val line = HabitWords.strip(row)
                    Text(HabitWords.number(row), style = HabitText.number(MaterialTheme.typography.displayMedium), color = if (line.tone == HabitLine.Mood.Slip) Zen.slipInk else MaterialTheme.colorScheme.onSurface, modifier = Modifier.alignByBaseline())
                    Text(HabitWords.numberUnit(row), style = HabitText.name, modifier = Modifier.padding(start = 10.dp).alignByBaseline())
                }
            }
            if (HabitWords.hasScript(h)) HabitCard {
                Row(Modifier.heightIn(min = 64.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    MacMark(23.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (s.lastRun == null) "Not done yet" else "Done", style = HabitText.name)
                        if (s.lastRun != null) Text(Instant.ofEpochMilli(s.lastRun).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEE d MMM, HH:mm")), style = HabitText.line, color = Zen.secondary)
                    }
                    if (s.lastRun != null) CheckMark(CheckLook.Done, 1f)
                }
            }
            if (!h.isAvoid) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((value, label) in stats(row)) Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Zen.selected).padding(horizontal = if (column) 9.dp else 14.dp, vertical = 11.dp)) {
                    Text(value, style = HabitText.number(MaterialTheme.typography.titleLarge), maxLines = 1)
                    Text(label, style = if (column) HabitText.line.copy(fontSize = 12.sp) else HabitText.line, color = Zen.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            FactCard {
                if (s.after != null) FactRow(Icons.Outlined.Link, "After ${s.after}") { go(HabitPage.ARRANGE) }
                if (s.instead != null) FactRow(Icons.Outlined.SwapHoriz, s.instead) { h.insteadId?.let { go(HabitPage.one(it)) } }
                FactRow(Icons.Outlined.NotificationsNone, s.reminds ?: "No reminder", quiet = s.reminds == null) { go(if (h.isAvoid) HabitPage.edit(id) else HabitPage.rule(id)) }
            }
            MonthMap(row, YearMonth.parse(month), { month = it.toString() }) { stamp -> tapDay(app, row, stamp) { typingFor = stamp } }
        }
    }
}

/** Three numbers that say how it is going, by kind. */
private fun stats(row: HabitRow): List<Pair<String, String>> {
    val h = row.habit
    if (h.kind == Habit.KIND_GOAL) {
        val share = if (h.goal > 0) row.total / h.goal else 0.0
        val left = h.endDate?.let(Stamp::date)?.let { java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), LocalDate.of(it.year, it.month.ordinal + 1, it.day)).coerceAtLeast(0) }
        return listOfNotNull("${HabitWords.percent(share)}%" to "there", fmtNumber(row.total) to "of ${HabitWords.amount(h.goal, h.unit)}", left?.let { "$it" to HabitWords.unit(it.toDouble(), "days") + " left" })
    }
    if (h.kind == Habit.KIND_TRACK) {
        val since = LocalDate.now().minusDays(30).let { it.year * 10_000 + it.monthValue * 100 + it.dayOfMonth }
        val month = row.values.filterKeys { it > since }.values
        return listOf((if (row.values.isEmpty()) "–" else fmtNumber(row.total)) to "last", (if (month.isEmpty()) "–" else fmtNumber(month.average())) to "average", "${row.values.size}" to HabitWords.unit(row.values.size.toDouble(), "days"))
    }
    val streak = row.stats.currentStreak
    return listOfNotNull("${HabitWords.percent(row.strength)}%" to "strength", "$streak" to HabitWords.unit(streak.toDouble(), row.stats.unit) + " in a row",
        if (row.level.next > 0) "${row.level.next}" to "to level ${row.level.level + 1}" else null)
}

/** A past or present day: yes or no flips it, an amount is typed, a quit habit's day turns into a slip and back. */
private fun tapDay(app: ZenApp, row: HabitRow, stamp: Int, type: () -> Unit) {
    val h = row.habit
    when {
        h.type == Habit.TYPE_REAL -> type()
        h.kind == Habit.KIND_QUIT -> if (stamp in row.slipStamps) app.core.habits.clean(h.id, stamp) else app.core.habits.slip(h.id, stamp)
        else -> app.checkIn(h.id, stamp)
    }
}

/** A card, or just the rows where the page is one already. */
@Composable
private fun FactCard(rows: @Composable () -> Unit) = if (LocalPagePlace.current == PagePlace.Full) HabitCard { rows() } else Column { rows() }

@Composable
private fun FactRow(icon: ImageVector, text: String, quiet: Boolean = false, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).clickable(onClick = open).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(21.dp), tint = Zen.secondary)
        Spacer(Modifier.width(14.dp))
        Text(text, style = HabitText.body, color = if (quiet) Zen.secondary else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun MoreMenu(app: ZenApp, row: HabitRow, go: (String) -> Unit, close: () -> Unit, delete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val h = row.habit
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, "More", tint = Zen.secondary) }
        DropdownMenu(open, { open = false }) {
            @Composable fun item(text: String, icon: ImageVector, act: () -> Unit) = DropdownMenuItem(text = { Text(text) }, leadingIcon = { Icon(icon, null) }, onClick = { open = false; act() })
            if (!row.archived && !h.isAvoid) {
                if (h.tiny.isNotBlank() && !row.doneToday) item(h.tiny, Icons.Outlined.Spa) { app.tiny(h.id) }
                if (row.skippedToday) item("Don't skip today", Icons.Outlined.SkipNext) { app.core.habitClear(h.id, row.todayStamp) }
                else if (!row.doneToday && row.dueToday) item("Skip today", Icons.Outlined.SkipNext) { app.core.habits.skip(h.id, row.todayStamp) }
                item("Arrange", Icons.Outlined.DragIndicator) { go(HabitPage.ARRANGE) }
            }
            if (row.archived) item("Restore", Icons.Outlined.Unarchive) { app.core.habitActions.unarchive(h.id) }
            else item("Archive", Icons.Outlined.Archive) { app.core.habitActions.archive(h.id); close() }
            item("Delete", Icons.Outlined.Delete, delete)
        }
    }
}

@Composable
private fun Footer(app: ZenApp, row: HabitRow, go: (String) -> Unit, type: () -> Unit) {
    val h = row.habit
    if (HabitWords.hasScript(h) && !h.isAvoid) return
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val wait = "Wait ${HabitWords.wait(h)} min"
        when {
            h.kind == Habit.KIND_QUIT -> {
                if (row.slippedToday) FootButton("Undo slip", quiet = true) { app.core.habits.clean(h.id, row.todayStamp) }
                else FootButton("I slipped", quiet = true) { app.core.habits.slip(h.id, row.todayStamp) }
                FootButton(wait, Icons.Outlined.Timer) { go(HabitPage.wait(h.id)) }
            }
            h.kind == Habit.KIND_LIMIT -> {
                FootButton(wait, Icons.Outlined.Timer, quiet = true) { go(HabitPage.wait(h.id)) }
                FootButton(HabitWords.add(h)) { app.checkIn(h.id) }
            }
            HabitWords.asksAmount(h) -> FootButton(HabitWords.checkIn(row), if (row.doneToday) Icons.Outlined.Edit else Icons.Filled.Add, onClick = type)
            else -> {
                val look = HabitWords.look(row)
                val done = ButtonDefaults.buttonColors(containerColor = Zen.goodSoft, contentColor = Zen.good)
                FootButton(HabitWords.checkIn(row), when (look) { CheckLook.Done -> Icons.Filled.Check; CheckLook.Partial -> Icons.Filled.Add; else -> null },
                    coins = if (look == CheckLook.Open || look == CheckLook.Missed) HabitWords.coins(row) else 0, colors = if (look == CheckLook.Done) done else null) {
                    // A finished amount is put right by typing it; a tick is taken back.
                    if (look == CheckLook.Done && h.type == Habit.TYPE_REAL) type() else app.checkIn(h.id)
                }
            }
        }
    }
}

/** A month of the habit, Monday first; days up to today can be tapped. */
@Composable
private fun MonthMap(row: HabitRow, month: YearMonth, show: (YearMonth) -> Unit, tap: (Int) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), style = HabitText.section, modifier = Modifier.weight(1f))
            IconButton(onClick = { show(month.minusMonths(1)) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month", tint = Zen.secondary) }
            IconButton(onClick = { show(month.plusMonths(1)) }, enabled = month < YearMonth.now()) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month") }
        }
        Row(Modifier.padding(bottom = 4.dp)) {
            for (d in DayOfWeek.entries) Text(d.getDisplayName(TextStyle.NARROW, Locale.ENGLISH), Modifier.weight(1f), textAlign = TextAlign.Center, style = HabitText.line, fontWeight = FontWeight.Medium, color = Zen.secondary)
        }
        val lead = month.atDay(1).dayOfWeek.value - 1
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (week in 0 until (lead + month.lengthOfMonth() + 6) / 7) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (col in 0 until 7) {
                    val n = week * 7 + col - lead + 1
                    if (n in 1..month.lengthOfMonth()) DayCell(row, month.atDay(n), Modifier.weight(1f), tap) else Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun DayCell(row: HabitRow, date: LocalDate, modifier: Modifier, tap: (Int) -> Unit) {
    val stamp = date.year * 10_000 + date.monthValue * 100 + date.dayOfMonth
    val state = row.day(stamp)
    val future = stamp > row.todayStamp
    val (fill, ink) = when (state) {
        DayState.DONE, DayState.CLEAN -> Zen.goodSoft to Zen.good
        DayState.PARTIAL -> Zen.goodPale to Zen.good
        DayState.SLIPPED -> Zen.slip to Zen.onSlip
        else -> Color.Transparent to if (future) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface
    }
    val shape = RoundedCornerShape(12.dp)
    val word = when (state) { DayState.DONE -> "done"; DayState.CLEAN -> "clean"; DayState.SLIPPED -> "slipped"; DayState.MISSED -> "missed"; DayState.EXCUSED -> "skipped"; DayState.PARTIAL -> "partly done"; else -> "" }
    Box(
        modifier.height(48.dp).clip(shape).background(fill)
            .then(if (stamp == row.todayStamp) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else if (state == DayState.EXCUSED) Modifier.border(1.5.dp, Zen.border, shape) else Modifier)
            .clickable(enabled = !future) { tap(stamp) }.semantics { contentDescription = "${date.dayOfMonth} $word".trim() },
        contentAlignment = Alignment.Center,
    ) { Text("${date.dayOfMonth}", style = HabitText.body, fontWeight = if (fill == Color.Transparent) FontWeight.Normal else FontWeight.SemiBold, color = ink) }
}

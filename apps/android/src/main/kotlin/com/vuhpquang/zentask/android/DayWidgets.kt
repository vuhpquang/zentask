package com.vuhpquang.zentask.android

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.unit.ColorProvider
import com.vuhpquang.zentask.android.ui.CheckLook
import com.vuhpquang.zentask.android.ui.HabitPage
import com.vuhpquang.zentask.android.ui.HabitWords
import com.vuhpquang.zentask.habits.HabitRow
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * The two large widgets (canvas PYMasEnQxBYt2E65WAsc8W, A and C). What they show is in `DayWidgetModel.kt`; here is only how.
 * Everything is laid out for the size the launcher gives ([SizeMode.Exact]): Samsung's grid, a phone, landscape or portrait.
 */

private const val PAD = 8
/** Rows of one list: a widget is one message to the launcher, which has a limit. */
private const val MAX_ROWS = 40

// ---- shared pieces ----

private val openToday get() = actionStartActivity<MainActivity>(actionParametersOf(TodayWidget.LIST_KEY to "smart:TODAY"))
private val openCalendar get() = actionStartActivity<MainActivity>(actionParametersOf(TodayWidget.AREA_KEY to Area.Calendar.name))
private fun open(line: DayLine): Action = if (line.isTask) actionStartActivity<MainActivity>(actionParametersOf(TodayWidget.OPEN_KEY to line.id)) else openCalendar
private fun done(line: DayLine): Action = actionRunCallback<CompleteTaskAction>(actionParametersOf(TodayWidget.TASK_KEY to line.id))
private fun add(minute: Int? = null): Action = actionStartActivity<QuickAddActivity>(
    if (minute == null) actionParametersOf(TodayWidget.TODAY_KEY to "1") else actionParametersOf(TodayWidget.TODAY_KEY to "1", TodayWidget.MINUTE_KEY to "$minute"),
)

private fun GlanceModifier.says(words: String) = semantics { contentDescription = words }

@Composable
private fun letters() = Letters(LocalContext.current)

@Composable
private fun clock(day: DayGlance) = ClockWords(DateFormat.is24HourFormat(LocalContext.current), Locale.getDefault(), day.zone)

/** A row is 44 high, more with large text. */
@Composable
private fun rowHeight() = maxOf(44f, letters().line(15) + 10).dp

/** The ring of a task that ticks it, in a place [width] by [height] to tap; [event] draws the calendar's mark instead. */
@Composable
private fun Lead(line: DayLine, width: Dp, height: Dp) {
    val inks = LocalInks.current
    if (line.isTask) Box(GlanceModifier.size(width, height).clickable(done(line)).says("Done: ${line.title}"), contentAlignment = Alignment.Center) {
        Glyph(R.drawable.ic_widget_ring, 22.dp, inks.priority(line.priority) ?: GlanceTheme.colors.outline)
    }
    else Box(GlanceModifier.size(width, height), contentAlignment = Alignment.Center) { Glyph(R.drawable.ic_widget_event, 20.dp, inks.block(line).bar) }
}

@Composable
private fun LineRow(line: DayLine, right: String?, rightColor: ColorProvider = GlanceTheme.colors.onSurfaceVariant) {
    val high = rowHeight()
    Row(GlanceModifier.fillMaxWidth().height(high), verticalAlignment = Alignment.CenterVertically) {
        Lead(line, 44.dp, high)
        Row(GlanceModifier.defaultWeight().fillMaxHeight().clickable(open(line)).padding(start = 2.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(line.title, GlanceModifier.defaultWeight(), maxLines = 1, style = text(15))
            if (right != null) Text(right, GlanceModifier.padding(start = 10.dp), maxLines = 1, style = text(13, rightColor))
        }
    }
}

@Composable
private fun Caption(words: String, color: ColorProvider = GlanceTheme.colors.onSurfaceVariant, move: Boolean = false, action: Action = openToday) {
    val high = maxOf(if (move) 32f else 28f, letters().line(13) + 6).dp
    Row(GlanceModifier.fillMaxWidth().height(high).padding(start = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(GlanceModifier.defaultWeight().fillMaxHeight().clickable(action), verticalAlignment = Alignment.CenterVertically) { Text(words, maxLines = 1, style = text(13, color, bold = true)) }
        if (move) Box(GlanceModifier.size(48.dp, high).clickable(actionRunCallback<MoveOverdueAction>()).says("Move all to today"), contentAlignment = Alignment.Center) {
            Glyph(R.drawable.ic_widget_move, 20.dp, GlanceTheme.colors.primary)
        }
    }
}

private val DAY_MONTH = DateTimeFormatter.ofPattern("d MMM")

/** A row of [DayGlance.sideList] or [DayGlance.oneList]. */
@Composable
private fun ListRow(row: DayRow, clock: ClockWords) {
    val inks = LocalInks.current
    when (row) {
        is DayRow.Caption -> when (row.kind) {
            DayRow.Kind.Overdue -> Caption("Overdue · ${row.count}", inks.overdue, move = true)
            DayRow.Kind.Earlier -> Caption("Earlier today · ${row.count}")
            DayRow.Kind.AnyTime -> Caption("Any time · ${row.count}")
            DayRow.Kind.Tomorrow -> Caption("Tomorrow", action = openCalendar)
        }
        is DayRow.Line -> LineRow(
            row.line, when { row.allDay -> "All day"; row.line.start != null -> clock.at(row.line.start); else -> row.line.day?.format(DAY_MONTH) },
            if (row.overdue) inks.overdue else GlanceTheme.colors.onSurfaceVariant,
        )
        is DayRow.More -> Row(GlanceModifier.fillMaxWidth().height(rowHeight()).clickable(openToday).padding(start = 46.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (row.overdue) "${row.count} more overdue" else "${row.count} more", maxLines = 1, style = text(15, if (row.overdue) inks.overdue else GlanceTheme.colors.onSurfaceVariant))
        }
        DayRow.Clear -> Row(GlanceModifier.fillMaxWidth().height(maxOf(48f, letters().line(16) + 10).dp).clickable(openToday).padding(start = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            HabitMark(22.dp, CheckLook.Done, 1f, plus = false)
            Text("Nothing left for today", GlanceModifier.padding(start = 11.dp), maxLines = 1, style = text(16, bold = true))
        }
    }
}

private fun id(row: DayRow): Long = when (row) {
    is DayRow.Caption -> row.kind.ordinal.toLong()
    is DayRow.More -> if (row.overdue) 10 else 11
    DayRow.Clear -> 12
    is DayRow.Line -> 100L + (row.line.id.hashCode().toLong() and 0xFFFFFFFFL)
}

@Composable
private fun PlusButton() = Box(GlanceModifier.size(48.dp).clickable(add()).says("Add a task"), contentAlignment = Alignment.Center) {
    Box(GlanceModifier.size(44.dp).background(GlanceTheme.colors.primary).cornerRadius(14.dp), contentAlignment = Alignment.Center) { Glyph(R.drawable.ic_widget_add, 24.dp, GlanceTheme.colors.onPrimary) }
}

/** A tap on a habit: check in, or its page where a number has to be typed. */
private fun tap(row: HabitRow): Action =
    if (HabitWords.asksAmount(row.habit)) openHabitPage(HabitPage.one(row.habit.id)) else actionRunCallback<CheckInHabitAction>(actionParametersOf(HabitsWidget.HABIT_KEY to row.habit.id))

private fun words(row: HabitRow) = "Check in ${row.habit.name}" + if (row.doneToday) ", done" else ""

/** Today's habits as icons with their state, [width] wide: the first in line with the rows' rings, the last with their times. */
@Composable
private fun HabitStrip(habits: List<HabitRow>, width: Float) {
    // From the first icon to the last. An icon is 42 in a cell of 56: 7 on each side, for the badge over its corner (3 at least).
    val field = width - 2 * 11 - 42
    val cells = HabitCells.pick(habits, (field / 52).toInt().plus(1).coerceIn(1, 10))
    val count = cells.shown.size + if (cells.more > 0) 1 else 0
    val step = if (count > 1) (field / (count - 1)).coerceIn(52f, 112f) else 56f
    fun cell(i: Int) = GlanceModifier.width((if (i == count - 1) 56f else step).dp).fillMaxHeight()
    Row(GlanceModifier.fillMaxWidth().height(56.dp).padding(start = 4.dp)) {
        cells.shown.forEachIndexed { i, row ->
            Box(cell(i).clickable(tap(row)).says(words(row)), contentAlignment = Alignment.CenterStart) {
                Box(GlanceModifier.padding(start = 7.dp)) { Tile(row, 42.dp) }
                Box(GlanceModifier.size(if (i == count - 1) 56.dp else step.coerceAtMost(56f).dp, 52.dp), contentAlignment = Alignment.BottomEnd) {
                    Box(GlanceModifier.size(22.dp).background(LocalInks.current.card).cornerRadius(11.dp), contentAlignment = Alignment.Center) { HabitMark(18.dp, HabitWords.look(row), row.share, plus = false) }
                }
            }
        }
        if (cells.more > 0) Box(cell(count - 1).clickable(openHabits).says("${cells.more} more habits").padding(start = 7.dp), contentAlignment = Alignment.CenterStart) { MoreHabits(cells.more) }
    }
}

@Composable
private fun MoreHabits(count: Int) = Box(GlanceModifier.size(42.dp).background(LocalInks.current.track).cornerRadius(12.dp), contentAlignment = Alignment.Center) {
    Text("+$count", maxLines = 1, style = text(14, GlanceTheme.colors.onSurfaceVariant, medium = true))
}

// ---- A: the day, two columns ----

/** Today as in the app: what has no hour beside the hours, and the habits. One list where there is no room for two columns. */
class DayWidget : InkWidget<DayGlance>() {
    override val sizeMode = SizeMode.Exact

    override suspend fun load(zen: ZenApp): DayGlance = zen.dayGlance()

    @Composable
    override fun Content(data: DayGlance) {
        val w = LocalSize.current.width.value
        val h = LocalSize.current.height.value
        if (w < 600 || h < 300) { OneColumn(data, w, h); return }
        val right = (w * 0.427f).coerceAtMost(400f)
        val allDay = data.allDay.take(if (data.allDay.size > 2) 1 else 2)
        val allDayRow = maxOf(30f, letters().line(14) + 8)
        val pinned = if (data.allDay.isEmpty()) 0f else 8 + allDayRow * minOf(data.allDay.size, 2)
        val first = DayHours.first(data.minute, (h - pinned - TOP) / HOUR)
        Row(widgetCard) {
            Column(GlanceModifier.width((w - right).dp).fillMaxHeight().padding(start = PAD.dp, top = 12.dp, end = PAD.dp, bottom = PAD.dp)) {
                Header(w - right - 2 * PAD, data)
                Rows(data.sideList(first, MAX_ROWS), data, GlanceModifier.defaultWeight().padding(top = 6.dp))
                if (data.habits.isNotEmpty()) {
                    Caption(if (data.habitsLeft == 0) "Habits · all done" else "Habits · ${data.habitsLeft} left", action = openHabits)
                    HabitStrip(data.habits, w - right - 2 * PAD)
                }
            }
            Column(GlanceModifier.width(right.dp).fillMaxHeight().background(GlanceTheme.colors.background)) {
                if (allDay.isNotEmpty()) Column(GlanceModifier.fillMaxWidth().height(pinned.dp).padding(start = 14.dp, top = 8.dp, end = 14.dp)) {
                    for (line in allDay) AllDay(line, allDayRow)
                    if (data.allDay.size > allDay.size) Box(GlanceModifier.fillMaxWidth().height(allDayRow.dp).clickable(openCalendar).padding(start = 35.dp), contentAlignment = Alignment.CenterStart) {
                        Text("${data.allDay.size - allDay.size} more all day", maxLines = 1, style = text(13, GlanceTheme.colors.onSurfaceVariant))
                    }
                }
                LazyColumn(GlanceModifier.defaultWeight().fillMaxWidth()) { item(1L) { Hours(data, first, right) } }
            }
        }
    }

    @Composable
    private fun Header(width: Float, day: DayGlance) {
        val letters = letters()
        val date = day.date.format(DateTimeFormatter.ofPattern("EEE d MMM"))
        val bar = width >= maxOf(letters.width(date, 13), letters.width("Today", 22, bold = true)) + 11 + 18 + 48 + letters.width("Add a task", 15) + 8
        Row(GlanceModifier.fillMaxWidth().height(maxOf(48f, letters.line(22) + letters.line(13)).dp).padding(start = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(GlanceModifier.let { if (bar) it else it.defaultWeight() }.fillMaxHeight().clickable(openToday), verticalAlignment = Alignment.CenterVertically) {
                Text("Today", maxLines = 1, style = text(22, bold = true))
                Text(date, maxLines = 1, style = text(13, GlanceTheme.colors.onSurfaceVariant))
            }
            if (bar) {
                Spacer(GlanceModifier.width(18.dp))
                Box(GlanceModifier.defaultWeight().fillMaxHeight().clickable(add()).says("Add a task"), contentAlignment = Alignment.Center) {
                    Row(GlanceModifier.fillMaxWidth().height(maxOf(44f, letters.line(15) + 8).dp).background(LocalInks.current.track).cornerRadius(14.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Glyph(R.drawable.ic_widget_add, 22.dp, GlanceTheme.colors.primary)
                        Text("Add a task", GlanceModifier.padding(start = 10.dp), maxLines = 1, style = text(15, GlanceTheme.colors.onSurfaceVariant))
                    }
                }
                Spacer(GlanceModifier.width(8.dp))
            } else PlusButton()
        }
    }

    @Composable
    private fun OneColumn(day: DayGlance, w: Float, h: Float) {
        Column(widgetCard.padding(start = PAD.dp, top = 12.dp, end = PAD.dp, bottom = PAD.dp)) {
            Header(w - 2 * PAD, day)
            Rows(day.oneList(MAX_ROWS), day, GlanceModifier.defaultWeight().padding(top = 6.dp))
            // At least two rows of the list come before the habits.
            if (day.habits.isNotEmpty() && h >= 20 + 48 + 6 + 2 * rowHeight().value + 62) {
                Spacer(GlanceModifier.height(6.dp))
                HabitStrip(day.habits, w - 2 * PAD)
            }
        }
    }

    @Composable
    private fun Rows(rows: List<DayRow>, day: DayGlance, modifier: GlanceModifier) {
        val clock = clock(day)
        LazyColumn(modifier.fillMaxWidth()) { items(rows, itemId = ::id) { ListRow(it, clock) } }
    }

    @Composable
    private fun AllDay(line: DayLine, high: Float) {
        val tone = LocalInks.current.block(line)
        Box(GlanceModifier.fillMaxWidth().height(high.dp).padding(bottom = 4.dp)) {
            Row(GlanceModifier.fillMaxSize().background(tone.fill).cornerRadius(6.dp).clickable(open(line)), verticalAlignment = Alignment.CenterVertically) {
                Box(GlanceModifier.width(3.dp).fillMaxHeight().background(tone.bar)) {}
                Spacer(GlanceModifier.width(9.dp))
                Glyph(R.drawable.ic_widget_event, 16.dp, tone.ink)
                Text(line.title, GlanceModifier.defaultWeight().padding(start = 7.dp, end = 10.dp), maxLines = 1, style = text(14, tone.ink, medium = true))
            }
        }
    }

    /** From [first] o'clock to midnight, in one piece that scrolls. */
    @Composable
    private fun Hours(day: DayGlance, first: Int, width: Float) {
        val letters = letters()
        val clock = clock(day)
        val inks = LocalInks.current
        val hours = (first until 24).toList()
        val label = letters.line(12)
        val gutter = maxOf(54f, hours.maxOf { letters.width(clock.hour(it), 12) } + 20)
        val field = width - gutter - END
        val least = letters.line(14) + 4
        val now = TOP + (day.minute - first * 60) * HOUR / 60
        val blocks = DayHours.blocks(day.timed, day.date, day.zone, first, HOUR, least, maxOf(36f, least), maxColumns = maxOf(1, (field / 88).toInt()))
        Box(GlanceModifier.fillMaxWidth().height((TOP + hours.size * HOUR).dp)) {
            // Each hour is a place to tap, from its line to the next one. A little lower than the blocks' layers, so TalkBack reads those first.
            Column(GlanceModifier.fillMaxWidth().height((TOP + hours.size * HOUR - 1).dp).padding(top = (TOP - label / 2).coerceAtLeast(0f).dp)) {
                for (part in hours.chunked(10)) Column(GlanceModifier.fillMaxWidth()) {
                    for (h in part) Box(GlanceModifier.fillMaxWidth().height(HOUR.dp).clickable(add(h * 60)).says("Add a task at ${clock.hour(h)}")) {
                        Text(clock.hour(h), GlanceModifier.width((gutter - 10).dp), maxLines = 1, style = text(12, GlanceTheme.colors.onSurfaceVariant).copy(textAlign = TextAlign.End))
                        Box(GlanceModifier.fillMaxWidth().padding(start = gutter.dp, top = (label / 2).dp, end = END.dp)) { Box(GlanceModifier.fillMaxWidth().height(1.dp).background(inks.line)) {} }
                    }
                }
            }
            Box(GlanceModifier.fillMaxWidth().padding(start = gutter.dp, top = (now - 1).dp, end = END.dp)) { Box(GlanceModifier.fillMaxWidth().height(2.dp).background(inks.high)) {} }
            Layers(blocks) { b ->
                val part = field / b.columns
                Box(GlanceModifier.fillMaxSize().padding(start = (gutter + b.column * part).dp, top = (TOP + b.top + 1).dp)) { Block(b, part - if (b.column < b.columns - 1) 3 else 0, day, clock, letters) }
            }
            Box(GlanceModifier.fillMaxSize().padding(start = (gutter - 6).dp, top = (now - 6).dp)) { Box(GlanceModifier.size(12.dp).background(inks.high).cornerRadius(6.dp)) {} }
        }
    }

    @Composable
    private fun Block(b: HourBlock, width: Float, day: DayGlance, clock: ClockWords, letters: Letters) {
        val shape = GlanceModifier.size(width.dp, b.height.dp).cornerRadius(6.dp)
        val line = b.line
        if (line == null) {
            Box(shape.background(LocalInks.current.track).clickable(openCalendar), contentAlignment = Alignment.Center) { Text("+${b.more}", maxLines = 1, style = text(14, GlanceTheme.colors.onSurfaceVariant, medium = true)) }
            return
        }
        val tone = LocalInks.current.block(line)
        val from = line.start!!
        val until = line.end ?: from
        // Two lines from an hour on: the title over its times. Lower ones have the start at the right, where that fits.
        val tall = b.height >= letters.line(14) + letters.line(12) + 8
        val lead = maxOf(26f, letters.line(14) + 4).coerceAtMost(b.height)
        val narrow = width < 110
        Row(shape.background(tone.fill).clickable(open(line))) {
            Box(GlanceModifier.width(3.dp).fillMaxHeight().background(tone.bar)) {}
            if (line.isTask) Box(GlanceModifier.width(if (narrow) 28.dp else 34.dp).fillMaxHeight().clickable(done(line)).says("Done: ${line.title}"), contentAlignment = if (tall) Alignment.TopCenter else Alignment.Center) {
                Box(GlanceModifier.height((if (tall) lead + 6 else lead).dp), contentAlignment = Alignment.Center) { Glyph(R.drawable.ic_widget_ring_small, 16.dp, tone.ink) }
            }
            else if (!narrow) Box(GlanceModifier.width(33.dp).height((if (tall) lead + 6 else b.height).dp).padding(end = 1.dp), contentAlignment = Alignment.Center) { Glyph(R.drawable.ic_widget_event, 16.dp, tone.ink) }
            else Spacer(GlanceModifier.width(6.dp))
            if (tall) Column(GlanceModifier.defaultWeight().padding(top = 5.dp, end = 8.dp)) {
                Text(line.title, maxLines = ((b.height - letters.line(12) - 8) / letters.line(14)).toInt().coerceIn(1, if (width < 200) 3 else 2), style = text(14, tone.ink, medium = true))
                val room = width - 3 - 8 - if (line.isTask) (if (narrow) 28 else 34) else if (narrow) 6 else 33
                listOf(clock.span(from, until), clock.at(from)).firstOrNull { letters.width(it, 12) <= room }?.let { Text(it, maxLines = 1, style = text(12, tone.ink)) }
            }
            else Row(GlanceModifier.defaultWeight().fillMaxHeight().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(line.title, GlanceModifier.defaultWeight(), maxLines = 1, style = text(14, tone.ink, medium = true))
                // The hours beside it say it too, so the time goes before the title is cut.
                if (width >= 260 || (width >= 180 && letters.width(line.title, 14) + letters.width(clock.at(from), 12) + 56 <= width)) Text(clock.at(from), GlanceModifier.padding(start = 8.dp), maxLines = 1, style = text(12, tone.ink))
            }
        }
    }

    private companion object {
        /** An hour's height, the space over the first line and at the right of the lines. */
        const val HOUR = 56f
        const val TOP = 14f
        const val END = 14f
    }
}

// ---- C: what is on now ----

/** What is on now in large letters, what comes next, the whole day as a bar, and the habits. Tasks without an hour aren't in it. */
class NowWidget : InkWidget<DayGlance>() {
    override val sizeMode = SizeMode.Exact

    override suspend fun load(zen: ZenApp): DayGlance = zen.dayGlance()

    @Composable
    override fun Content(data: DayGlance) {
        val w = LocalSize.current.width.value
        val h = LocalSize.current.height.value
        val letters = letters()
        val inner = w - 2 * SIDE
        val row = rowHeight()
        val head = maxOf(52f, letters.line(18) + 8)
        val card = maxOf(118f, 32 + letters.line(16) + letters.line(28) + letters.line(16))
        val fit = NowFit.of(w, h, card, row.value, head, letters.line(12), letters.line(13), data.habits.isNotEmpty())
        val list = GlanceModifier.height(row * fit.rows)
        Column(widgetCard.padding(start = SIDE.dp, top = 16.dp, end = SIDE.dp, bottom = 10.dp)) {
            if (fit.wide) {
                val left = (inner - 12) * 0.543f
                Row(GlanceModifier.fillMaxWidth().height(fit.card.dp)) {
                    Card(data, left, fit.card, big = true, plus = false)
                    Spacer(GlanceModifier.width(12.dp))
                    Column(GlanceModifier.width((inner - 12 - left).dp).fillMaxHeight()) {
                        Row(GlanceModifier.fillMaxWidth().height(head.dp).padding(start = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (data.coming.isNotEmpty()) "Next" else if (data.tomorrow.isNotEmpty()) "Tomorrow" else "", GlanceModifier.defaultWeight(), maxLines = 1, style = text(18, bold = true))
                            PlusButton()
                        }
                        Coming(data, list, named = true)
                    }
                }
            } else {
                Card(data, inner, fit.card, big = false, plus = true)
                if (fit.rows > 0) { Spacer(GlanceModifier.defaultWeight()); Coming(data, list, named = false) }
            }
            if (fit.ribbon > 0) { Spacer(GlanceModifier.defaultWeight()); Ribbon(data, inner, fit.ribbon) }
            if (fit.habits > 0) {
                Spacer(GlanceModifier.defaultWeight())
                if (fit.wide) NamedHabits(data.habits, inner, fit.habits) else HabitStrip(data.habits, inner)
            }
        }
    }

    /** What comes next, or tomorrow once nothing does; [named] = the words above say which. */
    @Composable
    private fun Coming(day: DayGlance, modifier: GlanceModifier, named: Boolean) {
        val clock = clock(day)
        val tomorrow = day.coming.isEmpty()
        val rows = if (tomorrow) day.tomorrow else day.coming.take(MAX_ROWS)
        LazyColumn(modifier.fillMaxWidth()) {
            items(rows, itemId = { id(DayRow.Line(it)) }) { line ->
                val at = line.start?.let { if (it <= day.now) "Now" else clock.at(it) }
                LineRow(line, if (tomorrow && !named) listOfNotNull("Tomorrow", at).joinToString(" ") else at)
            }
        }
    }

    @Composable
    private fun Card(day: DayGlance, width: Float, height: Float, big: Boolean, plus: Boolean) {
        val inks = LocalInks.current
        val letters = letters()
        val clock = clock(day)
        val card = day.card()
        val on = card as? NowCard.On
        val tone = on?.let { inks.tone(it.line) }
        val fill = tone?.fill ?: if (card is NowCard.Clear) inks.goodSoft else inks.track
        val ink = tone?.ink ?: if (card is NowCard.Clear) inks.good else GlanceTheme.colors.onSurface
        val title = when (card) {
            is NowCard.On -> card.line.title
            is NowCard.Free -> if (card.until != null) "Free" else "${card.left} left for today"
            is NowCard.Clear -> "Nothing left for today"
        }
        val said = when (card) {
            is NowCard.On -> clock.span(card.line.start!!, card.line.end ?: card.line.start)
            is NowCard.Free -> card.until?.let { "Until ${clock.at(it)}" }
            is NowCard.Clear -> if (card.done > 0) "${card.done} done" else null
        }
        val low = height < 112
        val side = 20f
        val top = if (low) 10f else 16f
        val belowSize = if (big) 19 else if (low) 14 else 16
        val head = maxOf(22f, letters.line(16))
        // The line under the title gives way before the title is cut.
        val below = said?.takeIf { height - 2 * top - head - letters.line(belowSize) >= letters.line(if (big) 20 else 17) }
        val room = height - 2 * top - head - if (below != null) letters.line(belowSize) else 0f
        val (size, lines) = letters.fit(title, width - 2 * side, room, if (big) listOf(34, 28, 24, 20) else listOf(28, 24, 20, 17))
        Box(GlanceModifier.size(width.dp, height.dp).background(fill).cornerRadius(14.dp).clickable(on?.let { open(it.line) } ?: openToday)) {
            Column(GlanceModifier.fillMaxSize().padding(horizontal = side.dp, vertical = top.dp)) {
                Row(GlanceModifier.fillMaxWidth().height(head.dp), verticalAlignment = Alignment.CenterVertically) {
                    when {
                        card is NowCard.Clear -> {}
                        on?.line?.isTask == true -> Spacer(GlanceModifier.width(30.dp))
                        on != null -> { Glyph(R.drawable.ic_widget_event, 20.dp, ink); Spacer(GlanceModifier.width(8.dp)) }
                    }
                    if (card !is NowCard.Clear) Text("Now", maxLines = 1, style = text(16, ink, bold = true))
                }
                Spacer(GlanceModifier.defaultWeight())
                Text(title, maxLines = lines, style = text(size, ink, bold = true))
                if (below != null) Text(below, maxLines = 1, style = text(belowSize, ink, medium = true))
            }
            if (card is NowCard.Clear) Box(GlanceModifier.padding(start = side.dp, top = (top + 2).dp)) { HabitMark(if (big) 40.dp else 28.dp, CheckLook.Done, 1f, plus = false) }
            if (on?.line?.isTask == true) Box(GlanceModifier.padding(start = (side - 14).dp, top = (top + head / 2 - 24).coerceAtLeast(0f).dp)) {
                Box(GlanceModifier.size(48.dp).clickable(done(on.line)).says("Done: ${on.line.title}"), contentAlignment = Alignment.Center) { Glyph(R.drawable.ic_widget_ring, 22.dp, ink) }
            }
            if (plus) Box(GlanceModifier.fillMaxSize().padding(top = (top - 6).dp, end = 10.dp), contentAlignment = Alignment.TopEnd) { PlusButton() }
        }
    }

    /** The day as a bar with everything that has an hour, and where it is now. */
    @Composable
    private fun Ribbon(day: DayGlance, width: Float, high: Float) {
        val inks = LocalInks.current
        val clock = clock(day)
        val letters = letters()
        val ribbon = DayRibbon.of(day.timed, day.now, day.zone)
        val hour = width / (ribbon.to - ribbon.from)
        fun x(minute: Int) = (minute / 60f - ribbon.from) * hour
        val out = NowFit.RIBBON_OUT
        val words = letters.width(clock.hour(12), 12)
        val label = maxOf(40f, words + 2)
        val ticks = ribbon.ticks(width, words)
        // Something without a length is a mark, not a stretch of time.
        val mark = (hour / 2).coerceIn(8f, 14f)
        Box(GlanceModifier.size(width.dp, (out + high + NowFit.RIBBON_GAP + letters.line(12)).dp).clickable(openCalendar).says("Calendar")) {
            Box(GlanceModifier.fillMaxSize().padding(top = out.dp)) { Box(GlanceModifier.size(width.dp, high.dp).background(inks.track).cornerRadius(10.dp)) {} }
            Layers(ribbon.pieces) { p ->
                val lane = high / p.lanes
                val long = if ((p.line.end ?: 0) > p.line.start!!) maxOf(mark, x(p.end) - x(p.start) - 2) else mark
                Box(GlanceModifier.fillMaxSize().padding(start = x(p.start).coerceAtMost(width - long).dp, top = (out + p.lane * lane).dp)) {
                    Box(GlanceModifier.size(long.dp, (lane - if (p.lane < p.lanes - 1) 2 else 0).dp).background(inks.block(p.line).bar).cornerRadius(if (p.lanes > 2) 3.dp else 6.dp)) {}
                }
            }
            Layers(ticks) { t ->
                val at = x(t * 60)
                val (from, align) = when { at < label / 2 -> 0f to TextAlign.Start; at > width - label / 2 -> width - label to TextAlign.End; else -> at - label / 2 to TextAlign.Center }
                Box(GlanceModifier.fillMaxSize().padding(start = from.dp, top = (out + high + NowFit.RIBBON_GAP).dp)) {
                    Text(clock.hour(t), GlanceModifier.width(label.dp), maxLines = 1, style = text(12, GlanceTheme.colors.onSurfaceVariant).copy(textAlign = align))
                }
            }
            val now = x(ribbon.now).coerceIn(1.5f, width - 1.5f)
            Box(GlanceModifier.fillMaxSize().padding(start = (now - 3.5f).coerceAtLeast(0f).dp)) { Box(GlanceModifier.size(7.dp, (high + 2 * out).dp).background(inks.card).cornerRadius(4.dp)) {} }
            Box(GlanceModifier.fillMaxSize().padding(start = (now - 1.5f).dp, top = 2.dp)) { Box(GlanceModifier.size(3.dp, (high + 2 * out - 4).dp).background(inks.high).cornerRadius(2.dp)) {} }
        }
    }

    @Composable
    private fun NamedHabits(habits: List<HabitRow>, width: Float, high: Float) {
        val cells = HabitCells.pick(habits, (width / 104).toInt().coerceIn(1, 10))
        Row(GlanceModifier.fillMaxWidth().height(high.dp)) {
            for (row in cells.shown) Column(GlanceModifier.defaultWeight().fillMaxHeight().clickable(tap(row)).says(words(row)), horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Tile(row, 42.dp)
                    Spacer(GlanceModifier.width(8.dp))
                    HabitMark(28.dp, HabitWords.look(row), row.share, plus = false)
                }
                Text(row.habit.name.ifBlank { "Habit" }, GlanceModifier.fillMaxWidth().padding(start = 4.dp, top = 5.dp, end = 4.dp), maxLines = 1, style = text(13, medium = true).copy(textAlign = TextAlign.Center))
            }
            if (cells.more > 0) Column(GlanceModifier.defaultWeight().fillMaxHeight().clickable(openHabits).says("${cells.more} more habits"), horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
                MoreHabits(cells.more)
                Text("More", GlanceModifier.padding(top = 5.dp), maxLines = 1, style = text(13, medium = true))
            }
        }
    }

    private companion object {
        const val SIDE = 16
    }
}

class DayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = DayWidget()
}

class NowWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = NowWidget()
}

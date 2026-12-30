package com.vuhpquang.zentask.android

import com.vuhpquang.zentask.calendar.CalendarEntry
import com.vuhpquang.zentask.habits.HabitRow
import com.vuhpquang.zentask.habits.isAvoid
import com.vuhpquang.zentask.model.Task
import com.vuhpquang.zentask.tasks.ScheduleItem
import com.vuhpquang.zentask.tasks.TaskRow
import com.vuhpquang.zentask.tasks.TodayBoard
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor

/*
 * What the two large widgets ([DayWidget], [NowWidget]) show. Pure, unit tested (`DayWidgetTest`): lengths are plain
 * numbers in dp, minutes are counted from today's midnight.
 */

private const val MINUTE = 60_000L
private const val DAY = 24 * 60
/** A task with a time but no length counts as half an hour, like in the Calendar. */
private const val POINT = 30

/** A task, or an event of the calendar. */
data class DayLine(
    val id: String,
    val title: String,
    val isTask: Boolean,
    val priority: Int = 0,
    /** `#RRGGBB` of the calendar or the task's list. */
    val color: String? = null,
    /** The real times (an event that began yesterday keeps its start); null = no hour. */
    val start: Long? = null,
    val end: Long? = null,
    /** The day an overdue task was for. */
    val day: LocalDate? = null,
) {
    /** When it stops being "now". */
    val over: Long get() = maxOf(end ?: 0, (start ?: 0) + if ((end ?: 0) > (start ?: 0)) 0 else POINT * MINUTE)
}

/** A row of a list: something to do, the words above some of them, or how many there is no room for. */
sealed interface DayRow {
    enum class Kind { Overdue, Earlier, AnyTime, Tomorrow }
    data class Caption(val kind: Kind, val count: Int) : DayRow
    /** "Nothing left for today". */
    data object Clear : DayRow
    data class Line(val line: DayLine, val overdue: Boolean = false, val allDay: Boolean = false) : DayRow
    data class More(val count: Int, val overdue: Boolean) : DayRow
}

/** The big card of [NowWidget]. */
sealed interface NowCard {
    data class On(val line: DayLine, val others: List<DayLine>) : NowCard
    /** Nothing on: until the next thing, or null = for the rest of today with [left] tasks that have no hour or missed it. */
    data class Free(val until: Long?, val left: Int) : NowCard
    data class Clear(val done: Int) : NowCard
}

/** Today at the moment [now]. [timed] is in time order. */
class DayGlance(
    val now: Long, val zone: ZoneId, val overdue: List<DayLine>, val allDay: List<DayLine>, val timed: List<DayLine>, val anyTime: List<DayLine>,
    val tomorrow: List<DayLine>, val habits: List<HabitRow>, val done: Int,
) {
    val date: LocalDate = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val minute: Int = Instant.ofEpochMilli(now).atZone(zone).toLocalTime().let { it.hour * 60 + it.minute }
    val habitsLeft: Int get() = habits.count { !it.doneToday }

    /** Every task of today is ticked and every event is over (an all-day one doesn't count). */
    val nothingLeft: Boolean get() = overdue.isEmpty() && anyTime.isEmpty() && timed.none { it.isTask || it.over > now }

    /** Open tasks whose time is above the first hour shown, where nobody can scroll to. */
    fun earlier(firstHour: Int): List<DayLine> {
        val from = date.atTime(LocalTime.of(firstHour, 0)).atZone(zone).toInstant().toEpochMilli()
        return timed.filter { it.isTask && it.over <= from }
    }

    private fun part(kind: DayRow.Kind, lines: List<DayLine>): List<DayRow> =
        if (lines.isEmpty()) emptyList() else listOf(DayRow.Caption(kind, lines.size)) + lines.map { DayRow.Line(it, overdue = kind == DayRow.Kind.Overdue || kind == DayRow.Kind.Earlier) }

    /** The list beside the hours, which start at [firstHour]: what isn't in them. Tomorrow when that is nothing. */
    fun sideList(firstHour: Int, limit: Int): List<DayRow> {
        val rows = part(DayRow.Kind.Overdue, overdue) + part(DayRow.Kind.Earlier, earlier(firstHour)) + part(DayRow.Kind.AnyTime, anyTime)
        return cut(rows.ifEmpty { listOfNotNull(DayRow.Clear.takeIf { nothingLeft }) + part(DayRow.Kind.Tomorrow, tomorrow) }, limit)
    }

    /** Everything in one list: a few overdue tasks, then today. Never more than [limit] rows. */
    fun oneList(limit: Int): List<DayRow> {
        if (nothingLeft) return cut(allDay.map { DayRow.Line(it, allDay = true) } + DayRow.Clear + part(DayRow.Kind.Tomorrow, tomorrow), limit)
        val shown = if (overdue.size <= OVERDUE_SHOWN + 1) overdue.size else OVERDUE_SHOWN
        val rows = overdue.take(shown).map { DayRow.Line(it, overdue = true) } +
            listOfNotNull((overdue.size - shown).takeIf { it > 0 }?.let { DayRow.More(it, overdue = true) }) +
            allDay.map { DayRow.Line(it, allDay = true) } +
            timed.filter { it.isTask || it.over > now }.map { DayRow.Line(it, overdue = it.over <= now) } +
            anyTime.map { DayRow.Line(it) }
        return cut(rows, limit)
    }

    fun next(): List<DayLine> = timed.filter { it.start!! > now }

    /** What is on besides the card, then what comes. */
    val coming: List<DayLine> get() = (card() as? NowCard.On)?.others.orEmpty() + next()

    fun card(): NowCard {
        // Of several things at once the one that began last says best what is going on.
        val on = timed.filter { it.start!! <= now && now < it.over }.sortedWith(compareBy({ -it.start!! }, { it.over }))
        if (on.isNotEmpty()) return NowCard.On(on.first(), on.drop(1))
        if (nothingLeft) return NowCard.Clear(done)
        return NowCard.Free(next().firstOrNull()?.start, overdue.size + anyTime.size + timed.count { it.isTask && it.over <= now })
    }

    companion object {
        /** Overdue tasks in the one-column list; with more, today itself would be out of sight. */
        private const val OVERDUE_SHOWN = 2
        /** Lines of tomorrow, shown once today is empty. */
        private const val TOMORROW = 10

        private fun cut(rows: List<DayRow>, limit: Int): List<DayRow> =
            if (rows.size <= limit) rows else rows.take(limit - 1) + DayRow.More(rows.drop(limit - 1).sumOf { if (it is DayRow.Line) 1 else (it as? DayRow.More)?.count ?: 0 }, overdue = false)

        /** [tomorrow] is the board of the day after; [dayOf] gives the day an overdue task was for. */
        fun of(board: TodayBoard, tomorrow: TodayBoard?, now: Long, zone: ZoneId, dayOf: (Task) -> LocalDate?): DayGlance {
            val (long, timed) = parts(board, Instant.ofEpochMilli(now).atZone(zone).toLocalDate(), zone)
            val next = tomorrow?.let { t -> parts(t, Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(1), zone).let { (l, h) -> l + h + t.anyTime.map(::line) } }
            return DayGlance(
                now, zone, board.overdue.map { line(it).copy(day = dayOf(it.task)) }, long, timed, board.anyTime.map(::line), next.orEmpty().take(TOMORROW),
                board.habits.filter { !it.habit.isAvoid }, board.doneToday.size,
            )
        }

        /** What is all day (also an event that began before this day and ends after it), and what has its hours. */
        private fun parts(board: TodayBoard, day: LocalDate, zone: ZoneId): Pair<List<DayLine>, List<DayLine>> {
            val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
            val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val (long, timed) = board.schedule.partition { it.start <= from && it.end >= to }
            return board.allDay.map(::line) + long.map { line(it).copy(start = null, end = null) } to timed.map(::line)
        }

        private fun name(s: String) = s.ifBlank { "Untitled" }
        private fun line(r: TaskRow) = DayLine(r.task.id, name(r.task.title), isTask = true, priority = r.task.priority)
        private fun line(e: CalendarEntry) = DayLine(e.id, name(e.title), isTask = false, color = e.color)
        private fun line(s: ScheduleItem) = DayLine(s.id, name(s.title), s.isTask, s.row?.task?.priority ?: 0, s.color, s.start, s.end)
    }
}

/** [line]'s part of [day] in minutes after midnight. */
private fun DayLine.minutes(day: LocalDate, zone: ZoneId): IntRange {
    fun minute(ms: Long): Int = Instant.ofEpochMilli(ms).atZone(zone).let { t ->
        when { t.toLocalDate() < day -> 0; t.toLocalDate() > day -> DAY; else -> t.hour * 60 + t.minute }
    }
    return minute(start!!)..minute(over)
}

/** Things that overlap, with the column each one gets: the first that is free. */
private class Cluster(val lines: MutableList<Placed> = mutableListOf()) {
    val columns: Int get() = lines.maxOf { it.column } + 1
}

private class Placed(val line: DayLine, val from: Int, val to: Int, val column: Int)

/** [spans] = line, first and last minute. */
private fun clusters(spans: List<Triple<DayLine, Int, Int>>): List<Cluster> {
    val out = mutableListOf<Cluster>()
    var end = -1
    val ends = mutableListOf<Int>()
    for ((line, from, to) in spans.sortedWith(compareBy({ it.second }, { it.second - it.third }))) {
        if (from >= end) { out += Cluster(); ends.clear() }
        val column = ends.indexOfFirst { it <= from }.takeIf { it >= 0 } ?: ends.size.also { ends += 0 }
        ends[column] = to
        out.last().lines += Placed(line, from, to, column)
        end = maxOf(end, to)
    }
    return out
}

/** A block of the hours: [line], or [more] things that don't fit beside the others. */
data class HourBlock(val line: DayLine?, val top: Float, val height: Float, val column: Int, val columns: Int, val more: Int = 0)

object DayHours {
    /** Between a block and the next one. */
    private const val GAP = 2f

    /**
     * The first hour of the column. A widget can't be scrolled for the owner, so it starts one hour before now, or earlier when
     * the rest of the day wouldn't fill the [shown] hours there is room for.
     */
    fun first(nowMinute: Int, shown: Float): Int = minOf(nowMinute / 60 - 1, floor(24 - shown).toInt()).coerceIn(0, 23)

    /**
     * Where [lines] go below the line of [firstHour], one hour being [hour] high. A block is never lower than [least] (one line of
     * text) and grows to [short] while nothing is in its way.
     */
    fun blocks(lines: List<DayLine>, day: LocalDate, zone: ZoneId, firstHour: Int, hour: Float, least: Float, short: Float, maxColumns: Int): List<HourBlock> {
        val from = firstHour * 60
        val lowest = ceil((least + GAP) / hour * 60).toInt()
        fun y(minute: Int) = (minute - from) * hour / 60
        val clusters = clusters(lines.mapNotNull { line ->
            val part = line.minutes(day, zone)
            if (part.last <= from) return@mapNotNull null
            val start = maxOf(part.first, from).coerceAtMost(DAY - lowest)
            Triple(line, start, maxOf(part.last, start + lowest))
        })
        return clusters.flatMapIndexed { i, c ->
            val below = clusters.getOrNull(i + 1)?.lines?.minOf { it.from } ?: DAY
            val columns = minOf(c.columns, maxColumns)
            val (fit, rest) = c.lines.partition { c.columns <= maxColumns || it.column < columns - 1 }
            fit.map { p ->
                val free = c.lines.filter { it.column == p.column && it.from >= p.to }.minOfOrNull { it.from } ?: below
                val height = y(p.to) - y(p.from) - GAP
                HourBlock(p.line, y(p.from), height.coerceAtLeast(minOf(short, y(free) - y(p.from) - GAP)), p.column, columns)
            } + if (rest.isEmpty()) emptyList() else {
                val top = rest.minOf { it.from }
                listOf(HourBlock(null, y(top), y(rest.maxOf { it.to }) - y(top) - GAP, columns - 1, columns, rest.size))
            }
        }
    }
}

/** The whole day as one bar, [from] to [to] o'clock: 8 to 22, or longer when something is on (or it is) earlier or later. */
class DayRibbon(val from: Int, val to: Int, val pieces: List<Piece>, /** Minutes after midnight. */ val now: Int) {
    /** Minutes after midnight; things that overlap lie in [lanes] above each other. */
    data class Piece(val line: DayLine, val start: Int, val end: Int, val lane: Int, val lanes: Int)

    /** The hours written under the bar when it is [width] wide and a [label] needs so much of it. Those at the ends stand inside the bar. */
    fun ticks(width: Float, label: Float): List<Int> {
        val hour = width / (to - from)
        val step = listOf(2, 4, 6).firstOrNull { it * hour >= label * 1.5f + 4 } ?: 12
        return (from..to step step).toList()
    }

    companion object {
        fun of(lines: List<DayLine>, now: Long, zone: ZoneId): DayRibbon {
            val at = Instant.ofEpochMilli(now).atZone(zone)
            val minute = at.hour * 60 + at.minute
            val spans = lines.map { l -> l.minutes(at.toLocalDate(), zone).let { Triple(l, it.first, it.last) } }.filter { it.third > it.second }
            val from = minOf(8, at.hour, (spans.minOfOrNull { it.second } ?: DAY) / 60)
            val to = maxOf(22, at.hour + 1, ceil((spans.maxOfOrNull { it.third } ?: 0) / 60.0).toInt())
            return DayRibbon(from, to, clusters(spans).flatMap { c -> c.lines.map { Piece(it.line, it.from, it.to, it.column, c.columns) } }, minute)
        }
    }
}

/**
 * What of [NowWidget] fits: beside each other ([wide]) or one below the other. Heights in dp, 0 = left out; what is left over
 * lies between the parts. [rows] = whole rows of what comes next; the rest of them scrolls.
 */
data class NowFit(val wide: Boolean, val card: Float, val rows: Int, val ribbon: Float, val habits: Float) {
    /** The ribbon with the now mark sticking out above and the hours below it. */
    fun ribbonRoom(label: Float): Float = if (ribbon > 0) RIBBON_OUT + ribbon + RIBBON_GAP + label else 0f

    companion object {
        /** Above and below everything. */
        const val PADDING = 26f
        const val RIBBON_OUT = 6f
        const val RIBBON_GAP = 5f
        private const val GAP = 8f
        private const val STRIP = 56f
        /** The lowest card, of the one with all its lines. */
        private const val LOW = 0.72f
        private const val WIDE_CARD = 192f
        private const val AIR = 35f

        /** [card] = the height of a card with all its lines, [row] = a row of the list, [head] = the words above it when [wide], [ribbonLabel] and [habitName] = a line of those words at the device's font size. */
        fun of(width: Float, height: Float, card: Float, row: Float, head: Float, ribbonLabel: Float, habitName: Float, habits: Boolean): NowFit {
            val room = height - PADDING
            val ribbon = { bar: Float -> RIBBON_OUT + bar + RIBBON_GAP + ribbonLabel }
            if (width >= 600) {
                val named = if (habits) 66 + habitName else 0f
                val top = room - ribbon(44f) - named - 2 * GAP
                // As drawn, some of the space that is left lies between the parts; a higher widget gives the rest to the card.
                if (top >= 150) return (if (top <= WIDE_CARD) top else maxOf(WIDE_CARD, top - AIR)).let { NowFit(true, it, ((it - head) / row).toInt().coerceAtLeast(1), 44f, named) }
            }
            val low = card * LOW
            val strip = if (habits && room >= low + GAP + STRIP) STRIP else 0f
            var left = room - strip - if (strip > 0) GAP else 0f
            val next = left >= low + GAP + row
            if (next) left -= row + GAP
            val bar = left >= low + GAP + ribbon(32f)
            if (bar) left -= ribbon(32f) + GAP
            val shown = if (next) left.coerceAtMost(card) else left
            return NowFit(false, shown, if (next) 1 + ((left - shown) / row).toInt() else 0, if (bar) 32f else 0f, strip)
        }
    }
}

/** The habits of a strip with a fixed number of cells. */
class HabitCells(val shown: List<HabitRow>, /** How many are left out; they share the last cell. */ val more: Int) {
    companion object {
        /** All of them, or the ones still to do first; always in the owner's order. */
        fun pick(habits: List<HabitRow>, cells: Int): HabitCells {
            if (habits.size <= cells) return HabitCells(habits, 0)
            val room = (cells - 1).coerceAtLeast(0)
            val keep = habits.sortedBy { it.doneToday }.take(room).mapTo(HashSet()) { it.habit.id }
            return HabitCells(habits.filter { it.habit.id in keep }, habits.size - room)
        }
    }
}

/** When the now line and the Now card are out of date. */
object WidgetClock {
    private const val STEP = 15
    /** At night the line stands still; only something that begins or ends moves the widgets. */
    private const val NIGHT_FROM = 23 * 60
    private const val NIGHT_TO = 6 * 60

    /** The next moment to draw again: something of today begins or ends, a quarter of an hour, or a new day. */
    fun next(now: Long, timed: List<DayLine>, zone: ZoneId): Long {
        val at = Instant.ofEpochMilli(now).atZone(zone)
        val midnight = at.toLocalDate().plusDays(1).atStartOfDay(zone)
        val minute = at.hour * 60 + at.minute
        val step = when {
            minute >= NIGHT_FROM -> midnight
            minute < NIGHT_TO -> at.toLocalDate().atTime(NIGHT_TO / 60, 0).atZone(zone)
            else -> at.withSecond(0).withNano(0).plusMinutes((STEP - minute % STEP).toLong())
        }.toInstant().toEpochMilli()
        val edges = timed.flatMap { listOf(it.start!!, it.over) }.filter { it > now }
        return minOf(step, midnight.toInstant().toEpochMilli(), edges.minOrNull() ?: Long.MAX_VALUE)
    }
}

/** Times as the device writes them. */
class ClockWords(val is24: Boolean, locale: Locale, private val zone: ZoneId) {
    private val full = DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm a", locale)
    private val bare = DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm", locale)
    private val hours = DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h a", locale)

    private fun time(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalTime()

    fun at(ms: Long): String = time(ms).format(full)

    /** "10:00 – 11:00", "1:00 – 2:30 PM", "11:30 AM – 1:00 PM". */
    fun span(from: Long, to: Long): String {
        if (to <= from) return at(from)
        val sameHalf = !is24 && time(from).hour / 12 == time(to).hour / 12 && to - from < 12 * 60 * MINUTE
        return "${time(from).format(if (sameHalf) bare else full)} – ${at(to)}"
    }

    /** A full hour, 24 being the end of the day. */
    fun hour(h: Int): String = LocalTime.of(h % 24, 0).format(hours)
}

package com.vuhpquang.zentask.tasks

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** A suggested time for a task without one. Nothing is saved until the owner accepts it. */
data class SuggestedSlot(val row: TaskRow, val start: Long, val end: Long) {
    val taskId: String get() = row.task.id
    val minutes: Int get() = ((end - start) / 60_000).toInt()

    fun at(start: Long, end: Long): SuggestedSlot = copy(start = start, end = maxOf(end, start + TimelineSuggest.STEP * 60_000L))
}

/** Where today's "Any time" tasks could go. Pure. */
object TimelineSuggest {
    const val STEP = 15
    /** A timed task without a length is drawn, and kept free, as half an hour (`CalendarQueries.TASK_MINUTES`). */
    private const val POINT_MINUTES = 30
    private const val DAY = 24 * 60

    /**
     * The earliest free slot today for each Any time task, highest priority first: from the next quarter of an hour,
     * inside the hours of the task's list, clear of events, timed tasks, lunch and the slots given before it. A task
     * that doesn't fit gets none.
     */
    fun plan(board: TodayBoard, prefs: TimelinePrefs, now: Instant, zone: TimeZone): List<SuggestedSlot> = plan(board, prefs, now, zone, null)

    /**
     * One task for the hours from [from] to [to] (Nightgrain's best hours): the highest priority first, the first free slot
     * that lies wholly inside them. Null when nothing fits.
     */
    fun inside(board: TodayBoard, prefs: TimelinePrefs, from: Long, to: Long, now: Instant, zone: TimeZone): SuggestedSlot? =
        plan(board, prefs, now, zone, from to to).firstOrNull()

    private fun plan(board: TodayBoard, prefs: TimelinePrefs, now: Instant, zone: TimeZone, only: Pair<Long, Long>?): List<SuggestedSlot> {
        val local = now.toLocalDateTime(zone)
        val today = local.date
        val dayStart = today.atStartOfDayIn(zone).toEpochMilliseconds()
        val dayEnd = today.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone).toEpochMilliseconds()
        fun minute(ms: Long): Int = when {
            ms <= dayStart -> 0
            ms >= dayEnd -> DAY
            else -> Instant.fromEpochMilliseconds(ms).toLocalDateTime(zone).time.let { it.hour * 60 + it.minute }
        }
        fun millis(m: Int): Long = if (m >= DAY) dayEnd else LocalDateTime(today, LocalTime(m / 60, m % 60)).toInstant(zone).toEpochMilliseconds()

        val busy = board.schedule.map { item ->
            minute(item.start) to minute(maxOf(item.end, if (item.end <= item.start) item.start + POINT_MINUTES * 60_000L else item.end))
        }.toMutableList()
        if (prefs.keepLunch) busy += prefs.lunchFrom to prefs.lunchTo
        val nowMinute = local.hour * 60 + local.minute
        val first = (nowMinute + STEP - 1) / STEP * STEP
        val length = prefs.suggestMinutes.coerceAtLeast(STEP)
        val earliest = only?.let { minute(it.first) } ?: 0
        val latest = only?.let { minute(it.second) } ?: DAY

        return board.anyTime.filter { it.task.isOpen }.sortedByDescending { it.task.priority }.mapNotNull { row ->
            val hours = prefs.hoursFor(row.task.projectId)
            if (today.dayOfWeek.isoDayNumber !in hours.days) return@mapNotNull null
            var at = maxOf(first, (maxOf(hours.from, earliest) + STEP - 1) / STEP * STEP)
            while (at + length <= minOf(hours.to, latest)) {
                val end = at + length
                if (busy.none { (from, to) -> at < to && end > from }) {
                    busy += at to end
                    return@mapNotNull SuggestedSlot(row, millis(at), millis(end))
                }
                at += STEP
            }
            null
        }
    }

    /** Drops suggestions whose task got a time, was finished or left today meanwhile; the others stay where they are. */
    fun stillOpen(slots: List<SuggestedSlot>, board: TodayBoard): List<SuggestedSlot> {
        val rows = board.anyTime.associateBy { it.task.id }
        return slots.mapNotNull { s -> rows[s.taskId]?.takeIf { it.task.isOpen }?.let { s.copy(row = it) } }
    }
}

/** Part of a day in minutes after midnight. */
data class MinuteSpan(val start: Int, val end: Int) {
    val minutes: Int get() = end - start

    /** "10:00 – 11:00 · 1 h". */
    fun label(): String = "${Durations.clock(start)} – ${Durations.clock(end)} · ${Durations.label(minutes)}"
}

/** Dragging a block or one of its edges, in quarter-hour steps; never shorter than one step, never past the day. */
object SpanDrag {
    private const val DAY = 24 * 60
    private const val STEP = TimelineSuggest.STEP

    private fun snap(m: Double): Int = kotlin.math.floor(m / STEP + 0.5).toInt() * STEP

    fun move(span: MinuteSpan, delta: Double): MinuteSpan {
        val length = span.minutes
        val start = snap(span.start + delta).coerceIn(0, (DAY - length).coerceAtLeast(0))
        return MinuteSpan(start, start + length)
    }

    fun start(span: MinuteSpan, delta: Double): MinuteSpan =
        MinuteSpan(snap(span.start + delta).coerceIn(0, maxOf(0, span.end - STEP)), span.end)

    fun end(span: MinuteSpan, delta: Double): MinuteSpan =
        MinuteSpan(span.start, snap(span.end + delta).coerceIn(minOf(DAY, span.start + STEP), DAY))
}

/** The Suggestions of Today: open tasks without a date, from every list. */
object TaskSuggestions {
    const val PAGE = 7

    /** One filter chip: a list that has suggestions. */
    data class ListChoice(val id: String, val name: String, val color: String?, val count: Int)

    /** High priority first, then the order of the lists. */
    fun rows(index: TaskIndex, now: Instant, zone: TimeZone): List<TaskRow> =
        index.rows(TaskFilter.Smart(SmartList.ALL), now, zone)
            .filter { it.task.isOpen && it.task.startDate == null && it.task.dueDate == null }
            .sortedByDescending { it.task.priority }

    fun lists(rows: List<TaskRow>, index: TaskIndex): List<ListChoice> {
        val projects = index.projects.associateBy { it.id }
        return rows.groupBy { it.task.projectId }.map { (id, rs) -> ListChoice(id, rs.first().projectName, projects[id]?.color, rs.size) }
            .sortedWith(compareBy({ projects[it.id]?.isInbox != true }, { projects[it.id]?.sortOrder ?: Long.MAX_VALUE }, { it.name }))
    }

    /** [PAGE] rows of [projectId] (null = all lists); each refresh ([turn]) shows the next ones, then starts over. */
    fun page(rows: List<TaskRow>, projectId: String?, turn: Int): List<TaskRow> {
        val shown = if (projectId == null) rows else rows.filter { it.task.projectId == projectId }
        if (shown.size <= PAGE) return shown
        val pages = (shown.size + PAGE - 1) / PAGE
        return shown.drop(turn.mod(pages) * PAGE).take(PAGE)
    }
}

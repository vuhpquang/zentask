package com.vuhpquang.zentask.tasks

import com.vuhpquang.zentask.calendar.CalendarDay
import com.vuhpquang.zentask.calendar.CalendarEntry
import com.vuhpquang.zentask.habits.CountdownCard
import com.vuhpquang.zentask.habits.HabitRow
import com.vuhpquang.zentask.model.Priority
import com.vuhpquang.zentask.model.Task
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * One line of Today's Schedule: a calendar event or a timed task, in time order. [row] is set for tasks,
 * [entry] for events. [start]/[end] are the real times (an event that began yesterday keeps its start).
 */
data class ScheduleItem(
    val id: String,
    val start: Long,
    val end: Long,
    val title: String,
    /** `#RRGGBB`: the calendar's colour for events, the list's colour for tasks; null = default. */
    val color: String?,
    val location: String,
    val row: TaskRow?,
    val entry: CalendarEntry?,
) {
    val isTask: Boolean get() = row != null
}

/**
 * The Today screen (spec 2026-12-19-ui-revamp §3): today's habits, the Schedule (events and timed tasks),
 * Any time (today's tasks without a time) and Overdue (open tasks dated before today), plus the header counts.
 */
data class TodayBoard(
    val habits: List<HabitRow>,
    /** All-day events and countdowns of today, shown above the timed schedule. */
    val allDay: List<CalendarEntry>,
    val schedule: List<ScheduleItem>,
    val anyTime: List<TaskRow>,
    val overdue: List<TaskRow>,
    /** "Pick for today": Coming up this week, Important without a date, Inbox without a date (a few each). */
    val picks: List<TaskSection> = emptyList(),
    /** Tasks completed today, latest first. */
    val doneToday: List<Task> = emptyList(),
    /** The next countdowns (today or later), soonest first. */
    val countdowns: List<CountdownCard> = emptyList(),
) {
    val eventCount: Int get() = allDay.count { it.kind == "event" } + schedule.count { !it.isTask }
    val taskCount: Int get() = schedule.count { it.isTask } + anyTime.size
    val habitsLeft: Int get() = habits.count { !it.doneToday }

    companion object {
        /** Rows shown per "Pick for today" group, and countdowns shown. */
        const val PICKS = 4
        const val COUNTDOWNS = 4

        /**
         * Pure: [day] is today's calendar content (events of visible calendars; its tasks and habits are ignored,
         * they come from [index] and [habits] so calendar filters never hide a task from Today).
         */
        fun build(index: TaskIndex, day: CalendarDay?, habits: List<HabitRow>, now: Instant, zone: TimeZone, countdowns: List<CountdownCard> = emptyList()): TodayBoard {
            val today = now.toLocalDateTime(zone).date
            val colours = index.projects.associate { it.id to it.color }
            val rows = index.rows(TaskFilter.Smart(SmartList.TODAY), now, zone)
            val overdue = rows.filter { r -> index.day(r.task, zone)?.let { it < today } == true }
            val todays = rows.filter { r -> index.day(r.task, zone) == today }
            val timed = todays.filter { !it.task.isAllDay && (it.task.startDate ?: it.task.dueDate) != null }
            val anyTime = todays.filter { it !in timed }
            val events = day?.timed.orEmpty().map { it.entry }.filter { it.kind == "event" }
            val schedule = (
                events.map { ScheduleItem(it.id, it.start, it.end, it.title, it.color, it.location, null, it) } +
                    timed.map { r ->
                        val start = r.task.startDate ?: r.task.dueDate!!
                        val end = r.task.dueDate?.takeIf { r.task.startDate != null && it > start } ?: start
                        ScheduleItem(r.task.id, start, end, r.task.title, colours[r.task.projectId], "", r, null)
                    }
                ).sortedWith(compareBy({ it.start }, { it.isTask }, { it.title }))
            val allDay = day?.allDay.orEmpty().filter { it.kind == "event" || it.kind == "countdown" }
            val todaysHabits = habits.filter { !it.archived && (it.dueToday || it.doneToday) }
            val plan = index.dayPlan(now, zone, PICKS).filter { it.key != "plan:overdue" }
            val inbox = index.rows(TaskFilter.Smart(SmartList.INBOX), now, zone)
                .filter { it.task.startDate == null && it.task.dueDate == null && it.task.priority != Priority.HIGH }
                .take(PICKS)
            val picks = plan + listOfNotNull(inbox.takeIf { it.isNotEmpty() }?.let { TaskSection("Inbox", it, key = "plan:inbox") })
            val doneToday = index.allTasks.filter { t ->
                t.isDone && t.trashedAt == null && t.completedAt?.let { Instant.fromEpochMilliseconds(it).toLocalDateTime(zone).date == today } == true
            }.sortedByDescending { it.completedAt }
            val soon = countdowns.filter { it.countdown.archivedAt == null && !it.countdown.deleted && it.daysLeft >= 0 }.sortedBy { it.daysLeft }.take(COUNTDOWNS)
            return TodayBoard(todaysHabits, allDay, schedule, anyTime, overdue, picks, doneToday, soon)
        }
    }
}

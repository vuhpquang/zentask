package com.vuhpquang.zentask.tasks

import com.vuhpquang.zentask.calendar.CalendarDay
import com.vuhpquang.zentask.calendar.CalendarEntry
import com.vuhpquang.zentask.calendar.PlacedEntry
import com.vuhpquang.zentask.habits.HabitRow
import com.vuhpquang.zentask.habits.HabitStats
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.model.Project
import com.vuhpquang.zentask.model.Task
import com.vuhpquang.zentask.model.TaskStatus
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals

class TodayBoardTest {
    private val zone = TimeZone.of("Asia/Ho_Chi_Minh")
    private fun ms(s: String) = LocalDateTime.parse(s).toInstant(zone).toEpochMilliseconds()
    private val now = LocalDateTime.parse("2026-12-21T10:00").toInstant(zone)
    private val projects = listOf(Project(id = "inbox", name = "Inbox", isInbox = true), Project(id = "work", name = "Works", color = "#5F8FE0"))

    private fun t(id: String, due: String? = null, allDay: Boolean = false, start: String? = null, status: Int = 0, project: String = "inbox") =
        Task(id = id, title = id, projectId = project, status = status, dueDate = due?.let(::ms), startDate = start?.let(::ms), isAllDay = allDay)

    private fun event(id: String, from: String, to: String) = CalendarEntry(id, "event", id, ms(from), ms(to), false, "#7C9FD8")

    private fun habit(id: String, due: Boolean, done: Boolean, archived: Boolean = false) =
        HabitRow(Habit(id = id, name = id), HabitStats(0, 0, 0, "days"), "Every day", emptySet(), emptyMap(), 0.0, done, due, archived)

    private fun board(vararg tasks: Task, events: List<CalendarEntry> = emptyList(), allDay: List<CalendarEntry> = emptyList(), habits: List<HabitRow> = emptyList()): TodayBoard {
        val index = TaskIndex(tasks.toList(), projects, emptyList(), emptyList(), emptyList())
        val day = CalendarDay(ms("2026-12-21T00:00"), allDay, events.map { PlacedEntry(it, 0, 0, 0, 1) })
        return TodayBoard.build(index, day, habits, now, zone)
    }

    @Test
    fun splitsTodayIntoScheduleAnyTimeAndOverdue() {
        val b = board(
            t("review", "2026-12-21T15:00", start = "2026-12-21T14:00", project = "work"),
            t("cv", "2026-12-21T00:00", allDay = true),
            t("photos", "2026-12-12T00:00", allDay = true),
            t("tomorrow", "2026-12-22T09:00"),
            t("done", "2026-12-21T08:00", status = TaskStatus.COMPLETED),
            t("nodate"),
            events = listOf(event("meeting", "2026-12-21T09:30", "2026-12-21T10:00"), event("standup", "2026-12-21T14:00", "2026-12-21T14:15")),
        )
        assertEquals(listOf("meeting", "standup", "review"), b.schedule.map { it.id })
        assertEquals("#5F8FE0", b.schedule.last().color)
        assertEquals(ms("2026-12-21T15:00"), b.schedule.last().end)
        assertEquals(listOf("cv"), b.anyTime.map { it.task.id })
        assertEquals(listOf("photos"), b.overdue.map { it.task.id })
        assertEquals(2, b.eventCount)
        assertEquals(2, b.taskCount)
    }

    @Test
    fun aTimedTaskWhoseTimePassedStaysInTheSchedule() {
        val b = board(t("early", "2026-12-21T07:00"))
        assertEquals(listOf("early"), b.schedule.map { it.id })
        assertEquals(emptyList(), b.overdue)
    }

    @Test
    fun onlyEventsComeFromTheCalendarDay() {
        // The calendar's own task and habit entries are ignored: tasks come from the index, habits from the rows.
        val b = board(events = listOf(CalendarEntry("x", "task", "x", ms("2026-12-21T09:00"), ms("2026-12-21T09:30"), false, null), event("e", "2026-12-21T11:00", "2026-12-21T12:00")),
            allDay = listOf(CalendarEntry("h", "habit", "h", ms("2026-12-21T00:00"), ms("2026-12-22T00:00"), true, null), CalendarEntry("off", "event", "Office", ms("2026-12-21T00:00"), ms("2026-12-22T00:00"), true, null)))
        assertEquals(listOf("e"), b.schedule.map { it.id })
        assertEquals(listOf("off"), b.allDay.map { it.id })
        assertEquals(2, b.eventCount)
    }

    @Test
    fun habitsDueOrDoneTodayNotArchived() {
        val b = board(habits = listOf(habit("watch", due = true, done = false), habit("pmp", due = false, done = true), habit("later", due = false, done = false), habit("old", due = true, done = false, archived = true)))
        assertEquals(listOf("watch", "pmp"), b.habits.map { it.habit.id })
        assertEquals(1, b.habitsLeft)
    }

    @Test
    fun suggestionsDoneTodayAndCountdowns() {
        val done = Task(id = "d", title = "d", status = TaskStatus.COMPLETED, completedAt = ms("2026-12-21T08:00"))
        val old = Task(id = "o", title = "o", status = TaskStatus.COMPLETED, completedAt = ms("2026-12-20T08:00"))
        val index = TaskIndex(listOf(done, old, t("soon", "2026-12-23T09:00"), t("inbox"), t("big", project = "work").copy(priority = 5)),
            projects, emptyList(), emptyList(), emptyList())
        val cd = { id: String, days: Int -> com.vuhpquang.zentask.habits.CountdownCard(com.vuhpquang.zentask.model.Countdown(id = id, name = id), 0, days, -1) }
        val b = TodayBoard.build(index, null, emptyList(), now, zone, listOf(cd("trip", 12), cd("past", -3), cd("bday", 2)))
        assertEquals(listOf("d"), b.doneToday.map { it.id })
        assertEquals(listOf("big", "inbox"), b.suggestions.map { it.task.id }, "undated tasks of every list, high priority first; dated ones are left out")
        assertEquals(listOf("inbox" to 1, "work" to 1), b.suggestionLists.map { it.id to it.count })
        assertEquals(listOf("bday", "trip"), b.countdowns.map { it.countdown.id })
    }

    @Test
    fun listsTurnedOffAreNotSuggested() {
        val index = TaskIndex(listOf(t("a"), t("b", project = "routine")), emptyList(), emptyList(), emptyList(), emptyList())
        val prefs = TimelinePrefs().withSuggestions("routine", false)
        val b = TodayBoard.build(index, null, emptyList(), now, zone, prefs = prefs)
        assertEquals(listOf("a"), b.suggestions.map { it.task.id })
        assertEquals(listOf("inbox"), b.suggestionLists.map { it.id })
        assertEquals(prefs, TimelinePrefs.parse(prefs.encode()))
        assertEquals(TimelinePrefs(), prefs.withSuggestions("routine", true))
    }
}

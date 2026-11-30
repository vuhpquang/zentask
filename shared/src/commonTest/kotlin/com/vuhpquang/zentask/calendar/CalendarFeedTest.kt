package com.vuhpquang.zentask.calendar

import com.vuhpquang.zentask.model.Project
import com.vuhpquang.zentask.model.Task
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CalendarFeedTest {
    private val zone = TimeZone.of("Asia/Ho_Chi_Minh")
    private val today = LocalDate(2026, 11, 30)
    private fun ms(s: String) = LocalDateTime.parse(s).toInstant(zone).toEpochMilliseconds()
    private val projects = listOf(
        Project(id = "inbox", name = "Inbox", isInbox = true),
        Project(id = "work", name = "Work", color = "#3B82F6"),
        Project(id = "gone", name = "Gone", color = "#FF0000", trashedAt = 1),
    )

    private fun build(vararg tasks: Task, projects: List<Project> = this.projects) =
        CalendarFeed.build(tasks.toList(), projects, today, zone)

    @Test
    fun timedTaskBecomesOneItemWithListColour() {
        val f = build(Task(id = "t1", title = "Call", projectId = "work", dueDate = ms("2026-12-02T10:00")))
        val item = f.items.single()
        assertEquals("t1", item.taskId)
        assertEquals("t1@${ms("2026-12-02T10:00")}", item.id)
        assertEquals("work", item.listId)
        assertEquals(ms("2026-12-02T10:00"), item.start)
        assertEquals(ms("2026-12-02T10:30"), item.end)
        assertFalse(item.allDay)
        assertFalse(item.done)
        assertEquals("#3B82F6", f.lists.single { it.id == "work" }.color)
    }

    @Test
    fun multiDayAllDayTaskIsOneItemEndingAtMidnightAfterItsLastDay() {
        val f = build(Task(id = "t2", title = "Trip", startDate = ms("2026-12-03T00:00"), dueDate = ms("2026-12-06T00:00"), isAllDay = true, timeZone = zone.id))
        val item = f.items.single()
        assertTrue(item.allDay)
        assertEquals(ms("2026-12-03T00:00"), item.start)
        assertEquals(ms("2026-12-06T00:00"), item.end)
    }

    @Test
    fun timedTaskCrossingMidnightIsOneItem() {
        val f = build(Task(id = "t3", title = "Night", startDate = ms("2026-12-03T22:00"), dueDate = ms("2026-12-04T02:00")))
        assertEquals(1, f.items.size)
    }

    @Test
    fun dailyRepeatGivesOccurrencesInsideTheWindowOnly() {
        val f = build(Task(id = "r", title = "Stretch", dueDate = ms("2026-11-30T08:00"), repeatRule = "FREQ=DAILY"))
        val first = ms("2026-11-30T08:00")
        val windowStart = ms("2026-08-31T00:00")
        val windowEnd = ms("2027-11-30T00:00") + 86_400_000L
        assertTrue(f.items.size in 360..370, "got ${f.items.size}")
        assertTrue(f.items.all { it.start >= windowStart && it.start < windowEnd })
        assertTrue(f.items.any { it.id == "r@$first" })
        assertEquals(f.items.size, f.items.map { it.id }.toSet().size)
        assertTrue(f.items.all { it.taskId == "r" })
    }

    @Test
    fun completedTaskIsDone() {
        val f = build(Task(id = "d", title = "Done", dueDate = ms("2026-12-01T10:00"), status = 2))
        assertTrue(f.items.single().done)
    }

    @Test
    fun trashedTaskAndTaskInTrashedListAreLeftOut() {
        val f = build(
            Task(id = "a", title = "Trashed", dueDate = ms("2026-12-01T10:00"), trashedAt = 1),
            Task(id = "b", title = "Deleted", dueDate = ms("2026-12-01T11:00")).copy(deleted = true),
            Task(id = "c", title = "In gone list", projectId = "gone", dueDate = ms("2026-12-01T12:00")),
            Task(id = "ok", title = "Fine", dueDate = ms("2026-12-01T13:00")),
        )
        assertEquals(listOf("ok"), f.items.map { it.taskId })
        assertEquals(listOf("inbox", "work"), f.lists.map { it.id }.sorted())
    }

    @Test
    fun taskOutsideTheWindowIsLeftOut() {
        val f = build(Task(id = "old", title = "Old", dueDate = ms("2026-01-01T10:00")), Task(id = "far", title = "Far", dueDate = ms("2028-01-01T10:00")))
        assertTrue(f.items.isEmpty())
    }

    @Test
    fun inboxIsAlwaysAList() {
        val f = build(projects = emptyList())
        assertEquals(listOf("inbox"), f.lists.map { it.id })
    }
}

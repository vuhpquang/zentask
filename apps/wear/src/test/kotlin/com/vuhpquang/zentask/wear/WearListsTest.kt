package com.vuhpquang.zentask.wear

import com.vuhpquang.zentask.model.Project
import com.vuhpquang.zentask.tasks.SmartList
import com.vuhpquang.zentask.tasks.TaskFilter
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WearListsTest {
    private fun p(id: String, name: String, sort: Long = 0, closed: Boolean = false, kind: String = Project.KIND_TASK) =
        Project(id = id, name = name, sortOrder = sort, closed = closed, kind = kind)

    private val inbox = WearList(Project.INBOX_ID, "", "Inbox")

    @Test fun personalAndWorkFirstThenTheRestThenInbox() {
        val lists = WearLists.pick(
            listOf(p("g", "🛒Grocery", 1), p("w", "🏢Works", 2), p("y", "🗓2026 Yearly Goal", 0), p("p", "🏠Personal", 3), Project(id = "inbox", name = "Inbox", isInbox = true)),
        )
        assertEquals(
            listOf(
                WearList("p", "🏠", "Personal", pinned = true), WearList("w", "🏢", "Works", pinned = true),
                WearList("y", "🗓", "2026 Yearly Goal"), WearList("g", "🛒", "Grocery"), inbox,
            ),
            lists,
        )
    }

    @Test fun ignoresArchivedAndNoteLists() {
        val lists = WearLists.pick(listOf(p("old", "Personal (old)", 0, closed = true), p("n", "Work notes", 1, kind = Project.KIND_NOTE), p("p", "personal", 2)))
        assertEquals(listOf("p", Project.INBOX_ID), lists.map { it.id })
        assertEquals(listOf(true, false), lists.map { it.pinned })
    }

    @Test fun inboxAloneWhenThereAreNoLists() {
        assertEquals(listOf(inbox), WearLists.pick(emptyList()))
    }

    @Test fun splitsEmojiFromName() {
        assertEquals(WearList("x", "", "Plain"), WearLists.toWearList(p("x", "Plain")))
        assertEquals(WearList("x", "✈️", "Vacation"), WearLists.toWearList(p("x", "✈️ Vacation")))
    }

    @Test fun dayFilters() {
        assertEquals(TaskFilter.Smart(SmartList.TODAY), WearDay.TODAY.filter)
        assertEquals(TaskFilter.Smart(SmartList.TOMORROW), WearDay.TOMORROW.filter)
        assertNull(WearDay.NONE.filter)
    }
}

class WearLabelsTest {
    private val zone = TimeZone.of("Asia/Ho_Chi_Minh")
    private val now = LocalDateTime(2026, 12, 19, 10, 28).toInstant(zone) // a Saturday
    private fun at(d: Int, h: Int, m: Int = 0) = LocalDateTime(2026, 12, d, h, m).toInstant(zone).toEpochMilliseconds()

    @Test fun dueLabels() {
        assertEquals("Today", WearLabels.due(at(19, 0), allDay = true, now, zone))
        assertEquals("Today · 18:00", WearLabels.due(at(19, 18), allDay = false, now, zone))
        assertEquals("Tomorrow · 17:00", WearLabels.due(at(20, 17), allDay = false, now, zone))
        assertEquals("Wed 23 Dec", WearLabels.due(at(23, 0), allDay = true, now, zone))
        assertEquals("No date", WearLabels.due(null, allDay = true, now, zone))
    }

    @Test fun overdueLabels() {
        val today = LocalDate(2026, 12, 19)
        assertEquals("Yesterday", WearLabels.overdue(LocalDate(2026, 12, 18), today))
        assertEquals("12 days ago", WearLabels.overdue(LocalDate(2026, 12, 7), today))
    }

    @Test fun timeIsZeroPadded() {
        assertEquals("09:05", WearLabels.time(at(19, 9, 5), zone))
    }
}

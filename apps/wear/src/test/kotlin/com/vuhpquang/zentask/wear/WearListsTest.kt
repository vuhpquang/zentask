package com.vuhpquang.zentask.wear

import com.vuhpquang.zentask.model.Project
import com.vuhpquang.zentask.tasks.SmartList
import com.vuhpquang.zentask.tasks.TaskFilter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WearListsTest {
    private fun p(id: String, name: String, sort: Long = 0, closed: Boolean = false, kind: String = Project.KIND_TASK) =
        Project(id = id, name = name, sortOrder = sort, closed = closed, kind = kind)

    @Test fun picksPersonalThenWorkByName() {
        val lists = WearLists.pick(listOf(p("w", "🏢Works", 1), p("g", "🛒Grocery", 2), p("p", "🏠Personal", 3)))
        assertEquals(listOf(WearList("p", "🏠", "Personal"), WearList("w", "🏢", "Works")), lists)
    }

    @Test fun ignoresArchivedAndNoteLists() {
        val lists = WearLists.pick(listOf(p("old", "Personal (old)", 0, closed = true), p("n", "Work notes", 1, kind = Project.KIND_NOTE), p("p", "personal", 2)))
        assertEquals(listOf("p"), lists.map { it.id })
    }

    @Test fun fallsBackToInbox() {
        assertEquals(listOf(WearList(Project.INBOX_ID, "", "Inbox")), WearLists.pick(listOf(p("g", "Grocery"))))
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

package com.vuhpquang.zentask.android

import com.vuhpquang.zentask.model.Project
import kotlin.test.Test
import kotlin.test.assertEquals

class ShortcutsTest {
    private val works = Project(id = "w", name = "🏢 Works", color = "#5B5FE9")
    private val home = Project(id = "h", name = "Personal", color = "#10B981")
    private val gone = Project(id = "g", name = "Old", deleted = true)

    @Test fun addAndTodayComeFirstThenPinnedLists() {
        val plan = Shortcuts.plan(listOf("list.h", "list.w"), listOf(works, home))
        assertEquals(listOf("add", "today", "list.h", "list.w"), plan.map { it.id })
        assertEquals("+ 🏢 Works", plan.last().label)
        assertEquals("w", plan.last().projectId)
    }

    @Test fun deletedOrClosedListsAreLeftOutAndReportedStale() {
        val closed = home.copy(closed = true)
        val pinned = listOf("list.h", "list.g", "list.w", "list.x")
        assertEquals(listOf("add", "today", "list.w"), Shortcuts.plan(pinned, listOf(works, closed, gone)).map { it.id })
        assertEquals(listOf("list.h", "list.g", "list.x"), Shortcuts.stale(pinned, listOf(works, closed, gone)))
    }

    @Test fun atMostFour() {
        val many = (1..6).map { Project(id = "p$it", name = "L$it") }
        assertEquals(4, Shortcuts.plan(many.map { "list.${it.id}" }, many).size)
    }
}

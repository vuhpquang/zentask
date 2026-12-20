package com.vuhpquang.zentask.wear

import com.vuhpquang.zentask.model.Task
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WearTileModelTest {
    private fun row(id: String, label: String? = null) = WearRow(Task(id = id, title = "Task $id"), label)
    private val lists = listOf(
        WearList("p", "🏠", "Personal", pinned = true), WearList("w", "🏢", "Works", pinned = true),
        WearList("y", "🗓", "2026 Yearly Goal"), WearList("r", "🔁", "Routine"), WearList("inbox", "", "Inbox"),
    )

    @Test fun rowsPutOverdueFirstAndStopAtThree() {
        val t = WearToday(overdue = listOf(row("o", "2 days ago")), tasks = listOf(row("a"), row("b", "14:00"), row("c")), lists = lists, doneToday = 3, streak = 5)
        val g = WearGlance.of(t)
        assertEquals(listOf("o", "a", "b"), g.rows.map { it.taskId })
        assertEquals(listOf(true, false, false), g.rows.map { it.overdue })
        assertEquals(4, g.left)
        assertEquals(7, g.total)
        assertEquals(3f / 7, g.progress)
        assertEquals(listOf("p", "w", "y"), g.quickLists.map { it.id })
    }

    @Test fun nextIsTheFirstTimedTaskThenOverdue() {
        val timed = WearGlance.of(WearToday(listOf(row("o", "Yesterday")), listOf(row("a"), row("b", "14:00")), lists, 0))
        assertEquals("Task b", timed.nextTitle)
        assertEquals("Next · 14:00", timed.nextLabel)
        val overdue = WearGlance.of(WearToday(listOf(row("o", "Yesterday")), listOf(row("a")), lists, 0))
        assertEquals("Task o", overdue.nextTitle)
        assertEquals("Overdue", overdue.nextLabel)
        val none = WearGlance.of(WearToday(emptyList(), emptyList(), lists, 2))
        assertNull(none.nextTitle)
        assertEquals(0f, WearGlance.of(WearToday(emptyList(), emptyList(), lists, 0)).progress)
    }

    @Test fun tileTickIsHandledOnce() {
        val id = TileClicks.done("task-1", 1234L)
        assertEquals("task-1", TileClicks.taskToComplete(id, handled = null))
        assertNull(TileClicks.taskToComplete(id, handled = id))
        assertNull(TileClicks.taskToComplete("open", handled = null))
        assertNull(TileClicks.taskToComplete(null, handled = null))
    }
}

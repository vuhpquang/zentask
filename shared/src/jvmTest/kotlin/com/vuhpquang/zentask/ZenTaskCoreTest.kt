package com.vuhpquang.zentask

import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.model.EntityTypes
import com.vuhpquang.zentask.subs.SubDraft
import com.vuhpquang.zentask.subs.SubPlan
import com.vuhpquang.zentask.ticktick.SAMPLE_CSV
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ZenTaskCoreTest {
    @Test
    fun countsReflectImportedData() = kotlinx.coroutines.test.runTest {
        val core = ZenTaskCore(dbPath = null)
        assertEquals(Counts(lists = 0, openTasks = 0, completedTasks = 0, trashedTasks = 0), core.counts())
        val plan = core.importCsv(SAMPLE_CSV)
        assertTrue(plan.created > 0)
        assertEquals(Counts(lists = 2, openTasks = 2, completedTasks = 1, trashedTasks = 0), core.counts())
        assertFalse(core.ticktickHasApiData)
        assertTrue(core.ticktickLastSyncAt != null)
        core.close()
    }

    @Test
    fun tokenIsHeldInMemoryOnly() {
        val core = ZenTaskCore(dbPath = null)
        assertNull(core.token)
        core.token = "abc"
        assertEquals("abc", core.token)
        assertTrue(core.store.list(EntityTypes.preference).isEmpty())
        core.close()
    }

    @Test
    fun viewOptionsAndFiltersPersist() {
        val core = ZenTaskCore(dbPath = null)
        val f = com.vuhpquang.zentask.tasks.TaskFilter.InProject("work")
        assertEquals(com.vuhpquang.zentask.lists.ViewOptions(), core.viewOptions(f))
        core.setViewOptions(f, com.vuhpquang.zentask.lists.ViewOptions(sort = "priority", group = "none"))
        core.setViewOptions(f, com.vuhpquang.zentask.lists.ViewOptions(sort = "title", group = "none"))
        assertEquals("title", core.viewOptions(f).sort)
        val saved = core.saveFilter(null, " Hot ", com.vuhpquang.zentask.lists.FilterRule(priorities = listOf(5)), icon = "🔥")
        assertEquals("Hot", saved.name)
        core.saveFilter(saved.id, "Hotter", com.vuhpquang.zentask.lists.FilterRule(priorities = listOf(5, 3)), icon = null)
        assertEquals(listOf(5, 3), core.filterRule(core.store.get(com.vuhpquang.zentask.model.EntityTypes.filter, saved.id)!!).priorities)
        core.deleteFilter(saved.id)
        assertTrue(core.store.list(com.vuhpquang.zentask.model.EntityTypes.filter).isEmpty())
        core.close()
    }

    @Test
    fun smartListModesPersistWithDefaults() {
        val core = ZenTaskCore(dbPath = null)
        assertEquals("show", core.smartListMode(com.vuhpquang.zentask.tasks.SmartList.TODAY))
        assertEquals("nonempty", core.smartListMode(com.vuhpquang.zentask.tasks.SmartList.TOMORROW))
        core.setSmartListMode(com.vuhpquang.zentask.tasks.SmartList.TODAY, "hide")
        core.setSmartListMode(com.vuhpquang.zentask.tasks.SmartList.TRASH, "nonempty")
        assertEquals("hide", core.smartListMode(com.vuhpquang.zentask.tasks.SmartList.TODAY))
        assertEquals("nonempty", core.smartListMode(com.vuhpquang.zentask.tasks.SmartList.TRASH))
        core.close()
    }

    /** Subscriptions reach Today, the calendar and the notifications; those only where this device wants them, and never as tasks. */
    @Test
    fun subscriptionsReachTodayTheCalendarAndNotifications() = kotlinx.coroutines.test.runTest {
        val core = ZenTaskCore(dbPath = null)
        core.subscriptions.setCurrency("VND")
        val today = core.subscriptions.today()
        val sub = core.subscriptions.actions.create(SubDraft("Netflix", SubPlan(), today))
        val index = core.loadIndex()
        val board = core.todayBoard(index)
        assertEquals(listOf(sub.id), board.renewals.map { it.sub.id })
        assertEquals(0, board.taskCount + board.eventCount + board.allDay.size + board.overdue.size)
        val day = Stamp.date(today)!!.atStartOfDayIn(TimeZone.currentSystemDefault()).toEpochMilliseconds()
        assertEquals(listOf("${sub.id}@$today"), core.calendarDays(day, 1).single().allDay.map { it.id })
        assertTrue(core.plannedReminders(index).none { it.kind.startsWith("sub") })
        core.subscriptions.actions.moveNext(sub.id, core.subscriptions.schedule(sub.id)!!.plan!!, Stamp.of(Stamp.date(today)!!.plus(5, DateTimeUnit.DAY)))
        assertTrue(core.plannedReminders(index, 60, subscriptions = true).any { it.subId == sub.id })
        assertEquals(core.subscriptions.reminders().size, core.plannedReminders(index, 60, subscriptions = true).size)
    }
}

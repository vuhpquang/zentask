package com.vuhpquang.zentask.tasks

import com.vuhpquang.zentask.habits.HabitActions
import com.vuhpquang.zentask.model.EntityTypes
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.model.Task
import com.vuhpquang.zentask.model.TaskStatus
import com.vuhpquang.zentask.store.ZenStore
import com.vuhpquang.zentask.store.createSqlDriver
import com.vuhpquang.zentask.sync.Hlc
import com.vuhpquang.zentask.sync.SyncRecord
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class WidgetRequestsTest {
    private val zone = TimeZone.of("Asia/Ho_Chi_Minh")
    private fun ms(s: String) = LocalDateTime.parse(s).toInstant(zone).toEpochMilliseconds()
    private var wall = ms("2026-12-30T10:00")
    private val store = ZenStore(createSqlDriver(null), wall = { wall })
    private val requests = WidgetRequests(store) { zone }
    private val actions = TaskActions(store, wall = { wall }, zone = { zone })
    private val today = 20261230

    private fun task(id: String = "a", due: String? = "2026-12-30T11:30", rule: String? = null) =
        Task(id = id, title = "Pick up the framed photos", dueDate = due?.let(::ms), repeatRule = rule, timeZone = zone.id).also { store.put(EntityTypes.task, it) }
    private fun get(id: String = "a") = store.get(EntityTypes.task, id)!!
    private fun tick(t: Task, done: Boolean = true, at: Long = wall) =
        WidgetRequest("r", WidgetRequest.TASK, listOf(WidgetRequest.Item(t.id, t.startDate ?: t.dueDate)), done = done, at = at)
    private fun habit(type: String = Habit.TYPE_BOOLEAN, goal: Double = 1.0) =
        Habit(id = "h", name = "Stretch", type = type, goal = goal, step = 1.0, repeatRule = "RRULE:FREQ=DAILY").also { store.put(EntityTypes.habit, it) }
    private fun checkIn(done: Boolean = true, at: Long = wall, day: Int = today) = WidgetRequest("r", WidgetRequest.HABIT, listOf(WidgetRequest.Item("h")), done = done, day = day, at = at)
    private fun habitStatus(day: LocalDate = LocalDate(2026, 12, 30)) = HabitActions(store).checkin("h", day)?.status ?: 0

    /** What another device wrote at [at]. */
    private fun remote(entity: String, id: String, at: Long, vararg fields: Pair<String, JsonPrimitive>) {
        val clock = Hlc(at, 0, "phone").encode()
        store.applyRemote(listOf(SyncRecord(entity, id, fields.toMap(), fields.associate { it.first to clock })))
    }

    @Test
    fun aTickCompletesTheTaskWhenItWasPressed() {
        val t = task()
        val r = tick(t)
        wall += 3 * 3_600_000 // the app opens three hours later
        assertEquals(WidgetOutcome.APPLIED, requests.apply(r))
        assertEquals(TaskStatus.COMPLETED, get().status)
        assertEquals(ms("2026-12-30T10:00"), get().completedAt)
    }

    @Test
    fun theSameRequestTwiceChangesNothing() {
        val r = tick(task())
        requests.apply(r)
        val before = get()
        wall += 1000
        assertEquals(WidgetOutcome.ALREADY, requests.apply(r))
        assertEquals(before, get())
    }

    @Test
    fun aRepeatingTaskMovesOnceHoweverOftenItIsApplied() {
        val t = task(due = "2026-12-30T07:00", rule = "RRULE:FREQ=DAILY")
        val r = tick(t)
        assertEquals(WidgetOutcome.APPLIED, requests.apply(r))
        assertEquals(ms("2026-12-31T07:00"), get().dueDate)
        assertEquals(WidgetOutcome.STALE, requests.apply(r))
        assertEquals(ms("2026-12-31T07:00"), get().dueDate)
        assertEquals(1, store.list(EntityTypes.task).count { it.repeatTaskId == "a" })
    }

    @Test
    fun aTickCanBeTakenBack() {
        val t = task()
        requests.apply(tick(t))
        wall += 2000
        assertEquals(WidgetOutcome.APPLIED, requests.apply(tick(t, done = false)))
        assertEquals(TaskStatus.OPEN, get().status)
        assertNull(get().completedAt)
        assertEquals(WidgetOutcome.ALREADY, requests.apply(tick(t, done = false)))
    }

    @Test
    fun aNewerChangeOnAnotherDeviceStays() {
        val t = task()
        val r = tick(t)
        // Ticked and opened again on the phone, an hour after the press on the widget.
        remote("task", "a", wall + 3_600_000, "status" to JsonPrimitive(TaskStatus.OPEN))
        wall += 2 * 3_600_000
        assertEquals(WidgetOutcome.STALE, requests.apply(r))
        assertEquals(TaskStatus.OPEN, get().status)
        // Another field changed later says nothing about done or not.
        val b = task("b")
        val rb = tick(b)
        remote("task", "b", wall + 3_600_000, "title" to JsonPrimitive("Pick up two frames"))
        assertEquals(WidgetOutcome.APPLIED, requests.apply(rb))
        assertEquals("Pick up two frames", get("b").title)
    }

    @Test
    fun aTaskMovedSinceStaysOpen() {
        val r = tick(task())
        wall += 1000
        actions.moveToDay("a", ms("2027-01-02T00:00"))
        assertEquals(WidgetOutcome.STALE, requests.apply(r))
        assertEquals(TaskStatus.OPEN, get().status)
    }

    @Test
    fun whatIsGoneIsLeftAlone() {
        assertEquals(WidgetOutcome.GONE, requests.apply(tick(Task(id = "never", title = "?"))))
        val t = task()
        actions.trash("a")
        assertEquals(WidgetOutcome.GONE, requests.apply(tick(t)))
        assertEquals(TaskStatus.OPEN, get().status)
        val b = task("b")
        store.delete(EntityTypes.task, "b")
        assertEquals(WidgetOutcome.GONE, requests.apply(tick(b)))
        assertEquals(WidgetOutcome.GONE, requests.apply(checkIn()))
        habit()
        HabitActions(store).archive("h")
        assertEquals(WidgetOutcome.GONE, requests.apply(checkIn()))
    }

    @Test
    fun aHabitIsSetNeverFlipped() {
        habit()
        assertEquals(WidgetOutcome.APPLIED, requests.apply(checkIn()))
        assertEquals(2, habitStatus())
        wall += 1000
        assertEquals(WidgetOutcome.ALREADY, requests.apply(checkIn()))
        assertEquals(2, habitStatus())
        assertEquals(WidgetOutcome.APPLIED, requests.apply(checkIn(done = false)))
        assertEquals(0, habitStatus())
        wall += 1000
        assertEquals(WidgetOutcome.ALREADY, requests.apply(checkIn(done = false)))
        assertEquals(0, habitStatus())
    }

    @Test
    fun aHabitCountsForTheDayItWasPressed() {
        habit()
        val r = checkIn()
        wall = ms("2026-12-31T08:00")
        assertEquals(WidgetOutcome.APPLIED, requests.apply(r))
        assertEquals(2, habitStatus())
        assertEquals(0, habitStatus(LocalDate(2026, 12, 31)))
    }

    @Test
    fun anOlderCheckInDoesNotUndoANewerOne() {
        habit()
        val r = checkIn()
        wall += 5000
        requests.apply(checkIn())
        wall += 5000
        HabitActions(store, wall = { wall }).clear("h", LocalDate(2026, 12, 30))
        assertEquals(WidgetOutcome.STALE, requests.apply(r))
        assertEquals(0, habitStatus())
    }

    @Test
    fun anAmountIsReachedAtItsGoal() {
        habit(Habit.TYPE_REAL, goal = 8.0)
        HabitActions(store, wall = { wall }).checkIn("h", LocalDate(2026, 12, 30), 5.0)
        wall += 1000
        assertEquals(WidgetOutcome.APPLIED, requests.apply(checkIn()))
        assertEquals(8.0, HabitActions(store).checkin("h", LocalDate(2026, 12, 30))?.value)
    }

    @Test
    fun overdueTasksMoveToTheDayOfThePress() {
        val a = task("a", "2026-12-28T09:00")
        val b = task("b", "2026-12-29T00:00")
        val c = task("c", "2026-12-27T00:00")
        val r = WidgetRequest("r", WidgetRequest.TODAY, listOf(a, b, c).map { WidgetRequest.Item(it.id, it.dueDate) }, day = today, at = wall)
        wall += 1000
        actions.moveToDay("b", ms("2027-01-05T00:00")) // planned elsewhere after the press
        actions.complete("c")
        assertEquals(WidgetOutcome.APPLIED, requests.apply(r))
        assertEquals(ms("2026-12-30T09:00"), get("a").dueDate) // keeps its time
        assertEquals(ms("2027-01-05T00:00"), get("b").dueDate)
        assertEquals(ms("2026-12-27T00:00"), get("c").dueDate)
        assertEquals(ms("2026-12-30T09:00"), get("a").also { requests.apply(r) }.dueDate)
        assertEquals(ms("2026-12-30T09:00"), get("a").dueDate)
    }

    @Test
    fun onlyRequestsAreRead() {
        val good = """{"id":"r","kind":"task","items":[{"id":"a","was":1}],"done":true,"day":0,"at":5,"added":"later"}"""
        assertEquals(WidgetRequest("r", "task", listOf(WidgetRequest.Item("a", 1)), at = 5), requests.parse(good))
        assertNotNull(requests.parse("""{"id":"r","kind":"habit","items":[{"id":"h"}],"day":20261230,"at":5}"""))
        for (bad in listOf(
            "", "{", "[]", "null", "hello", """{"id":"r"}""",
            """{"id":"r","kind":"flip","items":[{"id":"a"}],"at":5}""",
            """{"id":"r","kind":"task","items":[],"at":5}""",
            """{"id":"r","kind":"task","items":"a","at":5}""",
            """{"id":"r","kind":"task","items":[{"id":"a"}],"at":0}""",
            """{"id":"r","kind":"habit","items":[{"id":"a"}],"day":20261399,"at":5}""",
        )) assertNull(requests.parse(bad), bad)
    }
}

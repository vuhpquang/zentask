package com.vuhpquang.zentask.tasks

import com.vuhpquang.zentask.model.Task
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReminderPlannerTest {
    private val zone = TimeZone.of("Asia/Ho_Chi_Minh")
    private fun ms(s: String) = LocalDateTime.parse(s).toInstant(zone).toEpochMilliseconds()
    private val now = LocalDateTime.parse("2026-11-08T10:00").toInstant(zone)

    private fun plan(vararg tasks: Task) = ReminderPlanner.upcoming(tasks.toList(), now, zone)

    @Test
    fun relativeTriggers() {
        val t = Task(id = "a", title = "Standup", dueDate = ms("2026-11-08T14:00"), reminders = listOf("TRIGGER:-PT15M", "TRIGGER:PT0S", "TRIGGER:-P1D"))
        val r = plan(t)
        assertEquals(listOf(ms("2026-11-08T13:45"), ms("2026-11-08T14:00")), r.map { it.fireAt })
        assertEquals("Standup", r.first().title)
        assertEquals(2, r.map { it.id }.toSet().size)
    }

    @Test
    fun allDayOnTimeMeansNineAndPositiveOffsetsCountFromMidnight() {
        val t = Task(id = "a", dueDate = ms("2026-11-09T00:00"), isAllDay = true, timeZone = zone.id, reminders = listOf("TRIGGER:PT0S", "TRIGGER:P0DT17H50M0S", "TRIGGER:-P0DT15H0M0S"))
        // -15h from midnight = 08 Nov 09:00, already past at 10:00.
        assertEquals(listOf(ms("2026-11-09T09:00"), ms("2026-11-09T17:50")), plan(t).map { it.fireAt })
    }

    @Test
    fun skipsDoneTrashedAndOutOfWindow() {
        val base = Task(id = "x", dueDate = ms("2026-11-08T20:00"), reminders = listOf("TRIGGER:PT0S"))
        val r = plan(
            base, base.copy(id = "done", status = 2), base.copy(id = "trash", trashedAt = 1), base.copy(id = "del", deleted = true),
            base.copy(id = "far", dueDate = ms("2026-11-30T09:00")), base.copy(id = "none", reminders = emptyList()), base.copy(id = "nodate", dueDate = null),
        )
        assertEquals(listOf("x"), r.map { it.taskId })
    }

    @Test
    fun parsesDurations() {
        assertEquals(-15 * 60_000L, ReminderPlanner.offsetMillis("TRIGGER:-PT15M"))
        assertEquals(0L, ReminderPlanner.offsetMillis("PT0S"))
        assertEquals(-86_400_000L, ReminderPlanner.offsetMillis("-P1D"))
        assertEquals((17 * 60 + 50) * 60_000L, ReminderPlanner.offsetMillis("P0DT17H50M0S"))
        assertEquals(-7 * 86_400_000L, ReminderPlanner.offsetMillis("-P1W"))
        assertEquals(null, ReminderPlanner.offsetMillis("soon"))
    }

    @Test
    fun soonestFirstAndCapped() {
        val tasks = (0 until 100).map { Task(id = "t$it", dueDate = ms("2026-11-08T11:00") + it * 60_000L, reminders = listOf("TRIGGER:PT0S")) }
        val r = ReminderPlanner.upcoming(tasks, now, zone, limit = 60)
        assertEquals(60, r.size)
        assertTrue(r.zipWithNext().all { (a, b) -> a.fireAt <= b.fireAt })
    }

    @Test
    fun allDayPresetsFireAtNineOnTheRightDay() {
        val due = ms("2026-11-20T00:00")
        val expected = listOf("2026-11-20T09:00", "2026-11-19T09:00", "2026-11-18T09:00", "2026-11-13T09:00").map(::ms)
        assertEquals(expected, ReminderPresets.allDay.map { (trigger, _) -> due + ReminderPlanner.offsetMillis(trigger)!! })
        val start = ms("2026-11-20T14:00")
        assertEquals(listOf("2026-11-20T14:00", "2026-11-20T13:55", "2026-11-20T13:30", "2026-11-20T13:00", "2026-11-19T14:00").map(::ms),
            ReminderPresets.timed.map { (trigger, _) -> start + ReminderPlanner.offsetMillis(trigger)!! })
    }

    @Test
    fun switchingBetweenAllDayAndTimedMapsReminders() {
        assertEquals(listOf("TRIGGER:PT9H", "TRIGGER:-PT15H"), ReminderPresets.convert(listOf("TRIGGER:PT0S", "TRIGGER:-P1D", "TRIGGER:-PT30M"), toAllDay = true))
        assertEquals(listOf("TRIGGER:PT0S", "TRIGGER:-P1D", "TRIGGER:-P2D", "TRIGGER:-P7D"),
            ReminderPresets.convert(listOf("TRIGGER:PT9H", "TRIGGER:-PT15H", "TRIGGER:-P1DT15H", "TRIGGER:-P6DT15H"), toAllDay = false))
        assertEquals("1 day early", ReminderPresets.title("TRIGGER:-PT15H"))
        assertEquals(null, ReminderPresets.title("TRIGGER:-PT45M"))
    }

    private val weekly = "RRULE:FREQ=WEEKLY;INTERVAL=1"
    private val monthly = "RRULE:FREQ=MONTHLY;INTERVAL=1"
    private fun d(s: String) = LocalDate.parse(s)

    @Test
    fun startDayWeekly() {
        val fri = d("2026-12-25")
        assertEquals(d("2026-12-24"), ReminderPlanner.startDay(4, weekly, fri))
        assertEquals(d("2026-12-25"), ReminderPlanner.startDay(5, weekly, fri))
        assertEquals(d("2026-12-19"), ReminderPlanner.startDay(6, weekly, fri))
    }

    @Test
    fun startDayMonthlyDay() {
        assertEquals(d("2026-12-20"), ReminderPlanner.startDay(20, monthly, d("2026-12-25")))
        assertEquals(d("2026-11-28"), ReminderPlanner.startDay(28, monthly, d("2026-12-25")))
    }

    @Test
    fun startDayMonthlyClampsToMonthEnd() {
        assertEquals(d("2027-02-28"), ReminderPlanner.startDay(31, monthly, d("2027-03-05")))
        assertEquals(d("2026-11-30"), ReminderPlanner.startDay(31, monthly, d("2026-11-30")))
    }

    @Test
    fun startDayFirstWeekday() {
        assertEquals(d("2026-12-07"), ReminderPlanner.startDay(101, monthly, d("2026-12-25")))
        assertEquals(d("2026-11-02"), ReminderPlanner.startDay(101, monthly, d("2026-12-03")))
    }

    @Test
    fun startDayNullForDailyOrNoRule() {
        assertNull(ReminderPlanner.startDay(4, "RRULE:FREQ=DAILY;INTERVAL=1", d("2026-12-25")))
        assertNull(ReminderPlanner.startDay(4, null, d("2026-12-25")))
        assertNull(ReminderPlanner.startDay(null, weekly, d("2026-12-25")))
        assertNull(ReminderPlanner.startDay(20, weekly, d("2026-12-25")), "a day of the month means nothing to a weekly task")
    }

    private val rent = Task(id = "rent", title = "Pay rent", dueDate = ms("2026-12-25T09:00"), repeatRule = monthly, remindFrom = 20, reminders = listOf("TRIGGER:PT0S"))

    @Test
    fun upcomingAddsDailyStartReminders() {
        val at = LocalDateTime.parse("2026-12-19T10:00").toInstant(zone)
        // Days after the due day follow while it stays open (see upcomingKeepsRemindingAfterDueWhileOpen).
        val r = ReminderPlanner.upcoming(listOf(rent), at, zone).take(6)
        assertEquals((20..25).map { ms("2026-12-${it}T09:00") }, r.map { it.fireAt })
        assertEquals((20..24).map { "zt.rent.from202612$it" } + "zt.rent.PT0S", r.map { it.id })
    }

    @Test
    fun upcomingKeepsRemindingAfterDueWhileOpen() {
        val at = LocalDateTime.parse("2026-12-27T08:00").toInstant(zone)
        val r = ReminderPlanner.upcoming(listOf(rent), at, zone).map { it.fireAt }
        assertTrue(ms("2026-12-27T09:00") in r && ms("2026-12-28T09:00") in r, "$r")
        assertTrue(ReminderPlanner.upcoming(listOf(rent.copy(status = 2)), at, zone).isEmpty())
    }

    @Test
    fun andTaskHasNoTimeReminders() {
        val at = LocalDateTime.parse("2026-12-19T10:00").toInstant(zone)
        val t = rent.copy(placeId = "home", placeTrigger = "arrive", placeMode = "and")
        assertTrue(ReminderPlanner.upcoming(listOf(t), at, zone).isEmpty())
        assertTrue(ReminderPlanner.upcoming(listOf(t.copy(placeMode = "or")), at, zone).isNotEmpty())
    }

    @Test
    fun orTaskMarkedTodayDropsOnlyToday() {
        val at = LocalDateTime.parse("2026-12-20T08:00").toInstant(zone)
        val t = rent.copy(placeId = "home", placeTrigger = "arrive", placeRemindedOn = 20261220)
        val r = ReminderPlanner.upcoming(listOf(t), at, zone).map { it.id }
        assertTrue("zt.rent.from20261220" !in r, "$r")
        assertTrue("zt.rent.from20261221" in r, "$r")
        // The marker only counts while the task still reminds at a place.
        assertTrue("zt.rent.from20261220" in ReminderPlanner.upcoming(listOf(t.copy(placeId = null)), at, zone).map { it.id })
    }

    @Test
    fun nextCycleRemindsAfterCompletion() {
        // Reminded at the place on 25 Dec, completed; the task moved on to 25 Jan.
        val at = LocalDateTime.parse("2027-01-20T08:00").toInstant(zone)
        val t = rent.copy(dueDate = ms("2027-01-25T09:00"), placeId = "home", placeTrigger = "arrive", placeRemindedOn = 20261225)
        assertEquals(ms("2027-01-20T09:00"), ReminderPlanner.upcoming(listOf(t), at, zone).first().fireAt)
    }

    @Test
    fun mutedByPlaceForAndOrMarkedDay() {
        val t = rent.copy(placeId = "home", placeTrigger = "arrive")
        assertTrue(!ReminderPlanner.mutedByPlace(t, 20261219))
        assertTrue(ReminderPlanner.mutedByPlace(t.copy(placeMode = "and"), 20261219))
        assertTrue(ReminderPlanner.mutedByPlace(t.copy(placeRemindedOn = 20261219), 20261219))
        assertTrue(!ReminderPlanner.mutedByPlace(t.copy(placeRemindedOn = 20261218), 20261219))
        assertTrue(!ReminderPlanner.mutedByPlace(rent.copy(placeRemindedOn = 20261219), 20261219), "no place, no mute")
    }
}

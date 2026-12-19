package com.vuhpquang.zentask.notify

import com.vuhpquang.zentask.ZenTaskCore
import com.vuhpquang.zentask.model.Habit
import kotlin.test.Test
import kotlin.test.assertEquals

class NotificationCoreTest {
    private val core = ZenTaskCore.open(null)

    @Test
    fun prefsAreStoredAndUsedForNewTasks() {
        assertEquals(NotificationPrefs(), core.notificationPrefs())
        core.setNotificationPrefs(NotificationPrefs(defaultAllDay = "TRIGGER:PT0S", summary = false))
        assertEquals(false, core.notificationPrefs().summary)
        val t = core.actions.create("Pay rent", filter = null, due = 1_800_000_000_000, allDay = true)
        assertEquals(listOf("TRIGGER:PT0S"), t.reminders)
    }

    @Test
    fun markDoneFromANotificationNeverUndoes() {
        val yes = core.habitActions.create("Run", null, null, Habit.TYPE_BOOLEAN, 1.0, 1.0, "", "RRULE:FREQ=DAILY")
        val stamp = core.todayStamp()
        core.habitMarkDone(yes.id, stamp)
        core.habitMarkDone(yes.id, stamp)
        val day = com.vuhpquang.zentask.habits.Stamp.date(stamp)!!
        assertEquals(2, core.habitActions.checkin(yes.id, day)?.status)

        val water = core.habitActions.create("Water", null, null, Habit.TYPE_REAL, 8.0, 1.0, "cups", "RRULE:FREQ=DAILY")
        core.habitAdd(water.id, stamp, 3.0)
        core.habitMarkDone(water.id, stamp)
        val c = core.habitActions.checkin(water.id, day)!!
        assertEquals(8.0, c.value)
        assertEquals(2, c.status)
    }

    @Test
    fun habitReminderTimesAreCleaned() {
        val h = core.habitActions.create("Read", null, null, Habit.TYPE_BOOLEAN, 1.0, 1.0, "", "RRULE:FREQ=DAILY")
        core.habitActions.setReminders(h.id, listOf("21:00", "7:5", "7:05", "25:00", "x", "07:05"))
        assertEquals(listOf("07:05", "21:00"), core.habitRows().single { it.habit.id == h.id }.habit.reminders)
    }

    @Test
    fun locationReminderWritesMarker() {
        val home = core.placeActions.create("Home", com.vuhpquang.zentask.model.Place.KIND_HOME, 10.77, 106.70)
        val later = kotlin.time.Clock.System.now().toEpochMilliseconds() + 2 * 86_400_000L
        val timed = core.actions.create("Buy milk", filter = null, due = later)
        core.actions.setReminders(timed.id, listOf("TRIGGER:PT0S"))
        core.actions.setLocationReminder(timed.id, home.id, com.vuhpquang.zentask.model.Place.ARRIVE)
        val plain = core.actions.create("Water plants", filter = null)
        core.actions.setLocationReminder(plain.id, home.id, com.vuhpquang.zentask.model.Place.ARRIVE)
        val hit = core.locationReminder(home.id, com.vuhpquang.zentask.model.Place.ARRIVE)!!
        assertEquals(setOf(timed.id, plain.id), hit.first.map { it.id }.toSet())
        val task = { id: String -> core.store.get(com.vuhpquang.zentask.model.EntityTypes.task, id)!! }
        assertEquals(core.todayStamp(), task(timed.id).placeRemindedOn)
        assertEquals(null, task(plain.id).placeRemindedOn, "location-only tasks keep reminding on every arrival")
        // The timed one stays quiet for the rest of today.
        assertEquals(listOf(plain.id), core.locationReminder(home.id, com.vuhpquang.zentask.model.Place.ARRIVE)!!.first.map { it.id })
    }
}

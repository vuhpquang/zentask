package com.vuhpquang.zentask.tasks

import com.vuhpquang.zentask.model.EntityTypes
import com.vuhpquang.zentask.model.Place
import com.vuhpquang.zentask.store.ZenStore
import com.vuhpquang.zentask.store.createSqlDriver
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlacesAttachmentsTest {
    private val wall = 1_800_000_000_000L
    private val store = ZenStore(createSqlDriver(null), wall = { wall })
    private val actions = TaskActions(store, wall = { wall }, zone = { TimeZone.of("Asia/Ho_Chi_Minh") })
    private val places = PlaceActions(store, wall = { wall })
    private val files = AttachmentActions(store, wall = { wall })
    private val sha = "a".repeat(64)

    @Test
    fun locationRemindersAndWatches() {
        val home = places.create("", Place.KIND_HOME, 10.77, 106.70, wifi = listOf(" MyWifi ", "MyWifi"))
        val work = places.create("Office", Place.KIND_WORK, 10.80, 106.66, radius = 10.0)
        assertEquals("Home", home.name)
        assertEquals(listOf("MyWifi"), home.wifi)
        assertEquals(50.0, work.radius, "radius is clamped")
        val milk = actions.create("Buy milk", filter = null)
        val laptop = actions.create("Take laptop", filter = null)
        actions.setLocationReminder(milk.id, home.id, Place.ARRIVE)
        actions.setLocationReminder(laptop.id, home.id, Place.LEAVE)
        val w = LocationPlanner.watches(store.list(EntityTypes.task), places.list()).single()
        assertEquals(home.id, w.place.id); assertTrue(w.arrive && w.leave)
        assertEquals(listOf("Buy milk"), LocationPlanner.due(store.list(EntityTypes.task), home.id, Place.ARRIVE).map { it.title })
        assertEquals("At Home" to "Buy milk", LocationPlanner.message(home, Place.ARRIVE, listOf(store.get(EntityTypes.task, milk.id)!!)))
        assertEquals(home.id, LocationPlanner.placeForWifi(places.list(), "MyWifi")?.id)
        // Completing the task stops watching for it; deleting a place clears its tasks.
        actions.complete(laptop.id)
        assertTrue(!LocationPlanner.watches(store.list(EntityTypes.task), places.list()).single().leave)
        places.delete(home.id)
        assertNull(store.get(EntityTypes.task, milk.id)!!.placeId)
        assertEquals(listOf("Office"), places.list().map { it.name })
        val d = LocationPlanner.distance(10.77, 106.70, 10.78, 106.70)
        assertTrue(d in 1000.0..1300.0, "$d")
    }

    @Test
    fun habitLocationReminders() {
        val zone = TimeZone.of("Asia/Ho_Chi_Minh")
        val habits = com.vuhpquang.zentask.habits.HabitActions(store, wall = { wall })
        val gym = places.create("Gym", Place.KIND_CUSTOM, 10.77, 106.70, wifi = listOf("GymWifi"))
        val h = habits.create("Stretch", null, null, com.vuhpquang.zentask.model.Habit.TYPE_BOOLEAN, 1.0, 1.0, "", "RRULE:FREQ=DAILY;INTERVAL=1")
        habits.setPlace(h.id, gym.id, Place.ARRIVE)
        val w = LocationPlanner.watches(store.list(EntityTypes.task), places.list(), habits = store.list(EntityTypes.habit)).single()
        assertEquals(gym.id, w.place.id); assertTrue(w.arrive && !w.leave)
        val today = kotlinx.datetime.LocalDate(2027, 1, 15)
        fun due() = LocationPlanner.dueHabits(store.list(EntityTypes.habit), store.list(EntityTypes.habitCheckin), gym.id, Place.ARRIVE, today, zone).map { it.name }
        assertEquals(listOf("Stretch"), due())
        assertEquals("At Gym" to "Stretch", LocationPlanner.messageFor(gym, Place.ARRIVE, due()))
        // Done today = no reminder; archived = not watched; deleting the place clears it.
        habits.checkIn(h.id, today, null)
        assertEquals(emptyList(), due())
        places.delete(gym.id)
        assertNull(store.get(EntityTypes.habit, h.id)!!.placeId)
        assertNull(store.get(EntityTypes.habit, h.id)!!.placeTrigger)
    }

    private fun task(id: String) = store.get(EntityTypes.task, id)!!

    @Test
    fun locationReminderStoresModeAndWindow() {
        val home = places.create("Home", Place.KIND_HOME, 10.77, 106.70)
        val t = actions.create("Water plants", filter = null)
        actions.setLocationReminder(t.id, home.id, Place.ARRIVE, Place.MODE_AND, "18:00", "22:00")
        val got = task(t.id)
        assertEquals(Place.MODE_AND, got.placeMode)
        assertEquals("18:00", got.placeFrom)
        assertEquals("22:00", got.placeTo)
        assertTrue(got.isAndPlace())
    }

    @Test
    fun clearingPlaceClearsModeWindowAndMarker() {
        val home = places.create("Home", Place.KIND_HOME, 10.77, 106.70)
        val t = actions.create("Water plants", filter = null)
        actions.setLocationReminder(t.id, home.id, Place.ARRIVE, Place.MODE_AND, "18:00", "22:00")
        store.update(EntityTypes.task, t.id) { it.copy(placeRemindedOn = 20261219) }
        actions.setLocationReminder(t.id, null, null)
        val got = task(t.id)
        assertNull(got.placeId); assertNull(got.placeMode); assertNull(got.placeFrom); assertNull(got.placeTo); assertNull(got.placeRemindedOn)
    }

    @Test
    fun windowWithFromAfterToIsDropped() {
        val home = places.create("Home", Place.KIND_HOME, 10.77, 106.70)
        val t = actions.create("Water plants", filter = null)
        actions.setLocationReminder(t.id, home.id, Place.ARRIVE, Place.MODE_AND, "22:00", "18:00")
        val got = task(t.id)
        assertEquals(Place.MODE_AND, got.placeMode)
        assertNull(got.placeFrom); assertNull(got.placeTo)
        actions.setLocationReminder(t.id, home.id, Place.ARRIVE, Place.MODE_AND, "25:00", "18:00")
        assertNull(task(t.id).placeFrom)
    }

    @Test
    fun deletingPlaceClearsModeOnTasksAndHabits() {
        val habits = com.vuhpquang.zentask.habits.HabitActions(store, wall = { wall })
        val home = places.create("Home", Place.KIND_HOME, 10.77, 106.70)
        val t = actions.create("Water plants", filter = null)
        actions.setLocationReminder(t.id, home.id, Place.ARRIVE, Place.MODE_AND, "18:00", "22:00")
        val h = habits.create("Stretch", null, null, com.vuhpquang.zentask.model.Habit.TYPE_BOOLEAN, 1.0, 1.0, "", "RRULE:FREQ=DAILY;INTERVAL=1")
        habits.setPlace(h.id, home.id, Place.ARRIVE, Place.MODE_AND, "06:00", "09:00")
        assertEquals("06:00", store.get(EntityTypes.habit, h.id)!!.placeFrom)
        places.delete(home.id)
        assertNull(task(t.id).placeMode); assertNull(task(t.id).placeFrom)
        val hh = store.get(EntityTypes.habit, h.id)!!
        assertNull(hh.placeMode); assertNull(hh.placeFrom); assertNull(hh.placeTo)
    }

    @Test
    fun remindFromKeepsValidValuesOnly() {
        val t = actions.create("Pay rent", filter = null)
        actions.setRemindFrom(t.id, 5); assertEquals(5, task(t.id).remindFrom)
        actions.setRemindFrom(t.id, 103); assertEquals(103, task(t.id).remindFrom)
        actions.setRemindFrom(t.id, 40); assertNull(task(t.id).remindFrom)
        actions.setRemindFrom(t.id, 5); actions.setRemindFrom(t.id, 0); assertNull(task(t.id).remindFrom)
    }

    @Test
    fun insideSetChangesBecomeArrivalsAndDepartures() {
        assertEquals(listOf("work" to Place.ARRIVE, "home" to Place.LEAVE), LocationPlanner.changes(setOf("home"), setOf("work")))
        assertEquals(emptyList(), LocationPlanner.changes(setOf("home"), setOf("home")))
    }

    @Test
    fun attachmentsAndDownloads() {
        val t = actions.create("Receipt", filter = null)
        val a = files.add(t.id, sha, "receipt.jpg", "image/jpeg", 1234, 800, 600)
        assertTrue(a.isImage)
        assertEquals(listOf(a.id), files.of(t.id).map { it.id })
        assertEquals(listOf(sha), files.toDownload(emptySet()))
        assertEquals(emptyList(), files.toDownload(setOf(sha)))
        assertFailsWith<IllegalArgumentException> { files.add(t.id, "nope", "x", "text/plain", 1) }
        assertFailsWith<IllegalArgumentException> { files.add(t.id, sha, "x", "text/plain", AttachmentActions.MAX_BYTES + 1) }
        actions.trash(t.id)
        actions.deleteForever(t.id)
        assertEquals(emptyList(), files.of(t.id))
        assertEquals(emptySet(), files.neededFileIds())
    }
}

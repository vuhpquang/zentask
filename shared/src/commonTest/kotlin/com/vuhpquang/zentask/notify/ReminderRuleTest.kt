package com.vuhpquang.zentask.notify

import com.vuhpquang.zentask.store.createSqlDriver
import com.vuhpquang.zentask.habits.HabitCenter
import com.vuhpquang.zentask.habits.HabitScript
import com.vuhpquang.zentask.model.EntityTypes
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.model.HabitCheckin
import com.vuhpquang.zentask.model.Place
import com.vuhpquang.zentask.model.Task
import com.vuhpquang.zentask.store.ZenStore
import com.vuhpquang.zentask.tasks.LocationPlanner
import com.vuhpquang.zentask.tasks.PlannedReminder
import com.vuhpquang.zentask.tasks.ReminderPlanner
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class ReminderRuleTest {
    private val monday = LocalDate(2026, 12, 28)
    private val z = TimeZone.UTC
    private fun l(k: String, vararg v: String) = RuleLine(k, v.toList())
    private fun rule(vararg cards: List<RuleLine>, then: String = ReminderRule.ONCE) = ReminderRule(cards.toList(), then)
    private fun at(minute: Int, day: LocalDate = monday) = day.atStartOfDayIn(z) + minute.minutes
    private fun mins(r: ReminderRule, day: LocalDate = monday) = r.minutes(0, day).map { it.minute }
    private fun clock(ms: Long) = Instant.fromEpochMilliseconds(ms).toLocalDateTime(z).let { "${it.date.day} ${it.time}" }

    @Test
    fun survivesARoundTripAndGarbage() {
        val r = rule(listOf(l("place", "arrive", "home"), l("span", "18:00", "")), listOf(l("time", "21:30"), l("undone")))
        assertEquals("""{"any":[[{"k":"place","v":["arrive","home"]},{"k":"span","v":["18:00",""]}],[{"k":"time","v":["21:30"]},{"k":"undone","v":[]}]],"then":"once"}""", r.encode())
        assertEquals(r, ReminderRule.parse(r.encode()))
        assertNull(ReminderRule.parse("{oops")); assertNull(ReminderRule.parse("")); assertNull(ReminderRule.parse(null))
        assertEquals(emptyList(), ReminderRule.parse("""{"any":[[]]}""")!!.cards)
    }

    @Test
    fun timesSpansAndDays() {
        assertEquals(listOf(8 * 60), mins(rule(listOf(l("time", "08:00")))))
        assertEquals(emptyList(), mins(rule(listOf(l("time", "08:00"), l("days", "6", "7")))))
        assertEquals(emptyList(), mins(rule(listOf(l("time", "08:00"), l("span", "09:00", "10:00")))), "both have to hold")
        assertEquals(listOf(9, 12, 15, 18, 21).map { it * 60 }, mins(rule(listOf(l("every", "3")))))
        assertEquals(listOf(18 * 60, 20 * 60), mins(rule(listOf(l("every", "2"), l("span", "18:00", "21:00")))))
        assertEquals(listOf(18 * 60), mins(rule(listOf(l("span", "18:00", "")))))
        assertEquals(emptyList(), mins(rule(listOf(l("span", "20:00", "18:00")))))
        assertEquals(emptyList(), mins(rule(listOf(l("time", "08:00"), l("moon", "full")))), "a kind from the future never fires")
        assertEquals(emptyList(), mins(rule(listOf(l("time", "25:00")))))
        assertEquals(emptyList(), mins(rule(listOf(l("every", "0")))))
    }

    @Test
    fun naggingStopsAfterSixAndAtTheEndOfTheSpan() {
        assertEquals(listOf(480, 510, 540, 570, 600, 630, 660), mins(rule(listOf(l("time", "08:00")), then = ReminderRule.NAG)))
        assertEquals(listOf(480, 510), mins(rule(listOf(l("time", "08:00"), l("span", "", "08:40")), then = ReminderRule.NAG)))
        assertEquals(listOf(1430), mins(rule(listOf(l("time", "23:50")), then = ReminderRule.NAG)))
    }

    @Test
    fun eventsWaitForTheirOtherLines() {
        val r = rule(listOf(l("place", "arrive", "home"), l("time", "18:00"), l("days", "1", "2", "3", "4", "5")))
        fun now(m: Int, day: LocalDate = monday) = RuleContext(day, m, setOf("home"))
        assertFalse(r.onPlace("home", Place.ARRIVE, now(17 * 60)))
        assertTrue(r.onPlace("home", Place.ARRIVE, now(18 * 60 + 5)))
        assertFalse(r.onPlace("home", Place.LEAVE, now(18 * 60 + 5)))
        assertFalse(r.onPlace("work", Place.ARRIVE, now(18 * 60 + 5)))
        assertFalse(r.onPlace("home", Place.ARRIVE, now(18 * 60 + 5, LocalDate(2027, 1, 2))))
        assertEquals(emptyList(), mins(r), "never planned by the clock")
        val mac = rule(listOf(l("mac", "first")))
        assertTrue(mac.onMac(true, now(500))); assertFalse(mac.onMac(false, now(500)))
        assertTrue(rule(listOf(l("mac", "any"))).onMac(false, now(500)))
        assertTrue(rule(listOf(l("after", "h1"))).onDone("h1", now(500)))
    }

    private fun plan(h: Habit, minute: Int, checkins: List<HabitCheckin> = emptyList()) =
        NotificationPlanner.plan(NotificationPrefs(), emptyList(), { null }, listOf(h), checkins, emptyList(), at(minute), z, 60).filter { it.habitId == h.id }

    @Test
    fun habitRulesArePlannedUntilDone() {
        val h = Habit(id = "h", name = "Epic", repeatRule = "RRULE:FREQ=DAILY;INTERVAL=1", reminders = listOf("07:00"), remindWhen = rule(listOf(l("time", "08:00"), l("days", "1")), listOf(l("time", "20:00")), then = ReminderRule.LOUD).encode())
        val p = plan(h, 9 * 60)
        assertEquals(listOf("28 20:00", "29 20:00", "30 20:00"), p.take(3).map { clock(it.fireAt) }, "the old 07:00 no longer counts")
        assertTrue(p.all { it.loud })
        assertEquals("29 20:00", clock(plan(h, 9 * 60, listOf(HabitCheckin(id = "c", habitId = "h", stamp = 20261228, status = 2))).first().fireAt))
        assertEquals("29 20:00", clock(plan(h, 9 * 60, listOf(HabitCheckin(id = "c", habitId = "h", stamp = 20261228, status = HabitCheckin.SKIPPED))).first().fireAt))
        assertEquals(emptyList(), plan(h.copy(remindWhen = rule().encode()), 0), "an empty rule = never")
    }

    @Test
    fun askScriptsAskInTheNotification() {
        val h = Habit(id = "h", name = "Get Epic games", reminders = listOf("20:00"), script = HabitScript(cmd = "true").encode())
        val p = plan(h, 0).first()
        assertEquals("Get Epic games is due", p.title); assertEquals("Run the script now?", p.body); assertEquals(HabitScript.ASK, p.script)
        assertNull(HabitScript.parse("""{"cmd":"  "}""")); assertNull(HabitScript.parse("nope"))
    }

    @Test
    fun quitHabitsAskHowTheDayWent() {
        val h = Habit(id = "q", name = "News", kind = Habit.KIND_QUIT, reminders = listOf("22:00"))
        val p = plan(h, 9 * 60)
        assertEquals("Did today stay clean?", p.first().body); assertEquals(PlannedReminder.KIND_ASK, p.first().kind); assertEquals(20261228, p.first().stamp)
        assertEquals("29 22:00", clock(plan(h, 9 * 60, listOf(HabitCheckin(id = "c", habitId = "q", stamp = 20261228, status = HabitCheckin.SLIPPED))).first().fireAt))
        val morning = plan(h.copy(reminders = listOf("08:00"), kind = Habit.KIND_LIMIT), 7 * 60).first()
        assertEquals(20261227, morning.stamp); assertEquals("How much yesterday?", morning.body)
    }

    @Test
    fun taskRules() {
        val noon = at(12 * 60).toEpochMilliseconds()
        val t = Task(id = "t", title = "Call", startDate = noon, isAllDay = false, reminders = listOf("TRIGGER:PT0S"), remindWhen = rule(listOf(l("before", "30")), listOf(l("time", "20:00"), l("undone"))).encode())
        assertEquals(listOf("28 11:30", "28 20:00", "29 20:00"), ReminderPlanner.upcoming(listOf(t), at(0), z).take(3).map { clock(it.fireAt) })
        assertEquals(listOf("28 20:00"), ReminderPlanner.upcoming(listOf(t.copy(remindWhen = rule(listOf(l("time", "20:00"))).encode())), at(0), z).map { clock(it.fireAt) })
        val undated = t.copy(startDate = null, remindWhen = rule(listOf(l("time", "20:00"))).encode())
        assertEquals(14, ReminderPlanner.upcoming(listOf(undated), at(0), z).size, "every day until it is done")
        val allDay = t.copy(startDate = at(0).toEpochMilliseconds() + 3 * 86_400_000L, isAllDay = true, remindWhen = rule(listOf(l("lead", "1", "09:00"))).encode())
        assertEquals(listOf("30 09:00"), ReminderPlanner.upcoming(listOf(allDay), at(0), z).map { clock(it.fireAt) })
    }

    /** "Start reminding" (Task.remindFrom) once the reminder is a rule, which is what both apps write. */
    @Test
    fun aRuleStartsRemindingEarlierToo() {
        val nine = Task(id = "rent", title = "Pay rent", startDate = (at(9 * 60) + 2.days).toEpochMilliseconds(), isAllDay = false,
            repeatRule = "RRULE:FREQ=MONTHLY;BYMONTHDAY=30", remindFrom = 29, remindWhen = rule(listOf(l("before", "0"))).encode())
        fun fires(t: Task, n: Int) = ReminderPlanner.upcoming(listOf(t), at(0), z).take(n).map { clock(it.fireAt) }
        assertEquals(listOf("29 09:00", "30 09:00", "31 09:00"), fires(nine, 3), "every day from the 29th until it is done")
        assertEquals(listOf("29 20:00", "30 20:00", "31 20:00"), fires(nine.copy(remindWhen = rule(listOf(l("time", "20:00"))).encode()), 3))
        assertEquals(listOf("29 08:30", "30 08:30", "30 09:00", "31 08:30"), fires(nine.copy(remindWhen = rule(listOf(l("before", "0")), listOf(l("before", "30"))).encode()), 4),
            "once a day, at the earliest of its times")
        val ids = ReminderPlanner.upcoming(listOf(nine), at(0), z).map { it.id }
        assertEquals(ids.distinct(), ids)
        assertEquals(listOf("30 09:00"), fires(nine.copy(remindFrom = null), 3))
        assertEquals(listOf("30 09:00"), fires(nine.copy(repeatRule = null), 3), "only a weekly or monthly task has a cycle to start in")
    }

    @Test
    fun aRuleAboutAPlaceStartsEarlierToo() {
        val t = Task(id = "rent", startDate = (at(0) + 2.days).toEpochMilliseconds(), repeatRule = "RRULE:FREQ=WEEKLY;BYDAY=WE", remindFrom = 2,
            remindWhen = rule(listOf(l("place", "arrive", "home"))).encode())
        fun due(day: Int) = LocationPlanner.due(listOf(t), "home", Place.ARRIVE, (at(12 * 60) + day.days).toEpochMilliseconds(), z).size
        assertEquals(listOf(0, 1, 1), (0..2).map(::due), "from Tuesday on, for a task of Wednesday")
    }

    @Test
    fun oldRemindersReadAsRulesAndBack() {
        val h = Habit(id = "h", reminders = listOf("08:00", "20:00"), placeId = "home", placeTrigger = Place.ARRIVE)
        val r = ReminderRule.of(h)
        assertEquals(3, r.cards.size)
        assertEquals(h.reminders, ReminderRule.legacyTimes(r))
        assertEquals(LegacyPlace("home", "arrive", null, null, null), ReminderRule.legacyPlace(r))
        val and = ReminderRule.of(h.copy(placeMode = Place.MODE_AND, placeFrom = "18:00"))
        assertEquals(listOf(listOf(l("place", "arrive", "home"), l("span", "18:00", ""))), and.cards)
        assertEquals(LegacyPlace("home", "arrive", "and", "18:00", null), ReminderRule.legacyPlace(and))
        val t = Task(id = "t", isAllDay = true, reminders = listOf("TRIGGER:P0DT9H0M0S", "TRIGGER:-P0DT15H0M0S"))
        val tr = ReminderRule.of(t)
        assertEquals(listOf(listOf(l("lead", "0", "09:00")), listOf(l("lead", "1", "09:00"))), tr.cards)
        assertEquals(t.reminders, ReminderRule.legacyTriggers(tr))
        val timed = Task(id = "t", isAllDay = false, reminders = listOf("TRIGGER:PT0S", "TRIGGER:-PT15M"))
        assertEquals(timed.reminders, ReminderRule.legacyTriggers(ReminderRule.of(timed)))
    }

    @Test
    fun words() {
        val r = rule(listOf(l("place", "arrive", "home"), l("span", "18:00", "")), listOf(l("time", "21:30"), l("undone")), listOf(l("days", "1", "2", "3", "4", "5"), l("mac", "first")))
        val names = mapOf("home" to "Home")
        assertEquals("I get to Home after 18:00, or 21:30 if still not done, or a weekday I open the Mac", RuleText.short(r, names))
        assertEquals("I arrive at Home and it is after 18:00", RuleText.parts(r.cards[0], names).joinToString("") { it.text })
        assertEquals(listOf("Home", "18:00"), RuleText.parts(r.cards[0], names).filter { it.tone.isNotEmpty() }.map { it.text })
    }

    @Test
    fun beforeATaskStartsWhileAtAPlace() {
        val store = ZenStore(createSqlDriver(null))
        var now = at(13 * 60)
        val center = HabitCenter(store, { now }, { z })
        store.put(EntityTypes.task, Task(id = "t", title = "Review the slides", startDate = at(14 * 60).toEpochMilliseconds()))
        center.setTaskRule("t", rule(listOf(l("at", "home"), l("before", "30"))))
        fun live(from: Int, vararg inside: String) = center.liveReminders(inside.toList(), from).size
        assertEquals(0, live(0, "home"), "home, but an hour early")
        now = at(13 * 60 + 30)
        assertEquals(1, live(13 * 60 + 30, "home")); assertEquals(0, live(13 * 60 + 30), "somewhere else")
        now = at(13 * 60 + 45)
        assertEquals(0, live(13 * 60 + 31, "home"), "its minute has passed")
        center.setTaskRule("t", rule(listOf(l("at", "home"), l("before", "30")), then = ReminderRule.NAG))
        now = at(14 * 60)
        assertEquals(1, live(14 * 60, "home"), "again every half hour")

        // The evening before: the task's own day hasn't begun.
        store.put(EntityTypes.task, Task(id = "t", title = "Flight", isAllDay = true, startDate = (at(0) + 1.days).toEpochMilliseconds()))
        center.setTaskRule("t", rule(listOf(l("at", "home"), l("lead", "1", "20:00"))))
        now = at(20 * 60)
        assertEquals(1, live(20 * 60, "home"))
        // A plain "while at home" still waits for the task's day.
        center.setTaskRule("t", rule(listOf(l("at", "home"))))
        assertEquals(0, live(0, "home"))
        store.close()
    }

    @Test
    fun placesAndTheMac() {
        val store = ZenStore(createSqlDriver(null))
        var now = at(17 * 60)
        val center = HabitCenter(store, { now }, { z })
        val home = Place(id = "home", name = "Home")
        val rec = Habit(id = "h", name = "Recharge", targetStartDate = 20261201)
        store.put(EntityTypes.habit, rec)
        center.setHabitRule("h", rule(listOf(l("place", "arrive", "home"), l("span", "18:00", ""))))
        val saved = store.get(EntityTypes.habit, "h")!!
        assertEquals("home", saved.placeId); assertEquals("and", saved.placeMode)
        assertEquals(listOf(true to false), LocationPlanner.watches(emptyList(), listOf(home), habits = listOf(saved)).map { it.arrive to it.leave })
        fun due(m: Int) = LocationPlanner.dueHabits(listOf(saved), emptyList(), "home", Place.ARRIVE, monday, z, at(m).toEpochMilliseconds()).size
        assertEquals(0, due(17 * 60)); assertEquals(1, due(19 * 60))

        center.setHabitRule("h", rule(listOf(l("at", "home"), l("span", "18:00", ""))))
        assertTrue(center.hasLiveRules())
        assertEquals(0, center.liveReminders(listOf("home"), 0).size)
        now = at(19 * 60)
        assertEquals(1, center.liveReminders(listOf("home"), 0).size); assertEquals(0, center.liveReminders(emptyList(), 0).size)
        center.setHabitRule("h", rule(listOf(l("at", "home"), l("time", "18:30"))))
        assertEquals(1, center.liveReminders(listOf("home"), 18 * 60 + 29).size); assertEquals(0, center.liveReminders(listOf("home"), 18 * 60 + 31).size)
        center.setHabitRule("h", rule(listOf(l("mac", "first"))))
        assertEquals(1, center.macReminders(first = true).size); assertEquals(0, center.macReminders(first = false).size)
        store.close()
    }

    @Test
    fun automaticScriptsCatchUp() {
        var now = at(7 * 60)
        // The same clock for the store: it dates the habit, and a habit made "tomorrow" isn't due yet.
        val store = ZenStore(createSqlDriver(null), wall = { now.toEpochMilliseconds() })
        val center = HabitCenter(store, { now }, { z })
        store.put(EntityTypes.habit, Habit(id = "h", name = "Epic", script = HabitScript("true", HabitScript.AUTO).encode(), remindWhen = rule(listOf(l("time", "08:00")), listOf(l("time", "20:00"))).encode()))
        assertEquals(0, center.scriptsDue().size)
        now = at(15 * 60)
        assertEquals(listOf("zt.h.h.20261228.480"), center.scriptsDue().map { it.id })
        center.clean("h", 20261228)
        assertEquals(0, center.scriptsDue().size)
        now = at(8 * 60) + 1.days
        assertEquals(1, center.scriptsDue().size)
        store.close()
    }
}

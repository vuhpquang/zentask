package com.vuhpquang.zentask.habits

import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.model.HabitCheckin
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Monday 28 December 2026. */
internal val DAY = LocalDate(2026, 12, 28)
internal val UTC = TimeZone.UTC
internal fun ago(n: Int): LocalDate = DAY.minus(n, DateTimeUnit.DAY)
internal fun stamp(n: Int): Int = Stamp.of(ago(n))
internal fun check(h: String, daysAgo: Int, status: Int = 2, value: Double = 1.0, tiny: Boolean = false) =
    HabitCheckin(id = "c_${h}_$daysAgo", habitId = h, stamp = stamp(daysAgo), status = status, value = value, tiny = tiny)
internal fun rowOf(h: Habit, vararg c: HabitCheckin, today: LocalDate = DAY): HabitRow = HabitBoard.rows(listOf(h), c.toList(), today, UTC).single()

class HabitKindsTest {
    private val quit = Habit(id = "q", name = "Doom scrolling", kind = Habit.KIND_QUIT, targetStartDate = stamp(10))

    @Test
    fun aQuitHabitCountsDaysSinceTheLastSlip() {
        assertEquals(10, rowOf(quit).stats.currentStreak, "nothing logged = clean")
        val r = rowOf(quit, check("q", 4, HabitCheckin.SLIPPED, 2.0))
        assertEquals(4, r.stats.currentStreak)
        assertEquals(6, r.stats.longestStreak)
        assertEquals(9, r.stats.totalDays)
        assertEquals("days", r.stats.unit)
        assertEquals(DayState.SLIPPED, r.day(stamp(4)))
        assertEquals(DayState.CLEAN, r.day(stamp(3)))
        assertEquals(DayState.NONE, r.day(stamp(11)), "before it began")
        assertFalse(r.dueToday); assertFalse(r.doneToday)
    }

    @Test
    fun aSlipTodayStartsOver() {
        val r = rowOf(quit, check("q", 0, HabitCheckin.SLIPPED))
        assertEquals(0, r.stats.currentStreak)
        assertTrue(r.slippedToday)
        assertEquals(10, r.stats.longestStreak)
    }

    @Test
    fun aLimitIsBrokenByItsAmountWhateverAnOldClientWrote() {
        val h = Habit(id = "l", name = "Games", kind = Habit.KIND_LIMIT, type = Habit.TYPE_REAL, goal = 30.0, unit = "min", targetStartDate = stamp(5))
        val r = rowOf(h, check("l", 2, status = 2, value = 45.0), check("l", 1, status = 2, value = 30.0), check("l", 0, status = 1, value = 18.0))
        assertEquals(setOf(stamp(2)), r.slipStamps)
        assertEquals(2, r.stats.currentStreak)
        assertEquals(18.0, r.used)
        assertFalse(r.doneToday)
    }

    @Test
    fun aWeeklyLimitAddsUpFromMonday() {
        val h = Habit(id = "l", kind = Habit.KIND_LIMIT, type = Habit.TYPE_REAL, goal = 3.0, limitPeriod = "week", targetStartDate = stamp(14))
        // Last week: 2 on Tuesday, 2 on Friday = over on Friday.
        val r = rowOf(h, check("l", 6, value = 2.0), check("l", 3, value = 2.0), check("l", 0, value = 1.0))
        assertEquals(setOf(stamp(3)), r.slipStamps)
        assertEquals(1.0, r.used, "this week only")
        assertEquals("weeks", r.stats.unit)
        assertEquals(0, r.stats.currentStreak)
        assertEquals(1, r.stats.longestStreak)
    }

    @Test
    fun aSkippedDayNeitherCountsNorBreaks() {
        val h = Habit(id = "h", repeatRule = "RRULE:FREQ=DAILY;INTERVAL=1")
        val r = rowOf(h, check("h", 1), check("h", 2, HabitCheckin.SKIPPED, 0.0), check("h", 3), check("h", 4))
        assertEquals(3, r.stats.currentStreak)
        assertEquals(DayState.EXCUSED, r.day(stamp(2)))
        assertEquals(DayState.OPEN, r.day(stamp(0)))
        val gap = rowOf(h, check("h", 1), check("h", 3))
        assertEquals(1, gap.stats.currentStreak)
        assertEquals(DayState.MISSED, gap.day(stamp(2)))
        assertFalse(gap.missedBefore, "yesterday was done")
        assertTrue(rowOf(h, check("h", 2)).missedBefore)
    }

    @Test
    fun aChoreCountsFromTheLastTime() {
        val h = Habit(id = "c", kind = Habit.KIND_CHORE, repeatRule = "RRULE:FREQ=DAILY;INTERVAL=3", repeatFrom = "last", targetStartDate = stamp(20))
        val r = rowOf(h, check("c", 2), check("c", 5), check("c", 9))
        assertEquals(ChoreDue(Stamp.of(DAY.plus(1, DateTimeUnit.DAY)), 1, 2.0 / 3), r.due)
        assertFalse(r.dueToday)
        assertEquals("times", r.stats.unit)
        assertEquals(3, r.stats.currentStreak, "4 days is within 3 + 1")
        val late = rowOf(h, check("c", 6))
        assertEquals(-3, late.due!!.daysLeft); assertEquals(1.0, late.due!!.share)
        assertTrue(late.dueToday)
        assertEquals(0, late.stats.currentStreak)
        assertEquals(0, rowOf(h).due!!.daysLeft, "never done = due now")
    }

    @Test
    fun oneWeekdayCountsInWeeks() {
        val h = Habit(id = "c", kind = Habit.KIND_CHORE, repeatRule = "RRULE:FREQ=WEEKLY;BYDAY=TH", targetStartDate = stamp(40))
        val r = rowOf(h, check("c", 4), check("c", 11))
        assertEquals("weeks", r.stats.unit); assertEquals(2, r.stats.currentStreak)
        assertEquals("days", rowOf(h.copy(repeatRule = "RRULE:FREQ=WEEKLY;BYDAY=MO,TH"), check("c", 4)).stats.unit)
    }

    @Test
    fun aWeeklyChoreIsDueOnItsReminderDay() {
        val h = Habit(id = "c", kind = Habit.KIND_CHORE, repeatRule = "RRULE:FREQ=WEEKLY;TT_TIMES=1", remindFrom = 5, targetStartDate = stamp(20))
        assertEquals(4, rowOf(h).due!!.daysLeft, "Friday")
        assertEquals(11, rowOf(h, check("c", 0)).due!!.daysLeft, "done this week: next Friday")
    }

    @Test
    fun goalsAddUpAndTrackKeepsTheLastValue() {
        val goal = Habit(id = "g", kind = Habit.KIND_GOAL, type = Habit.TYPE_REAL, goal = 100.0)
        val r = rowOf(goal, check("g", 5, value = 20.0), check("g", 1, value = 15.0))
        assertEquals(35.0, r.total); assertFalse(r.dueToday)
        val track = Habit(id = "t", kind = Habit.KIND_TRACK, type = Habit.TYPE_REAL)
        assertEquals(71.5, rowOf(track, check("t", 3, value = 72.0), check("t", 1, value = 71.5)).total)
    }

    @Test
    fun strengthGrowsSlowlyAndAMissCostsLittle() {
        val h = Habit(id = "h", repeatRule = "RRULE:FREQ=DAILY;INTERVAL=1", targetStartDate = stamp(30))
        val all = (1..30).map { check("h", it) }.toTypedArray()
        val full = rowOf(h, *all).strength
        assertTrue(full > 0.94 && full < 0.97, "$full")
        val missed = rowOf(h, *all.drop(1).toTypedArray()).strength
        assertTrue(missed < full && full - missed < 0.11)
        assertEquals(0.0, rowOf(h).strength)
        // A quit habit without a start date begins at its first slip.
        val quit = Habit(id = "q", kind = Habit.KIND_QUIT)
        assertTrue(rowOf(quit, check("q", 17, HabitCheckin.SLIPPED, 0.0)).strength > 0.7, "16 clean days since")
    }

    @Test
    fun levels() {
        assertEquals(HabitLevel(0, 1, 0.0), HabitLevel.of(0))
        assertEquals(HabitLevel(4, 6, 10.0 / 16), HabitLevel.of(24))
        assertEquals(HabitLevel(13, 0, 1.0), HabitLevel.of(2000))
    }

    @Test
    fun oldHabitsKeepWorkingAsTheyDid() {
        val h = Habit(id = "h", icon = "📖", repeatRule = "RRULE:FREQ=WEEKLY;TT_TIMES=3")
        assertEquals(Habit.KIND_BUILD, h.kind)
        val r = rowOf(h, check("h", 0))
        assertTrue(r.doneToday)
        assertEquals("book", r.iconId)
    }

    @Test
    fun emojiAndWordsFindTheirIcon() {
        assertEquals("smile", HabitIcons.idFor(Habit(id = "1", icon = "😊")) ?: HabitIcons.idFor(Habit(id = "1", icon = "😃")))
        assertNull(HabitIcons.idFor(Habit(id = "1", icon = "🧿")), "no drawing: the emoji stays")
        assertEquals("glass", HabitIcons.idFor(Habit(id = "1", icon = "habit_drink_water", name = "Uống nước")))
        assertEquals("clip", HabitIcons.idFor(Habit(id = "1", name = "Xyz")))
        assertEquals("pen", HabitIcons.idFor(Habit(id = "1", icon = "📖", iconId = "pen")))
        assertEquals(100, HabitIcons.ALL.size); assertEquals(100, HabitIcons.ALL.map { it.id }.toSet().size)
        assertTrue(HabitIcons.ALL.all { it.tone in HabitIcons.TONES })
    }

    @Test
    fun tones() {
        HabitIcons.TONE_HEX.forEach { (tone, hex) -> assertEquals(tone, HabitIcons.nearestTone(hex)) }
        assertEquals("pink", HabitIcons.toneFor(Habit(id = "1", tone = "pink", color = "#6CBF7A")))
        assertEquals("green", HabitIcons.toneFor(Habit(id = "1", tone = "neon", color = "#6CBF7A")))
        assertNull(HabitIcons.nearestTone("red"))
        assertTrue(HabitIcons.search("read").any { it.id == "book" }); assertEquals(100, HabitIcons.search(" ").size)
    }
}

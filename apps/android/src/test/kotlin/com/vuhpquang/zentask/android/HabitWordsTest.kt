package com.vuhpquang.zentask.android

import com.vuhpquang.zentask.android.ui.CheckLook
import com.vuhpquang.zentask.android.ui.HabitLine
import com.vuhpquang.zentask.android.ui.HabitWords
import com.vuhpquang.zentask.android.ui.range
import com.vuhpquang.zentask.habits.HabitBadge
import com.vuhpquang.zentask.habits.HabitBadges
import com.vuhpquang.zentask.habits.HabitBoard
import com.vuhpquang.zentask.habits.HabitHistory
import com.vuhpquang.zentask.habits.HabitReview
import com.vuhpquang.zentask.habits.HabitRow
import com.vuhpquang.zentask.habits.HabitScript
import com.vuhpquang.zentask.habits.RewardsBoard
import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.model.HabitCheckin
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HabitWordsTest {
    /** Monday 28 December 2026. */
    private val today = LocalDate(2026, 12, 28)
    private val daily = "RRULE:FREQ=DAILY;INTERVAL=1"
    private fun stamp(ago: Int) = Stamp.of(today.minus(ago, DateTimeUnit.DAY))
    private fun habit(kind: String = Habit.KIND_BUILD, rule: String? = daily, began: Int = 40) =
        Habit(id = "h", name = "Read 20 pages", kind = kind, repeatRule = rule, targetStartDate = stamp(began))
    private fun check(ago: Int, value: Double = 1.0, status: Int = HabitCheckin.DONE) = HabitCheckin(id = "c$ago", habitId = "h", stamp = stamp(ago), value = value, status = status)
    private fun row(h: Habit, vararg c: HabitCheckin): HabitRow = HabitBoard.rows(listOf(h), c.toList(), today, TimeZone.UTC).single()

    @Test
    fun oneIsSingular() {
        assertEquals("1 day in a row", HabitWords.inARow(1, "days"))
        assertEquals("6 days in a row", HabitWords.inARow(6, "days"))
        assertEquals("1 cup", HabitWords.amount(1.0, "cups"))
        assertEquals("1 glass", HabitWords.amount(1.0, "glass"))
        assertEquals("1 day clean", HabitWords.clean(1, "days"))
        assertEquals("1.5 cups", HabitWords.amount(1.5, "cups"))
        assertEquals("5", HabitWords.amount(5.0, ""))
    }

    @Test
    fun aMissSaysSoAndPaysDouble() {
        val r = row(habit(), check(2), check(3))
        assertEquals(HabitLine("Missed yesterday", HabitLine.Mood.Slip), HabitWords.line(r))
        assertEquals(CheckLook.Missed, HabitWords.look(r))
        assertEquals(20, HabitWords.coins(r))
        val back = row(habit(), check(0), check(2))
        assertEquals(HabitLine("1 day in a row", HabitLine.Mood.Good), HabitWords.line(back))
        assertEquals("Done today", HabitWords.checkIn(back))
    }

    @Test
    fun everyKindHasItsOwnLine() {
        val water = habit().copy(type = Habit.TYPE_REAL, goal = 8.0, unit = "cups")
        val some = row(water, check(0, 5.0, HabitCheckin.PARTIAL), check(1, 8.0))
        assertEquals("5 of 8 cups", HabitWords.line(some).text)
        assertEquals("One more cup", HabitWords.checkIn(some))
        val quit = habit(Habit.KIND_QUIT, null)
        assertEquals("40" to "days clean", HabitWords.gallery(row(quit)))
        val slipped = row(quit, check(0, 1.0, HabitCheckin.SLIPPED))
        assertEquals("0", HabitWords.number(slipped))
        assertEquals(HabitLine("Slipped today", HabitLine.Mood.Slip), HabitWords.strip(slipped))
        val limit = habit(Habit.KIND_LIMIT, null).copy(type = Habit.TYPE_REAL, goal = 30.0, step = 5.0, unit = "min")
        assertEquals(HabitLine("18 of 30 min", HabitLine.Mood.Good), HabitWords.strip(row(limit, check(0, 18.0))))
        assertEquals(HabitLine.Mood.Slip, HabitWords.strip(row(limit, check(0, 45.0, HabitCheckin.SLIPPED))).tone)
        assertEquals("+ 5 min", HabitWords.add(limit))
        assertEquals(listOf(15.0, 30.0, 60.0), HabitWords.quickAmounts(limit))
        val goal = habit(Habit.KIND_GOAL, null).copy(type = Habit.TYPE_REAL, goal = 12.0, unit = "books", endDate = 20271231)
        assertEquals("3 of 12 books", HabitWords.line(row(goal, check(2, 2.0), check(9, 1.0))).text)
        assertEquals("12 books by 31 Dec 2027", HabitWords.rule(goal))
    }

    @Test
    fun aWeekdayHabitCountsWeeks() {
        val r = row(habit(rule = "RRULE:FREQ=WEEKLY;BYDAY=MO"), check(0), check(7), check(14))
        assertEquals("3 weeks in a row", HabitWords.line(r).text)
        assertEquals("Every Monday", HabitWords.schedule(r.habit))
        assertEquals("Once a week", HabitWords.schedule(habit(rule = "RRULE:FREQ=WEEKLY;TT_TIMES=1")))
    }

    @Test
    fun choresSayWhenTheyAreDue() {
        assertEquals("Today", HabitWords.due(stamp(2), -2))
        assertEquals("Tomorrow", HabitWords.due(20261229, 1))
        assertEquals("Thu", HabitWords.due(20261231, 3))
        assertEquals("4 Jan", HabitWords.due(20270104, 7))
    }

    @Test
    fun notificationsAskAndTellInAFewWords() {
        val quit = habit(Habit.KIND_QUIT)
        val limit = habit(Habit.KIND_LIMIT).copy(unit = "min")
        assertEquals("Clean today?", HabitWords.ask(quit, yesterday = false))
        assertEquals("How long yesterday?", HabitWords.ask(limit, yesterday = true))
        assertEquals("How much today?", HabitWords.ask(limit.copy(unit = "cups"), yesterday = false))
        assertEquals("You are home", HabitWords.place("Home", leaving = false))
        assertEquals("You left Gym", HabitWords.place("Gym", leaving = true))
        val games = habit(rule = "RRULE:FREQ=WEEKLY;TT_TIMES=1").copy(script = HabitScript(cmd = "true").encode())
        assertEquals("Done on the Mac, 2 weeks in a row", HabitWords.doneOnMac(row(games, check(0), check(6))))
    }

    @Test
    fun theBadgeRowShowsTheBestOfEachFamily() {
        fun badge(id: String, family: String, progress: Int, goal: Int) = HabitBadge(id = id, family = family, number = goal, name = id, goal = goal, progress = progress, earned = progress >= goal)
        val all = listOf(
            badge("row_7", HabitBadges.STREAK, 7, 7), badge("row_30", HabitBadges.STREAK, 30, 30), badge("row_66", HabitBadges.STREAK, 35, 66),
            badge("done_10", HabitBadges.DONE, 10, 10), badge("done_100", HabitBadges.DONE, 90, 100), badge("first_stack", HabitBadges.SPECIAL, 1, 1),
        )
        val board = RewardsBoard(coins = 0, shields = 0, quests = emptyList(), store = emptyList(), badges = all, perDay = 40)
        assertEquals(listOf("row_30", "done_10", "first_stack", "row_7", "done_100"), HabitWords.shelf(board, 5).map { it.id })
    }

    @Test
    fun reviewNamesItsDays() {
        val x = HabitHistory(listOf(habit()), listOf(check(0)), emptyList(), today, TimeZone.UTC, LocalDate(2026, 12, 1))
        fun of(d: LocalDate, month: Boolean) = range(HabitReview.of(x, d, month))
        assertEquals("21 to 27 Dec", of(LocalDate(2026, 12, 24), false))
        assertEquals("28 Dec to 3 Jan", of(today, false))
        assertEquals("December 2026", of(today, true))
    }

    @Test
    fun onlyTheNewAreasAreReported() {
        assertEquals("habit_wait", habitFeature("wait:abc"))
        assertEquals("habit_review", habitFeature("review"))
        assertNull(habitFeature("one:abc"))
    }
}

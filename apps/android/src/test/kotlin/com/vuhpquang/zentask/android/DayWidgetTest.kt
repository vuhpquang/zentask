package com.vuhpquang.zentask.android

import com.vuhpquang.zentask.calendar.CalendarEntry
import com.vuhpquang.zentask.habits.HabitRow
import com.vuhpquang.zentask.habits.HabitStats
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.model.Task
import com.vuhpquang.zentask.tasks.ScheduleItem
import com.vuhpquang.zentask.tasks.TaskRow
import com.vuhpquang.zentask.tasks.TodayBoard
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DayWidgetTest {
    private val zone = ZoneId.of("Asia/Ho_Chi_Minh")
    private val today = LocalDate.of(2026, 12, 30)

    /** Today at [clock] ("10:20"), or on another day ("+1 01:00"). */
    private fun at(clock: String): Long {
        val day = if (' ' in clock) today.plusDays(clock.substringBefore(' ').toLong()) else today
        return LocalDateTime.parse("${day}T${clock.substringAfter(' ')}").atZone(zone).toInstant().toEpochMilli()
    }

    private fun event(id: String, from: String, to: String) = DayLine(id, id, isTask = false, color = "#9479E0", start = at(from), end = at(to))
    private fun task(id: String, from: String, to: String = from, priority: Int = 0) = DayLine(id, id, isTask = true, priority = priority, start = at(from), end = at(to))
    private fun plain(id: String) = DayLine(id, id, isTask = true)

    /** The day on the approved boards. */
    private val board = listOf(
        event("guitar", "10:00", "11:00"), task("photos", "11:30", priority = 3), event("lunch", "13:00", "14:30"),
        task("monstera", "15:00", "16:00"), task("library", "17:00"), event("film", "19:00", "21:00"),
    )

    private fun day(now: String, timed: List<DayLine> = board, overdue: List<DayLine> = emptyList(), anyTime: List<DayLine> = emptyList(), allDay: List<DayLine> = emptyList(), tomorrow: List<DayLine> = emptyList(), done: Int = 0) =
        DayGlance(at(now), zone, overdue, allDay, timed, anyTime, tomorrow, emptyList(), done)

    // ---- what goes where ----

    private fun row(id: String, title: String = id, priority: Int = 0) =
        TaskRow(Task(id = id, title = title, priority = priority), emptyList(), 0, 0, "Inbox", false)
    private fun entry(id: String, from: String, to: String, allDay: Boolean = false, kind: String = "event") = CalendarEntry(id, kind, id, at(from), at(to), allDay, "#DD78A8")
    private fun item(e: CalendarEntry) = ScheduleItem(e.id, e.start, e.end, e.title, e.color, "", null, e)
    private fun item(r: TaskRow, from: String, to: String = from) = ScheduleItem(r.task.id, at(from), at(to), r.task.title, "#6CBF7A", "", r, null)
    private fun habit(id: String, kind: String = Habit.KIND_BUILD, done: Boolean = false) =
        HabitRow(Habit(id = id, name = id, kind = kind), HabitStats(0, 0, 0, "days"), "Every day", emptySet(), emptyMap(), 0.0, done, true, false)

    @Test
    fun readsTheTodayBoard() {
        val b = TodayBoard(
            habits = listOf(habit("water"), habit("scroll", Habit.KIND_QUIT)), allDay = listOf(entry("holiday", "00:00", "+1 00:00", allDay = true)),
            schedule = listOf(item(entry("guitar", "10:00", "11:00")), item(row("photos", priority = 3), "11:30")),
            anyTime = listOf(row("passport", title = " ")), overdue = listOf(row("train", priority = 5)), doneToday = listOf(Task(id = "d", title = "d")),
        )
        val g = DayGlance.of(b, TodayBoard(emptyList(), listOf(entry("trip", "+1 00:00", "+2 00:00", allDay = true)), listOf(item(row("flowers"), "+1 09:00")), listOf(row("gifts")), listOf(row("train"))), at("10:20"), zone) { today.minusDays(2) }
        assertEquals(listOf("guitar", "photos"), g.timed.map { it.id })
        assertEquals(listOf(false, true), g.timed.map { it.isTask })
        assertEquals("#6CBF7A", g.timed[1].color)
        assertEquals(3, g.timed[1].priority)
        assertEquals("Untitled", g.anyTime.single().title)
        assertEquals(today.minusDays(2), g.overdue.single().day)
        assertEquals(listOf("holiday"), g.allDay.map { it.id })
        // Tomorrow: all day, then by time, then without a time; what is still open today isn't tomorrow's.
        assertEquals(listOf("trip", "flowers", "gifts"), g.tomorrow.map { it.id })
        // Habits to stay away from aren't ticked, so they aren't in the strip.
        assertEquals(listOf("water"), g.habits.map { it.habit.id })
        assertEquals(1, g.done)
    }

    @Test
    fun anEventThatCoversTheWholeDayIsAllDay() {
        val long = entry("camp", "-1 08:00", "+1 20:00")
        val g = DayGlance.of(TodayBoard(emptyList(), emptyList(), listOf(item(long)), emptyList(), emptyList()), null, at("10:20"), zone) { null }
        assertEquals(emptyList(), g.timed)
        assertEquals(listOf("camp"), g.allDay.map { it.id })
    }

    @Test
    fun aTimedTaskAboveTheHoursIsNotLost() {
        val g = day("10:20", listOf(task("run", "07:00"), event("breakfast", "07:00", "07:30"), task("call", "08:15", "09:30"), task("mail", "08:45")) + board)
        // From 09:00: "run" is over the edge; "call" and "mail" still reach into the hours.
        assertEquals(listOf("run"), g.earlier(9).map { it.id })
        assertEquals(emptyList(), g.earlier(7).map { it.id })
    }

    @Test
    fun theOneColumnListKeepsTodayInSight() {
        val late = listOf(plain("a"), plain("b"), plain("c"), plain("d"))
        val rows = day("12:00", overdue = late, anyTime = listOf(plain("passport")), allDay = listOf(plain("holiday"))).oneList(limit = 40)
        // Two overdue tasks and how many more, then the day without the events that are over, then the rest.
        assertEquals(listOf("a", "b", "+2", "holiday", "photos", "lunch", "monstera", "library", "film", "passport"), rows.map { (it as? DayRow.Line)?.line?.id ?: "+${(it as DayRow.More).count}" })
        assertEquals(3, day("12:00", overdue = late.take(3)).oneList(40).count { it is DayRow.Line && it.line.id in "abc" })
    }

    @Test
    fun aLongListEndsWithHowManyMore() {
        val rows = day("12:00", timed = emptyList(), anyTime = List(50) { plain("t$it") }).oneList(limit = 40)
        assertEquals(40, rows.size)
        assertEquals(11, assertIs<DayRow.More>(rows.last()).count)
    }

    private fun words(rows: List<DayRow>) = rows.map {
        when (it) { is DayRow.Caption -> "${it.kind} ${it.count}"; is DayRow.Line -> it.line.id; is DayRow.More -> "+${it.count}"; DayRow.Clear -> "clear" }
    }

    @Test
    fun besideTheHoursOnlyWhatIsNotInThem() {
        val g = day("10:20", listOf(task("run", "07:00")) + board, overdue = listOf(plain("train")), anyTime = listOf(plain("passport"), plain("bike")), tomorrow = listOf(plain("flowers")))
        assertEquals(listOf("Overdue 1", "train", "Earlier 1", "run", "AnyTime 2", "passport", "bike"), words(g.sideList(9, 40)))
        // Only things with an hour are left: tomorrow fills the space, without saying today is over.
        assertEquals(listOf("Tomorrow 1", "flowers"), words(day("10:20", tomorrow = listOf(plain("flowers"))).sideList(9, 40)))
    }

    @Test
    fun anEmptyDayShowsTomorrow() {
        val g = day("10:20", emptyList(), allDay = listOf(plain("holiday")), tomorrow = listOf(plain("flowers"), plain("gifts")))
        assertEquals(listOf("clear", "Tomorrow 2", "flowers", "gifts"), words(g.sideList(9, 40)))
        assertEquals(listOf("holiday", "clear", "Tomorrow 2", "flowers", "gifts"), words(g.oneList(40)))
        assertEquals(listOf("clear"), words(day("10:20", emptyList()).sideList(9, 40)))
    }

    @Test
    fun captionsAreNotCountedAsLeftOut() {
        val rows = day("10:20", overdue = List(9) { plain("o$it") }, anyTime = List(5) { plain("a$it") }).sideList(9, limit = 8)
        assertEquals(8, rows.size)
        // Caption and six tasks are shown: three overdue ones and five others are not.
        assertEquals(8, assertIs<DayRow.More>(rows.last()).count)
    }

    // ---- hours ----

    @Test
    fun theHoursStartOneHourBeforeNow() {
        assertEquals(9, DayHours.first(nowMinute = 10 * 60 + 20, shown = 7.3f))
        assertEquals(0, DayHours.first(nowMinute = 20, shown = 7.3f))
        // Late in the day the column stays full instead of running out.
        assertEquals(16, DayHours.first(nowMinute = 22 * 60, shown = 7.3f))
        assertEquals(0, DayHours.first(nowMinute = 22 * 60, shown = 30f))
    }

    private fun blocks(lines: List<DayLine>, from: Int = 9, columns: Int = 3) = DayHours.blocks(lines, today, zone, from, hour = 56f, least = 26f, short = 36f, maxColumns = columns)

    @Test
    fun blocksSitAtTheirTime() {
        val b = blocks(board)
        assertEquals(listOf("guitar", "photos", "lunch", "monstera", "library", "film"), b.map { it.line!!.id })
        assertEquals(56f, b[0].top); assertEquals(54f, b[0].height)
        // A task without a length: one line, taller than its half hour where there is room.
        assertEquals(140f, b[1].top); assertEquals(36f, b[1].height)
        assertEquals(82f, b[2].height)
        assertTrue(b.all { it.columns == 1 })
    }

    @Test
    fun shortBlocksDontRunIntoTheNextOne() {
        val b = blocks(listOf(event("standup", "09:30", "09:45"), task("mail", "10:00"), task("call", "10:30")))
        assertEquals(listOf(1, 1, 1), b.map { it.columns })
        b.zipWithNext { one, next -> assertTrue(one.top + one.height <= next.top, "${one.line!!.id} runs into ${next.line!!.id}") }
        assertEquals(36f, b.last().height)
    }

    @Test
    fun overlappingBlocksShareTheWidth() {
        val b = blocks(listOf(event("a", "10:00", "12:00"), event("b", "11:00", "13:00"), task("c", "12:15"), event("d", "14:00", "15:00")))
        assertEquals(listOf(0 to 2, 1 to 2, 0 to 2, 0 to 1), b.map { it.column to it.columns })
    }

    @Test
    fun moreThanFitsBecomesACount() {
        val b = blocks(listOf(event("a", "10:00", "12:00"), event("b", "10:00", "12:00"), event("c", "10:00", "11:00"), event("d", "10:30", "11:30")), columns = 2)
        assertEquals(listOf("a", null), b.map { it.line?.id })
        assertEquals(3, b[1].more)
        assertEquals(56f, b[1].top); assertEquals(110f, b[1].height)
    }

    @Test
    fun blocksAreCutAtTheEdgesOfTheDay() {
        val b = blocks(listOf(event("night", "-1 23:00", "01:30"), event("party", "22:30", "+1 02:00"), task("teeth", "23:55")), from = 0)
        assertEquals(0f, b[0].top); assertEquals(82f, b[0].height)
        val bottom = 24 * 56f
        for (x in b) assertTrue(x.top + x.height <= bottom)
        // The part above the first hour shown is cut too.
        assertEquals(0f, blocks(listOf(event("long", "07:00", "10:00"))).single().top)
        assertEquals(54f, blocks(listOf(event("long", "07:00", "10:00"))).single().height)
        assertEquals(emptyList(), blocks(listOf(event("over", "07:00", "09:00"))))
    }

    // ---- now and next ----

    @Test
    fun nowIsWhatIsOnAndNextIsWhatFollows() {
        val g = day("10:20")
        val on = assertIs<NowCard.On>(g.card())
        assertEquals("guitar", on.line.id)
        assertEquals(emptyList(), on.others)
        assertEquals(listOf("photos", "lunch", "monstera", "library", "film"), g.next().map { it.id })
        // A task without a length is on for half an hour.
        assertEquals("photos", assertIs<NowCard.On>(day("11:59").card()).line.id)
        assertIs<NowCard.Free>(day("12:00").card())
    }

    @Test
    fun ofTwoThingsAtOnceTheOneThatBeganLastIsBig() {
        val on = assertIs<NowCard.On>(day("10:20", listOf(event("camp", "08:00", "18:00"), event("guitar", "10:00", "11:00"))).card())
        assertEquals("guitar", on.line.id)
        assertEquals(listOf("camp"), on.others.map { it.id })
    }

    @Test
    fun betweenThingsItSaysHowLongIsFree() {
        assertEquals(at("11:30"), assertIs<NowCard.Free>(day("11:10").card()).until)
        // Nothing more with an hour, but tasks are left: never "nothing left".
        val rest = assertIs<NowCard.Free>(day("21:30", anyTime = listOf(plain("passport")), overdue = listOf(plain("train"))).card())
        assertNull(rest.until)
        assertEquals(5, rest.left) // photos, monstera and library weren't ticked either
        assertEquals(6, assertIs<NowCard.Clear>(day("21:30", listOf(event("film", "19:00", "21:00")), done = 6).card()).done)
    }

    @Test
    fun nothingLeftOnlyWhenNothingIsLeft() {
        assertTrue(day("10:20", emptyList()).nothingLeft)
        assertTrue(day("10:20", emptyList(), allDay = listOf(plain("holiday"))).nothingLeft)
        assertTrue(!day("10:20").nothingLeft)
        assertTrue(!day("21:30", listOf(task("late", "08:00"))).nothingLeft)
        assertTrue(!day("10:20", emptyList(), anyTime = listOf(plain("a"))).nothingLeft)
    }

    // ---- ribbon ----

    @Test
    fun theRibbonShowsTheDayFromEightToTen() {
        val r = DayRibbon.of(board, at("10:20"), zone)
        assertEquals(8 to 22, r.from to r.to)
        assertEquals(6, r.pieces.size)
        assertEquals(620, r.now)
        assertEquals(listOf(8, 10, 12, 14, 16, 18, 20, 22), r.ticks(width = 756f, label = 32f))
        assertEquals(listOf(8, 12, 16, 20), r.ticks(width = 300f, label = 48f)) // a phone, 12 hour clock
        // The first and the last hour stand inside the bar, so they come closer to their neighbours.
        val whole = DayRibbon.of(listOf(event("night", "-1 23:00", "01:30"), event("party", "22:30", "+1 02:00")), at("10:20"), zone)
        assertEquals(listOf(0, 4, 8, 12, 16, 20, 24), whole.ticks(width = 488f, label = 33f))
    }

    @Test
    fun theRibbonGrowsForEarlyAndLateHours() {
        val r = DayRibbon.of(listOf(event("flight", "05:30", "07:00"), event("party", "21:00", "+1 02:00")), at("10:20"), zone)
        assertEquals(5 to 24, r.from to r.to)
        assertEquals(24 * 60, r.pieces.last().end)
        assertEquals(8 to 24, DayRibbon.of(emptyList(), at("23:10"), zone).let { it.from to it.to })
        assertEquals(2 to 22, DayRibbon.of(emptyList(), at("02:10"), zone).let { it.from to it.to })
    }

    @Test
    fun overlapsOnTheRibbonGetLanes() {
        val r = DayRibbon.of(listOf(event("a", "10:00", "12:00"), event("b", "11:00", "13:00"), event("c", "14:00", "15:00")), at("10:20"), zone)
        assertEquals(listOf(0 to 2, 1 to 2, 0 to 1), r.pieces.map { it.lane to it.lanes })
    }

    // ---- what fits ----

    private fun fit(w: Float, h: Float, habits: Boolean = true, row: Float = 44f, card: Float = 118f) = NowFit.of(w, h, card = card, row = row, head = 52f, ribbonLabel = 16f, habitName = 18f, habits = habits)

    @Test
    fun theNowWidgetKeepsItsDrawnSizes() {
        assertEquals(NowFit(wide = true, card = 192f, rows = 3, ribbon = 44f, habits = 84f), fit(788f, 424f))
        assertEquals(NowFit(wide = false, card = 118f, rows = 1, ribbon = 32f, habits = 56f), fit(520f, 336f))
    }

    @Test
    fun aLowNowWidgetDropsTheRibbonThenTheRowThenTheHabits() {
        assertEquals(listOf(true, true, true), fit(360f, 320f).let { listOf(it.ribbon > 0, it.rows > 0, it.habits > 0) })
        assertEquals(listOf(false, true, true), fit(360f, 250f).let { listOf(it.ribbon > 0, it.rows > 0, it.habits > 0) })
        assertEquals(listOf(false, false, true), fit(360f, 190f).let { listOf(it.ribbon > 0, it.rows > 0, it.habits > 0) })
        assertEquals(NowFit(wide = false, card = 104f, rows = 0, ribbon = 0f, habits = 0f), fit(360f, 130f))
        assertEquals(0f, fit(788f, 424f, habits = false).habits)
        // A high one shows more of what comes, in whole rows.
        assertEquals(4, fit(360f, 480f).rows)
        assertEquals(4, fit(656f, 484f).rows)
        // Large text: the card gets the height its three lines need before anything else is added.
        assertEquals(166f, fit(360f, 480f, row = 50f, card = 166f).card)
        // Whatever the size, the parts never need more than there is.
        for (h in 110..700 step 10) for (w in listOf(250f, 360f, 520f, 656f, 1056f)) for (row in listOf(44f, 58f)) {
            val f = fit(w, h.toFloat(), row = row)
            assertTrue(f.card + (if (f.wide) 0f else f.rows * row) + f.habits + f.ribbonRoom(16f) <= h - NowFit.PADDING, "$w x $h: $f")
            assertTrue(f.card >= 80f, "$w x $h: $f")
        }
    }

    // ---- when to draw again ----

    @Test
    fun redrawsEveryQuarterAndWhenSomethingBeginsOrEnds() {
        assertEquals(at("10:30"), WidgetClock.next(at("10:20"), board, zone))
        assertEquals(at("10:20"), WidgetClock.next(at("10:16"), listOf(event("x", "10:20", "11:00")), zone))
        // Half an hour after a task without a length it isn't "now" any more.
        assertEquals(at("11:35"), WidgetClock.next(at("11:31"), listOf(task("x", "11:05")), zone))
        assertEquals(at("10:45"), WidgetClock.next(at("10:30"), emptyList(), zone))
    }

    @Test
    fun atNightOnlyWhenSomethingChanges() {
        assertEquals(at("+1 00:00"), WidgetClock.next(at("23:05"), emptyList(), zone))
        assertEquals(at("23:40"), WidgetClock.next(at("23:05"), listOf(event("x", "22:00", "23:40")), zone))
        assertEquals(at("06:00"), WidgetClock.next(at("00:00"), emptyList(), zone))
        assertEquals(at("04:30"), WidgetClock.next(at("00:00"), listOf(event("flight", "04:30", "07:00")), zone))
        assertEquals(at("06:15"), WidgetClock.next(at("06:00"), emptyList(), zone))
    }

    // ---- habits and words ----

    @Test
    fun habitsThatDontFitGiveWayToTheOnesToDo() {
        val six = listOf("a", "b", "c", "d", "e", "f").mapIndexed { i, id -> habit(id, done = i in 1..2) }
        assertEquals(six, HabitCells.pick(six, 6).shown)
        assertEquals(0, HabitCells.pick(six, 6).more)
        val five = HabitCells.pick(six, 5)
        assertEquals(listOf("a", "d", "e", "f"), five.shown.map { it.habit.id })
        assertEquals(2, five.more)
        // Done ones fill what is left, still in the owner's order.
        assertEquals(listOf("a", "b", "d"), HabitCells.pick(six.take(5).mapIndexed { i, h -> if (i == 4) habit("e", done = true) else h }, 4).shown.map { it.habit.id })
    }

    @Test
    fun timesFollowTheClockOfTheDevice() {
        val h24 = ClockWords(true, Locale.ENGLISH, zone)
        assertEquals("10:00 – 11:00", h24.span(at("10:00"), at("11:00")))
        assertEquals("11:30", h24.span(at("11:30"), at("11:30")))
        assertEquals("09:00", h24.hour(9))
        assertEquals("00:00", h24.hour(24))
        val h12 = ClockWords(false, Locale.ENGLISH, zone)
        assertEquals("1:00 – 2:30 PM", h12.span(at("13:00"), at("14:30")))
        assertEquals("11:30 AM – 1:00 PM", h12.span(at("11:30"), at("13:00")))
        assertEquals("9 AM", h12.hour(9))
        assertEquals("12 AM", h12.hour(24))
    }
}

package com.vuhpquang.zentask.tasks

import com.vuhpquang.zentask.model.Project
import com.vuhpquang.zentask.model.Tag
import com.vuhpquang.zentask.model.Task
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TimelineSuggestTest {
    private val zone = TimeZone.of("Asia/Ho_Chi_Minh")
    private fun ms(s: String) = LocalDateTime.parse(s).toInstant(zone).toEpochMilliseconds()
    private fun hm(ms: Long) = Instant.fromEpochMilliseconds(ms).toLocalDateTime(zone).time.toString()

    private fun row(id: String, project: String = "inbox", priority: Int = 0) =
        TaskRow(Task(id = id, title = id, projectId = project, priority = priority, isAllDay = true, dueDate = ms("2026-12-21T00:00")), emptyList(), 0, 0, project, false)

    private fun busy(from: String, to: String) = ScheduleItem(from, ms("2026-12-21T$from"), ms("2026-12-21T$to"), "x", null, "", null, null)

    private fun plan(now: String, any: List<TaskRow>, schedule: List<ScheduleItem> = emptyList(), prefs: TimelinePrefs = TimelinePrefs()) =
        TimelineSuggest.plan(TodayBoard(emptyList(), emptyList(), schedule, any, emptyList()), prefs, LocalDateTime.parse(now).toInstant(zone), zone)
            .map { "${it.taskId} ${hm(it.start)}-${hm(it.end)}" }

    // 2026-12-21 is a Monday.
    @Test
    fun fillsFreeGapsHighestPriorityFirst() {
        val out = plan("2026-12-21T08:20", listOf(row("a"), row("b", priority = 5), row("c")), listOf(busy("09:00", "10:00")))
        assertEquals(listOf("b 08:30-09:00", "a 10:00-10:30", "c 10:30-11:00"), out)
    }

    @Test
    fun keepsLunchFreeUnlessTurnedOff() {
        assertEquals(listOf("a 13:00-13:30"), plan("2026-12-21T11:40", listOf(row("a"))))
        assertEquals(listOf("a 11:45-12:15"), plan("2026-12-21T11:40", listOf(row("a")), prefs = TimelinePrefs(keepLunch = false)))
    }

    @Test
    fun listsHaveTheirOwnDaysAndHours() {
        val office = TimelinePrefs().withHours("work", SuggestHours(listOf(1, 2, 3, 4, 5), 9 * 60, 18 * 60))
        assertEquals(listOf("w 09:00-09:30", "a 08:00-08:30"), plan("2026-12-21T06:00", listOf(row("w", "work", 1), row("a")), prefs = office))
        assertEquals(listOf("a 18:00-18:30"), plan("2026-12-21T17:50", listOf(row("w", "work"), row("a")), prefs = office))
        assertEquals(emptyList(), plan("2026-12-21T09:00", listOf(row("w", "work")), prefs = office.withHours("work", SuggestHours(listOf(6, 7)))))
        assertNull(office.withHours("work", null).ownHours("work"))
    }

    @Test
    fun nothingLateInTheDayAndPointTasksKeepHalfAnHour() {
        assertEquals(emptyList(), plan("2026-12-21T20:45", listOf(row("a"))))
        assertEquals(emptyList(), plan("2026-12-21T23:59", listOf(row("a")), prefs = TimelinePrefs(hours = SuggestHours(to = 1440))))
        assertEquals(listOf("a 09:30-10:00"), plan("2026-12-21T09:00", listOf(row("a")), listOf(busy("09:00", "09:00"))))
    }

    @Test
    fun bestHoursGetOneTaskThatFitsInsideThem() {
        fun best(now: String, schedule: List<ScheduleItem> = emptyList(), any: List<TaskRow> = listOf(row("a"), row("b", priority = 5))) =
            TimelineSuggest.inside(TodayBoard(emptyList(), emptyList(), schedule, any, emptyList()), TimelinePrefs(), ms("2026-12-21T17:20"), ms("2026-12-21T19:15"), LocalDateTime.parse(now).toInstant(zone), zone)
                ?.let { "${it.taskId} ${hm(it.start)}-${hm(it.end)}" }
        assertEquals("b 17:30-18:00", best("2026-12-21T09:00"))
        assertEquals("b 18:30-19:00", best("2026-12-21T09:00", listOf(busy("17:00", "18:30"))))
        assertEquals("b 18:15-18:45", best("2026-12-21T18:05"))
        assertNull(best("2026-12-21T18:50"))
        assertNull(best("2026-12-21T09:00", listOf(busy("17:00", "19:00"))))
        assertNull(best("2026-12-21T09:00", any = emptyList()))
    }

    @Test
    fun acceptedTasksLeaveAndOthersStayPut() {
        val slots = listOf(SuggestedSlot(row("a"), 1, 2), SuggestedSlot(row("b"), 3, 4))
        val board = TodayBoard(emptyList(), emptyList(), emptyList(), listOf(row("b")), emptyList())
        assertEquals(listOf("b" to 3L), TimelineSuggest.stillOpen(slots, board).map { it.taskId to it.start })
    }

    @Test
    fun prefsRoundTripAndBrokenJsonIsDefaults() {
        val p = TimelinePrefs(suggestMinutes = 45).withHours("work", SuggestHours(listOf(1, 5), 540, 1080))
        assertEquals(p, TimelinePrefs.parse(p.encode()))
        assertEquals(TimelinePrefs(), TimelinePrefs.parse("{oops"))
        assertEquals("Mon – Fri · 09:00 – 18:00", SuggestHours(listOf(1, 2, 3, 4, 5), 540, 1080).label())
        assertEquals("Mon, Fri", SuggestHours(listOf(1, 5)).daysLabel())
        assertEquals(SuggestHours(from = 1200, to = 1260), SuggestHours(from = 480, to = 600).withFrom(1200))
    }

    @Test
    fun draggingEdgesSnapsAndClamps() {
        val s = MinuteSpan(600, 630)
        assertEquals(MinuteSpan(600, 660), SpanDrag.end(s, 26.0))
        assertEquals(MinuteSpan(600, 615), SpanDrag.end(s, -300.0))
        assertEquals(MinuteSpan(600, 1440), SpanDrag.end(s, 5000.0))
        assertEquals(MinuteSpan(615, 630), SpanDrag.start(s, 300.0))
        assertEquals(MinuteSpan(0, 630), SpanDrag.start(s, -5000.0))
        assertEquals(MinuteSpan(1410, 1440), SpanDrag.move(s, 5000.0))
        assertEquals("10:00 – 11:30 · 1 h 30", MinuteSpan(600, 690).label())
    }

    @Test
    fun suggestionsFilterAndTurnPages() {
        val rows = (1..9).map { row("t$it", if (it == 9) "work" else "inbox") }
        assertEquals((1..7).map { "t$it" }, TaskSuggestions.page(rows, null, 0).map { it.task.id })
        assertEquals(listOf("t8", "t9"), TaskSuggestions.page(rows, null, 1).map { it.task.id })
        assertEquals("t1", TaskSuggestions.page(rows, null, 2).first().task.id)
        assertEquals(listOf("t9"), TaskSuggestions.page(rows, "work", 3).map { it.task.id })
    }

    @Test
    fun quickAddSuggestsWhileTyping() {
        val projects = listOf(Project(id = "w", name = "🏢Works", sortOrder = 2), Project(id = "b", name = "🛍️Want to Buy", sortOrder = 1), Project(id = "d", name = "Đọc sách", sortOrder = 3))
        fun ask(before: String, tags: List<Tag> = emptyList()) = QuickAddSuggest.token(before)?.let { t -> QuickAddSuggest.choices(t, projects, tags).map { it.id } }
        assertEquals(listOf("b", "w"), ask("Call Long ~W"))
        assertEquals(listOf("b"), ask("~buy"))
        assertEquals(listOf("d"), ask("~doc"))
        assertEquals(listOf("inbox", "b", "w", "d"), ask("~"))
        assertEquals(listOf("5"), ask("x !h"))
        assertEquals(listOf("home", "hom"), ask("#hom", listOf(Tag(id = "home", name = "home"))))
        assertNull(ask("wow!"))
        assertNull(ask("~w done"))
        val t = QuickAddSuggest.token("Call ~W")!!
        assertEquals("Call tomorrow", QuickAddSuggest.remove("Call ~W tomorrow", t))
        assertEquals("b", QuickAddParser.parse("Milk ~buy", Instant.fromEpochMilliseconds(0), zone, projects).projectId)
    }

    @Test
    fun typedWordsAndTheWhenTileCompleteEachOther() {
        val now = LocalDateTime.parse("2026-12-21T10:00").toInstant(zone)
        val today = ms("2026-12-21T00:00")
        val friday = ms("2026-12-25T00:00")
        fun time(text: String, day: Long?, minute: Int? = null) = QuickAddSuggest.time(QuickAddParser.parse(text, now, zone, emptyList()), day, minute, now, zone)
        assertEquals(QuickAddSuggest.Time(null, true), time("Milk", null))
        assertEquals(QuickAddSuggest.Time(today, true), time("Milk", today))
        assertEquals(QuickAddSuggest.Time(ms("2026-12-25T14:15"), false), time("Milk", friday, 855))
        assertEquals(QuickAddSuggest.Time(ms("2026-12-25T09:00"), false), time("Milk 9am", friday), "a time keeps the tile's day")
        assertEquals(QuickAddSuggest.Time(ms("2026-12-22T09:00"), false), time("Milk 9am", today), "9am has passed today")
        assertEquals(QuickAddSuggest.Time(ms("2026-12-22T14:15"), false), time("Milk tomorrow", friday, 855), "a day keeps the tile's time")
        assertEquals("Milk !high", QuickAddParser.parse("Milk mai 9h !high", now, zone, emptyList()).let { QuickAddSuggest.strip("Milk mai 9h !high", it, QuickAdd.Kind.DATE) })
    }
}

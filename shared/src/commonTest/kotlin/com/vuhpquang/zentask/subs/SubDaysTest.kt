package com.vuhpquang.zentask.subs

import com.vuhpquang.zentask.calendar.CalendarQueries
import com.vuhpquang.zentask.calendar.CalendarViewOptions
import com.vuhpquang.zentask.model.SubTerm
import com.vuhpquang.zentask.tasks.WidgetOutcome
import com.vuhpquang.zentask.tasks.WidgetRequest
import com.vuhpquang.zentask.tasks.WidgetRequests
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Today, the calendar, the widget and search, on Thursday 14 January 2027. */
class SubDaysTest {
    private val d = Desk(20270101)
    private val internet = d.add("Internet", 275_000, from = 20270112, pays = SubTerm.HAND)
    private val netflix = d.add("Netflix", 260_000, from = 20270114)
    private val cloud = d.add("iCloud+ 2 TB", 249_000, from = 20270118)
    private val mobile = d.add("Mobile plan", null, from = 20270119, pays = SubTerm.HAND)
    private val notion = d.add("Notion", 260_000, trialEnds = 20270116)

    init { d.goTo(20270114) }

    private fun today() = d.center.renewalsToday().map { Triple(it.sub.name, it.line, it.sign) }

    @Test
    fun todayHasWhatIsLateAndWhatRenews() {
        assertEquals(listOf(Triple("Internet", "2 days late", SubSign.RING), Triple("Netflix", "Paid today", SubSign.CHECK)), today())
        // Ticked: it stays, as paid, with its own date to take back.
        d.actions.paid(internet.id, 20270112)
        assertEquals(listOf("Internet" to "Paid today", "Netflix" to "Paid today"), today().map { it.first to it.second })
        assertEquals(20270112, d.center.renewalsToday().first { it.sub.id == internet.id }.due)
        d.actions.clear(internet.id, 20270112)
        d.actions.failed(netflix.id, 20270114)
        assertEquals(listOf("2 days late", "Charge failed Thu 14 Jan"), today().map { it.second })
        d.actions.skip(netflix.id, 20270114)
        assertEquals(listOf("Internet"), today().map { it.first })
        d.center.setPrefs(SubPrefs(today = false))
        assertTrue(today().isEmpty())
    }

    @Test
    fun aDayWithoutOneHasNone() {
        d.actions.paid(internet.id, 20270112)
        d.goTo(20270115)
        assertTrue(today().isEmpty(), "a trial about to end and what renews next week are not today's")
        d.goTo(20270119)
        assertEquals(listOf(Triple("Mobile plan", "Today", SubSign.RING)), today())
    }

    @Test
    fun theCalendarHasEveryDateInView() {
        val week = d.center.calendar(day(20270111), 14)
        assertEquals(
            listOf("Internet 20270112 2 days late", "Netflix 20270114 Paid", "iCloud+ 2 TB 20270118 Renews", "Mobile plan 20270119 Due", "Notion 20270116 Free trial ends"),
            week.map { "${it.title} ${it.sub!!.due} ${it.sub.line}" },
        )
        assertEquals(listOf(true, false, false, false, false), week.map { it.sub!!.needs })
        assertEquals(listOf(false, true, false, false, false), week.map { it.done })
        assertEquals("${internet.id}@20270112", week.first().id)
        assertTrue(week.all { it.allDay && it.kind == "subscription" && it.color == null })
        // Months ahead and after it was cancelled.
        assertEquals(listOf(20270314), d.center.calendar(day(20270301), 31).filter { it.sub!!.subId == netflix.id }.map { it.sub!!.due })
        d.actions.cancel(netflix.id, null)
        assertTrue(d.center.calendar(day(20270301), 31).none { it.sub!!.subId == netflix.id })
        fun shown(options: CalendarViewOptions) = CalendarQueries.days(
            emptyList(), emptyList(), emptyList(), emptyList(), day(20270114), 1, VN, emptySet(), options = options, subscriptions = d.center.calendar(day(20270114), 1),
        ).single().allDay.map { it.title }
        assertEquals(listOf("Netflix"), shown(CalendarViewOptions()))
        assertTrue(shown(CalendarViewOptions(showCompleted = false)).isEmpty())
        d.center.setPrefs(SubPrefs(calendar = false))
        assertTrue(d.center.calendar(day(20270111), 14).isEmpty())
    }

    @Test
    fun aWidgetStaysRightForTheDaysToCome() {
        val days = d.center.widget(6, 3)
        assertEquals(listOf(20270114, 20270115), days.take(2).map { it.day })
        val now = days.first()
        assertEquals("2 need you", now.needs)
        assertEquals(2, now.needsCount)
        assertEquals(listOf("Internet 2 days late", "Notion Sat", "iCloud+ 2 TB Mon"), now.rows.map { "${it.name} ${it.line}" })
        assertEquals(listOf(SubSign.RING, SubSign.REPEAT, SubSign.REPEAT), now.rows.map { it.sign })
        assertEquals(listOf("Notion", "Sat 16 Jan", "in 2 days"), now.next!!.run { listOf(name, day, away) })
        // Monday: the trial has become a payment, iCloud+ is today and the mobile plan tomorrow.
        assertEquals(listOf("Internet 6 days late", "Mobile plan Tomorrow"), days[4].rows.take(2).map { "${it.name} ${it.line}" })
        assertEquals(6, days[5].rows.count { true } + days[6].rows.size)
        val new = Desk(20270114, currency = null).center.widget(1, 3)
        assertTrue(new.size == 2 && new.none { it.ready || it.rows.isNotEmpty() })
    }

    @Test
    fun aPressOnTheWidgetPaysOnce() {
        val requests = WidgetRequests(d.store, zone = { VN })
        fun press(id: String, due: Int, done: Boolean = true, at: Long = d.now) = requests.apply(
            requests.parse("""{"id":"p","kind":"subscription","items":[{"id":"$id"}],"done":$done,"day":$due,"at":$at}""")!!,
        )
        assertEquals(WidgetOutcome.APPLIED, press(internet.id, 20270112))
        assertEquals(DueState.PAID to 20270114, d.schedule(internet.id).on(20270112)!!.let { it.state to it.paidOn })
        assertEquals(WidgetOutcome.ALREADY, press(internet.id, 20270112))
        assertEquals(WidgetOutcome.APPLIED, press(internet.id, 20270112, done = false, at = d.now + 1_000))
        assertEquals(WidgetOutcome.STALE, press(internet.id, 20270113), "no date of it any more")
        // Taken back on another device after the press.
        val before = d.now
        d.now += 60_000
        d.actions.paid(mobile.id, 20270119)
        d.actions.clear(mobile.id, 20270119)
        assertEquals(WidgetOutcome.STALE, press(mobile.id, 20270119, at = before))
        d.actions.cancel(mobile.id, null)
        assertEquals(WidgetOutcome.GONE, press(mobile.id, 20270119))
        assertNull(requests.parse("""{"id":"p","kind":"subscription","items":[{"id":"x"}],"at":1}"""), "without a day")
    }

    @Test
    fun foundByName() {
        d.actions.cancel(notion.id, null)
        fun find(text: String) = d.center.find(text).map { it.sub.name }
        assertEquals(listOf("iCloud+ 2 TB", "Netflix", "Internet", "Mobile plan", "Notion").sorted(), (find("i") + find("o")).distinct().filter { it != "x" }.sorted())
        assertEquals(listOf("Netflix", "Internet"), find("net"), "those that begin with it first")
        assertEquals("Notion", find("o").last(), "a cancelled one last")
        assertTrue(find(" ").isEmpty())
        d.add("Tiền điện", 400_000, from = 20270120)
        assertEquals(listOf("Tiền điện"), find("tien dien"))
        assertFalse(find("260,000").isNotEmpty(), "never by amount")
        assertEquals("iCloud+ 2 TB", d.row(cloud.id).sub.name)
    }
}

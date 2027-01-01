package com.vuhpquang.zentask.subs

import com.vuhpquang.zentask.model.Sub
import com.vuhpquang.zentask.model.SubTerm
import com.vuhpquang.zentask.notify.NotificationPlanner
import com.vuhpquang.zentask.notify.NotificationPrefs
import com.vuhpquang.zentask.tasks.PlannedReminder
import kotlinx.datetime.toLocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/** Each device plans these for itself, from eight in the morning of 14 January 2027 unless a test moves the clock. */
class SubRemindersTest {
    private val d = Desk(20270114).also { it.now -= 3_600_000 }

    private fun PlannedReminder.at(): String = Instant.fromEpochMilliseconds(fireAt).toLocalDateTime(VN).let { "${it.date} ${it.time}" }
    private fun planned(): List<PlannedReminder> = d.center.reminders().sortedBy { it.fireAt }
    private fun said(): List<String> = planned().map { "${it.at()} ${it.title} / ${it.body}" }
    private fun only(vararg off: String) = d.center.setPrefs(SubPrefs(summary = false, dailyUntilPaid = "daily" !in off, trials = "trials" !in off, cards = "cards" !in off, askEvery = if ("ask" in off) 0 else 3))

    @Test
    fun theDayBeforeAtNine() {
        only()
        val s = d.add("iCloud+", 249_000, from = 20270118)
        val one = planned().single()
        assertEquals("2027-01-17 09:00 iCloud+ renews tomorrow / Mon 18 Jan · 249,000 ₫", said().single())
        assertEquals(listOf("zt.b.${s.id}.20270118.1", PlannedReminder.KIND_SUB, s.id, 20270118, emptyList<String>()), one.run { listOf(id, kind, subId, stamp, buttons) })
        // Without an amount the same, and nothing about money.
        d.actions.setPrice(s.id, null, null)
        assertEquals("Mon 18 Jan", planned().single().body)
        d.goTo(20270117)
        d.now += 60_000
        assertTrue(planned().isEmpty(), "nine has passed: not again today")
    }

    @Test
    fun aYearlyOneAWeekBefore() {
        only()
        d.add("Office 365", 1_499_000, from = 20270125, unit = SubTerm.YEAR)
        assertEquals(listOf("2027-01-18 09:00 Office 365 renews in 7 days / Mon 25 Jan · 1,499,000 ₫"), said())
        d.center.setPrefs(SubPrefs(summary = false, renewalDaysYearly = SubPrefs.OFF))
        assertTrue(planned().isEmpty())
        d.center.setPrefs(SubPrefs(summary = false, renewalDaysYearly = 0, renewalMinutes = 8 * 60 + 30))
        assertEquals(listOf("2027-01-25 08:30 Office 365 renews today / Mon 25 Jan · 1,499,000 ₫"), said())
        d.goTo(20270125)
        d.now -= 3_600_000
        assertEquals(1, planned().size, "on the day itself too, though it counts as paid by then")
    }

    @Test
    fun severalOfOneDayAreOneNotification() {
        only()
        val a = d.add("Netflix", 260_000, from = 20270118)
        d.add("Gym", 450_000, from = 20270118, pays = SubTerm.HAND)
        d.add("iCloud+", 249_000, from = 20270118)
        val day = planned().first()
        assertEquals("2027-01-17 09:00 3 renew tomorrow / Gym, iCloud+, Netflix · 959,000 ₫", said().first())
        assertEquals(listOf("zt.b.all.20270118.1", ""), listOf(day.id, day.subId))
        d.actions.setPrice(a.id, null, null)
        assertEquals("Gym, iCloud+, Netflix", planned().first().body, "a sum that leaves one out would be wrong")
    }

    @Test
    fun byHandOnTheDayAndThenDailyUntilPaid() {
        only()
        val s = d.add("Mobile plan", null, from = 20270119, pays = SubTerm.HAND)
        assertEquals(
            listOf("2027-01-18 09:00 Mobile plan is due tomorrow / Tue 19 Jan", "2027-01-19 09:00 Mobile plan is due today / Tue 19 Jan", "2027-01-20 09:00 Mobile plan, 1 day late / Due Tue 19 Jan"),
            said().take(3),
        )
        assertEquals(listOf("paid"), planned().first().buttons)
        assertEquals(listOf("paid", "tomorrow"), planned()[1].buttons)
        val ids = planned().map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        d.goTo(20270122)
        d.now -= 3_600_000
        assertEquals("2027-01-22 09:00 Mobile plan, 3 days late / Due Tue 19 Jan", said().first())
        assertTrue(planned().first().id in ids, "the same id as planned before")
        d.actions.paid(s.id, 20270119)
        assertTrue(planned().isEmpty())
        d.actions.clear(s.id, 20270119)
        only("daily")
        assertTrue(planned().isEmpty(), "only on the day itself")
    }

    @Test
    fun theOldestLateOneSpeaksForTheOthers() {
        only()
        d.add("Internet", 275_000, from = 20270114, every = 1, unit = SubTerm.WEEK, pays = SubTerm.HAND)
        d.goTo(20270129)
        d.now -= 3_600_000
        val first = planned().filter { it.at().startsWith("2027-01-29") }
        assertEquals(listOf("Internet, 15 days late"), first.map { it.title })
        assertEquals(planned().size, planned().map { it.at() to it.title.substringBefore(',') }.toSet().size)
    }

    @Test
    fun aTrialSaysItWithItsOwnDayAndTime() {
        only()
        val s = d.add("Notion", 260_000, trialEnds = 20270116)
        val one = planned().single()
        assertEquals("2027-01-15 09:00 Notion is free until tomorrow / Then every month · 260,000 ₫", said().single())
        assertEquals(listOf(PlannedReminder.KIND_SUB_ASK, listOf("keep", "cancel"), "zt.b.${s.id}.20270116.trial"), listOf(one.kind, one.buttons, one.id))
        val was = d.center.sub(s.id)!!
        d.actions.update(was, was.copy(trialRemind = "2@20:00"))
        assertEquals(listOf("2027-01-14 20:00 Notion is free until Sat 16 Jan / Then every month · 260,000 ₫"), said())
        // Kept: now it is a renewal like any other.
        d.actions.keep(s.id)
        assertEquals(listOf("2027-01-15 09:00 Notion renews tomorrow / Sat 16 Jan · 260,000 ₫"), said())
    }

    @Test
    fun stillUsingItIsAskedOnceAndTogether() {
        only()
        val a = d.add("Duolingo", 89_000, from = 20270117)
        d.goTo(20270310)
        d.now -= 3_600_000
        assertEquals(listOf("Duolingo renews tomorrow"), planned().map { it.title }, "not yet three months")
        d.goTo(20270513)
        d.now -= 3_600_000
        assertEquals("2027-05-14 09:00 Still using Duolingo? / Renews Mon 17 May · 89,000 ₫", said().first())
        assertEquals(listOf("keep", "cancel"), planned().first().buttons)
        d.store.put(com.vuhpquang.zentask.model.EntityTypes.sub, Sub(id = "m", name = "Medium", createdAt = morning(20270101)))
        d.store.put(com.vuhpquang.zentask.model.EntityTypes.subTerm, term(20270217, sub = "m"))
        assertEquals(listOf("Still using these 2?"), planned().filter { it.kind == PlannedReminder.KIND_SUB_ASK }.map { it.title })
        d.actions.keep("m")
        d.actions.keep(a.id)
        assertTrue(planned().none { it.kind == PlannedReminder.KIND_SUB_ASK })
        only("ask")
        assertTrue(planned().none { it.kind == PlannedReminder.KIND_SUB_ASK })
    }

    @Test
    fun aCardThirtyDaysBeforeItExpires() {
        only()
        val card = d.actions.addCard("Visa gold", null, 202702)
        d.add("Claude", 520_000, from = 20270310, cardId = card.id)
        d.goTo(20270128)
        d.now -= 3_600_000
        assertEquals(listOf("2027-01-29 09:00 Visa gold expires 28 Feb / 1 to move"), said())
        only("cards")
        assertTrue(planned().isEmpty())
    }

    @Test
    fun theMonthSummaryAheadOfTime() {
        d.add("Netflix", 260_000)
        d.goTo(20270125)
        val one = planned().single { it.kind == PlannedReminder.KIND_SUB_SUMMARY }
        assertEquals("2027-02-01 09:00 1 renews in February / January 260,000 ₫", "${one.at()} ${one.title} / ${one.body}")
        assertEquals("zt.b.month.20270201.0", one.id)
        d.add("Medium", 130_000, from = 20270130)
        d.center.setPrefs(SubPrefs(summaryDay = 28, summaryMinutes = 20 * 60))
        assertEquals("2027-01-28 20:00", planned().single { it.kind == PlannedReminder.KIND_SUB_SUMMARY }.at())
    }

    @Test
    fun nothingForACancelledOneAndNothingBeforeACurrency() {
        only()
        val s = d.add("Canva", 120_000, from = 20270118, trialEnds = null)
        d.actions.cancel(s.id, null)
        assertTrue(planned().isEmpty())
        val new = Desk(20270114, currency = null)
        assertTrue(new.center.reminders().isEmpty())
    }

    @Test
    fun theLimitIsSharedWithEverythingElse() {
        only()
        for (i in 1..40) d.add("S$i", 1_000, from = 20270115 + i % 10, pays = SubTerm.HAND)
        val now = Instant.fromEpochMilliseconds(d.now)
        val all = NotificationPlanner.plan(NotificationPrefs(), emptyList(), { null }, emptyList(), emptyList(), emptyList(), now, VN, 60, d.center.reminders())
        assertEquals(60, all.size)
        assertEquals(all.sortedBy { it.fireAt }, all)
    }

    @Test
    fun whatIsNoLongerTrueIsTakenAway() {
        only()
        val auto = d.add("iCloud+", 249_000, from = 20270118)
        val hand = d.add("Mobile plan", null, from = 20270119, pays = SubTerm.HAND)
        val free = d.add("Notion", 260_000, trialEnds = 20270116)
        val a = "zt.b.${auto.id}.20270118.1"
        val h = listOf("1", "0", "-1").map { "zt.b.${hand.id}.20270119.$it" }
        val t = "zt.b.${free.id}.20270116.trial"
        fun gone(vararg shown: String) = d.center.outdated(shown.toList()).toSet()
        assertTrue(gone(a, h[0], t, "zt.h.x.20270101.540").isEmpty())
        d.actions.keep(free.id)
        assertEquals(setOf(t), gone(a, h[0], t))
        d.goTo(20270119)
        assertEquals(setOf(a), gone(a, h[0]), "it has renewed")
        d.goTo(20270120)
        assertEquals(setOf(h[0], h[1]), gone(*h.toTypedArray()), "only the newest stays")
        d.actions.paid(hand.id, 20270119)
        assertEquals(h.toSet(), gone(*h.toTypedArray()))
        d.actions.clear(hand.id, 20270119)
        d.actions.cancel(hand.id, null)
        assertEquals(h.toSet(), gone(*h.toTypedArray()))
        assertEquals(setOf("zt.b.month.20261201.0"), gone("zt.b.month.20261201.0", "zt.b.month.20270101.0"))
        assertNull(d.center.outdated(listOf("zt.t.1")).firstOrNull())
    }

    /** Phone and Mac plan the same ids, so what one settles the other can take away. */
    @Test
    fun twoDevicesPlanTheSame() {
        only()
        val s = d.add("Mobile plan", null, from = 20270119, pays = SubTerm.HAND)
        val other = Desk(20270114).also { it.now = d.now }
        for (t in listOf(com.vuhpquang.zentask.model.EntityTypes.sub)) d.store.list(t).forEach { other.store.put(t, it) }
        d.store.list(com.vuhpquang.zentask.model.EntityTypes.subTerm).forEach { other.store.put(com.vuhpquang.zentask.model.EntityTypes.subTerm, it) }
        assertEquals(d.center.reminders().map { it.id }, other.center.reminders().filter { it.kind == PlannedReminder.KIND_SUB }.map { it.id })
        assertTrue(other.center.reminders().any { it.subId == s.id })
    }
}

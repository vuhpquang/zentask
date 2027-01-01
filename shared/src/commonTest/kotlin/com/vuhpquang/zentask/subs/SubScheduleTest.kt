package com.vuhpquang.zentask.subs

import com.vuhpquang.zentask.model.Sub
import com.vuhpquang.zentask.model.SubPayment
import com.vuhpquang.zentask.model.SubTerm
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

class SubScheduleTest {
    @Test
    fun theThirtyFirstOverAYearAndALeapYear() {
        val s = schedule(20270101, term(20270131, day = 31))
        assertEquals(
            listOf(
                20270131, 20270228, 20270331, 20270430, 20270531, 20270630, 20270731, 20270831, 20270930, 20271031, 20271130, 20271231,
                20280131, 20280229, 20280331,
            ),
            s.stamps(20270101, 20280331),
        )
    }

    @Test
    fun aNewPriceInAShortMonthKeepsTheThirtyFirst() {
        val s = schedule(20270101, term(20270131, day = 31), term(20270228, 120_000, day = 31))
        assertEquals(listOf(20270131, 20270228, 20270331, 20270430), s.stamps(20270101, 20270430))
        assertEquals(listOf(100_000L, 120_000L, 120_000L, 120_000L), s.dates(day(20270101), day(20270430)).map { it.cost })
    }

    @Test
    fun yearlyOnTheTwentyNinthOfFebruary() {
        val s = schedule(20240101, term(20240229, unit = SubTerm.YEAR, day = 29))
        assertEquals(listOf(20240229, 20250228, 20260228, 20270228, 20280229), s.stamps(20240101, 20281231))
    }

    @Test
    fun everyTwoWeeksAndEveryThreeMonthsOverNewYear() {
        assertEquals(listOf(20261218, 20270101, 20270115), schedule(20270101, term(20261204, every = 2, unit = SubTerm.WEEK)).stamps(20261210, 20270120))
        assertEquals(listOf(20261130, 20270228, 20270530), schedule(20270101, term(20260830, every = 3, day = 30)).stamps(20261101, 20270601))
        assertEquals(listOf(20261225, 20270104, 20270114), schedule(20270101, term(20261225, every = 10, unit = SubTerm.DAY)).stamps(20261201, 20270120))
    }

    @Test
    fun aTermThatEndsOnADueDateGivesThatDateToTheNext() {
        val s = schedule(20270101, term(20270114), term(20270314, 120_000))
        val dates = s.dates(day(20270101), day(20270430))
        assertEquals(listOf(20270114, 20270214, 20270314, 20270414), dates.map { it.due })
        assertEquals(listOf(100_000L, 100_000L, 120_000L, 120_000L), dates.map { it.cost })
    }

    @Test
    fun aChangeInTheMiddleOfAPeriodStopsTheOldDatesTheDayBefore() {
        val s = schedule(20270101, term(20270114), term(20270220, every = 1, unit = SubTerm.YEAR))
        assertEquals(listOf(20270114, 20270214, 20270220, 20280220), s.stamps(20270101, 20281231))
    }

    @Test
    fun aPauseHasNoDates() {
        val s = schedule(20270501, term(20270114), term(20270201, unit = SubTerm.NONE), term(20270420))
        assertEquals(listOf(20270114, 20270420, 20270520), s.stamps(20270101, 20270531))
    }

    @Test
    fun paidByItselfOnItsDay() {
        val s = schedule(20270214, term(20270114))
        assertEquals(listOf(DueState.PAID, DueState.PAID, DueState.COMING), s.dates(day(20270101), day(20270331)).map { it.state })
        assertEquals(20270314, s.next()!!.due)
        assertTrue(s.open().isEmpty())
    }

    @Test
    fun byHandIsDueThenLateUntilPaid() {
        val t = term(20270114, pays = SubTerm.HAND)
        assertEquals(DueState.COMING, schedule(20270113, t).next()!!.state)
        assertEquals(DueState.DUE, schedule(20270114, t).next()!!.state)
        val late = schedule(20270116, t)
        assertEquals(listOf(20270114 to DueState.LATE), late.open().map { it.due to it.state })
        assertEquals(20270214, late.next()!!.due)
        val paid = schedule(20270116, t, payments = listOf(payment(20270114, SubPayment.PAID, paidOn = 20270116)))
        assertTrue(paid.open().isEmpty())
        // Three missed: the oldest first.
        assertEquals(listOf(20270114, 20270214, 20270314), schedule(20270401, t).open().map { it.due })
    }

    @Test
    fun whatAPersonRecordedWinsOverTheDate() {
        val s = schedule(
            20270420, term(20270114),
            payments = listOf(
                payment(20270114, SubPayment.PAID, 20270114, 92_500), payment(20270214, SubPayment.FAILED), payment(20270314, SubPayment.SKIPPED), payment(20270414, SubPayment.NONE),
            ),
        )
        assertEquals(listOf(DueState.PAID, DueState.FAILED, DueState.SKIPPED, DueState.PAID), s.dates(day(20270101), day(20270430)).map { it.state })
        assertEquals(92_500L, s.dates(day(20270101), day(20270120)).single().cost)
        assertEquals(listOf(20270214), s.open().map { it.due })
    }

    @Test
    fun withoutAnAmountTheDatesAreTheSame() {
        val s = schedule(20270216, term(20270114, null, pays = SubTerm.HAND), payments = listOf(payment(20270114, SubPayment.PAID, 20270115), payment(20270214, SubPayment.FAILED)))
        assertEquals(listOf(DueState.PAID, DueState.FAILED, DueState.COMING), s.dates(day(20270101), day(20270331)).map { it.state })
        assertTrue(s.dates(day(20270101), day(20270331)).all { it.amount == null })
        // What was really taken is known even where the plan has no price.
        assertEquals(90_000L, schedule(20270114, term(20270114, null), payments = listOf(payment(20270114, SubPayment.PAID, 20270114, 90_000))).past().single().cost)
    }

    @Test
    fun startsAgainFromTheDayItIsPaidTwiceInARow() {
        val first = term(20270101, pays = SubTerm.HAND, counts = SubTerm.PAID)
        // Not paid: one date is late, and February isn't there yet, because nobody knows its day.
        val late = schedule(20270210, first)
        assertEquals(listOf(20270101), late.open().map { it.due })
        assertNull(late.next())
        // Paid on the 10th: the next month runs from then.
        val second = term(20270210, day = 10, pays = SubTerm.HAND, counts = SubTerm.PAID, id = "term_s_p20270101")
        val one = listOf(payment(20270101, SubPayment.PAID, 20270110))
        val s1 = schedule(20270111, first, second, payments = one)
        assertEquals(listOf(20270101, 20270210, 20270310), s1.stamps(20270101, 20270331))
        // Paid again, three days late.
        val third = term(20270313, day = 13, pays = SubTerm.HAND, counts = SubTerm.PAID, id = "term_s_p20270210")
        val s2 = schedule(20270214, first, second, third, payments = one + payment(20270210, SubPayment.PAID, 20270213))
        assertEquals(listOf(20270101, 20270210, 20270313), s2.stamps(20270101, 20270331))
        // Taken back: the first date is open again and the term that came from it says nothing.
        val undone = schedule(20270111, first, second, payments = listOf(payment(20270101, SubPayment.NONE)))
        assertEquals(listOf(20270101), undone.open().map { it.due })
        assertEquals(listOf(20270101), undone.stamps(20270101, 20270331))
    }

    @Test
    fun skippingOneThatCountsFromPayingGoesToTheNextPeriod() {
        val s = schedule(20270105, term(20270101, pays = SubTerm.HAND, counts = SubTerm.PAID), payments = listOf(payment(20270101, SubPayment.SKIPPED)))
        assertTrue(s.open().isEmpty())
        assertEquals(20270201, s.next()!!.due)
    }

    @Test
    fun nothingBeforeTheTrialEndsAndNothingAfterItIsCancelled() {
        val trial = Sub(id = "s", trialEnds = 20270120)
        assertEquals(listOf(20270120, 20270220), schedule(20270101, term(20270120), sub = trial).stamps(20270101, 20270228))
        // Two devices moved the end of the trial: the earlier term's first date was never charged.
        assertEquals(listOf(20270120, 20270220), schedule(20270101, term(20270116), term(20270120), sub = trial).stamps(20270101, 20270228))
        val cancelled = Sub(id = "s", cancelledOn = 20270215, usableUntil = 20270314)
        val s = schedule(20270220, term(20270114), sub = cancelled)
        assertEquals(listOf(20270114, 20270214), s.stamps(20270101, 20271231))
        assertNull(s.next())
    }

    @Test
    fun aPaymentWhoseDateMovedAwayStaysOnRecord() {
        val s = schedule(20270301, term(20270120), payments = listOf(payment(20270114, SubPayment.PAID, 20270114, 90_000), payment(20270116, SubPayment.FAILED)))
        assertEquals(listOf(20270114, 20270120, 20270220), s.stamps(20270101, 20270228))
        assertTrue(s.open().isEmpty())
    }

    @Test
    fun twoHundredYearsDoNotLoop() {
        val took = measureTime {
            for (unit in listOf(SubTerm.DAY, SubTerm.WEEK, SubTerm.MONTH, SubTerm.YEAR)) {
                // 1 January 1827 was a Monday, 1 January 2027 is a Friday.
                val s = schedule(20270101, term(if (unit == SubTerm.WEEK) 18270105 else 18270101, unit = unit))
                assertEquals(1, s.dates(day(20270101), day(20270101)).size, unit)
                repeat(200) { s.next() }
            }
            // Numbers only a broken record has.
            assertEquals(listOf(20270101), schedule(20270101, term(20270101, every = Int.MAX_VALUE, unit = SubTerm.YEAR)).stamps(20270101, 99991231))
            assertEquals(31, schedule(20270101, term(20270101, every = 0, unit = SubTerm.DAY)).stamps(20270101, 20270131).size)
            assertEquals(12, schedule(20270101, term(20270101, every = -3, day = 99)).stamps(20270101, 20271231).size)
            assertTrue(schedule(20270101, term(20271399)).stamps(20270101, 20271231).isEmpty())
            assertTrue(schedule(20270101, term(20270101, unit = "fortnight")).stamps(20270101, 20271231).isEmpty())
            assertNull(schedule(20270101).next())
        }
        assertTrue(took < 5.seconds, "$took")
    }
}

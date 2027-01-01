package com.vuhpquang.zentask.android

import com.vuhpquang.zentask.android.ui.SubMarkLook
import com.vuhpquang.zentask.android.ui.TypedAmount
import com.vuhpquang.zentask.android.ui.goesWith
import com.vuhpquang.zentask.android.ui.ordinal
import com.vuhpquang.zentask.android.ui.priceLevels
import com.vuhpquang.zentask.model.Sub
import com.vuhpquang.zentask.model.SubTerm
import com.vuhpquang.zentask.subs.DueState
import com.vuhpquang.zentask.subs.SubData
import com.vuhpquang.zentask.subs.SubPrefs
import com.vuhpquang.zentask.subs.SubSummary
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SubPartsTest {
    @Test fun aSignSaysWhatBecameOfADate() {
        assertEquals(SubMarkLook.Ring, SubMarkLook.of(DueState.COMING, byHand = true))
        assertEquals(SubMarkLook.Repeat, SubMarkLook.of(DueState.DUE, byHand = false))
        assertEquals(SubMarkLook.Late, SubMarkLook.of(DueState.LATE, byHand = true))
        assertEquals(SubMarkLook.Paid, SubMarkLook.of(DueState.PAID, byHand = false))
    }

    @Test fun anEmptyAmountIsNoAmount() {
        val read = { text: String, _: Long? -> text.toLongOrNull() }
        assertTrue(TypedAmount.of(" ", 5, read).let { it.ok && it.value == null })
        assertTrue(TypedAmount.of("12", null, read).let { it.ok && it.value == 12L })
        assertFalse(TypedAmount.of("abc", null, read).ok)
    }

    @Test fun pricesAreStepsBetweenTheLowestAndTheHighest() {
        assertEquals(listOf(0f, 0.5f, 1f), priceLevels(listOf(220_000_000L, 240_000_000L, 260_000_000L)))
        assertEquals(listOf(0.5f, 0.5f), priceLevels(listOf(9_990L, 9_990L)))
        assertEquals(listOf(0.5f), priceLevels(listOf(9_990L)))
    }

    @Test fun deletingSaysWhatGoesWithIt() {
        assertEquals("Deleted on every device.", goesWith(0, 0, 0))
        assertEquals("Deleted on every device, with its 1 payment.", goesWith(1, 0, 0))
        assertEquals("Deleted on every device, with its 35 payments, 3 prices and 1 person.", goesWith(35, 3, 1))
    }

    @Test fun daysOfTheMonthHaveTheirEndings() =
        assertEquals(listOf("1st", "2nd", "3rd", "4th", "11th", "12th", "13th", "21st", "22nd", "28th"), listOf(1, 2, 3, 4, 11, 12, 13, 21, 22, 28).map(::ordinal))

    // ---- The month's notification ----

    private fun summary(): SubSummary {
        val late = (1..4).map { "Late $it" }
        val ahead = (1..5).map { "Ahead $it" }
        val subs = (late + ahead + "Dearer").map { Sub(id = it, name = it, createdAt = 1_769_000_000_000L + 31_536_000_000L) }
        val terms = late.map { SubTerm(id = "term_${it}_20270120", subId = it, from = 20270120, pays = SubTerm.HAND) } +
            ahead.map { SubTerm(id = "term_${it}_20270105", subId = it, from = 20270105, amount = 50_000_000) } +
            listOf(20261210 to 100_000_000L, 20270110 to 120_000_000L).map { (from, price) -> SubTerm(id = "term_Dearer_$from", subId = "Dearer", from = from, amount = price) }
        return SubSummary.of(SubData("VND", subs, terms), SubPrefs(), LocalDate(2027, 2, 1), TimeZone.UTC)!!
    }

    @Test fun theSummaryFitsItsRoomAndEndsWithTheMoney() {
        val s = summary()
        for (room in 1..20) {
            val lines = SubNotices.lines(s, room)
            assertTrue(lines.size <= room, "$room: ${lines.size}")
            assertTrue(lines.last().foot && lines.count { it.foot } == 1, "$room")
            // A heading always has something under it.
            lines.zipWithNext().filter { it.first.head }.forEach { (_, next) -> assertFalse(next.head || next.foot, "$room") }
        }
        assertEquals(listOf("Needs you", "First", "Went up"), SubNotices.lines(s, 10).filter { it.head }.map { it.text })
        assertEquals(listOf("Needs you"), SubNotices.lines(s, 5).filter { it.head }.map { it.text })
        assertTrue(SubNotices.lines(s, 10)[1].late)
    }
}

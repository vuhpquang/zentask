package com.vuhpquang.zentask.android

import com.vuhpquang.zentask.android.ui.RuleEdit
import com.vuhpquang.zentask.android.ui.RuleFor
import com.vuhpquang.zentask.notify.ReminderRule
import com.vuhpquang.zentask.notify.RuleKind
import com.vuhpquang.zentask.notify.RuleLine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RuleEditTest {
    private fun line(k: String, vararg v: String) = RuleLine(k, v.toList())
    private fun kinds(card: List<RuleLine>, s: RuleFor) = RuleEdit.choices(card, s).flatMap { it.second }

    @Test
    fun aNewCardOffersWhatFitsTheSubject() {
        assertFalse(RuleKind.BEFORE in kinds(emptyList(), RuleFor.Habit))
        assertTrue(RuleKind.BEFORE in kinds(emptyList(), RuleFor.TaskTimed))
        assertTrue(RuleKind.LEAD in kinds(emptyList(), RuleFor.TaskAllDay))
        assertFalse(RuleKind.LEAD in kinds(emptyList(), RuleFor.TaskNoDate))
    }

    @Test
    fun aCardOnlyOffersWhatCanHoldTogether() {
        val time = listOf(line(RuleKind.TIME, "21:00"))
        assertFalse(RuleKind.TIME in kinds(time, RuleFor.Habit), "two moments never meet")
        assertFalse(RuleKind.EVERY in kinds(time, RuleFor.Habit))
        assertTrue(RuleKind.UNDONE in kinds(time, RuleFor.Habit))
        val place = listOf(line(RuleKind.PLACE, "arrive", "p"))
        assertFalse(RuleKind.MAC in kinds(place, RuleFor.Habit), "one event to a card")
        assertTrue(RuleKind.SPAN in kinds(place, RuleFor.Habit))
        assertEquals(listOf(RuleKind.UNDONE), kinds(listOf(line(RuleKind.BEFORE, "15")), RuleFor.TaskTimed))
    }

    @Test
    fun linesComeAndGo() {
        var r = RuleEdit.add(ReminderRule(emptyList()), null, RuleEdit.line(RuleKind.TIME, null, null))
        r = RuleEdit.add(r, 0, RuleEdit.line(RuleKind.UNDONE, null, null))
        r = RuleEdit.add(r, null, RuleEdit.line(RuleKind.PLACE, "home", null))
        assertEquals(listOf(2, 1), r.cards.map { it.size })
        r = RuleEdit.set(r, 0, 0, listOf("08:00"))
        assertEquals("08:00", r.cards[0][0].v.single())
        assertEquals(1, RuleEdit.remove(r, 1, 0).cards.size, "an empty card goes too")
    }

    @Test
    fun aSpanMustRunForwards() {
        fun rule(from: String, to: String) = ReminderRule(listOf(listOf(line(RuleKind.SPAN, from, to))))
        assertTrue(RuleEdit.valid(rule("18:00", "")))
        assertTrue(RuleEdit.valid(rule("09:00", "20:00")))
        assertFalse(RuleEdit.valid(rule("20:00", "09:00")))
    }

    @Test
    fun theLastWeekdayStays() {
        assertEquals(listOf("1", "3"), RuleEdit.toggleDay(listOf("1"), 3))
        assertEquals(listOf("3"), RuleEdit.toggleDay(listOf("1", "3"), 1))
        assertEquals(listOf("3"), RuleEdit.toggleDay(listOf("3"), 3))
    }
}

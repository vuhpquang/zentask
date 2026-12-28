package com.vuhpquang.zentask.android

import com.vuhpquang.zentask.android.ui.ArrangeBoard
import com.vuhpquang.zentask.habits.HabitStacks
import com.vuhpquang.zentask.habits.StackSlot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ArrangeBoardTest {
    private val morning = HabitStacks.PARTS[0]
    private val afternoon = HabitStacks.PARTS[1]
    private val evening = HabitStacks.PARTS[2]
    private val board = ArrangeBoard(mapOf(
        morning to listOf(StackSlot("read", false), StackSlot("journal", true)), afternoon to emptyList(), evening to listOf(StackSlot("watch", false), StackSlot("plan", false)),
    ))
    private fun ids(b: ArrangeBoard, part: String) = b.parts.getValue(part).map { it.id }

    @Test
    fun cardsStackDownThePage() {
        val y = board.tops()
        assertEquals(ArrangeBoard.HEADER, y.getValue("read"))
        assertEquals(ArrangeBoard.CARD + ArrangeBoard.GAP, y.getValue("journal") - y.getValue("read"))
        assertTrue(y.getValue("watch") > y.getValue("journal") + ArrangeBoard.HEADER, "the empty afternoon keeps room to drop on")
    }

    @Test
    fun everyCardIsNearestToItsOwnPlace() {
        for ((id, y) in board.tops()) assertEquals(board.parts.mapValues { (_, l) -> l.map { it.id } }, board.nearest(id, y).board.parts.mapValues { (_, l) -> l.map { it.id } }, id)
    }

    @Test
    fun aCardMovesWithinAndBetweenParts() {
        assertEquals(listOf("journal", "read"), ids(board.place("read", morning, 1), morning))
        val moved = board.place("plan", afternoon, 0)
        assertEquals(listOf("plan"), ids(moved, afternoon))
        assertEquals(listOf("watch"), ids(moved, evening))
        assertEquals(afternoon, moved.partOf("plan"))
        assertEquals(4, moved.parts.values.sumOf { it.size }, "nothing is lost")
    }

    @Test
    fun linksCountAsAStack() {
        assertEquals(2, board.stack(morning))
        assertEquals(1, board.stack(evening))
        assertEquals(2, board.toggleLink("plan").stack(evening))
        assertEquals(1, board.toggleLink("journal").stack(morning))
        assertFalse(board.toggleLink("read").parts.getValue(morning).first().linked, "the first card follows nothing")
    }
}

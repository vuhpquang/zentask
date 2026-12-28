package com.vuhpquang.zentask.android.ui

import com.vuhpquang.zentask.habits.HabitDayBoard
import com.vuhpquang.zentask.habits.HabitStacks
import com.vuhpquang.zentask.habits.StackSlot

/** The day while it is being arranged: part of the day → its cards. Pure; saved through `HabitCenter` when done. */
data class ArrangeBoard(val parts: Map<String, List<StackSlot>>) {
    /** Where a dragged card would land: its place counted without itself, and the day with it there. */
    class Drop(val part: String, val index: Int, val board: ArrangeBoard)

    fun partOf(id: String): String? = parts.entries.firstOrNull { (_, l) -> l.any { it.id == id } }?.key

    /** [id] taken out and put at [index] of [part], by the same rules as saving it. */
    fun place(id: String, part: String, index: Int): ArrangeBoard {
        val from = partOf(id) ?: return this
        val old = parts.getValue(from)
        val at = old.indexOfFirst { it.id == id }
        if (from == part) return ArrangeBoard(parts + (part to HabitStacks.move(old, at, index.coerceIn(0, old.size - 1))))
        return ArrangeBoard(parts + (from to HabitStacks.move(old, at, old.size - 1).dropLast(1)) + (part to HabitStacks.insert(parts.getValue(part), id, index)))
    }

    fun toggleLink(id: String): ArrangeBoard = ArrangeBoard(parts.mapValues { (_, l) -> l.mapIndexed { i, s -> if (s.id == id && i > 0) s.copy(linked = !s.linked) else s } })

    /** The top of every card, in dp from the top of the page's content. */
    fun tops(): Map<String, Float> {
        val out = HashMap<String, Float>()
        var y = 0f
        for (part in HabitStacks.PARTS) {
            y += HEADER
            val cards = parts[part].orEmpty()
            cards.forEachIndexed { i, s -> if (i > 0) y += GAP; out[s.id] = y; y += CARD }
            if (cards.isEmpty()) y += CARD
            y += PAD + BETWEEN
        }
        return out
    }

    /** The place whose top is nearest to [y] for the card [id]. A habit never goes above the moment that heads a part. */
    fun nearest(id: String, y: Float): Drop {
        var best: Drop? = null
        var distance = Float.MAX_VALUE
        for (part in HabitStacks.PARTS) {
            val others = parts[part].orEmpty().filter { it.id != id }
            for (i in 0..others.size) {
                val board = place(id, part, i)
                val d = kotlin.math.abs(board.tops().getValue(id) - y)
                if (d < distance) { distance = d; best = Drop(part, i, board) }
            }
        }
        return best!!
    }

    /** The longest run of linked cards in [part], 1 when nothing is linked. */
    fun stack(part: String): Int {
        var best = 1; var run = 1
        for (s in parts[part].orEmpty()) { run = if (s.linked) run + 1 else 1; best = maxOf(best, run) }
        return best
    }

    companion object {
        // The page is laid out with these, so a card's place is known without measuring.
        const val HEADER = 46f
        const val CARD = 54f
        const val GAP = 22f
        const val PAD = 8f
        const val BETWEEN = 10f

        fun of(day: HabitDayBoard) = ArrangeBoard(day.columns.associate { c -> c.part to c.items.mapIndexed { i, it -> StackSlot(it.id, it.linked && i > 0) } })
    }
}

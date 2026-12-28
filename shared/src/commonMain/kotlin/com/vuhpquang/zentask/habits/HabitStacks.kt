package com.vuhpquang.zentask.habits

import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.notify.ReminderRule

/** Something that happens every day anyway; a stack can start with it. Never checked in. */
data class HabitMoment(val id: String, val name: String, val iconId: String, val tone: String, val part: String) {
    /** As stored in [Habit.after]. */
    val key: String get() = HabitStacks.MOMENT + id
}

/** One line of a Day column while it is being arranged: a habit id (or moment key) and whether it follows the one above. */
data class StackSlot(val id: String, val linked: Boolean)

/** Habit stacks: each habit follows at most one other ([Habit.after]). Pure. */
object HabitStacks {
    const val MOMENT = "moment:"
    const val MORNING = "morning"
    const val AFTERNOON = "afternoon"
    const val EVENING = "evening"
    val PARTS = listOf(MORNING, AFTERNOON, EVENING)

    val MOMENTS = listOf(
        HabitMoment("coffee", "Morning coffee", "coffee", "amber", MORNING),
        HabitMoment("teeth", "Brush teeth", "brush", "teal", MORNING),
        HabitMoment("lunch", "Lunch", "bowl", "pink", AFTERNOON),
        HabitMoment("home", "Get home", "house", "gold", EVENING),
        HabitMoment("bed", "Go to bed", "bed", "violet", EVENING),
    )

    fun moment(after: String?): HabitMoment? = after?.takeIf { it.startsWith(MOMENT) }?.removePrefix(MOMENT)?.let { id -> MOMENTS.firstOrNull { it.id == id } }

    /** "morning" until 12:00, "afternoon" until 18:00, then "evening". */
    fun partAt(minute: Int): String = if (minute < 12 * 60) MORNING else if (minute < 18 * 60) AFTERNOON else EVENING

    private fun live(habits: List<Habit>) = habits.filter { !it.deleted && it.archivedAt == null }.sortedWith(compareBy({ it.sortOrder }, { it.id }))

    /**
     * Habit id → the habit it follows, over live habits only. Links to missing habits are dropped, and so is the link
     * that would close a loop (two devices can each make one half of it).
     */
    fun parents(habits: List<Habit>): Map<String, String> {
        val live = live(habits)
        val ids = live.mapTo(HashSet()) { it.id }
        val out = HashMap<String, String>()
        for (h in live) {
            val p = h.after?.takeIf { it in ids && it != h.id } ?: continue
            var up: String? = p
            while (up != null && up != h.id) up = out[up]
            if (up == null) out[h.id] = p
        }
        return out
    }

    /** The first habit of the stack [id] is in (itself when it follows nothing). */
    fun root(id: String, parents: Map<String, String>): String {
        var x = id
        while (true) x = parents[x] ?: return x
    }

    /** The stack [id] is in, in order; just the habit when it isn't in one. */
    fun chain(id: String, habits: List<Habit>): List<Habit> {
        val parents = parents(habits)
        val children = live(habits).groupBy { parents[it.id] }
        val head = root(id, parents)
        val out = mutableListOf<Habit>()
        fun add(h: Habit) { out += h; children[h.id].orEmpty().forEach(::add) }
        live(habits).firstOrNull { it.id == head }?.let(::add)
        return out
    }

    /** The habits right after [id]. */
    fun next(id: String, habits: List<Habit>): List<Habit> = parents(habits).let { p -> live(habits).filter { p[it.id] == id } }

    /** The Day column: set by hand, else from the head of its stack, its moment, or its first reminder time; else the morning. */
    fun part(h: Habit, habits: List<Habit>): String {
        val head = parents(habits).let { p -> root(h.id, p) }.let { id -> habits.firstOrNull { it.id == id } } ?: h
        head.dayPart?.takeIf { it in PARTS }?.let { return it }
        moment(head.after)?.let { return it.part }
        return ReminderRule.of(head).firstMinute()?.let(::partAt) ?: MORNING
    }

    /**
     * [slots] with the one at [from] dropped at [to]. Dropping between two linked ones joins that stack, elsewhere it
     * stands alone, and the gap it leaves closes.
     */
    fun move(slots: List<StackSlot>, from: Int, to: Int): List<StackSlot> {
        if (from == to || from !in slots.indices || to !in slots.indices) return slots
        val l = slots.toMutableList()
        val item = l.removeAt(from)
        if (from < l.size) l[from] = l[from].copy(linked = l[from].linked && item.linked)
        l.add(to, item.copy(linked = l.getOrNull(to)?.linked == true))
        return l
    }

    /** [slot] dropped into another column at [to]: joins a stack only between two linked ones. */
    fun insert(slots: List<StackSlot>, id: String, to: Int): List<StackSlot> {
        val at = to.coerceIn(0, slots.size)
        return slots.toMutableList().apply { add(at, StackSlot(id, getOrNull(at)?.linked == true)) }
    }

    /**
     * What to write so [id] follows [after] (null = nothing). The head of a stack brings its stack along; one from the
     * middle leaves on its own and the gap closes. What followed [after] now follows what was put in. Returns habit
     * id → new [Habit.after].
     */
    fun link(id: String, after: String?, habits: List<Habit>): Map<String, String?> {
        val me = habits.firstOrNull { it.id == id }
        if (me == null || after == id || me.after == after) return emptyMap()
        val out = LinkedHashMap<String, String?>()
        val parents = parents(habits)
        val tail = chain(id, habits).let { c -> if (parents[id] == null) c.map(Habit::id) else listOf(id) }
        val alone = tail.size == 1 || after in tail
        if (alone) next(id, habits).forEach { out[it.id] = me.after }
        if (after != null && !after.startsWith(MOMENT)) {
            val last = if (alone) id else tail.last()
            live(habits).filter { it.id != id && it.id !in out && parents[it.id] == after }.forEach { out[it.id] = last }
        }
        out[id] = after
        return out
    }
}

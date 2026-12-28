package com.vuhpquang.zentask.habits

import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.notify.NotificationPlanner
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber

/** A line of a Day column: a habit, or the moment heading a stack. [linked] = follows the one above. */
data class DayItem(val row: HabitRow?, val moment: HabitMoment?, val linked: Boolean) {
    val id: String get() = row?.habit?.id ?: moment!!.key
}

data class DayColumn(val part: String, val items: List<DayItem>) {
    val total: Int get() = items.count { it.row != null && !it.row.habit.treat }
    val done: Int get() = items.count { it.row?.doneToday == true && !it.row.habit.treat }
}

/** The Day view: quit and limit on top, three columns, and what still has no day this week. Pure. */
data class HabitDayBoard(val strip: List<HabitRow>, val columns: List<DayColumn>, val week: List<HabitRow>, val now: String) {
    companion object {
        fun build(rows: List<HabitRow>, today: LocalDate, minute: Int, zone: TimeZone): HabitDayBoard {
            val live = rows.filter { !it.archived }
            val habits = live.map { it.habit }
            val stamp = Stamp.of(today)
            val toSunday = 7 - today.dayOfWeek.isoDayNumber
            fun chore(r: HabitRow) = r.habit.kind == Habit.KIND_CHORE
            fun isToday(r: HabitRow): Boolean = when {
                r.habit.isAvoid || r.habit.kind == Habit.KIND_GOAL -> false
                r.doneToday -> true
                chore(r) -> (r.due?.daysLeft ?: 1) <= 0
                else -> r.dueToday && HabitSchedule.remindsOn(r.habit, today)
            }
            val (todays, rest) = live.filter { !it.habit.isAvoid }.partition(::isToday)
            val week = rest.filter { r ->
                when {
                    r.habit.kind == Habit.KIND_GOAL -> r.total < r.habit.goal
                    chore(r) -> (r.due?.daysLeft ?: 99) <= toSunday
                    else -> r.dueToday
                }
            }
            val byId = todays.associateBy { it.habit.id }
            val parents = HabitStacks.parents(habits)
            /** The nearest habit above that is shown today: one that isn't due today doesn't break the stack. */
            fun above(id: String): String? {
                var p = parents[id]
                while (p != null && p !in byId) p = parents[p]
                return p
            }
            val children = todays.groupBy { above(it.habit.id) }
            val columns = HabitStacks.PARTS.map { part ->
                val items = mutableListOf<DayItem>()
                fun add(r: HabitRow, linked: Boolean) {
                    items += DayItem(r, null, linked)
                    children[r.habit.id].orEmpty().forEach { add(it, true) }
                }
                for (r in children[null].orEmpty().filter { HabitStacks.part(it.habit, habits) == part }) {
                    val head = HabitStacks.root(r.habit.id, parents).let { id -> habits.first { it.id == id } }
                    val moment = HabitStacks.moment(head.after)
                    // Two stacks after the same moment share its line.
                    if (moment != null && items.none { it.moment == moment }) items += DayItem(null, moment, false)
                    add(r, moment != null)
                }
                DayColumn(part, items)
            }
            return HabitDayBoard(live.filter { it.habit.isAvoid }.sortedBy { it.habit.kind == Habit.KIND_LIMIT }, columns, week, HabitStacks.partAt(minute))
        }
    }
}

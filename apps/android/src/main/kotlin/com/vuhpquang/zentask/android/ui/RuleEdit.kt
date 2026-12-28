package com.vuhpquang.zentask.android.ui

import com.vuhpquang.zentask.model.Place
import com.vuhpquang.zentask.notify.ReminderRule
import com.vuhpquang.zentask.notify.RuleKind
import com.vuhpquang.zentask.notify.RuleLine
import com.vuhpquang.zentask.tasks.PlaceWindow

/** What a rule is for: a habit has no start of its own, a task may have a time or only a day. */
enum class RuleFor { Habit, TaskTimed, TaskAllDay, TaskNoDate }

/** The reminder editor's steps on a rule. Pure, unit tested; what a rule means stays in `notify/ReminderRule`. */
object RuleEdit {
    /** The "Or when" sheet: groups of kinds, in the order shown. */
    val GROUPS = listOf(
        "Time" to listOf(RuleKind.TIME, RuleKind.BEFORE, RuleKind.LEAD, RuleKind.EVERY, RuleKind.SPAN, RuleKind.DAYS),
        "Place" to listOf(RuleKind.PLACE, RuleKind.AT),
        "Devices" to listOf(RuleKind.MAC),
        "ZenTask" to listOf(RuleKind.UNDONE, RuleKind.AFTER),
    )
    private val OWN = setOf(RuleKind.BEFORE, RuleKind.LEAD)
    private val CLOCK = setOf(RuleKind.TIME, RuleKind.EVERY)

    /** What can still be added: to a new card ([card] empty) or beside the lines of one, leaving out what would never hold together. */
    fun choices(card: List<RuleLine>, subject: RuleFor): List<Pair<String, List<String>>> {
        val has = card.map { it.k }.toSet()
        fun fits(k: String): Boolean = when {
            k in has -> false
            k == RuleKind.BEFORE && subject != RuleFor.TaskTimed || k == RuleKind.LEAD && subject != RuleFor.TaskAllDay -> false
            has.any { it in OWN } -> k == RuleKind.UNDONE
            k in OWN -> has.isEmpty() || has == setOf(RuleKind.UNDONE)
            k in RuleKind.EVENTS -> has.none { it in RuleKind.EVENTS || it == RuleKind.EVERY }
            k == RuleKind.EVERY -> has.none { it in RuleKind.EVENTS || it in CLOCK }
            k in CLOCK -> has.none { it in CLOCK }
            else -> true
        }
        return GROUPS.map { (t, kinds) -> t to kinds.filter(::fits) }.filter { it.second.isNotEmpty() }
    }

    /** A new line with values that already work; [place] and [habit] are the ones offered first. */
    fun line(kind: String, place: String?, habit: String?): RuleLine = RuleLine(kind, when (kind) {
        RuleKind.TIME -> listOf("21:00")
        RuleKind.EVERY -> listOf("2")
        RuleKind.SPAN -> listOf("18:00", "")
        RuleKind.DAYS -> listOf("1", "2", "3", "4", "5")
        RuleKind.BEFORE -> listOf("15")
        RuleKind.LEAD -> listOf("0", "09:00")
        RuleKind.PLACE -> listOf(Place.ARRIVE, place.orEmpty())
        RuleKind.AT -> listOf(place.orEmpty())
        RuleKind.MAC -> listOf(RuleKind.MAC_FIRST)
        RuleKind.AFTER -> listOf(habit.orEmpty())
        else -> emptyList()
    })

    /** [card] = null adds a card of its own. */
    fun add(rule: ReminderRule, card: Int?, line: RuleLine): ReminderRule = rule.copy(
        cards = if (card == null) rule.cards + listOf(listOf(line)) else rule.cards.mapIndexed { i, c -> if (i == card) c + line else c },
    )

    fun set(rule: ReminderRule, card: Int, at: Int, v: List<String>): ReminderRule = rule.copy(
        cards = rule.cards.mapIndexed { i, c -> if (i == card) c.mapIndexed { j, l -> if (j == at) l.copy(v = v) else l } else c },
    )

    /** A card without lines goes too. */
    fun remove(rule: ReminderRule, card: Int, at: Int): ReminderRule = rule.copy(
        cards = rule.cards.mapIndexed { i, c -> if (i == card) c.filterIndexed { j, _ -> j != at } else c }.filter { it.isNotEmpty() },
    )

    /** Turns a weekday on or off; the last one stays. */
    fun toggleDay(v: List<String>, day: Int): List<String> {
        val d = v.mapNotNull { it.toIntOrNull() }.toSortedSet()
        if (!d.remove(day)) d.add(day) else if (d.isEmpty()) d.add(day)
        return d.map { it.toString() }
    }

    /** "Between" whose start isn't before its end never holds. */
    fun backwards(l: RuleLine): Boolean {
        if (l.k != RuleKind.SPAN) return false
        val from = PlaceWindow.minutes(l.v.getOrNull(0)) ?: return false
        val to = PlaceWindow.minutes(l.v.getOrNull(1)) ?: return false
        return from >= to
    }

    fun valid(rule: ReminderRule): Boolean = rule.cards.all { c -> c.none(::backwards) }
}

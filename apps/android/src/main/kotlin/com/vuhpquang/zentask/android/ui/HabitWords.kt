package com.vuhpquang.zentask.android.ui

import com.vuhpquang.zentask.habits.DayItem
import com.vuhpquang.zentask.habits.DayState
import com.vuhpquang.zentask.habits.HabitKinds
import com.vuhpquang.zentask.habits.HabitBadge
import com.vuhpquang.zentask.habits.HabitBadges
import com.vuhpquang.zentask.habits.HabitRow
import com.vuhpquang.zentask.habits.RewardsBoard
import com.vuhpquang.zentask.habits.HabitSchedule
import com.vuhpquang.zentask.habits.HabitScript
import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.habits.isAvoid
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.model.HabitCheckin
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus

/** How a habit's check looks today. */
enum class CheckLook { Open, Partial, Done, Missed }

/** A few words about a habit and how they are coloured. */
data class HabitLine(val text: String, val tone: Mood = Mood.Plain) {
    enum class Mood { Plain, Good, Slip }
}

/** What the habit screens, widgets and notifications say. Pure, unit tested. */
object HabitWords {
    private val WEEKDAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    /** "days" → "day" for one; units people type ("cups", "km", "glass") too. */
    fun unit(n: Double, unit: String): String =
        if (n == 1.0 && unit.length > 2 && unit.endsWith("s") && !unit.endsWith("ss")) unit.dropLast(1) else unit

    fun amount(n: Double, unit: String): String = "${fmtNumber(n)} ${unit(n, unit)}".trim()

    /** "6 days in a row", "1 day in a row". */
    fun inARow(n: Int, unit: String): String = "$n ${unit(n.toDouble(), unit)} in a row"

    fun clean(n: Int, unit: String): String = "$n ${unit(n.toDouble(), unit)} clean"

    fun hasScript(h: Habit): Boolean = HabitScript.parse(h.script) != null

    /** Goal and track habits (and amounts typed in) are logged with a number, not a tick. */
    fun asksAmount(h: Habit): Boolean = h.kind == Habit.KIND_TRACK || h.kind == Habit.KIND_GOAL

    fun look(row: HabitRow): CheckLook = when {
        row.doneToday -> CheckLook.Done
        row.todayValue > 0 && row.habit.type == Habit.TYPE_REAL -> CheckLook.Partial
        missed(row) != null -> CheckLook.Missed
        else -> CheckLook.Open
    }

    /** "Missed yesterday", while coming back today still pays double; null otherwise. */
    fun missed(row: HabitRow): String? {
        if (!row.missedBefore || row.doneToday || !row.dueToday || row.habit.isAvoid) return null
        val yesterday = Stamp.date(row.todayStamp)?.minus(1, DateTimeUnit.DAY) ?: return null
        return if (row.day(Stamp.of(yesterday)) == DayState.MISSED) "Missed yesterday" else "Missed last time"
    }

    private fun perWeek(h: Habit) = if (h.limitPeriod == HabitKinds.WEEK) " this week" else ""

    /** The number in front of a quit or limit habit. */
    fun number(row: HabitRow): String = when {
        row.habit.kind == Habit.KIND_LIMIT -> fmtNumber(row.used)
        row.slippedToday -> "0"
        else -> row.stats.currentStreak.toString()
    }

    /** What follows [number]: "days clean", "of 30 min". */
    fun numberUnit(row: HabitRow): String =
        if (row.habit.kind == Habit.KIND_LIMIT) "of ${amount(row.habit.goal, row.habit.unit)}${perWeek(row.habit)}"
        else unit(if (row.slippedToday) 0.0 else row.stats.currentStreak.toDouble(), row.stats.unit) + " clean"

    private fun over(row: HabitRow) = row.habit.kind == Habit.KIND_LIMIT && row.used > row.habit.goal

    /** The line under a habit's name in the List. */
    fun line(row: HabitRow): HabitLine {
        val h = row.habit
        if (h.isAvoid) return if (h.kind == Habit.KIND_QUIT && row.slippedToday) HabitLine("Slipped today", HabitLine.Mood.Slip)
            else HabitLine(numberUnit(row), if (over(row)) HabitLine.Mood.Slip else HabitLine.Mood.Plain)
        if (h.kind == Habit.KIND_GOAL) return HabitLine("${fmtNumber(row.total)} of ${amount(h.goal, h.unit)}", if (row.total >= h.goal) HabitLine.Mood.Good else HabitLine.Mood.Plain)
        if (h.kind == Habit.KIND_TRACK) return if (row.values.isEmpty()) HabitLine(schedule(h)) else HabitLine(amount(row.total, h.unit), if (row.doneToday) HabitLine.Mood.Good else HabitLine.Mood.Plain)
        if (row.skippedToday) return HabitLine("Skipped today")
        if (look(row) == CheckLook.Partial) return HabitLine("${fmtNumber(row.todayValue)} of ${amount(h.goal, h.unit)}")
        missed(row)?.let { return HabitLine(it, HabitLine.Mood.Slip) }
        val mood = if (row.doneToday) HabitLine.Mood.Good else HabitLine.Mood.Plain
        return HabitLine(when {
            row.stats.currentStreak > 0 -> inARow(row.stats.currentStreak, row.stats.unit)
            row.stats.totalDays > 0 -> "${row.stats.totalDays} ${unit(row.stats.totalDays.toDouble(), "times")} done"
            else -> schedule(h)
        }, mood)
    }

    /** The whole of it on one line, for the strip on top of Day: "12 days clean", "18 of 30 min". */
    fun strip(row: HabitRow): HabitLine = line(row).let { l ->
        if (row.habit.kind == Habit.KIND_QUIT && row.slippedToday) l
        else HabitLine("${number(row)} ${numberUnit(row)}", if (over(row)) HabitLine.Mood.Slip else HabitLine.Mood.Good)
    }

    /** Under the name on a Day card: when it was done, what is left of it, what it follows, or when it reminds. */
    fun dayLine(item: DayItem, doneAt: String?, after: String?, reminds: String?): HabitLine {
        val row = item.row ?: return HabitLine("")
        val look = look(row)
        val plan = after?.let { "After $it" } ?: reminds
        return when {
            row.doneToday -> HabitLine(doneAt ?: "Done", HabitLine.Mood.Good)
            row.skippedToday || look == CheckLook.Partial -> line(row)
            look == CheckLook.Missed -> HabitLine(plan ?: line(row).text, HabitLine.Mood.Slip)
            plan != null -> HabitLine(plan)
            else -> line(row)
        }
    }

    /** When a chore is due: "Today", "Tomorrow", "Thu", "4 Jan". */
    fun due(stamp: Int, daysLeft: Int): String {
        if (daysLeft <= 0) return "Today"
        if (daysLeft == 1) return "Tomorrow"
        val d = Stamp.date(stamp) ?: return ""
        return if (daysLeft < 7) WEEKDAYS[d.dayOfWeek.isoDayNumber - 1] else day(d)
    }

    fun day(d: LocalDate): String = "${d.day} ${MONTHS[d.month.ordinal]}"

    /** The big number of a Gallery card and what it counts. */
    fun gallery(row: HabitRow): Pair<String, String> = when {
        row.habit.isAvoid -> number(row) to numberUnit(row)
        row.habit.kind == Habit.KIND_GOAL -> fmtNumber(row.total) to "of ${amount(row.habit.goal, row.habit.unit)}"
        row.habit.kind == Habit.KIND_TRACK -> (if (row.values.isEmpty()) "–" else fmtNumber(row.total)) to row.habit.unit
        row.stats.unit != "days" -> row.stats.currentStreak.toString() to unit(row.stats.currentStreak.toDouble(), row.stats.unit) + " in a row"
        else -> "${percent(row.strength)}%" to "strength"
    }

    fun percent(share: Double): Int = kotlin.math.round(share * 100).toInt()

    /** The step a tap adds: "+ 5 min", "+ 1". */
    fun add(h: Habit): String = "+ " + if (h.unit == "min" || h.unit.length <= 2) amount(h.step, h.unit) else fmtNumber(h.step)

    fun wait(h: Habit): Int = h.waitMinutes ?: HabitKinds.DEFAULT_WAIT

    /** The check-in button of the habit page. */
    fun checkIn(row: HabitRow): String = when {
        asksAmount(row.habit) -> if (row.doneToday) amount(row.todayValue, row.habit.unit) else "Add"
        row.doneToday -> "Done today"
        look(row) == CheckLook.Partial -> if (row.habit.step == 1.0 && row.habit.unit.isNotEmpty()) "One more ${unit(1.0, row.habit.unit)}" else add(row.habit)
        row.habit.type == Habit.TYPE_REAL -> add(row.habit)
        else -> "Check in"
    }

    /** Coins a check-in brings now: double after a miss. */
    fun coins(row: HabitRow): Int = if (row.habit.treat) 0 else if (missed(row) != null) 20 else 10

    /** What "How much today?" offers for a limit: 1, 2 and 4 quarters or thirds of the most allowed, in whole steps. */
    fun quickAmounts(h: Habit): List<Double> {
        val step = h.step.takeIf { it > 0 } ?: 1.0
        fun round(v: Double) = (kotlin.math.round(v / step) * step).coerceAtLeast(step)
        return listOf(h.goal / 2, h.goal, h.goal * 2).map(::round).distinct()
    }

    /** The evening question of a quit or limit habit: "Clean today?", "How long yesterday?". */
    fun ask(h: Habit, yesterday: Boolean): String {
        val day = if (yesterday) "yesterday" else "today"
        return if (h.kind != Habit.KIND_LIMIT) "Clean $day?" else if (h.unit in setOf("min", "mins", "minutes", "hours", "h")) "How long $day?" else "How much $day?"
    }

    /** Why a place reminds: "You are home", "You are at Gym", "You left Office". */
    fun place(name: String, leaving: Boolean): String = if (leaving) "You left $name" else if (name.equals("home", ignoreCase = true)) "You are home" else "You are at $name"

    /** The badges a narrow row shows: the best one of each family, the special ones, then what is closest. */
    fun shelf(b: RewardsBoard, n: Int): List<HabitBadge> {
        val earned = b.badges.filter { it.earned }
        val best = earned.filter { it.family != HabitBadges.SPECIAL }.groupBy { it.family }.values.map { it.last() }
        val first = best + earned.filter { it.family == HabitBadges.SPECIAL }
        return (first + b.shelf.filter { it !in first }).take(n)
    }

    /** The Mac ran the habit's script: "Done on the Mac, 35 weeks in a row". */
    fun doneOnMac(row: HabitRow): String = "Done on the Mac" + if (row.stats.currentStreak > 0) ", " + inARow(row.stats.currentStreak, row.stats.unit) else ""

    /** What a goal of so much a day reads like in the editor: "20 pages", "Done or not". */
    fun goal(h: Habit): String = if (h.type == Habit.TYPE_REAL) amount(h.goal, h.unit) else "Done or not"

    fun atMost(goal: Double, unit: String, week: Boolean): String = "${amount(goal, unit)} ${if (week) "a week" else "a day"}"

    private val LONG_DAYS = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

    /** The shared wording of how often, with "Every Thursday" for a single day. */
    fun schedule(h: Habit): String = HabitSchedule.describe(h).let { t -> WEEKDAYS.indexOf(t).let { if (it < 0) t else "Every ${LONG_DAYS[it]}" } }

    /** The rule under a habit's name on its page: what it asks for and how often. */
    fun rule(h: Habit): String = when (h.kind) {
        Habit.KIND_QUIT -> "Not at all"
        Habit.KIND_LIMIT -> "At most " + atMost(h.goal, h.unit, h.limitPeriod == HabitKinds.WEEK)
        Habit.KIND_GOAL -> amount(h.goal, h.unit) + (h.endDate?.let(Stamp::date)?.let { " by ${day(it)} ${it.year}" } ?: "")
        Habit.KIND_TRACK -> schedule(h)
        else -> if (h.type != Habit.TYPE_REAL) schedule(h) else if (schedule(h) == "Every day") amount(h.goal, h.unit) + " a day" else "${amount(h.goal, h.unit)}, ${schedule(h).replaceFirstChar { it.lowercase() }}"
    }

    /** Whether a day's check-in can be shown as a time: only today's. */
    fun checkedAt(c: HabitCheckin?): Long? = c?.takeIf { it.status == HabitCheckin.DONE }?.checkinAt
}

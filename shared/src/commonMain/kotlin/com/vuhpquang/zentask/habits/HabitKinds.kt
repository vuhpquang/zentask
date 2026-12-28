package com.vuhpquang.zentask.habits

import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.model.HabitCheckin
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** Quit and limit habits: good until something is logged, so never "due" and never open work. */
val Habit.isAvoid: Boolean get() = kind == Habit.KIND_QUIT || kind == Habit.KIND_LIMIT

/** What one day of a habit looks like (dots, month map, heatmaps). */
object DayState {
    /** Before the habit began, or still to come. */
    const val NONE = 0
    /** Nothing was due. */
    const val OFF = 1
    /** Due today and not done yet. */
    const val OPEN = 2
    const val DONE = 3
    /** Part of the amount. */
    const val PARTIAL = 4
    const val MISSED = 5
    /** Skipped, or covered by a streak shield. */
    const val EXCUSED = 6
    /** Quit, limit: a good day. */
    const val CLEAN = 7
    /** Quit: a slip. Limit: over it. */
    const val SLIPPED = 8
}

/** How many good days stand behind a habit. [next] = good days to the next level (0 at the top), [progress] 0…1 towards it. */
data class HabitLevel(val level: Int, val next: Int, val progress: Double) {
    companion object {
        val STEPS = listOf(1, 3, 7, 14, 30, 66, 100, 150, 250, 365, 500, 750, 1000)

        fun of(total: Int): HabitLevel {
            val level = STEPS.count { it <= total }
            val to = STEPS.getOrNull(level) ?: return HabitLevel(level, 0, 1.0)
            val from = if (level == 0) 0 else STEPS[level - 1]
            return HabitLevel(level, to - total, (total - from).toDouble() / (to - from))
        }
    }
}

/** When a chore is due again. [share] = how much of the wait is over, 0…1 (1 = due or late). */
data class ChoreDue(val stamp: Int, val daysLeft: Int, val share: Double)

/** The rules behind the six kinds (spec 2026-12-28-habits-overhaul): clean days, chores, strength. Pure. */
object HabitKinds {
    const val DEFAULT_WAIT = 5
    val WAITS = listOf(2, 5, 10, 15)
    private const val STRENGTH_DAYS = 120
    private const val DAY_WEIGHT = 0.1
    private const val PERIOD_WEIGHT = 0.2

    private fun monday(d: LocalDate) = d.minus(d.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)

    /** The days that broke a quit or limit habit. A weekly limit breaks on the day its week went over. */
    fun slips(h: Habit, checkins: List<HabitCheckin>): Set<LocalDate> {
        if (h.kind == Habit.KIND_QUIT) {
            return checkins.filter { !it.deleted && it.status == HabitCheckin.SLIPPED }.mapNotNullTo(HashSet()) { Stamp.date(it.stamp) }
        }
        val byDay = amounts(checkins)
        if (h.limitPeriod != WEEK) return byDay.filterValues { it > h.goal }.keys.toHashSet()
        val out = HashSet<LocalDate>()
        for ((_, days) in byDay.entries.groupBy { monday(it.key) }) {
            var sum = 0.0
            for (e in days.sortedBy { it.key }) {
                sum += e.value
                if (sum > h.goal) { out += e.key; break }
            }
        }
        return out
    }

    /** Amount logged per day (the larger one when TickTick's and ZenTask's check-in coexist). */
    fun amounts(checkins: List<HabitCheckin>): Map<LocalDate, Double> =
        checkins.filter { !it.deleted && it.value > 0 }.groupBy { it.stamp }
            .mapNotNull { (s, cs) -> Stamp.date(s)?.let { it to cs.maxOf { c -> c.value } } }.toMap()

    /** Limit habits: used so far today, or this week. */
    fun used(h: Habit, checkins: List<HabitCheckin>, today: LocalDate): Double {
        val a = amounts(checkins)
        if (h.limitPeriod != WEEK) return a[today] ?: 0.0
        val from = monday(today)
        return a.filterKeys { it >= from && it <= today }.values.sum()
    }

    /**
     * Days since the last slip (or the first day), the longest such run, and all good days that are over. Today only
     * counts against it: a clean day is one that ended.
     */
    fun cleanStats(h: Habit, slips: Set<LocalDate>, today: LocalDate, zone: TimeZone): HabitStats {
        val start = HabitSchedule.startDay(h, zone)?.let { s -> minOf(s, slips.minOrNull() ?: s) } ?: slips.minOrNull() ?: today
        if (h.kind == Habit.KIND_LIMIT && h.limitPeriod == WEEK) {
            val bad = slips.mapTo(HashSet(), ::monday)
            var weeks = 0; var longest = 0; var total = 0
            var w = monday(start)
            val now = monday(today)
            while (w < now) {
                if (w in bad) weeks = 0 else { weeks++; total++; longest = maxOf(longest, weeks) }
                w = w.plus(7, DateTimeUnit.DAY)
            }
            if (now in bad) weeks = 0
            return HabitStats(weeks, longest, total, "weeks")
        }
        val past = slips.filter { it in start..today }.sorted()
        var longest = 0
        var from = start
        for (s in past) {
            longest = maxOf(longest, from.daysUntil(s))
            from = s.plus(1, DateTimeUnit.DAY)
        }
        val current = past.lastOrNull()?.daysUntil(today) ?: start.daysUntil(today).coerceAtLeast(0)
        val total = (start.daysUntil(today) - past.count { it < today }).coerceAtLeast(0)
        return HabitStats(current, maxOf(longest, current), total, "days")
    }

    /**
     * How settled the habit is, 0…1: over the due days (or weeks, months) of the last 120 days each good one pulls it
     * up and each missed one down a little. Today only counts once it is done.
     */
    fun strength(h: Habit, done: Set<LocalDate>, slips: Set<LocalDate>, excused: Set<LocalDate>, today: LocalDate, zone: TimeZone): Double {
        val start = maxOf(today.minus(STRENGTH_DAYS, DateTimeUnit.DAY), HabitSchedule.startDay(h, zone) ?: done.minOrNull() ?: today)
        // A habit with check-ins or slips from before it was created begins at the first of them.
        val from = (done + slips).minOrNull()?.let { maxOf(today.minus(STRENGTH_DAYS, DateTimeUnit.DAY), minOf(it, start)) } ?: start
        var s = 0.0
        fun add(good: Double, weight: Double) { s += (good - s) * weight }
        val target = HabitSchedule.weekTarget(h) ?: HabitSchedule.monthTarget(h)
        when {
            h.isAvoid -> {
                var d = from
                while (d < today) { add(if (d in slips) 0.0 else 1.0, DAY_WEIGHT); d = d.plus(1, DateTimeUnit.DAY) }
                if (today in slips) add(0.0, DAY_WEIGHT)
            }
            target != null -> {
                var p = HabitSchedule.periodStart(h, from)!!
                val now = HabitSchedule.periodStart(h, today)!!
                while (p <= now) {
                    val next = if (HabitSchedule.monthTarget(h) != null) p.plus(1, DateTimeUnit.MONTH) else p.plus(7, DateTimeUnit.DAY)
                    val good = minOf(1.0, done.count { it >= p && it < next }.toDouble() / target)
                    if (p < now || good >= 1.0) add(good, PERIOD_WEIGHT)
                    p = next
                }
            }
            HabitSchedule.fromLast(h) != null -> {
                val n = HabitSchedule.fromLast(h)!!
                val days = done.filter { it >= from }.sorted()
                days.zipWithNext { a, b -> add(if (a.daysUntil(b) <= n + slack(n)) 1.0 else 0.0, PERIOD_WEIGHT) }
                if (days.isNotEmpty() && days.last().daysUntil(today) > n + slack(n)) add(0.0, PERIOD_WEIGHT)
            }
            else -> {
                var d = from
                while (d <= today) {
                    if (HabitSchedule.isDue(h, d, zone) && d !in excused && (d != today || d in done)) add(if (d in done) 1.0 else 0.0, DAY_WEIGHT)
                    d = d.plus(1, DateTimeUnit.DAY)
                }
            }
        }
        return s
    }

    /** Days a chore counted from the last time may run late and still be on time. */
    private fun slack(interval: Int) = maxOf(1, interval / 4)

    /** Chores counted from the last time: how many times in a row they were on time. */
    fun onTimeStats(h: Habit, done: Set<LocalDate>, today: LocalDate): HabitStats {
        val n = (HabitSchedule.fromLast(h) ?: 1).let { it + slack(it) }
        val days = done.filter { it <= today }.sorted()
        if (days.isEmpty()) return HabitStats(0, 0, 0, "times")
        var run = 1; var longest = 1
        days.zipWithNext { a, b -> run = if (a.daysUntil(b) <= n) run + 1 else 1; longest = maxOf(longest, run) }
        return HabitStats(if (days.last().daysUntil(today) <= n) run else 0, longest, days.size, "times")
    }

    /** The next day a chore is due and how far along the wait is. */
    fun choreDue(h: Habit, done: Set<LocalDate>, today: LocalDate, zone: TimeZone): ChoreDue {
        val last = done.filter { it <= today }.maxOrNull()
        val due: LocalDate
        val from: LocalDate
        val n = HabitSchedule.fromLast(h)
        val target = HabitSchedule.weekTarget(h) ?: HabitSchedule.monthTarget(h)
        if (n != null) {
            due = last?.plus(n, DateTimeUnit.DAY) ?: today
            from = last ?: today
        } else if (target != null) {
            val start = HabitSchedule.periodStart(h, today)!!
            val month = HabitSchedule.monthTarget(h) != null
            val next = if (month) start.plus(1, DateTimeUnit.MONTH) else start.plus(7, DateTimeUnit.DAY)
            val met = done.count { it >= start && it <= today } >= target
            due = if (met) HabitSchedule.dueDayIn(h, next) else maxOf(today, HabitSchedule.dueDayIn(h, start))
            from = last?.takeIf { it < due } ?: start
        } else {
            var d = if (today in done) today.plus(1, DateTimeUnit.DAY) else today
            var i = 0
            while (!HabitSchedule.isDue(h, d, zone) && i < 370) { d = d.plus(1, DateTimeUnit.DAY); i++ }
            due = d
            from = last?.takeIf { it < d } ?: today.minus(1, DateTimeUnit.DAY)
        }
        val left = today.daysUntil(due)
        val span = from.daysUntil(due)
        return ChoreDue(Stamp.of(due), left, if (left <= 0 || span <= 0) 1.0 else (from.daysUntil(today).toDouble() / span).coerceIn(0.0, 1.0))
    }

    const val WEEK = "week"
}

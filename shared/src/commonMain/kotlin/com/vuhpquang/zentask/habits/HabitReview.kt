package com.vuhpquang.zentask.habits

import com.vuhpquang.zentask.model.Habit
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** One day of a review: how many of the habits that counted went well. */
data class ReviewDay(
    val stamp: Int, val done: Int, val due: Int, val future: Boolean,
    /** Today's habits still to do: not counted against the percentage, but the day isn't full yet. */
    val open: Int = 0,
) {
    val full: Boolean get() = due > 0 && done >= due && open == 0
    val share: Double get() = if (due + open == 0) 0.0 else done.toDouble() / (due + open)
}

/** One habit in a review. [days] = a [DayState] per day of the period; [good] of [count] went well. */
data class ReviewRow(val habitId: String, val name: String, val iconId: String?, val emoji: String?, val tone: String, val avoid: Boolean, val days: List<Int>, val good: Int, val count: Int, val best: Boolean) {
    val share: Double get() = if (count == 0) 0.0 else good.toDouble() / count
}

/** A week (Monday to Sunday) or a calendar month in numbers. Days still to come are left out of every share. Pure. */
data class HabitReview(
    val month: Boolean,
    val firstStamp: Int,
    val lastStamp: Int,
    /** 0…100. */
    val percent: Int,
    /** Points against the period before; null when there was nothing then. */
    val change: Int?,
    val headline: String,
    val days: List<ReviewDay>,
    val perfect: Int,
    val bestRun: Int,
    val coins: Int,
    val clean: Int,
    val rows: List<ReviewRow>,
    /** Badges earned in the period. */
    val badges: List<HabitBadge>,
    val hasNext: Boolean,
) {
    companion object {
        /** The week or month that holds [day]. */
        fun of(x: HabitHistory, day: LocalDate, month: Boolean): HabitReview {
            val first = start(day, month)
            val last = next(first, month).minus(1, DateTimeUnit.DAY)
            val days = span(first, last).map { day(x, it) }
            val percent = percent(days)
            val before = percent(span(start(first.minus(1, DateTimeUnit.DAY), month), first.minus(1, DateTimeUnit.DAY)).map { day(x, it) })
            val end = minOf(last, x.today)
            val rows = x.active.filter { it.kind != Habit.KIND_GOAL && it.kind != Habit.KIND_TRACK && !it.treat && x.first(it) <= end }.map { row(it, x, first, last) }
                .filter { it.count > 0 }.sortedWith(compareBy<ReviewRow> { it.avoid }.thenByDescending { if (it.avoid) 0.0 else it.share })
            // Best = one habit to build: the top share, then the most days.
            val top = rows.filter { !it.avoid && it.good > 0 }.maxWithOrNull(compareBy({ it.share }, { it.good }))?.habitId
            val had = HabitBadges.on(x, first.minus(1, DateTimeUnit.DAY)).filter { it.earned }.mapTo(HashSet()) { it.id }
            return HabitReview(
                month = month, firstStamp = Stamp.of(first), lastStamp = Stamp.of(last), percent = percent ?: 0,
                change = if (percent == null || before == null) null else percent - before,
                headline = headline(x, first, last, month, percent, before), days = days,
                perfect = span(first, end).count { x.isPerfect(it) },
                bestRun = x.active.filter { !it.isAvoid && HabitCoins.isDayBased(it) }.maxOfOrNull { run(it, x, first, end) } ?: 0,
                coins = HabitCoins.earned(x, first, end),
                clean = x.active.filter { it.isAvoid }.let { avoid ->
                    if (avoid.isEmpty()) 0 else span(first, end).count { d -> avoid.any { d >= x.first(it) } && avoid.none { d in x.slips(it) } }
                },
                rows = rows.map { it.copy(best = it.habitId == top) },
                badges = if (first > x.today) emptyList() else HabitBadges.on(x, end).filter { it.earned && it.id !in had },
                hasNext = last < x.today,
            )
        }

        fun start(day: LocalDate, month: Boolean): LocalDate = if (month) LocalDate(day.year, day.month, 1) else day.minus(day.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)

        fun next(first: LocalDate, month: Boolean): LocalDate = if (month) first.plus(1, DateTimeUnit.MONTH) else first.plus(7, DateTimeUnit.DAY)

        private fun span(from: LocalDate, to: LocalDate): List<LocalDate> = generateSequence(from) { it.plus(1, DateTimeUnit.DAY) }.takeWhile { it <= to }.toList()

        /** Habits due on a certain day, plus the quit and limit ones that had begun. */
        private fun day(x: HabitHistory, d: LocalDate): ReviewDay {
            if (d > x.today) return ReviewDay(Stamp.of(d), 0, 0, true)
            var due = 0; var good = 0; var open = 0
            for (h in x.active) {
                if (h.isAvoid) { if (d >= x.first(h)) { due++; if (d !in x.slips(h)) good++ } }
                else if (x.isDue(h, d)) {
                    // Today isn't lost yet: it only counts once it is done.
                    if (d in x.done(h)) { due++; good++ } else if (d < x.today) due++ else open++
                } else if (d in x.done(h) && !h.treat) { due++; good++ }
            }
            return ReviewDay(Stamp.of(d), good, due, false, open)
        }

        private fun percent(days: List<ReviewDay>): Int? {
            val due = days.sumOf { it.due }
            return if (due == 0) null else (days.sumOf { it.done } * 100.0 / due + 0.5).toInt()
        }

        private fun row(h: Habit, x: HabitHistory, first: LocalDate, last: LocalDate): ReviewRow {
            val counted = !h.isAvoid && !HabitCoins.isDayBased(h)
            val states = span(first, last).map { d ->
                when {
                    d > x.today || d < x.first(h) -> DayState.NONE
                    h.isAvoid -> if (d in x.slips(h)) DayState.SLIPPED else DayState.CLEAN
                    d in x.done(h) -> DayState.DONE
                    d in x.excused(h) -> DayState.EXCUSED
                    counted || h.kind == Habit.KIND_TRACK || !HabitSchedule.isDue(h, d, x.zone) -> DayState.OFF
                    d == x.today -> DayState.OPEN
                    else -> DayState.MISSED
                }
            }
            val good = states.count { it == DayState.DONE || it == DayState.CLEAN }
            val target = (HabitSchedule.weekTarget(h)?.let { if (first.plus(7, DateTimeUnit.DAY) > last) it.toDouble() else it * states.size / 7.0 } ?: HabitSchedule.monthTarget(h)?.toDouble())
            val count = when {
                target != null -> maxOf(good, (target + 0.5).toInt())
                counted || h.kind == Habit.KIND_TRACK -> good
                else -> states.count { it == DayState.DONE || it == DayState.CLEAN || it == DayState.MISSED || it == DayState.SLIPPED }
            }
            return ReviewRow(h.id, h.name, HabitIcons.idFor(h), h.icon, HabitIcons.toneFor(h), h.isAvoid, states, good, count, best = false)
        }

        /** The longest run of due days done inside the period. */
        private fun run(h: Habit, x: HabitHistory, from: LocalDate, to: LocalDate): Int {
            var best = 0; var run = 0
            for (d in span(from, to)) {
                if (!x.isDue(h, d)) continue
                if (d in x.done(h)) { run++; best = maxOf(best, run) } else run = 0
            }
            return best
        }

        /** What Review opens on: this week or month, or the one before while this one has only begun. */
        fun opening(today: LocalDate, month: Boolean): LocalDate {
            val first = start(today, month)
            return if (first.daysUntil(today) >= BEGUN) first else start(first.minus(1, DateTimeUnit.DAY), month)
        }

        private const val BEGUN = 2

        private fun headline(x: HabitHistory, first: LocalDate, last: LocalDate, month: Boolean, percent: Int?, before: Int?): String {
            if (percent == null) return if (first > x.today) "Still to come" else "Nothing yet"
            // Not over yet: too early to call it the best one.
            if (last >= x.today) return (if (percent >= 80) "A strong" else if (percent >= 50) "A steady" else "A quiet") + (if (month) " month so far" else " week so far")
            // The periods before this one: a year of months, or the weeks of the last month.
            var p = first
            val earlier = (1..(if (month) 12 else 4)).mapNotNull {
                p = start(p.minus(1, DateTimeUnit.DAY), month)
                percent(span(p, next(p, month).minus(1, DateTimeUnit.DAY)).map { day(x, it) })
            }
            return when {
                earlier.isEmpty() -> if (month) "Your first month" else "Your first week"
                percent > earlier.max() -> if (month) "Best month so far" else "Best week in a month"
                before != null && percent > before -> if (month) "Better than the month before" else "Better than the week before"
                percent >= 80 -> if (month) "A strong month" else "A strong week"
                percent >= 50 -> if (month) "A steady month" else "A steady week"
                else -> if (month) "A quiet month" else "A quiet week"
            }
        }
    }
}

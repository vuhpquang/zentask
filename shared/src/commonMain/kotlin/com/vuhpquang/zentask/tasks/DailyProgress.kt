package com.vuhpquang.zentask.tasks

import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.model.Task
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** One day of DailyProgress: tasks completed, whether it met the daily goal, whether it is still to come. */
data class ProgressDay(val stamp: Int, val done: Int, val active: Boolean, val future: Boolean, val today: Boolean)

/**
 * Daily motivation (spec 2026-12-19-progress): a day is *active* when at least [goal] tasks were completed on it.
 * [streak] = active days in a row up to today (today counts once it is active; until then yesterday keeps the streak
 * alive). [best] = the longest run ever, the current one included. [isRecord]: today is active and the current run is
 * longer than any run before it (and at least two days), so the app can celebrate it once.
 * [week] = Monday to Sunday of this week; [month] = every day of the month that holds [monthOf].
 */
data class DailyProgress(
    val goal: Int,
    val doneToday: Int,
    val streak: Int,
    val best: Int,
    val isRecord: Boolean,
    val week: List<ProgressDay>,
    val month: List<ProgressDay>,
    val monthTotal: Int,
    val busiest: ProgressDay?,
) {
    val goalMet: Boolean get() = doneToday >= goal
    val activeThisWeek: Int get() = week.count { it.active }

    companion object {
        /** Daily goals offered (tasks to finish each day). */
        val GOALS = listOf(1, 2, 3, 5, 8)
        const val KEY = "progress.dailyGoal"

        fun of(tasks: List<Task>, goal: Int, now: Instant, zone: TimeZone, monthOf: LocalDate? = null): DailyProgress {
            val g = goal.coerceAtLeast(1)
            val today = now.toLocalDateTime(zone).date
            val doneByDay = tasks.asSequence()
                .filter { !it.deleted && it.trashedAt == null && it.isDone && it.completedAt != null }
                .groupingBy { Instant.fromEpochMilliseconds(it.completedAt!!).toLocalDateTime(zone).date }
                .eachCount()
            fun active(d: LocalDate) = (doneByDay[d] ?: 0) >= g
            fun day(d: LocalDate) = ProgressDay(Stamp.of(d), doneByDay[d] ?: 0, active(d), d > today, d == today)

            var streak = 0
            var d = if (active(today)) today else today.minus(1, DateTimeUnit.DAY)
            while (active(d)) { streak++; d = d.minus(1, DateTimeUnit.DAY) }
            val runStart = today.minus(streak - (if (active(today)) 1 else 0), DateTimeUnit.DAY)

            // Longest run that ended before the current one began, and the longest overall.
            var bestBefore = 0
            var run = 0
            var prev: LocalDate? = null
            for (day in doneByDay.keys.filter { active(it) && it < runStart }.sorted()) {
                run = if (prev != null && prev.plus(1, DateTimeUnit.DAY) == day) run + 1 else 1
                bestBefore = maxOf(bestBefore, run)
                prev = day
            }
            val monday = today.minus(today.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)
            val week = (0 until 7).map { day(monday.plus(it, DateTimeUnit.DAY)) }
            val anchor = monthOf ?: today
            val first = LocalDate(anchor.year, anchor.month, 1)
            val next = first.plus(1, DateTimeUnit.MONTH)
            val month = generateSequence(first) { it.plus(1, DateTimeUnit.DAY) }.takeWhile { it < next }.map(::day).toList()
            return DailyProgress(
                goal = g,
                doneToday = doneByDay[today] ?: 0,
                streak = streak,
                best = maxOf(bestBefore, streak),
                isRecord = active(today) && streak >= 2 && streak > bestBefore,
                week = week,
                month = month,
                monthTotal = month.sumOf { it.done },
                busiest = month.filter { it.done > 0 }.maxByOrNull { it.done },
            )
        }
    }
}

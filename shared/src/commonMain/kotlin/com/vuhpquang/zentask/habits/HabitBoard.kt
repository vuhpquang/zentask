package com.vuhpquang.zentask.habits

import com.vuhpquang.zentask.model.Countdown
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.model.HabitCheckin
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn

/** A habit ready to draw: stats, done days and logged amounts (yyyyMMdd keys). */
data class HabitRow(
    val habit: Habit,
    val stats: HabitStats,
    val schedule: String,
    val doneStamps: Set<Int>,
    /** Logged amount per day for number habits (and 1.0 for done yes/no days). */
    val values: Map<Int, Double>,
    val todayValue: Double,
    val doneToday: Boolean,
    val dueToday: Boolean,
    val archived: Boolean,
    val level: HabitLevel = HabitLevel.of(0),
    /** How settled it is, 0…1 ([HabitKinds.strength]). */
    val strength: Double = 0.0,
    /** Quit, limit: days that broke it (yyyyMMdd). */
    val slipStamps: Set<Int> = emptySet(),
    /** Skipped days and days covered by a shield. */
    val excusedStamps: Set<Int> = emptySet(),
    /** Limit: used today, or this week. */
    val used: Double = 0.0,
    /** Chores: when it is due again. */
    val due: ChoreDue? = null,
    /** Goals: everything logged so far. Track: the last value. */
    val total: Double = 0.0,
    /** The due day before today was missed, so coming back today pays double. */
    val missedBefore: Boolean = false,
    /** When today's check-in was made, epoch milliseconds. */
    val doneAt: Long? = null,
    /** First and last day it can have ([day] is [DayState.NONE] outside). */
    val firstStamp: Int = 0,
    val todayStamp: Int = 0,
    private val zone: TimeZone = TimeZone.UTC,
) {
    val iconId: String? get() = HabitIcons.idFor(habit)
    val tone: String get() = HabitIcons.toneFor(habit)
    val skippedToday: Boolean get() = !doneToday && todayStamp in excusedStamps
    val slippedToday: Boolean get() = todayStamp in slipStamps

    /** What to draw for [stamp] (yyyyMMdd), one of [DayState]. */
    fun day(stamp: Int): Int {
        if (stamp > todayStamp || stamp < firstStamp) return DayState.NONE
        if (habit.isAvoid) return if (stamp in slipStamps) DayState.SLIPPED else DayState.CLEAN
        if (stamp in doneStamps) return DayState.DONE
        if (stamp in excusedStamps) return DayState.EXCUSED
        val date = Stamp.date(stamp) ?: return DayState.NONE
        if (stamp in values && habit.kind != Habit.KIND_TRACK) return DayState.PARTIAL
        // Counted habits (3 times a week) have no single day to miss; goals and chores counted from the last time neither.
        val counted = HabitSchedule.weekTarget(habit) != null || HabitSchedule.monthTarget(habit) != null
        val dueThen = HabitSchedule.isScheduled(habit, date, zone, doneStamps)
        return when {
            stamp == todayStamp -> if (dueThen) DayState.OPEN else DayState.OFF
            counted || HabitSchedule.fromLast(habit) != null || !dueThen -> DayState.OFF
            else -> DayState.MISSED
        }
    }

    /** The last [count] days ending today, oldest first, as [DayState]s. */
    fun lastDays(count: Int): List<Int> {
        val today = Stamp.date(todayStamp) ?: return emptyList()
        return (count - 1 downTo 0).map { day(Stamp.of(today.minus(it, DateTimeUnit.DAY))) }
    }
}

/** A countdown ready to draw. [daysLeft] < 0 = days since; [years] = age/anniversary count, -1 if not yearly. */
data class CountdownCard(val countdown: Countdown, val dateMillis: Long, val daysLeft: Int, val years: Int)

/** One day of the habit week strip: how many habits were due and how many were done. */
data class HabitDay(val stamp: Int, val due: Int, val done: Int)

/** Builds the Habits and Countdown screens from all records in one pass (pure). */
object HabitBoard {
    fun rows(
        habits: List<Habit>, checkins: List<HabitCheckin>, today: LocalDate, zone: TimeZone = TimeZone.currentSystemDefault(),
        /** Habit id → days a streak shield covers. */
        guards: Map<String, Set<Int>> = emptyMap(),
    ): List<HabitRow> {
        val byHabit = checkins.filter { !it.deleted }.groupBy { it.habitId }
        val todayStamp = Stamp.of(today)
        return habits.filter { !it.deleted }
            .sortedWith(compareBy({ it.archivedAt != null }, { it.sortOrder }, { it.name }))
            .map { h ->
                val mine = byHabit[h.id].orEmpty()
                val done = mine.filter { it.status == 2 }.mapTo(HashSet()) { it.stamp }
                // A day can carry two check-ins (ZenTask's and TickTick's): done if either is, the larger amount.
                val values = mine.filter { it.value > 0 }.groupBy { it.stamp }.mapValues { (_, cs) -> cs.maxOf { it.value } }
                val days = done.mapNotNullTo(HashSet()) { Stamp.date(it) }
                val excused = (mine.filter { it.status == HabitCheckin.SKIPPED }.map { it.stamp } + guards[h.id].orEmpty()).toSet() - done
                val excusedDays = excused.mapNotNullTo(HashSet()) { Stamp.date(it) }
                val slips = if (h.isAvoid) HabitKinds.slips(h, mine) else emptySet()
                val stats = if (h.isAvoid) HabitKinds.cleanStats(h, slips, today, zone) else HabitStats.of(h, days, today, zone, excusedDays)
                val first = listOfNotNull(HabitSchedule.startDay(h, zone), days.minOrNull(), slips.minOrNull()).minOrNull() ?: today
                HabitRow(
                    habit = h,
                    stats = stats,
                    schedule = HabitSchedule.describe(h),
                    doneStamps = done,
                    values = values,
                    todayValue = values[todayStamp] ?: 0.0,
                    // A limit's log says how much, not that anything is finished.
                    doneToday = todayStamp in done && h.kind != Habit.KIND_LIMIT,
                    dueToday = HabitSchedule.isScheduled(h, today, zone, done),
                    archived = h.archivedAt != null,
                    level = HabitLevel.of(stats.totalDays),
                    strength = HabitKinds.strength(h, days, slips, excusedDays, today, zone),
                    slipStamps = slips.mapTo(HashSet(), Stamp::of),
                    excusedStamps = excused,
                    used = if (h.kind == Habit.KIND_LIMIT) HabitKinds.used(h, mine, today) else 0.0,
                    due = if (h.kind == Habit.KIND_CHORE) HabitKinds.choreDue(h, days, today, zone) else null,
                    total = when (h.kind) {
                        Habit.KIND_GOAL -> values.values.sum()
                        Habit.KIND_TRACK -> values.maxByOrNull { it.key }?.value ?: 0.0
                        else -> 0.0
                    },
                    missedBefore = todayStamp !in done && HabitCoins.missedBefore(h, today, days, excusedDays, zone),
                    doneAt = mine.filter { it.stamp == todayStamp && it.status == HabitCheckin.DONE }.mapNotNull { it.checkinAt }.maxOrNull(),
                    firstStamp = Stamp.of(first),
                    todayStamp = todayStamp,
                    zone = zone,
                )
            }
    }

    /** Monday to Sunday of [today]'s week, over live (not archived) habits. */
    fun week(habits: List<Habit>, checkins: List<HabitCheckin>, today: LocalDate, zone: TimeZone = TimeZone.currentSystemDefault()): List<HabitDay> {
        val live = habits.filter { !it.deleted && it.archivedAt == null }
        val done = checkins.filter { !it.deleted && it.status == 2 }.groupBy { it.habitId }.mapValues { (_, cs) -> cs.mapTo(HashSet()) { it.stamp } }
        val monday = today.minus(today.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)
        return (0 until 7).map { i ->
            val d = monday.plus(i, DateTimeUnit.DAY)
            val stamp = Stamp.of(d)
            val due = live.filter { HabitSchedule.isScheduled(it, d, zone, done[it.id].orEmpty()) }
            HabitDay(stamp, due.size, due.count { stamp in done[it.id].orEmpty() })
        }
    }

    /** Upcoming soonest first, then past ones most recent first, archived last. */
    fun countdowns(countdowns: List<Countdown>, today: LocalDate, zone: TimeZone): List<CountdownCard> =
        countdowns.filter { !it.deleted }.map { c ->
            val info = CountdownQueries.next(c, today)
            CountdownCard(c, info.date.atStartOfDayIn(zone).toEpochMilliseconds(), info.daysLeft, info.years ?: -1)
        }.sortedWith(
            compareBy<CountdownCard>({ it.countdown.archivedAt != null }, { it.daysLeft < 0 }, { if (it.daysLeft < 0) -it.daysLeft else it.daysLeft }, { it.countdown.name }),
        )
}

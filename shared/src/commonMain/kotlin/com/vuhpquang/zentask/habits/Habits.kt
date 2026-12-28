package com.vuhpquang.zentask.habits

import com.vuhpquang.zentask.model.Countdown
import com.vuhpquang.zentask.model.EntityTypes
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.model.HabitCheckin
import com.vuhpquang.zentask.store.ZenStore
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlin.time.Clock
import kotlin.uuid.Uuid

/** yyyyMMdd ↔ LocalDate (check-in stamps, countdown dates). */
object Stamp {
    fun of(d: LocalDate): Int = d.year * 10_000 + (d.month.ordinal + 1) * 100 + d.day
    fun date(stamp: Int): LocalDate? = runCatching { LocalDate(stamp / 10_000, stamp / 100 % 100, stamp % 100) }.getOrNull()
}

/**
 * When a habit is due, from TickTick's rule format: `FREQ=DAILY;INTERVAL=n`, `FREQ=WEEKLY;BYDAY=MO,WE`,
 * `FREQ=WEEKLY;TT_TIMES=n` (n times a week, any days) or `FREQ=MONTHLY;TT_TIMES=n` (ZenTask's own: n times a
 * month). Anything else counts as daily.
 */
object HabitSchedule {
    private val DAYS = mapOf(
        "MO" to DayOfWeek.MONDAY, "TU" to DayOfWeek.TUESDAY, "WE" to DayOfWeek.WEDNESDAY, "TH" to DayOfWeek.THURSDAY,
        "FR" to DayOfWeek.FRIDAY, "SA" to DayOfWeek.SATURDAY, "SU" to DayOfWeek.SUNDAY,
    )
    private val SHORT = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    private fun parts(h: Habit): Map<String, String> =
        h.repeatRule.orEmpty().removePrefix("RRULE:").split(';').mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].uppercase() to it[1] } }.toMap()

    private fun weekdays(h: Habit): Set<DayOfWeek> =
        parts(h)["BYDAY"]?.split(',')?.mapNotNull { DAYS[it.trim().uppercase()] }?.toSet().orEmpty()

    /** N times a week, or null for other schedules. */
    fun weekTarget(h: Habit): Int? = parts(h).takeIf { it["FREQ"] != "MONTHLY" }?.get("TT_TIMES")?.toIntOrNull()?.takeIf { it > 0 }

    /** N times a month, or null for other schedules. */
    fun monthTarget(h: Habit): Int? = parts(h).takeIf { it["FREQ"] == "MONTHLY" }?.get("TT_TIMES")?.toIntOrNull()?.takeIf { it > 0 }

    /** First day of [date]'s period for a counted habit (Monday, or the 1st), null for day-based ones. */
    fun periodStart(h: Habit, date: LocalDate): LocalDate? = when {
        monthTarget(h) != null -> LocalDate(date.year, date.month, 1)
        weekTarget(h) != null -> date.minus(date.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)
        else -> null
    }

    /**
     * Whether reminders may fire on [date] given [Habit.remindFrom]: counted habits remind from that day of the
     * week / month on (a day past the month's end means its last day). Day-based habits ignore it.
     */
    fun remindsOn(h: Habit, date: LocalDate): Boolean {
        val from = firstDay(h) ?: return true
        return when {
            monthTarget(h) != null -> {
                val first = LocalDate(date.year, date.month, 1)
                if (from > Habit.REMIND_FIRST_WEEKDAY) {
                    val weekday = (from - Habit.REMIND_FIRST_WEEKDAY).coerceIn(1, 7)
                    date.day >= 1 + (weekday - first.dayOfWeek.isoDayNumber).mod(7)
                } else {
                    val last = first.plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY).day
                    date.day >= minOf(from, last)
                }
            }
            weekTarget(h) != null -> from > 7 || date.dayOfWeek.isoDayNumber >= from
            else -> true
        }
    }

    /** Chores counted from the last time they were done: every how many days; null for fixed schedules. */
    fun fromLast(h: Habit): Int? =
        if (h.repeatFrom != "last" || parts(h)["FREQ"].let { it != null && it != "DAILY" }) null
        else parts(h)["INTERVAL"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1

    /** The day of the period (N times a week or month) starting on [start] a counted habit is due by: its first reminding day, else the last one. */
    fun dueDayIn(h: Habit, start: LocalDate): LocalDate {
        val end = (if (monthTarget(h) != null) start.plus(1, DateTimeUnit.MONTH) else start.plus(7, DateTimeUnit.DAY)).minus(1, DateTimeUnit.DAY)
        if (firstDay(h) == null) return end
        var d = start
        while (d < end && !remindsOn(h, d)) d = d.plus(1, DateTimeUnit.DAY)
        return d
    }

    /** [Habit.remindFrom], or for weekly habits the first weekday named in the reminder rule. */
    fun firstDay(h: Habit): Int? =
        h.remindFrom ?: if (weekTarget(h) != null) com.vuhpquang.zentask.notify.ReminderRule.parse(h.remindWhen)?.weekdays()?.minOrNull() else null

    /** Once a week on a fixed weekday. */
    fun isOneWeekday(h: Habit): Boolean = parts(h)["FREQ"] == "WEEKLY" && weekTarget(h) == null && weekdays(h).size == 1

    /** Every-N-days habits count from their start date, or the day they were created ([zone]). */
    fun isDue(h: Habit, date: LocalDate, zone: TimeZone = TimeZone.currentSystemDefault()): Boolean {
        val p = parts(h)
        if (p["FREQ"] == "MONTHLY" && monthTarget(h) != null) return true
        if (p["FREQ"] == "WEEKLY") {
            if (weekTarget(h) != null) return true
            val days = weekdays(h)
            return days.isEmpty() || date.dayOfWeek in days
        }
        val interval = p["INTERVAL"]?.toIntOrNull()?.takeIf { it > 1 } ?: return true
        val start = h.targetStartDate?.let(Stamp::date)
            ?: h.createdAt.takeIf { it > 0 }?.let { Instant.fromEpochMilliseconds(it).toLocalDateTime(zone).date }
            ?: return true
        return start.daysUntil(date).mod(interval) == 0
    }

    /** The habit's first day: its start date, else the day it was created; null when unknown. */
    fun startDay(h: Habit, zone: TimeZone): LocalDate? =
        h.targetStartDate?.let(Stamp::date) ?: h.createdAt.takeIf { it > 0 }?.let { Instant.fromEpochMilliseconds(it).toLocalDateTime(zone).date }

    /**
     * Whether the habit belongs on [date] in week strips and the calendar: not before it existed, and for
     * N-times-a-week habits only on days it was done or while the week's target isn't met yet.
     * [done] = the habit's done days (yyyyMMdd). Quit, limit and goal habits are never scheduled.
     */
    fun isScheduled(h: Habit, date: LocalDate, zone: TimeZone, done: Set<Int>): Boolean {
        if (h.isAvoid || h.kind == Habit.KIND_GOAL) return false
        startDay(h, zone)?.let { if (date < it) return false }
        fromLast(h)?.let { n ->
            if (Stamp.of(date) in done) return true
            val last = done.mapNotNull(Stamp::date).filter { it < date }.maxOrNull() ?: return true
            return last.daysUntil(date) >= n
        }
        val target = weekTarget(h) ?: monthTarget(h) ?: return isDue(h, date, zone)
        if (Stamp.of(date) in done) return true
        val start = periodStart(h, date)!!
        return done.count { s -> Stamp.date(s)?.let { it >= start && it < date } == true } < target
    }

    fun describe(h: Habit): String {
        weekTarget(h)?.let { return if (it == 1) "Once a week" else "$it times a week" }
        monthTarget(h)?.let { return if (it == 1) "Once a month" else "$it times a month" }
        val days = weekdays(h)
        if (parts(h)["FREQ"] == "WEEKLY" && days.isNotEmpty() && days.size < 7) {
            return days.sortedBy { it.isoDayNumber }.joinToString(", ") { SHORT[it.isoDayNumber - 1] }
        }
        val interval = parts(h)["INTERVAL"]?.toIntOrNull() ?: 1
        return when {
            interval <= 1 -> "Every day"
            interval == 7 -> "Every week"
            interval % 7 == 0 -> "Every ${interval / 7} weeks"
            else -> "Every $interval days"
        }
    }
}

/** Streaks and totals; [unit] is "days", "weeks" for N-times-a-week and one-weekday habits or "months" for N-times-a-month ones. */
data class HabitStats(val currentStreak: Int, val longestStreak: Int, val totalDays: Int, val unit: String) {
    companion object {
        /** Days walked back at most (bounds the work for a stray ancient check-in). */
        private const val MAX_DAYS = 3660

        /** [excused] = skipped days and days covered by a streak shield: they neither count nor break a run. */
        fun of(h: Habit, done: Set<LocalDate>, today: LocalDate, zone: TimeZone = TimeZone.currentSystemDefault(), excused: Set<LocalDate> = emptySet()): HabitStats {
            if (HabitSchedule.fromLast(h) != null) return HabitKinds.onTimeStats(h, done, today)
            val target = HabitSchedule.weekTarget(h)
            if (target != null) return periods(target, done.filterTo(HashSet()) { it <= today }, today, "weeks", { it.minus(it.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY) }) { it.plus(7, DateTimeUnit.DAY) }
            HabitSchedule.monthTarget(h)?.let { m ->
                return periods(m, done.filterTo(HashSet()) { it <= today }, today, "months", { LocalDate(it.year, it.month, 1) }) { it.plus(1, DateTimeUnit.MONTH) }
            }
            // Walk back over due days; today not done yet doesn't break the streak.
            var current = 0
            var d = today
            var first = true
            val floor = today.minus(MAX_DAYS, DateTimeUnit.DAY)
            val earliest = maxOf(done.minOrNull() ?: today, floor)
            while (d >= earliest) {
                if (HabitSchedule.isDue(h, d, zone)) {
                    if (d in done) current++ else if (d !in excused && !(first && d == today)) break
                }
                first = false
                d = d.minus(1, DateTimeUnit.DAY)
            }
            var longest = 0
            var run = 0
            d = earliest
            while (d <= today) {
                if (HabitSchedule.isDue(h, d, zone)) {
                    if (d in done) { run++; longest = maxOf(longest, run) } else if (d != today && d !in excused) run = 0
                }
                d = d.plus(1, DateTimeUnit.DAY)
            }
            // Every Thursday: nine in a row are nine weeks.
            val weekly = HabitSchedule.isOneWeekday(h)
            return HabitStats(current, maxOf(longest, current), done.count { it <= today }, if (weekly) "weeks" else "days")
        }

        /** Streaks counted in periods (weeks or months) that met [target]; [start] maps a day to its period. */
        private fun periods(
            target: Int, done: Set<LocalDate>, today: LocalDate, unit: String,
            start: (LocalDate) -> LocalDate, next: (LocalDate) -> LocalDate,
        ): HabitStats {
            val counts = done.groupingBy(start).eachCount()
            val sorted: List<LocalDate> = (counts.keys + start(today)).sorted()
            val now = start(today)
            // Walk every period from the first one to now (gaps count as missed).
            val all = mutableListOf<LocalDate>()
            var x = sorted.first()
            while (x <= now) { all += x; x = next(x) }
            var current = 0
            var i = all.lastIndex
            if ((counts[all[i]] ?: 0) < target) i-- // the current period may still be in progress
            while (i >= 0 && (counts[all[i]] ?: 0) >= target) { current++; i-- }
            var longest = 0
            var run = 0
            for (p in all) {
                if ((counts[p] ?: 0) >= target) { run++; longest = maxOf(longest, run) } else if (p != now) run = 0
            }
            return HabitStats(current, maxOf(longest, current), done.count { it <= today }, unit)
        }
    }
}

/**
 * Habit edits and check-ins. A check-in's id is `chk_<habitId>_<yyyyMMdd>` so two devices checking in
 * on the same day merge; an existing (e.g. imported) check-in for the day is reused.
 */
class HabitActions(
    private val store: ZenStore,
    private val wall: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    fun create(name: String, icon: String?, color: String?, type: String, goal: Double, step: Double, unit: String, repeatRule: String): Habit {
        val last = store.list(EntityTypes.habit).maxOfOrNull { it.sortOrder }
        val h = Habit(
            id = Uuid.random().toString(), createdAt = wall(), name = name.trim(), icon = icon, color = color, type = type,
            goal = goal, step = step, unit = unit, repeatRule = repeatRule, sortOrder = (last ?: 0) + (1L shl 32),
        )
        store.put(EntityTypes.habit, h)
        return h
    }

    /** Saves an edit made from [original] (the copy the editor opened): only the fields changed in the editor are written. */
    fun update(original: Habit, name: String, icon: String?, color: String?, type: String, goal: Double, step: Double, unit: String, repeatRule: String) {
        val edited = original.copy(name = name.trim(), icon = icon, color = color, type = type, goal = goal, step = step, unit = unit, repeatRule = repeatRule,
            // A new emoji or colour picked where the drawn ones aren't known replaces them.
            iconId = if (icon == original.icon) original.iconId else null, tone = if (color == original.color) original.tone else null)
        if (store.get(EntityTypes.habit, original.id)?.deleted == false) store.put(EntityTypes.habit, edited, base = original)
    }

    /** Reminder times ("HH:mm", local), sorted; unreadable ones are dropped. */
    fun setReminders(id: String, times: List<String>) {
        val clean = times.mapNotNull { t ->
            com.vuhpquang.zentask.notify.NotificationPlanner.clockMinutes(t)?.let { m -> "${(m / 60).toString().padStart(2, '0')}:${(m % 60).toString().padStart(2, '0')}" }
        }.distinct().sorted()
        // Plain times set from outside the rule editor replace the rule.
        store.update(EntityTypes.habit, id) { it.copy(reminders = clean, remindWhen = if (clean == it.reminders) it.remindWhen else null) }
    }

    /**
     * The day of the week (1–7) or month (1–31, or 101–107 = the month's first Monday … Sunday) reminders start on
     * for counted habits; null = every day.
     */
    fun setRemindFrom(id: String, day: Int?) {
        store.update(EntityTypes.habit, id) { it.copy(remindFrom = day?.takeIf { d -> d in 1..31 || d in 101..107 }) }
    }

    /** Location reminder: remind on arriving at / leaving [placeId] while the habit is due and not done; null clears. */
    fun setPlace(id: String, placeId: String?, trigger: String?, mode: String? = null, from: String? = null, to: String? = null) {
        val t = if (placeId == null) null else if (trigger == com.vuhpquang.zentask.model.Place.LEAVE) trigger else com.vuhpquang.zentask.model.Place.ARRIVE
        val w = com.vuhpquang.zentask.tasks.PlaceWindow.clean(mode, from, to)
        store.update(EntityTypes.habit, id) { h ->
            val same = h.placeId == placeId && h.placeTrigger == t && h.placeMode == w.mode && h.placeFrom == w.from && h.placeTo == w.to
            val it = if (same) h else h.copy(remindWhen = null)
            if (placeId != null) it.copy(placeId = placeId, placeTrigger = t, placeMode = w.mode, placeFrom = w.from, placeTo = w.to)
            else it.copy(placeId = null, placeTrigger = null, placeMode = null, placeFrom = null, placeTo = null, placeRemindedOn = null)
        }
    }

    fun archive(id: String) {
        val now = wall()
        store.update(EntityTypes.habit, id) { it.copy(archivedAt = now) }
    }

    fun unarchive(id: String) {
        store.update(EntityTypes.habit, id) { it.copy(archivedAt = null) }
    }

    /** Permanent: the habit and its check-ins. */
    fun delete(id: String) {
        store.inTransaction {
            store.idsWhere(EntityTypes.habitCheckin, "habitId", id).forEach { store.delete(EntityTypes.habitCheckin, it) }
            store.delete(EntityTypes.habit, id)
        }
    }

    /** Every live check-in for the day (normally one; a ZenTask one and an imported TickTick one can coexist). */
    fun checkins(habitId: String, date: LocalDate): List<HabitCheckin> {
        val stamp = Stamp.of(date)
        return store.idsWhere(EntityTypes.habitCheckin, "habitId", habitId).mapNotNull { store.get(EntityTypes.habitCheckin, it) }
            .filter { it.stamp == stamp && !it.deleted }
            .sortedWith(compareBy({ it.ticktickId == null }, { it.id }))
    }

    /** The day's canonical check-in: the imported one when there is one, so TickTick and ZenTask agree. */
    fun checkin(habitId: String, date: LocalDate): HabitCheckin? = checkins(habitId, date).firstOrNull()

    fun doneDays(habitId: String): Set<LocalDate> =
        store.idsWhere(EntityTypes.habitCheckin, "habitId", habitId).mapNotNull { store.get(EntityTypes.habitCheckin, it) }
            .filter { it.status == 2 && !it.deleted }.mapNotNullTo(HashSet()) { Stamp.date(it.stamp) }

    /**
     * Yes/no habit: toggles done (any check-in of the day counts; undoing clears them all). Number habit:
     * adds [amount] (default the habit's step) to the day's total; done once the goal is reached.
     * Value, status and time are always written together ([CHECKIN_FIELDS]) so a merge keeps them paired.
     */
    fun checkIn(habitId: String, date: LocalDate, amount: Double?) {
        store.inTransaction {
            val h = store.get(EntityTypes.habit, habitId)?.takeIf { !it.deleted } ?: return@inTransaction
            val now = wall()
            val all = checkins(habitId, date)
            if (h.type == Habit.TYPE_REAL) {
                val total = if (h.kind == Habit.KIND_TRACK) amount ?: 0.0 else (all.maxOfOrNull { it.value } ?: 0.0) + (amount ?: h.step)
                val status = when (h.kind) {
                    Habit.KIND_LIMIT -> if (h.limitPeriod != HabitKinds.WEEK && total > h.goal) HabitCheckin.SLIPPED else HabitCheckin.DONE
                    // Any amount is a good day: it adds up to the total, or is simply recorded.
                    Habit.KIND_GOAL, Habit.KIND_TRACK -> if (total > 0) HabitCheckin.DONE else HabitCheckin.NONE
                    else -> if (total >= h.goal) 2 else if (total > 0) 1 else 0
                }
                write(habitId, date, all.firstOrNull(), now) { it.copy(value = maxOf(0.0, total), goal = h.goal, status = status, checkinAt = now, tiny = false) }
                all.drop(1).forEach { reset(it) }
            } else if (all.any { it.status == 2 }) {
                all.forEach { reset(it) }
            } else {
                write(habitId, date, all.firstOrNull(), now) { it.copy(value = 1.0, goal = h.goal, status = 2, checkinAt = now, tiny = false) }
            }
        }
    }

    /** A quit habit's bad day; again = one more time that day. */
    fun slip(habitId: String, date: LocalDate) = mark(habitId, date) { it.copy(value = if (it.status == HabitCheckin.SLIPPED) it.value + 1 else 1.0, status = HabitCheckin.SLIPPED) }

    /** Leaves the day out on purpose; again = takes that back. A done day stays done. */
    fun skip(habitId: String, date: LocalDate) {
        when (checkins(habitId, date).maxOfOrNull { it.status }) {
            HabitCheckin.SKIPPED -> clear(habitId, date)
            HabitCheckin.DONE -> Unit
            else -> mark(habitId, date) { it.copy(value = 0.0, status = HabitCheckin.SKIPPED) }
        }
    }

    /** Done in the tiny version: keeps the streak, for half the coins. */
    fun checkInTiny(habitId: String, date: LocalDate) = mark(habitId, date) { it.copy(value = maxOf(it.value, 1.0), status = HabitCheckin.DONE, tiny = true) }

    private fun mark(habitId: String, date: LocalDate, change: (HabitCheckin) -> HabitCheckin) {
        store.inTransaction {
            val h = store.get(EntityTypes.habit, habitId)?.takeIf { !it.deleted } ?: return@inTransaction
            val now = wall()
            val all = checkins(habitId, date)
            write(habitId, date, all.firstOrNull(), now) { change(it.copy(tiny = false)).copy(goal = h.goal, checkinAt = now) }
            all.drop(1).forEach { reset(it) }
        }
    }

    /** Saves the new parts of a habit (kind, icon, stack, tiny version, reminder rule, script…) from an edited copy. */
    fun edit(original: Habit, edited: Habit) {
        if (store.get(EntityTypes.habit, original.id)?.deleted == false) store.put(EntityTypes.habit, edited, base = original)
    }

    fun clear(habitId: String, date: LocalDate) {
        store.inTransaction { checkins(habitId, date).forEach { reset(it) } }
    }

    private fun write(habitId: String, date: LocalDate, existing: HabitCheckin?, now: Long, change: (HabitCheckin) -> HabitCheckin) {
        if (existing != null) {
            store.update(EntityTypes.habitCheckin, existing.id, CHECKIN_FIELDS, change)
        } else {
            store.put(EntityTypes.habitCheckin, change(HabitCheckin(id = "chk_${habitId}_${Stamp.of(date)}", createdAt = now, habitId = habitId, stamp = Stamp.of(date))))
        }
    }

    private fun reset(c: HabitCheckin) {
        if (c.value != 0.0 || c.status != 0) store.update(EntityTypes.habitCheckin, c.id, CHECKIN_FIELDS) { it.copy(value = 0.0, status = 0, tiny = false) }
    }

    private companion object {
        val CHECKIN_FIELDS = setOf("value", "status", "checkinAt", "tiny")
    }
}

/** The next (or last) occurrence of a countdown. [daysLeft] < 0 means "days since". */
data class CountdownInfo(val date: LocalDate, val daysLeft: Int, val years: Int?)

object CountdownQueries {
    fun next(c: Countdown, today: LocalDate): CountdownInfo {
        val original = Stamp.date(c.date) ?: return CountdownInfo(today, 0, null)
        if (c.repeat != "yearly") return CountdownInfo(original, today.daysUntil(original), null)
        if (original >= today) return CountdownInfo(original, today.daysUntil(original), 0) // the first one is still ahead
        var year = today.year
        var occurrence = onYear(original, year)
        if (occurrence < today) { year++; occurrence = onYear(original, year) }
        return CountdownInfo(occurrence, today.daysUntil(occurrence), year - original.year)
    }

    /** The original's month/day in [year]; 29 February becomes the 28th in common years. */
    fun onYear(original: LocalDate, year: Int): LocalDate {
        val month = original.month.ordinal + 1
        return runCatching { LocalDate(year, month, original.day) }.getOrElse { LocalDate(year, month, 28) }
    }
}

class CountdownActions(
    private val store: ZenStore,
    private val wall: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    fun create(name: String, date: Int, type: String, repeat: String, color: String?, icon: String?, note: String, showInCalendar: Boolean): Countdown {
        val last = store.list(EntityTypes.countdown).maxOfOrNull { it.sortOrder }
        val c = Countdown(
            id = Uuid.random().toString(), createdAt = wall(), name = name.trim(), date = date, type = type, repeat = repeat,
            color = color, icon = icon, note = note, showInCalendar = showInCalendar, sortOrder = (last ?: 0) + (1L shl 32),
        )
        store.put(EntityTypes.countdown, c)
        return c
    }

    /** Saves an edit made from [original]: only the fields changed in the editor are written. */
    fun update(original: Countdown, name: String, date: Int, type: String, repeat: String, color: String?, icon: String?, note: String, showInCalendar: Boolean) {
        val edited = original.copy(name = name.trim(), date = date, type = type, repeat = repeat, color = color, icon = icon, note = note, showInCalendar = showInCalendar)
        if (store.get(EntityTypes.countdown, original.id)?.deleted == false) store.put(EntityTypes.countdown, edited, base = original)
    }

    /** Own reminders ("<days>@HH:mm"), cleaned and sorted furthest first; null = back to the defaults. */
    fun setReminders(id: String, reminders: List<String>?) {
        val clean = reminders?.mapNotNull { r ->
            com.vuhpquang.zentask.notify.NotificationPlanner.parseCountdownReminder(r)
        }?.distinct()?.sortedWith(compareByDescending<Pair<Int, Int>> { it.first }.thenBy { it.second })
            ?.map { (d, m) -> com.vuhpquang.zentask.notify.NotificationPlanner.countdownReminder(d, m) }
        store.update(EntityTypes.countdown, id) { it.copy(reminders = clean) }
    }

    fun archive(id: String) {
        val now = wall()
        store.update(EntityTypes.countdown, id) { it.copy(archivedAt = now) }
    }

    fun unarchive(id: String) {
        store.update(EntityTypes.countdown, id) { it.copy(archivedAt = null) }
    }

    fun delete(id: String) = store.delete(EntityTypes.countdown, id)
}

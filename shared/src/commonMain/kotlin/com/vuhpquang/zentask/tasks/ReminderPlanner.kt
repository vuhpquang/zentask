package com.vuhpquang.zentask.tasks

import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.model.Task
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/**
 * A local notification to schedule. [id] is stable for the same item + trigger, so rescheduling replaces it
 * (every planned id starts with `zt.`). [kind] is [KIND_TASK], [KIND_HABIT], [KIND_COUNTDOWN], [KIND_SUMMARY] or one of the
 * three of subscriptions; [taskId] is the task (task kind), [habitId] + [stamp] the habit and its day (habit kind),
 * [countdownId] the countdown, [subId] + [stamp] the subscription and the date it is about.
 */
data class PlannedReminder(
    val id: String,
    val taskId: String,
    val title: String,
    val fireAt: Long,
    val kind: String = KIND_TASK,
    val body: String = "",
    val habitId: String = "",
    val stamp: Int = 0,
    val countdownId: String = "",
    /** [KIND_PLACE_WINDOW]: the place whose AND window opens (remind only if already there). */
    val placeId: String = "",
    /** Sound it even in Focus where the platform can ([com.vuhpquang.zentask.notify.ReminderRule.LOUD]). */
    val loud: Boolean = false,
    /** The habit's script mode ([com.vuhpquang.zentask.habits.HabitScript]); empty = no script. */
    val script: String = "",
    /** The subscription; empty when it is about several, a card or the month: a press then opens the page. */
    val subId: String = "",
    /** Subscriptions: which buttons it has, [com.vuhpquang.zentask.subs.SubReminders.PAID] and the others there. */
    val buttons: List<String> = emptyList(),
) {
    companion object {
        const val KIND_TASK = "task"
        const val KIND_HABIT = "habit"
        const val KIND_COUNTDOWN = "countdown"
        const val KIND_SUMMARY = "summary"
        /** Quit and limit habits: how did the day ([stamp]) go? */
        const val KIND_ASK = "ask"
        /** A subscription renews, is due or late, or a card expires. */
        const val KIND_SUB = "sub"
        /** A trial ends, or "Still using it?". */
        const val KIND_SUB_ASK = "subAsk"
        /** What the month brings; [body] has one line for each thing. */
        const val KIND_SUB_SUMMARY = "subSummary"
        /** Android only: an AND + arrive window opens; not a notification by itself. */
        const val KIND_PLACE_WINDOW = "placeWindow"
    }
}

/**
 * Which reminders fire in the next [days] days (spec §11). A trigger is an offset from the task's date
 * (start, else due): `TRIGGER:-PT15M` = 15 minutes before. All-day tasks are anchored at their local
 * midnight; there, "on time" (`PT0S`) and 09:00 triggers mean [allDayMinutes] after midnight (09:00 by default). Open, live tasks only, soonest first, at most [limit]
 * (macOS keeps 64 pending notifications per app).
 */
object ReminderPlanner {
    private const val HOUR = 3_600_000L
    private val DURATION = Regex("""^(-)?P(?:(\d+)W)?(?:(\d+)D)?(?:T(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?)?$""")

    fun upcoming(tasks: List<Task>, now: Instant, zone: TimeZone, days: Int = 14, limit: Int = 60, allDayMinutes: Int = 9 * 60): List<PlannedReminder> {
        val from = now.toEpochMilliseconds()
        val until = from + days * 24 * HOUR
        val out = mutableListOf<PlannedReminder>()
        for (t in tasks) {
            com.vuhpquang.zentask.notify.ReminderRule.parse(t.remindWhen)?.let { rule ->
                com.vuhpquang.zentask.notify.RulePlanner.taskFires(t, rule, zone, from + 1, until).forEach { (id, fire) ->
                    out += PlannedReminder(id, t.id, t.title, fire, loud = rule.loud)
                }
                return@let true
            }?.let { continue }
            for ((id, fire) in fireTimes(t, zone, allDayMinutes, from + 1, until)) {
                if (mutedByPlace(t, Stamp.of(Instant.fromEpochMilliseconds(fire).toLocalDateTime(zone).date))) continue
                out += PlannedReminder(id, t.id, t.title, fire)
            }
        }
        return out.sortedBy { it.fireAt }.take(limit)
    }

    /**
     * Whether the place condition silences [t]'s time reminders on day [stamp] (yyyyMMdd): at the place inside a window
     * (the window replaces them), or time or place once the place already reminded that day. Also checked when an armed
     * alarm fires, in case the marker arrived after it was planned.
     */
    fun mutedByPlace(t: Task, stamp: Int): Boolean =
        t.isAndPlace() || (t.placeId != null && t.placeRemindedOn == stamp)

    /**
     * Every time reminder of an open, live task firing in [from]..[until] (inclusive), as (id, fire millis): its
     * triggers, plus for a weekly / monthly task with [Task.remindFrom] one a day from [startDay] on, while it stays
     * open (`zt.<id>.from<yyyyMMdd>`), at the time of day of its earliest trigger on its day. Ignores place conditions.
     */
    fun fireTimes(t: Task, zone: TimeZone, allDayMinutes: Int, from: Long, until: Long): List<Pair<String, Long>> {
        if (t.deleted || t.trashedAt != null || !t.isOpen || t.reminders.isEmpty()) return emptyList()
        val anchor = t.startDate ?: t.dueDate ?: return emptyList()
        val regular = t.reminders.distinct().mapNotNull { trigger ->
            val offset = offsetMillis(trigger) ?: return@mapNotNull null
            "zt.${t.id}.${trigger.removePrefix("TRIGGER:")}" to anchor + if (t.isAllDay) allDayOffset(offset, allDayMinutes) else offset
        }
        val out = regular.filter { it.second in from..until }.toMutableList()
        fun day(ms: Long) = Instant.fromEpochMilliseconds(ms).toLocalDateTime(zone).date
        val anchorDay = day(anchor)
        val start = startDay(t.remindFrom, t.repeatRule, anchorDay) ?: return out
        if (regular.isEmpty() || from > until) return out
        val onDay = regular.map { it.second }.filter { day(it) == anchorDay }
        val ref = Instant.fromEpochMilliseconds(onDay.minOrNull() ?: regular.minOf { it.second }).toLocalDateTime(zone)
        val minute = ref.hour * 60 + ref.minute
        var d = maxOf(start, day(from))
        val last = day(until)
        while (d <= last) {
            if (d != anchorDay || onDay.isEmpty()) {
                val fire = d.atStartOfDayIn(zone).toEpochMilliseconds() + minute * 60_000L
                if (fire in from..until) out += "zt.${t.id}.from${Stamp.of(d)}" to fire
            }
            d = d.plus(1, DateTimeUnit.DAY)
        }
        return out
    }

    /**
     * First day of a weekly / monthly task's "start reminding" ([Task.remindFrom], habit encoding): the latest day on
     * or before [due] that matches it, at most one cycle back. Null for other rules or values that don't fit the rule.
     */
    fun startDay(remindFrom: Int?, repeatRule: String?, due: LocalDate): LocalDate? {
        val from = remindFrom ?: return null
        val freq = repeatRule?.removePrefix("RRULE:")?.split(';')
            ?.firstNotNullOfOrNull { part -> part.split('=').takeIf { it.size == 2 && it[0] == "FREQ" }?.get(1) }
        fun clamp(year: Int, month: Int, day: Int): LocalDate {
            val first = LocalDate(year, month, 1)
            val last = first.plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY).day
            return LocalDate(year, month, minOf(day, last))
        }
        fun inMonthOrBefore(pick: (LocalDate) -> LocalDate): LocalDate {
            val here = pick(LocalDate(due.year, due.month, 1))
            return if (here <= due) here else pick(LocalDate(due.year, due.month, 1).minus(1, DateTimeUnit.MONTH))
        }
        return when (freq) {
            "WEEKLY" -> if (from in 1..7) due.minus((due.dayOfWeek.isoDayNumber - from + 7) % 7, DateTimeUnit.DAY) else null
            "MONTHLY" -> when (from) {
                in 1..31 -> inMonthOrBefore { first -> clamp(first.year, first.month.ordinal + 1, from) }
                in 101..107 -> inMonthOrBefore { first -> first.plus((from - 100 - first.dayOfWeek.isoDayNumber + 7) % 7, DateTimeUnit.DAY) }
                else -> null
            }
            else -> null
        }
    }

    /** The day [t], due on [due], starts to remind: its "start reminding" day if it has one, else its own. */
    fun firstDay(t: Task, due: LocalDate): LocalDate = startDay(t.remindFrom, t.repeatRule, due) ?: due

    /**
     * All-day reminders at 09:00 (TickTick's default and every preset) or "on time" fire at [allDayMinutes]
     * (Settings → Notifications) on the same day; other explicit times (17:50) stay as set.
     */
    private fun allDayOffset(offset: Long, allDayMinutes: Int): Long {
        val day = 24 * HOUR
        val timeOfDay = ((offset % day) + day) % day
        return if (offset == 0L || timeOfDay == 9 * HOUR) offset - timeOfDay + allDayMinutes * 60_000L else offset
    }

    /** ISO 8601 duration (`-PT15M`, `P0DT9H0M0S`, `-P1W`) with or without `TRIGGER:` → millis; null if unreadable. */
    fun offsetMillis(trigger: String): Long? {
        val m = DURATION.matchEntire(trigger.trim().removePrefix("TRIGGER:")) ?: return null
        val (sign, w, d, h, min, s) = m.destructured
        val ms = (w.toLongOrNull() ?: 0) * 7 * 24 * HOUR + (d.toLongOrNull() ?: 0) * 24 * HOUR + (h.toLongOrNull() ?: 0) * HOUR +
            (min.toLongOrNull() ?: 0) * 60_000L + (s.toLongOrNull() ?: 0) * 1000L
        return if (sign == "-") -ms else ms
    }
}

package com.vuhpquang.zentask.subs

import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.model.SubTerm
import com.vuhpquang.zentask.notify.NotificationPlanner
import kotlinx.datetime.LocalDate

/** The words both apps and MCP use, so they say the same. */
object SubText {
    private val DAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    private const val FAR = 300

    /** "monthly", "every 4 weeks". */
    fun period(every: Int, unit: String): String = when {
        every <= 1 -> when (unit) {
            SubTerm.DAY -> "daily"
            SubTerm.WEEK -> "weekly"
            SubTerm.MONTH -> "monthly"
            SubTerm.YEAR -> "yearly"
            else -> "paused"
        }
        unit in UNITS -> "every $every ${unit}s"
        else -> "paused"
    }

    /** "Every month", "Every 4 weeks". */
    fun every(every: Int, unit: String): String = when {
        unit !in UNITS -> "Paused"
        every <= 1 -> "Every $unit"
        else -> "Every $every ${unit}s"
    }

    /** "1 day before", "On the day". */
    fun lead(days: Int): String = when {
        days <= 0 -> "On the day"
        days == 1 -> "1 day before"
        else -> "$days days before"
    }

    /** "9:00" for minutes after midnight. */
    fun clock(minutes: Int): String = "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')}"

    /** "1 day before, 9:00" for a trial's "<days>@HH:mm". */
    fun reminder(text: String): String = NotificationPlanner.parseCountdownReminder(text)?.let { (days, minutes) -> "${lead(days)}, ${clock(minutes)}" } ?: text

    /** "today", "tomorrow", "in 31 days"; "3 days ago". */
    fun away(days: Int): String = when {
        days == 0 -> "today"
        days == 1 -> "tomorrow"
        days > 1 -> "in $days days"
        days == -1 -> "yesterday"
        else -> "${-days} days ago"
    }

    /** "Every 3 months", "Never": how often "Still using it?" comes. */
    fun asked(months: Int): String = if (months <= 0) "Never" else every(months, SubTerm.MONTH)

    /** "260,000 ₫ · monthly", without an amount "monthly". */
    fun plan(p: SubPlan, currency: String): String =
        listOfNotNull(p.amount?.let { AmountText.show(it, currency) }, period(p.every, p.unit)).joinToString(" · ")

    /** "14 Jan"; with its year when that is ten months away or more. */
    fun day(stamp: Int, today: LocalDate): String = Stamp.date(stamp)?.let { "${it.day} ${MONTHS[it.month.ordinal]}${year(it, today)}" }.orEmpty()

    /** "Thu 14 Jan". */
    fun weekday(stamp: Int, today: LocalDate): String = Stamp.date(stamp)?.let { "${DAYS[it.dayOfWeek.ordinal]} ${day(stamp, today)}" }.orEmpty()

    /** "Today", "Tomorrow", else [weekday]. */
    fun near(stamp: Int, today: LocalDate): String = when (daysTo(stamp, today)) {
        0 -> "Today"
        1 -> "Tomorrow"
        else -> weekday(stamp, today)
    }

    /** "January" for a month (yyyyMM). */
    internal fun monthName(month: Int): String = LocalDate(month / 100, month % 100, 1).month.name.lowercase().replaceFirstChar { it.uppercase() }

    /** "since Dec", with the year when that is ten months ago or more. */
    internal fun since(stamp: Int, today: LocalDate): String = Stamp.date(stamp)?.let { "${MONTHS[it.month.ordinal]}${year(it, today)}" }.orEmpty()

    /** "Mon" within a week, else "22 Jan": the short form for a widget. */
    internal fun short(stamp: Int, today: LocalDate): String = when (val days = daysTo(stamp, today) ?: return "") {
        0 -> "Today"
        1 -> "Tomorrow"
        in 2..6 -> Stamp.date(stamp)?.let { DAYS[it.dayOfWeek.ordinal] }.orEmpty()
        else -> if (days < 0) late(-days) else day(stamp, today)
    }

    /** "Jan 2027" for a day or a month (yyyyMM). */
    fun month(stamp: Int): String = (if (stamp > 999_999) stamp / 100 else stamp).let { m -> "${MONTHS.getOrElse(m % 100 - 1) { "?" }} ${m / 100}" }

    fun daysTo(stamp: Int, today: LocalDate): Int? = Stamp.date(stamp)?.let { (it.toEpochDays() - today.toEpochDays()).toInt() }

    internal fun late(days: Int): String = if (days == 1) "1 day late" else "$days days late"

    private fun year(d: LocalDate, today: LocalDate): String {
        val away = d.toEpochDays() - today.toEpochDays()
        return if (away >= FAR || away <= -FAR) " ${d.year}" else ""
    }
}

package com.vuhpquang.zentask.subs

import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.model.SubTerm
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

    /** "Jan 2027" for a day or a month (yyyyMM). */
    fun month(stamp: Int): String = (if (stamp > 999_999) stamp / 100 else stamp).let { m -> "${MONTHS.getOrElse(m % 100 - 1) { "?" }} ${m / 100}" }

    fun daysTo(stamp: Int, today: LocalDate): Int? = Stamp.date(stamp)?.let { (it.toEpochDays() - today.toEpochDays()).toInt() }

    internal fun late(days: Int): String = if (days == 1) "1 day late" else "$days days late"

    private fun year(d: LocalDate, today: LocalDate): String {
        val away = d.toEpochDays() - today.toEpochDays()
        return if (away >= FAR || away <= -FAR) " ${d.year}" else ""
    }
}

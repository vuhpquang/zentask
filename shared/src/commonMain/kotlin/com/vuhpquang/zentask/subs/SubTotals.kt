package com.vuhpquang.zentask.subs

import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.model.PayCard
import com.vuhpquang.zentask.model.Sub
import com.vuhpquang.zentask.model.SubPayment
import com.vuhpquang.zentask.model.SubPerson
import com.vuhpquang.zentask.model.SubTerm
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus

/** Everything the page is made of, as it is in the store. */
class SubData(
    /** The one all amounts are in; null = not picked yet. */
    val currency: String?,
    val subs: List<Sub>,
    terms: List<SubTerm>,
    payments: List<SubPayment> = emptyList(),
    people: List<SubPerson> = emptyList(),
    val cards: List<PayCard> = emptyList(),
) {
    private val terms = terms.groupBy { it.subId }
    private val payments = payments.groupBy { it.subId }
    private val people = people.filter { !it.deleted }.groupBy { it.subId }

    fun schedule(sub: Sub, today: LocalDate): SubSchedule = SubSchedule(sub, terms[sub.id].orEmpty(), payments[sub.id].orEmpty(), today)
    fun people(sub: Sub): List<SubPerson> = people[sub.id].orEmpty()
}

/** The owner's part of everything that has an amount, in thousandths, rounded to what the currency can show. */
class SubTotals internal constructor(private val data: SubData, private val currency: String, private val today: LocalDate) {
    internal val live = data.subs.filter { !it.deleted }.map { it to data.schedule(it, today) }
    private val running = live.filter { (sub, _) -> sub.cancelledOn == null }
    private val yearly = running.sumOf { (sub, s) -> yearOf(sub, s) ?: 0 }

    /** Spread over the year, trials and cancelled ones 0. */
    val year: Long = AmountText.round(yearly, currency)
    val month: Long = AmountText.round(div(yearly, 12), currency)

    /** Still to pay until the month ends: real dates and amounts, late and failed ones too. */
    val left: Long = running.filter { !it.second.trial }.sumOf { (sub, s) ->
        (s.open() + s.dates(today, monthEnd(today)).filter { it.state == DueState.COMING || it.state == DueState.DUE }).distinctBy { it.due }.sumOf { own(sub, it) ?: 0 }
    }.let { AmountText.round(it, currency) }

    /** How many running ones have no amount and are left out. */
    val withoutAmount: Int = running.count { (_, s) -> s.plan?.amount == null }

    /** "2.6M ₫ a month · 31.4M ₫ a year", the small line at the foot of the page; null while it would say nothing. */
    val line: String? = if (year == 0L) null else "${short(month)} a month · ${short(year)} a year"

    internal fun short(amount: Long): String = AmountText.short(amount, currency)

    internal fun show(amount: Long): String = AmountText.show(amount, currency)

    /** What one costs the owner in a month, spread; null without an amount and while it costs nothing. */
    internal fun monthOf(sub: Sub, s: SubSchedule): Long? = yearOf(sub, s)?.let { AmountText.round(div(it, 12), currency) }

    private fun yearOf(sub: Sub, s: SubSchedule): Long? {
        val plan = s.plan?.takeIf { !s.trial && sub.cancelledOn == null } ?: return null
        val own = SubShare.of(plan.amount, data.people(sub), currency).own ?: return null
        val every = plan.every.coerceIn(1, 9999).toLong()
        // Dates in a year as an exact fraction; a year is 1461/4 days. The largest amount times 1461 is far inside a Long.
        return when (plan.unit) {
            SubTerm.DAY -> div(own * 1461, 4 * every)
            SubTerm.WEEK -> div(own * 1461, 28 * every)
            SubTerm.MONTH -> div(own * 12, every)
            else -> div(own, every)
        }
    }

    /** The owner's part of one date; null without an amount. */
    internal fun own(sub: Sub, d: SubDue): Long? = SubShare.of(d.amount, data.people(sub), currency).own

    /** What was paid in [month] (yyyyMM). */
    internal fun paidIn(month: Int): Long {
        val (from, to) = days(month)
        return AmountText.round(live.sumOf { (sub, s) -> s.paidBetween(from, to).sumOf { own(sub, it) ?: 0 } }, currency)
    }

    /** Dates still ahead this month. A trial has none until it ends. */
    internal fun ahead(): List<Pair<Sub, SubDue>> = running.filter { !it.second.trial }.flatMap { (sub, s) ->
        s.dates(today, monthEnd(today)).filter { it.state == DueState.COMING || it.state == DueState.DUE }.map { sub to it }
    }.sortedWith(compareBy({ it.second.due }, { it.first.name.lowercase() }))

    /** Prices that went up in [month] (yyyyMM), for the same period. */
    internal fun rises(month: Int): List<SubRise> = running.mapNotNull { (sub, s) ->
        val priced = s.terms.filter { it.priced && it.amount != null }
        val after = priced.lastOrNull { it.from / 100 == month } ?: return@mapNotNull null
        val before = priced.lastOrNull { it.from / 100 < month } ?: return@mapNotNull null
        if (after.amount!! <= before.amount!! || after.unit != before.unit || after.every != before.every) return@mapNotNull null
        SubRise(sub, if (currency in CurrencyNames.BEFORE) "${show(before.amount)} → ${show(after.amount)}" else "${AmountText.number(before.amount, currency)} → ${show(after.amount)}")
    }.sortedBy { it.sub.name.lowercase() }

    private companion object {
        /** Half up; nothing here is negative. */
        fun div(a: Long, b: Long): Long = (a + b / 2) / b

        fun monthEnd(d: LocalDate): LocalDate = LocalDate(d.year, d.month, Steps.monthLength(d.year, d.month.ordinal + 1))
        fun days(month: Int): Pair<LocalDate, LocalDate> = LocalDate(month / 100, month % 100, 1).let { it to monthEnd(it) }

        /** Paid between two days, whenever it was due. */
        fun SubSchedule.paidBetween(from: LocalDate, to: LocalDate): List<SubDue> {
            val days = Stamp.of(from)..Stamp.of(to)
            return (dates(from, to) + recordedPaid().filter { it.due !in days }).filter { it.state == DueState.PAID && it.paidOn in days }
        }
    }
}

/** A price that went up. */
data class SubRise(val sub: Sub, /** "220,000 → 260,000 ₫". */ val text: String)

/** A date still ahead. */
data class SubAhead(val sub: Sub, /** yyyyMMdd. */ val due: Int, /** "Tue 2 Feb". */ val day: String, /** The whole charge; null = no amount. */ val amountText: String?)

/** One of those that need the owner, in the month summary. */
data class SubNeedLine(val name: String, /** "13 days late", "Expired, 5 to move". */ val line: String, /** Late, failed or expired: in the overdue colour. */ val late: Boolean)

/**
 * The month summary, for its notification and for MCP: what renews and what needs an answer, and after that the money. What
 * it says on [LocalDate] `today` can be asked ahead of time, as far as it is known.
 */
class SubSummary private constructor(
    /** Until the month ends, soonest first. */
    val renews: List<SubAhead>,
    /** As on the page, the cards too. */
    val needs: List<SubNeedLine>,
    /** Last month's. */
    val rises: List<SubRise>,
    /** "12 renew in February". */
    val title: String,
    /** "2 need you: Mobile plan, Visa gold", "Netflix went up", [money]; what there is nothing of is left out. */
    val lines: List<String>,
    /** "January 2.4M ₫ · December 2.1M ₫": what was paid in the last two months, and nothing about what is left. */
    val money: String?,
) {
    /** The next few, for the long form of the notification. */
    val first: List<SubAhead> get() = renews.take(NAMES)

    companion object {
        private const val NAMES = 3

        /** Null until a currency is picked, and when there is nothing to say. */
        fun of(data: SubData, prefs: SubPrefs, today: LocalDate, zone: TimeZone): SubSummary? {
            val board = SubBoard.build(data, prefs, today, zone)
            val totals = board.totals ?: return null
            val ahead = totals.ahead()
            val last = LocalDate(today.year, today.month, 1).minus(1, DateTimeUnit.MONTH)
            val before = last.minus(1, DateTimeUnit.MONTH)
            val paid = listOf(last, before).map { d -> (Stamp.of(d) / 100).let { it to totals.paidIn(it) } }
            val rises = totals.rises(paid.first().first)
            val needs = board.needs.map { SubNeedLine(it.sub.name, it.line, it.need == SubNeed.LATE || it.need == SubNeed.FAILED) } +
                board.cards.map { SubNeedLine(it.card.name, "${if (it.expired) "Expired" else it.line}, ${it.toMove.size} to move", it.expired) }
            if (needs.isEmpty() && ahead.isEmpty() && paid.all { it.second == 0L }) return null
            val renews = ahead.map { (sub, d) -> SubAhead(sub, d.due, SubText.weekday(d.due, today), d.amount?.let(totals::show)) }
            val money = paid.filter { it.second > 0 }.joinToString(" · ") { (month, sum) -> "${SubText.monthName(month)} ${totals.short(sum)}" }.ifEmpty { null }
            return SubSummary(
                renews = renews, needs = needs, rises = rises,
                title = when (renews.size) { 0 -> "Nothing renews"; 1 -> "1 renews"; else -> "${renews.size} renew" } + " in ${SubText.monthName(Stamp.of(today) / 100)}",
                lines = listOfNotNull(
                    names(needs.map { it.name })?.let { if (needs.size == 1) "1 needs you: $it" else "${needs.size} need you: $it" },
                    names(rises.map { it.sub.name })?.let { "$it went up" },
                    money,
                ),
                money = money,
            )
        }

        /** "Netflix, Figma and 3 more". */
        internal fun names(all: List<String>): String? = when {
            all.isEmpty() -> null
            all.size <= NAMES + 1 -> all.joinToString(", ")
            else -> all.take(NAMES).joinToString(", ") + " and ${all.size - NAMES} more"
        }
    }
}

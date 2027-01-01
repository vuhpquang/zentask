package com.vuhpquang.zentask.subs

import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.model.ExchangeRate
import com.vuhpquang.zentask.model.PayCard
import com.vuhpquang.zentask.model.Sub
import com.vuhpquang.zentask.model.SubPayment
import com.vuhpquang.zentask.model.SubPerson
import com.vuhpquang.zentask.model.SubTerm
import kotlinx.datetime.LocalDate

/** Everything the page is made of, as it is in the store. */
class SubData(
    val subs: List<Sub>,
    terms: List<SubTerm>,
    payments: List<SubPayment>,
    people: List<SubPerson>,
    val cards: List<PayCard>,
    val rates: List<ExchangeRate>,
) {
    private val terms = terms.groupBy { it.subId }
    private val payments = payments.groupBy { it.subId }
    private val people = people.filter { !it.deleted }.groupBy { it.subId }

    fun schedule(sub: Sub, today: LocalDate): SubSchedule = SubSchedule(sub, terms[sub.id].orEmpty(), payments[sub.id].orEmpty(), today)
    fun people(sub: Sub): List<SubPerson> = people[sub.id].orEmpty()

    /** Currencies other than VND in use: when empty, no rate shows anywhere. */
    val currencies: List<String> by lazy { SubRates.needed(subs, this.terms.values.flatten(), this.payments.values.flatten()).sorted() }
}

/** A sum in đồng, and next to it what couldn't be converted because there is no rate. */
data class SubSum(
    /** Whole đồng, exact even when [text] is rounded. */
    val amount: Long,
    /** Something in it was converted: shown with "≈" and in thousands. */
    val approx: Boolean,
    val missing: List<Money> = emptyList(),
) {
    /** "≈ 2,657,000 ₫", "1,380,891 ₫ + 49.08 USD". */
    val text: String
        get() {
            val home = (if (approx) "≈ " else "") + Money(if (approx) rounded(amount) else amount, Currencies.HOME).text
            return if (missing.isEmpty()) home else (listOfNotNull(home.takeIf { amount > 0 }) + missing.map { it.text }).joinToString(" + ")
        }

    internal operator fun plus(other: SubSum): SubSum = SubSum(
        amount + other.amount, approx || other.approx,
        (missing + other.missing).groupBy { it.currency }.map { (c, list) -> Money(list.sumOf { it.amount }, c) }.sortedBy { it.currency },
    )

    internal operator fun div(by: Long): SubSum = SubSum(mulDiv(amount, 1, by), approx, missing.map { it.copy(amount = mulDiv(it.amount, 1, by)) })

    companion object {
        val ZERO = SubSum(0, false)
        internal fun rounded(amount: Long): Long = if (amount < 1000) amount else (amount + 500) / 1000 * 1000
    }
}

/** What is still to come in a month. */
data class SubToPay(val count: Int, val total: SubSum)

/** A price that went up. */
data class SubRise(val sub: Sub, val from: Money, val to: Money) {
    /** "220,000 → 260,000 ₫". */
    val text: String get() = "${from.number} → ${to.text}"
}

/** The owner's part of everything, in đồng. */
class SubTotals(private val data: SubData, prefs: SubPrefs, private val today: LocalDate) {
    private val rates = SubRates(data.rates, prefs.rates)
    private val live = data.subs.filter { !it.deleted }.map { it to data.schedule(it, today) }
    private val running = live.filter { (sub, _) -> sub.cancelledOn == null }

    /** Something is paid in another currency: only then a rate shows anywhere, in Settings too. */
    val foreign: Boolean get() = data.currencies.isNotEmpty()

    /** Spread over the year, trials and cancelled ones 0. */
    val year: SubSum = running.fold(SubSum.ZERO) { sum, (sub, s) -> sum + yearOf(sub, s) }
    val month: SubSum = year / 12

    /** Still to pay until the month ends: real dates and amounts, late and failed ones too. */
    val left: SubSum = running.filter { !it.second.trial }.fold(SubSum.ZERO) { sum, (sub, s) ->
        (s.open() + s.dates(today, monthEnd(today)).filter { it.state == DueState.COMING || it.state == DueState.DUE })
            .distinctBy { it.due }.fold(sum) { acc, d -> acc + own(sub, d) }
    }

    /** What one subscription costs the owner in a month, spread. */
    internal fun monthOf(sub: Sub, s: SubSchedule): SubSum = yearOf(sub, s) / 12

    private fun yearOf(sub: Sub, s: SubSchedule): SubSum {
        val plan = s.plan?.takeIf { !s.trial && sub.cancelledOn == null } ?: return SubSum.ZERO
        val own = Money(SubShare.of(plan.amount, data.people(sub)).own, plan.currency)
        val every = plan.every.coerceIn(1, 9999).toLong()
        // Dates in a year as an exact fraction; a year is 1461/4 days.
        val (times, by) = when (plan.unit) {
            SubTerm.DAY -> 1461L to 4 * every
            SubTerm.WEEK -> 1461L to 28 * every
            SubTerm.MONTH -> 12L to every
            else -> 1L to every
        }
        val home = rates.home(own, times, by) ?: return SubSum(0, false, listOf(own.copy(amount = mulDiv(own.amount, times, by))))
        return SubSum(home, own.currency != Currencies.HOME)
    }

    /** The owner's part of one date, at the rate of the month it was paid in. */
    internal fun own(sub: Sub, d: SubDue): SubSum {
        val share = SubShare.of(d.plan.amount, data.people(sub))
        val own = Money(share.ownOf(d.price.amount, d.plan.amount), d.price.currency)
        val home = rates.home(own, d.paidOn?.let { it / 100 }) ?: return SubSum(0, false, listOf(own))
        return SubSum(home, own.currency != Currencies.HOME)
    }

    /** What was paid in [month] (yyyyMM). */
    fun spent(month: Int): SubSum {
        val (from, to) = month(month) ?: return SubSum.ZERO
        return live.fold(SubSum.ZERO) { sum, (sub, s) -> s.paidIn(from, to).fold(sum) { acc, d -> acc + own(sub, d) } }
    }

    /** Dates still ahead in [month] (yyyyMM). A trial counts nothing until it ends. */
    fun toPay(month: Int): SubToPay {
        val (from, to) = month(month) ?: return SubToPay(0, SubSum.ZERO)
        val dates = running.filter { !it.second.trial }.flatMap { (sub, s) ->
            s.dates(from, to).filter { it.state == DueState.COMING || it.state == DueState.DUE }.map { sub to it }
        }
        return SubToPay(dates.size, dates.fold(SubSum.ZERO) { sum, (sub, d) -> sum + own(sub, d) })
    }

    /** Prices that went up in [month] (yyyyMM): the same currency and period, so an exchange rate is never one. */
    fun rises(month: Int): List<SubRise> = running.mapNotNull { (sub, s) ->
        val priced = s.terms.filter { it.priced }
        val after = priced.lastOrNull { it.from / 100 == month } ?: return@mapNotNull null
        val before = priced.lastOrNull { it.from / 100 < month } ?: return@mapNotNull null
        SubRise(sub, before.plan.price, after.plan.price).takeIf {
            after.amount > before.amount && after.currency == before.currency && after.unit == before.unit && after.every == before.every
        }
    }.sortedBy { it.sub.name.lowercase() }

    /** What a price is worth in đồng ("≈ 520,000 ₫"); null when it is in đồng already or there is no rate. */
    internal fun home(price: Money): String? =
        if (price.currency == Currencies.HOME) null else rates.home(price)?.let { SubSum(it, true).text }

    private companion object {
        fun monthEnd(d: LocalDate): LocalDate = LocalDate(d.year, d.month, Steps.monthLength(d.year, d.month.ordinal + 1))
        fun month(month: Int): Pair<LocalDate, LocalDate>? = Stamp.date(month * 100 + 1)?.let { it to monthEnd(it) }

        /** Paid between two days, whenever it was due. */
        fun SubSchedule.paidIn(from: LocalDate, to: LocalDate): List<SubDue> {
            val days = Stamp.of(from)..Stamp.of(to)
            return (dates(from, to) + recordedPaid().filter { it.due !in days }).filter { it.state == DueState.PAID && it.paidOn in days }
        }
    }
}

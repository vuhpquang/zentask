package com.vuhpquang.zentask.subs

import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.model.Sub
import com.vuhpquang.zentask.model.SubPayment
import com.vuhpquang.zentask.model.SubTerm
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

/** What a plan says: the price if one was given, how often, and how it is paid. [day] 0 = the day of the month it starts on. */
data class SubPlan(
    /** Thousandths ([AmountText]); null = no amount. */
    val amount: Long? = null,
    val every: Int = 1,
    /** [SubTerm.DAY], [SubTerm.WEEK], [SubTerm.MONTH] or [SubTerm.YEAR]. */
    val unit: String = SubTerm.MONTH,
    val day: Int = 0,
    /** [SubTerm.AUTO] or [SubTerm.HAND]. */
    val pays: String = SubTerm.AUTO,
    /** [SubTerm.DUE] or [SubTerm.PAID]. */
    val counts: String = SubTerm.DUE,
) {
    val byHand: Boolean get() = pays == SubTerm.HAND
}

enum class DueState {
    /** Ahead. */
    COMING,
    /** By hand, today, not paid yet. */
    DUE,
    /** By hand, before today, not paid yet. */
    LATE,
    PAID, FAILED, SKIPPED;

    /** Nothing more to do about it. */
    val settled: Boolean get() = this == PAID || this == SKIPPED
}

/** One date of a subscription. */
data class SubDue(
    /** yyyyMMdd. */
    val due: Int,
    val state: DueState,
    /** What it costs, or what was really taken; null = no amount. */
    val amount: Long?,
    /** The plan for this date. */
    val plan: SubPlan,
    val paidOn: Int? = null,
    /** The card recorded for this payment; null = the subscription's. */
    val cardId: String? = null,
)

internal val SubTerm.plan: SubPlan get() = SubPlan(amount, every, unit, day, pays, counts)
internal val SubTerm.priced: Boolean get() = unit in UNITS
/** Paid by hand and counted from the day it is paid: nobody knows the next date before. */
internal val SubTerm.restarts: Boolean get() = pays == SubTerm.HAND && counts == SubTerm.PAID

internal val UNITS = setOf(SubTerm.DAY, SubTerm.WEEK, SubTerm.MONTH, SubTerm.YEAR)

/** The due date a `term_<subId>_p<due>` came from, or null for a term someone set. */
internal val SubTerm.startedBy: Int? get() = id.substringAfterLast("_p", "").toIntOrNull()

/**
 * When a subscription renews and what became of each date. Everything follows from the terms and what was recorded: the
 * n-th date of a term is counted from its first day, never from the date before, so it can't drift.
 */
class SubSchedule(val sub: Sub, terms: List<SubTerm>, payments: List<SubPayment>, val today: LocalDate) {
    private val recorded: Map<Int, SubPayment> = payments.filter { !it.deleted }.associateBy { it.due }
    private val now = Stamp.of(today)

    /**
     * The terms that count, oldest first, one per first day. One that paying a date started says nothing once that
     * payment was taken back; where two start on one day the one a person set wins.
     */
    val terms: List<SubTerm> = terms
        .filter { t -> !t.deleted && Stamp.date(t.from) != null && t.startedBy.let { it == null || recorded[it]?.state == SubPayment.PAID } }
        .sortedWith(compareBy({ it.from }, { it.startedBy == null }, { it.id }))
        .let { list -> list.filterIndexed { i, t -> list.getOrNull(i + 1)?.from != t.from } }

    private val started: Set<Int> = this.terms.mapNotNull { it.startedBy }.toSet()

    /** The dates in [from]..[to], oldest first. A payment on record stays even when its date has moved away since. */
    fun dates(from: LocalDate, to: LocalDate): List<SubDue> {
        val planned = planned(from).takeWhile { it.second <= to }.map { (t, d) -> due(t, Stamp.of(d)) }.toList()
        val seen = planned.map { it.due }.toSet()
        val moved = recorded.values.filter { it.state == SubPayment.PAID && it.due !in seen && it.due in Stamp.of(from)..Stamp.of(to) }
            .mapNotNull { p -> termOn(p.due)?.let { due(it, p.due) } }
        return if (moved.isEmpty()) planned else (planned + moved).sortedBy { it.due }
    }

    /** What is known of the date [stamp], or null when it isn't one. */
    fun on(stamp: Int): SubDue? = Stamp.date(stamp)?.let { dates(it, it).singleOrNull() }

    /** The next date that isn't settled, today included. Null when it is cancelled, paused, or waits for a payment to count from. */
    fun next(): SubDue? = planned(today).map { (t, d) -> due(t, Stamp.of(d)) }.firstOrNull { it.state == DueState.COMING || it.state == DueState.DUE }

    /** Late and failed ones, oldest first. None once it is cancelled. */
    fun open(): List<SubDue> = if (sub.cancelledOn != null) emptyList() else past().filter { it.state == DueState.LATE || it.state == DueState.FAILED }

    /** Every date up to today, oldest first. */
    fun past(): List<SubDue> = first()?.let { dates(it, today) }.orEmpty()

    /** Somebody said what became of this date. */
    internal fun recorded(due: Int): Boolean = (recorded[due]?.state ?: SubPayment.NONE) != SubPayment.NONE

    internal fun planAt(stamp: Int): SubPlan? = termOn(stamp)?.plan

    /** The first date on or after [stamp]. */
    internal fun firstFrom(stamp: Int): Int? = Stamp.date(stamp)?.let { planned(it).firstOrNull() }?.let { Stamp.of(it.second) }

    /** What someone recorded as paid, whatever its date. */
    internal fun recordedPaid(): List<SubDue> = recorded.values.filter { it.state == SubPayment.PAID }.mapNotNull { on(it.due) }

    /** Recorded for a date that is still ahead. */
    internal fun ahead(): List<SubDue> = recorded.filter { (due, p) -> due > now && p.state != SubPayment.NONE }.keys.sorted().mapNotNull(::on)

    /** The plan in force: the next date's, else today's, else the first there is. Null while its terms haven't arrived. */
    val plan: SubPlan? by lazy {
        next()?.plan ?: terms.filter { it.priced }.let { list -> (list.lastOrNull { it.from <= now } ?: list.firstOrNull())?.plan }
    }

    /** Free for now. */
    val trial: Boolean get() = sub.cancelledOn == null && (sub.trialEnds ?: 0) > now

    private fun first(): LocalDate? = (terms.map { it.from } + recorded.keys).filter { Stamp.date(it) != null }.minOrNull()?.let(Stamp::date)

    private fun termOn(stamp: Int): SubTerm? = terms.filter { it.priced }.let { list -> list.lastOrNull { it.from <= stamp } ?: list.firstOrNull() }

    /** The dates the terms give from [from] on, for as long as anyone asks. */
    private fun planned(from: LocalDate): Sequence<Pair<SubTerm, LocalDate>> = sequence {
        val start = maxOf(from, sub.trialEnds?.let(Stamp::date) ?: from)
        for ((i, t) in terms.withIndex()) {
            if (!t.priced) continue
            val until = terms.getOrNull(i + 1)?.from ?: Int.MAX_VALUE
            if (until <= Stamp.of(start)) continue
            val dates = if (t.restarts) restarting(t) else Steps.from(t, start)
            for (d in dates) {
                val stamp = Stamp.of(d)
                if (stamp >= until) break
                if (ended(t, stamp)) return@sequence
                if (d >= start) yield(t to d)
            }
        }
    }

    /** No dates once it is cancelled; the day itself still counts when it was paid. */
    private fun ended(t: SubTerm, stamp: Int): Boolean {
        val end = sub.cancelledOn ?: return false
        return stamp > end || stamp == end && t.pays == SubTerm.HAND && recorded[stamp]?.state != SubPayment.PAID
    }

    /** Stops at the payment that started another term, and at the first late date: what follows depends on when it is paid. */
    private fun restarting(t: SubTerm): Sequence<LocalDate> = sequence {
        for (d in Steps.from(t, null)) {
            yield(d)
            val stamp = Stamp.of(d)
            if (stamp in started) break
            val state = recorded[stamp]?.state
            if (stamp < now && state != SubPayment.PAID && state != SubPayment.SKIPPED) break
        }
    }

    private fun due(t: SubTerm, stamp: Int): SubDue {
        val p = recorded[stamp]
        val auto = t.pays != SubTerm.HAND
        val state = when (p?.state) {
            SubPayment.PAID -> DueState.PAID
            SubPayment.FAILED -> DueState.FAILED
            SubPayment.SKIPPED -> DueState.SKIPPED
            else -> if (stamp > now) DueState.COMING else if (auto) DueState.PAID else if (stamp == now) DueState.DUE else DueState.LATE
        }
        if (state != DueState.PAID) return SubDue(stamp, state, t.amount, t.plan)
        val own = p?.takeIf { it.state == SubPayment.PAID }
        return SubDue(
            stamp, state, own?.amount ?: t.amount, t.plan, paidOn = own?.paidOn ?: stamp, cardId = own?.cardId,
        )
    }

    /** The first date before [before] that cancelling took away, nobody having recorded anything about it. */
    internal fun dropped(before: Int): Int? {
        val end = sub.cancelledOn?.let(Stamp::date) ?: return null
        val to = Stamp.date(before)?.minus(1, DateTimeUnit.DAY)?.takeIf { it >= end } ?: return null
        val kept = dates(end, to).map { it.due }.toSet()
        return SubSchedule(sub.copy(cancelledOn = null), terms, recorded.values.toList(), today).dates(end, to)
            .firstOrNull { it.due !in kept && (recorded[it.due]?.state ?: SubPayment.NONE) == SubPayment.NONE }?.due
    }
}

/** The dates of one term. */
internal object Steps {
    private const val LAST_YEAR = 9999

    /** From [start] on (null = from the first), until the year 9999. */
    fun from(t: SubTerm, start: LocalDate?): Sequence<LocalDate> = sequence {
        val first = Stamp.date(t.from) ?: return@sequence
        val every = t.every.coerceAtLeast(1).toLong()
        when (t.unit) {
            SubTerm.DAY, SubTerm.WEEK -> {
                val step = if (t.unit == SubTerm.WEEK) every * 7 else every
                val zero = first.toEpochDays()
                val end = LocalDate(LAST_YEAR, 12, 31).toEpochDays()
                val ahead = start?.let { it.toEpochDays() - zero } ?: 0
                var at = zero + (if (ahead > 0) (ahead + step - 1) / step else 0) * step
                while (at <= end) {
                    yield(LocalDate.fromEpochDays(at))
                    at += step
                }
            }
            SubTerm.MONTH, SubTerm.YEAR -> {
                val step = if (t.unit == SubTerm.YEAR) every * 12 else every
                val day = dayOfMonth(first, t.day)
                val zero = first.year * 12L + first.month.ordinal
                val ahead = start?.let { it.year * 12L + it.month.ordinal - zero } ?: 0
                var at = zero + (if (ahead > 0) ahead / step else 0) * step
                while (at / 12 <= LAST_YEAR) {
                    val d = date((at / 12).toInt(), (at % 12).toInt() + 1, day)
                    if (start == null || d >= start) yield(d)
                    at += step
                }
            }
        }
    }

    /** One period after [from]. */
    fun after(from: LocalDate, plan: SubPlan): LocalDate? =
        from(SubTerm(id = "", from = Stamp.of(from), every = plan.every, unit = plan.unit, day = from.day), null).drop(1).firstOrNull()

    /** [wanted] when [first] is the last day of a month too short for it, else the day of [first]. */
    fun dayOfMonth(first: LocalDate, wanted: Int): Int =
        if (wanted > first.day && first.day == monthLength(first.year, first.month.ordinal + 1)) wanted.coerceAtMost(31) else first.day

    fun date(year: Int, month: Int, day: Int): LocalDate = LocalDate(year, month, minOf(day, monthLength(year, month)))

    fun monthLength(year: Int, month: Int): Int = when (month) {
        2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }
}

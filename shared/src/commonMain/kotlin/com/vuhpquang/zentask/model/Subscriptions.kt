package com.vuhpquang.zentask.model

import kotlinx.serialization.Serializable

// Subscriptions. Names are file and wire format: add fields at the end, never rename or remove one.
// Money is a whole number of the currency's smallest unit plus its ISO code (260000 VND, 2000 USD = 20 USD).
// Days are yyyyMMdd without a zone, months yyyyMM.

/** A service that renews. What it costs and when is in its [SubTerm]s. */
@Serializable
data class Sub(
    override val id: String,
    override val createdAt: Long = 0,
    override val updatedAt: Long = 0,
    override val deleted: Boolean = false,
    override val ticktickId: String? = null,
    val name: String = "",
    /** A drawn icon ([com.vuhpquang.zentask.habits.HabitIcons]); null = the first letter of the name. */
    val iconId: String? = null,
    /** One of `HabitIcons.TONES`; null = picked from the name. */
    val tone: String? = null,
    val note: String = "",
    /** The service's own page to cancel on, https only; null = the one ZenTask knows, if any. */
    val cancelUrl: String? = null,
    /** The [PayCard] it is paid with. */
    val cardId: String? = null,
    /** Free until this day, the day of the first charge; the first term starts there. */
    val trialEnds: Int? = null,
    /** "<days before>@HH:mm"; null = the setting. */
    val trialRemind: String? = null,
    /** The day the owner cancelled it. No dates after that. */
    val cancelledOn: Int? = null,
    val usableUntil: Int? = null,
    /** "Still using it?" every so many months, 0 = never; null = the setting. */
    val askEvery: Int? = null,
    /** The day "Keep" was last pressed. */
    val keptOn: Int? = null,
    val sortOrder: Long = 0,
) : Entity

/**
 * "This price, every so often, from this day until the next term starts". A new price, plan or date is a new term, so
 * the price history is the list of terms. Id `term_<subId>_<from>`, or `term_<subId>_p<due>` for the one that paying
 * [due] started ([counts] = [PAID]).
 */
@Serializable
data class SubTerm(
    override val id: String,
    override val createdAt: Long = 0,
    override val updatedAt: Long = 0,
    override val deleted: Boolean = false,
    override val ticktickId: String? = null,
    val subId: String = "",
    val from: Int = 0,
    val amount: Long = 0,
    val currency: String = "VND",
    val every: Int = 1,
    /** [DAY], [WEEK], [MONTH], [YEAR], or [NONE] for a pause. A word this app doesn't know has no dates. */
    val unit: String = MONTH,
    /** Months and years: the day of the month meant, when [from] is a shorter month's last day (31 in February). */
    val day: Int = 0,
    /** [AUTO] pays itself on its day, [HAND] waits for Paid. */
    val pays: String = AUTO,
    /** The next date counts from the due day ([DUE]) or, paid by hand, from the day it was paid ([PAID]). */
    val counts: String = DUE,
) : Entity {
    companion object {
        const val DAY = "day"
        const val WEEK = "week"
        const val MONTH = "month"
        const val YEAR = "year"
        const val NONE = "none"
        const val AUTO = "auto"
        const val HAND = "hand"
        const val DUE = "due"
        const val PAID = "paid"
    }
}

/** What a person recorded about one date, id `pay_<subId>_<due>`. A payment that made itself has no record. */
@Serializable
data class SubPayment(
    override val id: String,
    override val createdAt: Long = 0,
    override val updatedAt: Long = 0,
    override val deleted: Boolean = false,
    override val ticktickId: String? = null,
    val subId: String = "",
    val due: Int = 0,
    /** [NONE] (taken back), [PAID], [FAILED] or [SKIPPED]. */
    val state: Int = NONE,
    val paidOn: Int? = null,
    /** What was really taken, maybe in another currency; null = the term's price. */
    val amount: Long? = null,
    val currency: String? = null,
    val cardId: String? = null,
) : Entity {
    companion object {
        const val NONE = 0
        const val PAID = 1
        const val FAILED = 2
        const val SKIPPED = 3
    }
}

/** Someone who pays a part of a subscription. A name only. */
@Serializable
data class SubPerson(
    override val id: String,
    override val createdAt: Long = 0,
    override val updatedAt: Long = 0,
    override val deleted: Boolean = false,
    override val ticktickId: String? = null,
    val subId: String = "",
    val name: String = "",
    /** Their part in the price's currency; null = an equal share of what the fixed parts leave. */
    val part: Long? = null,
    /** The last date they have paid for. */
    val paidUntil: Int? = null,
) : Entity

/** What subscriptions are paid with, by name: a card, a wallet, a bank. Never a number. */
@Serializable
data class PayCard(
    override val id: String,
    override val createdAt: Long = 0,
    override val updatedAt: Long = 0,
    override val deleted: Boolean = false,
    override val ticktickId: String? = null,
    val name: String = "",
    val tone: String? = null,
    /** yyyyMM; null for a wallet or a bank. */
    val expires: Int? = null,
    val archived: Boolean = false,
) : Entity

/** Server-owned: ₫ for one unit of [currency] in one month, updated while the month runs. */
@Serializable
data class ExchangeRate(
    override val id: String,
    override val createdAt: Long = 0,
    override val updatedAt: Long = 0,
    override val deleted: Boolean = false,
    override val ticktickId: String? = null,
    val currency: String = "",
    /** Decimal text ("26001.25"), so nothing is lost on the way. */
    val rate: String = "",
    /** yyyyMMdd on the server's calendar. */
    val day: Int = 0,
    val source: String = "",
) : Entity {
    companion object {
        /** [month] is yyyyMM. */
        fun id(currency: String, month: Int): String = "rate_${currency}_$month"
    }
}

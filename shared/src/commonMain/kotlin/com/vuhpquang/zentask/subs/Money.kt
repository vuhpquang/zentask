package com.vuhpquang.zentask.subs

import com.vuhpquang.zentask.model.ExchangeRate
import com.vuhpquang.zentask.model.Sub
import com.vuhpquang.zentask.model.SubPayment
import com.vuhpquang.zentask.model.SubPerson
import com.vuhpquang.zentask.model.SubTerm

/** What ZenTask knows of currencies: ISO codes, how many decimals they have, the signs people type. */
object Currencies {
    /** The currency totals are in. */
    const val HOME = "VND"

    /** The largest amount kept, in smallest units. */
    const val MAX = 9_999_999_999L

    /** For a currency picker, most likely first. Any other ISO code works too. */
    val COMMON: List<String> = listOf("VND", "USD", "EUR", "GBP", "JPY", "KRW", "SGD", "THB", "AUD", "CAD", "CNY", "HKD", "TWD")

    private val NO_DECIMALS = setOf("VND", "JPY", "KRW", "CLP", "ISK", "PYG", "UGX", "XAF", "XOF")
    private val THREE_DECIMALS = setOf("KWD", "BHD", "OMR", "JOD", "TND")

    fun decimals(code: String): Int = when (code) {
        in NO_DECIMALS -> 0
        in THREE_DECIMALS -> 3
        else -> 2
    }

    /** Smallest units in one: 1 for VND, 100 for USD. */
    fun scale(code: String): Long = POW10[decimals(code)]

    fun isCode(code: String): Boolean = code.length == 3 && code.all { it in 'A'..'Z' }
}

/** An amount in the currency's smallest unit. */
data class Money(val amount: Long, val currency: String) {
    /** "260,000", "9.99", "20". */
    val number: String
        get() {
            val scale = Currencies.scale(currency)
            val size = if (amount < 0) -amount else amount
            val rest = size % scale
            val whole = (size / scale).toString().reversed().chunked(3).joinToString(",").reversed()
            return (if (amount < 0) "-" else "") + whole + if (rest == 0L) "" else "." + rest.toString().padStart(Currencies.decimals(currency), '0')
        }

    /** "260,000 ₫", "9.99 USD". */
    val text: String get() = "$number ${if (currency == "VND") "₫" else currency}"
}

internal val POW10 = LongArray(19).also { p -> p[0] = 1; for (i in 1..18) p[i] = p[i - 1] * 10 }

/** [a] × [b] ÷ [c], half up, exact although the product may need 128 bits. All positive, and the result fits. */
internal fun mulDiv(a: Long, b: Long, c: Long): Long {
    require(a >= 0 && b >= 0 && c > 0)
    val mask = 0xFFFF_FFFFuL
    val (x, y) = a.toULong() to b.toULong()
    val low = (x and mask) * (y and mask)
    val mid1 = (x shr 32) * (y and mask) + (low shr 32)
    val mid2 = (x and mask) * (y shr 32) + (mid1 and mask)
    var hi = (x shr 32) * (y shr 32) + (mid1 shr 32) + (mid2 shr 32)
    var lo = (mid2 shl 32) or (low and mask)
    val half = (c / 2).toULong()
    lo += half
    if (lo < half) hi++
    val d = c.toULong()
    require(hi < d) { "Too large" }
    repeat(64) { // long division, bit by bit
        val carry = hi shr 63
        hi = (hi shl 1) or (lo shr 63)
        lo = lo shl 1
        if (carry == 1uL || hi >= d) { hi -= d; lo = lo or 1uL }
    }
    require(lo <= Long.MAX_VALUE.toULong()) { "Too large" }
    return lo.toLong()
}

/** Amounts the way people type them: "260k", "1tr2", "1.499.000", "9,99". */
object AmountText {
    private val MILLION_AND = Regex("""^(\d{1,4})(?:tr|trieu|triệu)(\d{1,3})$""")
    private val NUMBER = Regex("""^(\d+(?:[.,]\d+)*)(k|nghin|nghìn|ngan|ngàn|tr|trieu|triệu)?$""")

    /** Smallest units of [currency], or null when it isn't an amount, is 0 or is over [Currencies.MAX]. */
    fun read(text: String, currency: String): Long? {
        val clean = text.lowercase().filterNot { it.isWhitespace() || it in "₫đ$€£¥" }.removeSuffix("vnd").removeSuffix(currency.lowercase())
        MILLION_AND.matchEntire(clean)?.let { m ->
            val part = m.groupValues[2]
            return units(m.groupValues[1].toLong() * POW10[part.length] + part.toLong(), part.length - 6, currency)
        }
        val m = NUMBER.matchEntire(clean) ?: return null
        val zeros = when (m.groupValues[2]) {
            "" -> 0
            "k", "nghin", "nghìn", "ngan", "ngàn" -> 3
            else -> 6
        }
        val (digits, decimals) = number(m.groupValues[1], if (zeros == 6) ".," else if (zeros == 0 && Currencies.decimals(currency) == 3) "." else "") ?: return null
        return units(digits, decimals - zeros, currency)
    }

    /** A rate: "26.001" and "26,001" are 26001, "170,5" is 170.5. Plain decimal text, or null. */
    fun rate(text: String): String? {
        val (digits, decimals) = number(text.filterNot { it.isWhitespace() || it in "₫đ" }, "") ?: return null
        val all = digits.toString().padStart(decimals + 1, '0')
        val part = all.takeLast(decimals).trimEnd('0')
        return (all.dropLast(decimals) + if (part.isEmpty()) "" else ".$part").takeIf { SubRates.scaled(it) != null }
    }

    /** [digits] with the point [decimals] places from the right (negative = zeros to add) → smallest units. */
    private fun units(digits: Long, decimals: Int, currency: String): Long? {
        val shift = Currencies.decimals(currency) - decimals
        if (shift >= 0) {
            if (shift > 12 || digits > Currencies.MAX) return null
            return (if (digits > Currencies.MAX / POW10[shift]) return null else digits * POW10[shift]).takeIf { it > 0 }
        }
        val by = POW10.getOrNull(-shift) ?: return null
        return (digits / by).takeIf { digits % by == 0L && it in 1..Currencies.MAX }
    }

    /**
     * The digits and how many of them are decimals. Three digits after a single point or comma are thousands, as they are
     * nearly everywhere ("1.499"), except after the marks in [three].
     */
    private fun number(text: String, three: String): Pair<Long, Int>? {
        if (text.isEmpty() || !text.first().isDigit() || !text.last().isDigit() || text.any { !it.isDigit() && it != '.' && it != ',' }) return null
        val digits = text.filter { it.isDigit() }.takeIf { it.length <= 15 }?.toLong() ?: return null
        val marks = text.filter { !it.isDigit() }
        if (marks.isEmpty()) return digits to 0
        val last = marks.last()
        val after = text.substringAfterLast(last)
        val decimal = when {
            marks.toSet().size == 2 -> if (marks.count { it == last } == 1) last else return null
            marks.length > 1 -> null
            after.length != 3 || text.substringBefore(last).length > 3 || text.startsWith("0") -> last
            last in three -> last
            else -> null
        }
        val whole = if (decimal == null) text else text.substringBeforeLast(decimal)
        val groups = whole.split('.', ',')
        if (groups.size > 1 && (groups.first().length !in 1..3 || groups.drop(1).any { it.length != 3 })) return null
        return digits to if (decimal == null) 0 else after.length
    }
}

/** ₫ for one unit of a currency: the typed rate if there is one, else the server's for that month. */
class SubRates(records: List<ExchangeRate>, private val typed: Map<String, String>) {
    /** Currency → (yyyyMM, rate × 1,000,000), oldest first. */
    private val monthly: Map<String, List<Pair<Int, Long>>> = records.filter { !it.deleted }
        .mapNotNull { r -> scaled(r.rate)?.let { Triple(r.currency, r.day / 100, it) } }
        .groupBy({ it.first }, { it.second to it.third }).mapValues { (_, list) -> list.sortedBy { it.first } }

    /** Rate × 1,000,000 for [month] (yyyyMM): that month's, else the newest before it, else the oldest. Null month = the newest. */
    private fun rate(currency: String, month: Int?): Long? {
        typed[currency]?.let(::scaled)?.let { return it }
        val list = monthly[currency] ?: return null
        return (if (month == null) list.last() else list.lastOrNull { it.first <= month } ?: list.first()).second
    }

    fun has(currency: String): Boolean = currency == Currencies.HOME || rate(currency, null) != null

    /** In whole đồng; null when there is no rate. */
    fun home(money: Money, month: Int? = null): Long? = home(money, 1, 1, month)

    /** [money] × [times] ÷ [by] in whole đồng, rounded once. */
    internal fun home(money: Money, times: Long, by: Long, month: Int? = null): Long? {
        if (money.currency == Currencies.HOME) return mulDiv(money.amount * times, 1, by)
        val rate = rate(money.currency, month) ?: return null
        return mulDiv(money.amount * times, rate, by * Currencies.scale(money.currency) * MICRO)
    }

    companion object {
        private const val MICRO = 1_000_000L
        private val RATE = Regex("""^(\d{1,9})(?:\.(\d{1,12}))?$""")

        /** Decimal text × 1,000,000 (digits after the sixth are dropped), or null when it isn't a rate above 0. */
        fun scaled(text: String): Long? = RATE.matchEntire(text.trim())?.let { m ->
            m.groupValues[1].toLong() * MICRO + m.groupValues[2].take(6).padEnd(6, '0').toLong()
        }?.takeIf { it > 0 }

        /** Currencies other than VND that something live is priced or was paid in: the only ones a rate is for. */
        fun needed(subs: List<Sub>, terms: List<SubTerm>, payments: List<SubPayment>): Set<String> {
            val live = subs.filter { !it.deleted && it.cancelledOn == null }.map { it.id }.toSet()
            val priced = terms.filter { !it.deleted && it.subId in live && it.unit != SubTerm.NONE }.map { it.currency }
            val paid = payments.filter { !it.deleted && it.subId in live && it.state == SubPayment.PAID }.mapNotNull { it.currency }
            return (priced + paid).filter { it != Currencies.HOME && Currencies.isCode(it) }.toSet()
        }
    }
}

/** How one price is shared. The parts and [own] always add up to the price; the owner has what a division leaves over. */
class SubShare private constructor(private val price: Long, val own: Long, val parts: Map<String, Long>) {
    /** The owner's part of what was really [taken], shared the way [of] is. */
    fun ownOf(taken: Long, of: Long): Long = partOf(own, taken, of)

    /** One person's part of what was really [taken]. */
    fun personOf(id: String, taken: Long, of: Long): Long = partOf(parts[id] ?: 0, taken, of)

    private fun partOf(part: Long, taken: Long, of: Long): Long = if (of <= 0) 0 else if (taken == of) part else mulDiv(taken, part, of)

    companion object {
        fun of(amount: Long, people: List<SubPerson>): SubShare {
            var rest = amount.coerceAtLeast(0)
            val parts = LinkedHashMap<String, Long>()
            for (p in people) p.part?.let { fixed -> parts[p.id] = fixed.coerceIn(0, rest).also { rest -= it } }
            val equal = people.filter { it.part == null }
            val each = rest / (equal.size + 1)
            for (p in equal) parts[p.id] = each
            return SubShare(amount, rest - each * equal.size, parts)
        }
    }
}

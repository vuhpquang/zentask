package com.vuhpquang.zentask.subs

import com.vuhpquang.zentask.model.SubPerson

/** What ZenTask knows of currencies: ISO codes, how many decimals they have, the signs and words people type. */
object Currencies {
    private val COMMON = listOf("VND", "USD", "EUR", "GBP", "JPY", "KRW", "SGD", "THB", "AUD", "CAD", "CNY", "HKD", "TWD")
    private val NO_DECIMALS = setOf("VND", "JPY", "KRW", "CLP", "ISK", "PYG", "UGX", "XAF", "XOF")
    private val THREE_DECIMALS = setOf("KWD", "BHD", "OMR", "JOD", "TND")

    /** To pick from: [region] (the currency of the device's region, if it has one) first, then the usual ones. Any other code works too. */
    fun choices(region: String?): List<String> = (listOfNotNull(region?.takeIf(::isCode)) + COMMON).distinct()

    fun isCode(code: String): Boolean = code.length == 3 && code.all { it in 'A'..'Z' } && code != "XXX"

    /** How it is written with an amount: "₫", "$", "kr", else the code. */
    fun sign(code: String): String = CurrencyNames.BEFORE[code] ?: CurrencyNames.AFTER[code] ?: code

    /** [number] with the sign where that currency has it: "260,000 ₫", "$9.99". */
    internal fun write(number: String, code: String): String = CurrencyNames.BEFORE[code]?.let { it + number } ?: "$number ${sign(code)}"

    fun decimals(code: String): Int = when (code) {
        in NO_DECIMALS -> 0
        in THREE_DECIMALS -> 3
        else -> 2
    }

    /** Any of them may be meant by a bare "$". */
    private val DOLLARS = listOf("USD", "SGD", "AUD", "CAD", "HKD", "TWD", "NZD", "MXN")

    /** What is typed next to an amount, in lower case, and the currencies it can mean. */
    private val SIGNS: Map<String, List<String>> = buildMap {
        for (s in listOf("₫", "đ", "đồng", "dong", "vnd")) put(s, listOf("VND"))
        for (s in listOf("$", "dollar", "dollars", "đô", "đô la")) put(s, DOLLARS)
        for (s in listOf("us$", "usd")) put(s, listOf("USD"))
        for (s in listOf("€", "eur", "euro", "euros")) put(s, listOf("EUR"))
        for (s in listOf("£", "gbp", "pound", "pounds")) put(s, listOf("GBP"))
        put("¥", listOf("JPY", "CNY"))
        for (s in listOf("jpy", "yen")) put(s, listOf("JPY"))
        for (s in listOf("cny", "rmb", "yuan", "tệ")) put(s, listOf("CNY"))
        for (s in listOf("₩", "krw", "won")) put(s, listOf("KRW"))
        for (s in listOf("฿", "thb", "baht")) put(s, listOf("THB"))
        for (s in listOf("s$", "sgd")) put(s, listOf("SGD"))
        for (s in listOf("a$", "aud")) put(s, listOf("AUD"))
        for (s in listOf("c$", "ca$", "cad")) put(s, listOf("CAD"))
        for (s in listOf("hk$", "hkd")) put(s, listOf("HKD"))
        for (s in listOf("nt$", "twd")) put(s, listOf("TWD"))
    }

    /** Whether [sign] as typed can stand for [currency]. */
    internal fun means(sign: String, currency: String): Boolean = sign == currency.lowercase() || sign == sign(currency).lowercase() || currency in SIGNS[sign].orEmpty()

    /**
     * An amount in lower case text: what stands before the number, the number, its size ("k", "tr2") and what stands after it.
     */
    internal fun pattern(currency: String): Regex {
        val all = (SIGNS.keys + currency.lowercase() + sign(currency).lowercase()).sortedByDescending { it.length }
        val before = all.filter { !it.last().isLetter() || it.uppercase() in COMMON || it == currency.lowercase() }.joinToString("|", transform = Regex::escape)
        val after = all.joinToString("|", transform = Regex::escape)
        return Regex("((?:$before) ?)?(\\d+(?:[.,]\\d+)*)( ?(?:k|nghìn|nghin|ngàn|ngan|triệu|trieu|tr)(?:\\d{1,3})?)?( ?(?:$after)(?!\\d))?")
    }
}

/** Amounts as people type and read them. Inside ZenTask an amount is a number of thousandths, whatever the currency. */
object AmountText {
    /** One, in thousandths. */
    const val ONE = 1_000L

    /** The largest amount kept: 9,999,999,999. */
    const val MAX = 9_999_999_999 * ONE

    /** Nothing longer is an amount, whatever is pasted. */
    const val MAX_LENGTH = 40

    private val POW10 = LongArray(16).also { p -> p[0] = 1; for (i in 1..15) p[i] = p[i - 1] * 10 }
    private val MILLION_AND = Regex("""^(\d{1,4})(?:tr|triệu|trieu)(\d{1,3})$""")

    /** "260,000", "9.99", "20". */
    fun number(amount: Long, currency: String): String {
        val whole = (amount / ONE).toString().reversed().chunked(3).joinToString(",").reversed()
        val rest = (amount % ONE).toString().padStart(3, '0').trimEnd('0')
        return if (rest.isEmpty()) whole else "$whole." + rest.padEnd(Currencies.decimals(currency), '0')
    }

    /** "260,000 ₫", "$9.99", "1.250 KWD". */
    fun show(amount: Long, currency: String): String = Currencies.write(number(amount, currency), currency)

    /** The same in a few characters, for a total: "2.6M ₫", "$12.5M"; below a million as [show]. */
    fun short(amount: Long, currency: String): String {
        val whole = amount / ONE
        val (size, mark) = if (whole >= BILLION) BILLION to "B" else if (whole >= MILLION) MILLION to "M" else return show(round(amount, currency), currency)
        val tenths = (whole * 10 + size / 2) / size
        val text = number(tenths / 10 * ONE, currency) + if (tenths % 10 == 0L || tenths >= 1_000) "" else ".${tenths % 10}"
        return Currencies.write(text + mark, currency)
    }

    private const val MILLION = 1_000_000L
    private const val BILLION = 1_000_000_000L

    /**
     * "260k", "1tr2", "1.499.000", "9,99", with or without the sign of [currency]. Null when it isn't an amount in [currency]:
     * not a number, 0, too large, finer than the currency goes, or with the sign of another one.
     */
    fun read(text: String, currency: String): Long? {
        val typed = text.trim()
        if (typed.length > MAX_LENGTH) return null
        val m = Currencies.pattern(currency).matchEntire(typed.lowercase()) ?: return null
        val (before, number, size, after) = m.destructured
        if (listOf(before, after).any { it.isNotBlank() && !Currencies.means(it.trim(), currency) }) return null
        return read(number, size.trim(), currency)
    }

    /** [number] as typed and its [size] in lower case. */
    internal fun read(number: String, size: String, currency: String): Long? {
        MILLION_AND.matchEntire(number + size)?.let { m ->
            val part = m.groupValues[2]
            return thousandths(m.groupValues[1].toLong() * POW10[part.length] + part.toLong(), part.length - 6, currency)
        }
        val zeros = when (size) {
            "" -> 0
            "k", "nghìn", "nghin", "ngàn", "ngan" -> 3
            "tr", "triệu", "trieu" -> 6
            else -> return null
        }
        val (digits, decimals) = digits(number, if (zeros == 6) ".," else if (zeros == 0 && Currencies.decimals(currency) == 3) "." else "") ?: return null
        return thousandths(digits, decimals - zeros, currency)
    }

    /** To what [currency] can show, half up. */
    internal fun round(amount: Long, currency: String): Long = step(currency).let { (amount + it / 2) / it * it }

    /** The smallest part of [currency]: 1 ₫, 1 cent. */
    internal fun step(currency: String): Long = POW10[3 - Currencies.decimals(currency)]

    /** [digits] with the point [decimals] places from the right (negative = zeros to add). */
    private fun thousandths(digits: Long, decimals: Int, currency: String): Long? {
        val shift = 3 - decimals
        val value = if (shift >= 0) {
            if (digits > MAX / POW10[shift]) return null
            digits * POW10[shift]
        } else {
            val by = POW10.getOrNull(-shift) ?: return null
            if (digits % by != 0L) return null
            digits / by
        }
        return value.takeIf { it in 1..MAX && it % step(currency) == 0L }
    }

    /**
     * The digits and how many of them are decimals. Three digits after a single point or comma are thousands, as they are
     * nearly everywhere ("1.499"), except after the marks in [three].
     */
    private fun digits(text: String, three: String): Pair<Long, Int>? {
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

/**
 * How one amount is shared: fixed parts first, the rest in equal parts. They always add up to the amount; the owner has what
 * a division leaves over. Without an amount only the fixed parts are known.
 */
internal class SubShare private constructor(val own: Long?, val parts: Map<String, Long?>) {
    companion object {
        fun of(amount: Long?, people: List<SubPerson>, currency: String): SubShare {
            if (amount == null) return SubShare(null, people.associate { it.id to it.part })
            var rest: Long = amount
            val parts = LinkedHashMap<String, Long?>()
            for (p in people) p.part?.let { fixed -> parts[p.id] = fixed.coerceIn(0, rest).also { rest -= it } }
            val equal = people.filter { it.part == null }
            val step = AmountText.step(currency)
            val each = rest / (equal.size + 1) / step * step
            for (p in equal) parts[p.id] = each
            return SubShare(rest - each * equal.size, parts)
        }
    }
}

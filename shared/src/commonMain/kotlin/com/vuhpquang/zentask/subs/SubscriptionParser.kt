package com.vuhpquang.zentask.subs

import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.model.SubTerm
import com.vuhpquang.zentask.tasks.QuickAddParser
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus

/** What one line says. [tokens] are the recognised parts, for the field to wash and the tiles to show. */
data class SubscriptionDraftText(
    val name: String,
    /** Thousandths; null = no amount, never a guess. */
    val amount: Long?,
    /** "260,000 ₫". */
    val amountText: String?,
    /** An amount in another currency, as typed ("$20"): not taken, so ask what it is in the picked one. */
    val foreign: String?,
    /** "$20 isn't in ₫", to say it with. */
    val foreignText: String?,
    /** "How much is $20 in ₫?": the title over an empty amount field. */
    val foreignQuestion: String?,
    val every: Int,
    val unit: String,
    /** The first date, yyyyMMdd: today when none was given. */
    val from: Int,
    /** Free until then. */
    val trialEnds: Int?,
    val pays: String,
    val tokens: List<Token>,
    /** There is a card number in the text: nothing can be saved. */
    val cardNumber: Boolean,
    private val day: Int,
) {
    enum class Kind { AMOUNT, FOREIGN, REPEAT, DATE, TRIAL, PAYS }

    /** [start] until [end] (exclusive) in the original text. */
    data class Token(val start: Int, val end: Int, val kind: Kind, val label: String)

    val plan: SubPlan get() = SubPlan(amount, every, unit, day, pays)

    /** Ready for [SubscriptionActions.create], with an amount or without. Null while the name is missing. */
    fun draft(): SubDraft? = if (name.isEmpty() || cardNumber) null else SubDraft(name, plan, from, trialEnds)
}

/**
 * One line of English or Vietnamese → a subscription: "Netflix 260k ngày 14 hằng tháng", "Claude monthly on the 3rd",
 * "Spotify free until 20/1 then 59k". Days come before months (20/1 is 20 January). What isn't recognised is the name; of
 * several amounts, periods or dates the last one counts. Without a period it is monthly, without a date it starts today, and
 * an amount isn't needed. Words whose start is in `ignored` (washed words that were dismissed) stay in the name.
 */
object SubscriptionParser {
    private typealias Kind = SubscriptionDraftText.Kind

    private const val UNIT = "ngay|days?|tuan|weeks?|thang|months?|nam|years?"
    private const val MONTH = "jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?"
    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private val WEEKDAYS = listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")

    /** Dates without the words in front of them; the groups are read by [date]. */
    private const val DATE = "(?:" +
        "\\d{4}-\\d{1,2}-\\d{1,2}|\\d{1,2}/\\d{1,2}(?:/\\d{4})?|" +
        "(?:ngay )?\\d{1,2} thang \\d{1,2}(?: nam \\d{4})?|" +
        "(?:the )?\\d{1,2}(?:st|nd|rd|th)?(?: of)? (?:$MONTH)(?: \\d{4})?|(?:$MONTH) \\d{1,2}(?:st|nd|rd|th)?(?:,? \\d{4})?|" +
        "(?:ngay|day) \\d{1,2}|(?:the )?\\d{1,2}(?:st|nd|rd|th)|" +
        "today|tomorrow|hom nay|ngay mai|ngay mot|mai|mot|chu nhat|thu [2-7]|in \\d{1,3} (?:days?|weeks?|months?)|monday|tuesday|wednesday|thursday|friday|saturday|sunday)"
    private const val THEN = "(?:,? (?:and )?then|,? sau do|,? roi)?"

    private val TRIAL_UNTIL = Regex("(?:(?:free|mien phi|dung thu|trial)(?: trial)?) (?:until|till|to|through|den het|den|toi) ($DATE)$THEN")
    private val TRIAL_FOR = Regex("(?:free(?: trial)?|trial|mien phi|dung thu)(?: for| trong)? (\\d{1,3}) ($UNIT)(?: dau)?$THEN")
    private val TRIAL_LONG = Regex("(\\d{1,3})[ -]($UNIT) (?:free(?: trial)?|trial|mien phi|dung thu)$THEN")
    private val BY_HAND = Regex("(?:paid |pay )?by hand|manual(?:ly)?|tu tra|tra tay|tu dong tien|thu cong")
    private val EVERY_N = Regex("(?:every|moi|hang|cu) (\\d{1,3}) ($UNIT)(?: (?:mot|1) lan)?|(\\d{1,3}) ($UNIT) (?:mot|1) lan")
    private val EVERY = Regex("(?:of )?(?:every|each|per|a|1|one|mot|moi|hang|theo) (day|week|month|quarter|year|ngay|tuan|thang|quy|nam)|(?:daily|weekly|monthly|quarterly|yearly|annually|annual)")
    private val SLASH = Regex("/ ?(day|week|wk|month|mo|quarter|year|yr|ngay|tuan|thang|quy|nam)")
    private val WHEN = Regex("(?:(?:starting|starts|bat dau|from|next|on|tu|vao) )*(?:the )?($DATE)")

    /** One recognised part: where, and what it says. */
    private class Hit(val start: Int, val end: Int, val groups: List<String>)

    fun parse(text: String, today: LocalDate, currency: String, ignored: Set<Int> = emptySet()): SubscriptionDraftText {
        val reader = Reader(text, ignored)

        var every = 1
        var unit = SubTerm.MONTH
        var pays = SubTerm.AUTO
        var from: LocalDate? = null
        var day = 0
        var trial: LocalDate? = null

        reader.take(Kind.TRIAL, TRIAL_UNTIL) { h -> date(h.groups[1], text.substring(h.start, h.end), today)?.let { trial = it.first; day = it.second } != null }
        if (trial == null) for (r in listOf(TRIAL_LONG, TRIAL_FOR)) if (trial == null) reader.take(Kind.TRIAL, r) { h ->
            span(h.groups[1].toIntOrNull(), h.groups[2], today)?.also { trial = it; day = 0 } != null
        }
        reader.take(Kind.PAYS, BY_HAND) { pays = SubTerm.HAND; true }
        var repeats = reader.take(Kind.REPEAT, EVERY_N) { h ->
            val n = (h.groups[1] + h.groups[3]).toIntOrNull() ?: 0
            unitOf(h.groups[2] + h.groups[4])?.takeIf { n in 1..999 }?.also { every = n * it.first; unit = it.second } != null
        }
        for (r in listOf(EVERY, SLASH)) if (!repeats) repeats = reader.take(Kind.REPEAT, r, last = true) { h ->
            unitOf(h.groups[1].ifEmpty { h.groups[0] })?.also { every = it.first; unit = it.second } != null
        }
        if (trial == null) reader.take(Kind.DATE, WHEN, last = true) { h ->
            date(h.groups[1], text.substring(h.start, h.end), today)?.also { from = it.first; day = it.second } != null
        }

        var amount: Long? = null
        var foreign: String? = null
        val price = Currencies.pattern(currency)
        fun bare(h: Hit) = h.groups[1].isBlank() && h.groups[3].isBlank() && h.groups[4].isBlank()
        fun other(h: Hit) = listOf(h.groups[1], h.groups[4]).any { it.isNotBlank() && !Currencies.means(it.trim(), currency) }
        fun take(h: Hit): Boolean = text.substring(h.start, h.end) !in SCREENS && AmountText.read(h.groups[2], h.groups[3].trim(), currency)?.also { amount = it } != null
        // One with a size or the picked currency's sign first; then one in another, which is said and not taken; then a number that stands alone,
        // if it can't be part of a name: "Office 365" and "Office 2021" stay names.
        reader.take(Kind.AMOUNT, price, last = true) { !bare(it) && !other(it) && take(it) } ||
            reader.take(Kind.FOREIGN, price, last = true) { h -> other(h).also { if (it) foreign = text.substring(h.start, h.end) } } ||
            reader.take(Kind.AMOUNT, price, last = true) { h -> bare(h) && (h.groups[2].any { !it.isDigit() } || h.groups[2].length >= 5) && take(h) }

        val first = trial ?: from ?: today
        return SubscriptionDraftText(
            name = reader.rest(), amount = amount, amountText = amount?.let { AmountText.show(it, currency) },
            foreign = foreign, foreignText = foreign?.let { "$it isn't in ${Currencies.sign(currency)}" },
            foreignQuestion = foreign?.let { "How much is $it in ${Currencies.sign(currency)}?" }, every = every, unit = unit, from = Stamp.of(first),
            trialEnds = trial?.let(Stamp::of), pays = pays, tokens = reader.tokens.sortedBy { it.start }, cardNumber = CardName.holdsNumber(text), day = Steps.dayOfMonth(first, day),
        )
    }

    private class Reader(private val text: String, private val ignored: Set<Int>) {
        // Letter by letter, so that an offset here is the same in the text.
        private val low = buildString(text.length) { text.forEach { append(it.lowercaseChar()) } }
        private val plain = QuickAddParser.fold(low)
        val tokens = mutableListOf<SubscriptionDraftText.Token>()
        private val kept = mutableListOf<IntRange>()

        /** Washes the first (or [last]) place [regex] fits whole words and [use] accepts it. */
        fun take(kind: Kind, regex: Regex, last: Boolean = false, use: (Hit) -> Boolean): Boolean {
            if (text.length > MAX_TEXT) return false
            // Everything but amounts is looked for without diacritics: "đ" after a number is đồng, "đô" a dollar, "đồ" neither.
            val hits = regex.findAll(left(if (kind == Kind.AMOUNT || kind == Kind.FOREIGN) low else plain)).filter { whole(it.range) }
                .map { m -> Hit(m.range.first, m.range.last + 1, m.groupValues) }.toList()
            for (h in if (last) hits.asReversed() else hits) {
                if (h.start in ignored) { kept += h.start until h.end; continue }
                if (!use(h)) continue
                tokens += SubscriptionDraftText.Token(h.start, h.end, kind, text.substring(h.start, h.end))
                return true
            }
            return false
        }

        /** What nobody has used yet: washed and dismissed words are blanked, so nothing is read across them. */
        private fun left(s: String): String = buildString(s.length) {
            append(s)
            for (t in tokens) for (i in t.start until t.end) set(i, BLANK)
            for (k in kept) for (i in k) set(i, BLANK)
        }

        private fun whole(r: IntRange): Boolean {
            val before = plain.getOrNull(r.first - 1)
            val after = plain.getOrNull(r.last + 1)
            return !(before != null && before.isLetterOrDigit() && plain[r.first].isLetterOrDigit()) && !(after != null && after.isLetterOrDigit() && plain[r.last].isLetterOrDigit())
        }

        /** The name: everything that wasn't washed, without the commas and dashes that were between. */
        fun rest(): String {
            val out = StringBuilder()
            var at = 0
            for (t in tokens.sortedBy { it.start }) { out.append(text, at, t.start).append(' '); at = t.end }
            out.append(text, at, text.length)
            return out.split(' ', '\t', '\n').filter { it.isNotEmpty() }.joinToString(" ").replace(" ,", ",").trim { it.isWhitespace() || it in ",;:·-–/" }
        }
    }

    /** Nothing is read from anything longer: that is a page someone pasted, not a line. */
    const val MAX_TEXT = 500

    /** "Netflix 4K" is a plan, not 4,000. */
    private val SCREENS = setOf("2K", "4K", "8K")
    private const val BLANK = '\u0001'

    /** "quarterly" is every 3 months. */
    private fun unitOf(word: String): Pair<Int, String>? = when {
        word.startsWith("quarter") || word == "quy" -> 3 to SubTerm.MONTH
        word.startsWith("da") || word == "ngay" -> 1 to SubTerm.DAY
        word.startsWith("we") || word == "wk" || word == "tuan" -> 1 to SubTerm.WEEK
        word.startsWith("mo") || word == "thang" -> 1 to SubTerm.MONTH
        word.startsWith("y") || word.startsWith("ann") || word == "nam" -> 1 to SubTerm.YEAR
        else -> null
    }

    private fun span(n: Int?, word: String, today: LocalDate): LocalDate? {
        val (_, unit) = unitOf(word) ?: return null
        if (n == null || n !in 1..999) return null
        return when (unit) {
            SubTerm.DAY -> today.plus(n, DateTimeUnit.DAY)
            SubTerm.WEEK -> today.plus(7 * n, DateTimeUnit.DAY)
            SubTerm.MONTH -> today.plus(n, DateTimeUnit.MONTH)
            else -> today.plus(n, DateTimeUnit.YEAR)
        }
    }

    private val ISO = Regex("(\\d{4})-(\\d{1,2})-(\\d{1,2})")
    private val SLASHED = Regex("(\\d{1,2})/(\\d{1,2})(?:/(\\d{4}))?")
    private val WRITTEN = Regex("(?:ngay )?(\\d{1,2}) thang (\\d{1,2})(?: nam (\\d{4}))?")
    private val DAY_MONTH = Regex("(?:the )?(\\d{1,2})(?:st|nd|rd|th)?(?: of)? ($MONTH)(?: (\\d{4}))?")
    private val MONTH_DAY = Regex("($MONTH) (\\d{1,2})(?:st|nd|rd|th)?(?:,? (\\d{4}))?")
    private val DAY_ONLY = Regex("(?:ngay |day |the )?(\\d{1,2})(?:st|nd|rd|th)?")
    private val AHEAD = Regex("in (\\d{1,3}) ([a-z]+)")

    /** A date phrase → the day (the next one from [today] on) and the day of the month meant. [raw] is how it was typed. */
    private fun date(phrase: String, raw: String, today: LocalDate): Pair<LocalDate, Int>? {
        fun on(d: LocalDate) = d to 0
        when (phrase) {
            "today", "hom nay" -> return on(today)
            "tomorrow", "ngay mai" -> return on(today.plus(1, DateTimeUnit.DAY))
            "ngay mot" -> return on(today.plus(2, DateTimeUnit.DAY))
            // "mai" and "mốt" only as they are written: "Mai" is a name, "một" is one.
            "mai" -> return if (raw.endsWith("mai")) on(today.plus(1, DateTimeUnit.DAY)) else null
            "mot" -> return if (raw.endsWith("mốt")) on(today.plus(2, DateTimeUnit.DAY)) else null
            "chu nhat" -> return on(weekday(today, DayOfWeek.SUNDAY))
        }
        if (phrase.startsWith("thu ") && phrase.length == 5) return if ("thứ" in raw.lowercase()) on(weekday(today, DayOfWeek.entries[phrase.last().digitToInt() - 2])) else null
        WEEKDAYS.indexOf(phrase).takeIf { it >= 0 }?.let { return on(weekday(today, DayOfWeek.entries[it])) }
        AHEAD.matchEntire(phrase)?.let { m -> return span(m.groupValues[1].toInt(), m.groupValues[2], today)?.let(::on) }
        ISO.matchEntire(phrase)?.let { m -> return monthDay(m.groupValues[3], m.groupValues[2].toInt(), m.groupValues[1], today) }
        SLASHED.matchEntire(phrase)?.let { m -> return monthDay(m.groupValues[1], m.groupValues[2].toInt(), m.groupValues[3], today) }
        WRITTEN.matchEntire(phrase)?.let { m -> return monthDay(m.groupValues[1], m.groupValues[2].toInt(), m.groupValues[3], today) }
        DAY_MONTH.matchEntire(phrase)?.let { m -> return monthDay(m.groupValues[1], MONTHS.indexOf(m.groupValues[2].take(3)) + 1, m.groupValues[3], today) }
        MONTH_DAY.matchEntire(phrase)?.let { m -> return monthDay(m.groupValues[2], MONTHS.indexOf(m.groupValues[1].take(3)) + 1, m.groupValues[3], today) }
        DAY_ONLY.matchEntire(phrase)?.let { m ->
            val day = m.groupValues[1].toInt().takeIf { it in 1..31 } ?: return null
            val here = Steps.date(today.year, today.month.ordinal + 1, day)
            val next = if (here >= today) here else LocalDate(today.year, today.month, 1).plus(1, DateTimeUnit.MONTH).let { Steps.date(it.year, it.month.ordinal + 1, day) }
            return next to day
        }
        return null
    }

    /** The next time there is such a day, from the year given or this one. */
    private fun monthDay(day: String, month: Int, year: String, today: LocalDate): Pair<LocalDate, Int>? {
        val first = maxOf(year.toIntOrNull() ?: today.year, today.year)
        if (first > 9990) return null
        return (first..first + 8).firstNotNullOfOrNull { y -> Stamp.date(y * 10_000 + month * 100 + day.toInt())?.takeIf { it >= today } }?.let { it to 0 }
    }

    private fun weekday(today: LocalDate, day: DayOfWeek): LocalDate = today.plus((day.isoDayNumber - today.dayOfWeek.isoDayNumber + 7) % 7, DateTimeUnit.DAY)
}

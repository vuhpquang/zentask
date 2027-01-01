package com.vuhpquang.zentask.subs

import com.vuhpquang.zentask.model.PayCard
import com.vuhpquang.zentask.model.Sub
import com.vuhpquang.zentask.model.SubPayment
import com.vuhpquang.zentask.model.SubPerson
import com.vuhpquang.zentask.model.SubTerm
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The page of the approved canvas (direction C), Thursday 14 January 2027, with its own numbers. */
class SubBoardTest {
    private val today = 20270114
    private val visa = PayCard(id = "visa", name = "Visa gold", expires = 202701)
    private val made = morning(20270102)

    private fun sub(id: String, name: String, card: String? = null) = Sub(id = id, name = name, createdAt = made, cardId = card)

    private val subs = listOf(
        sub("internet", "Internet"), sub("figma", "Figma", "visa"), sub("notion", "Notion", "visa").copy(trialEnds = 20270116),
        sub("duolingo", "Duolingo", "visa").copy(createdAt = morning(20260901)), sub("netflix", "Netflix", "visa"), sub("icloud", "iCloud+ 2 TB", "visa"), sub("gym", "Gym"),
        sub("claude", "Claude"), sub("spotify", "Spotify"), sub("youtube", "YouTube Premium"), sub("jetbrains", "JetBrains"), sub("office", "Office 365"),
        sub("canva", "Canva Pro", "visa").copy(cancelledOn = 20270105, usableUntil = 20270202), sub("medium", "Medium").copy(cancelledOn = 20261120, usableUntil = 20261208),
    )
    private val terms = listOf(
        term(20270112, 275_000, pays = SubTerm.HAND, sub = "internet"), term(20261213, 1_500, currency = "USD", sub = "figma"), term(20270116, 1_000, currency = "USD", sub = "notion"),
        term(20260917, 89_000, sub = "duolingo"), term(20240314, 180_000, sub = "netflix"), term(20251014, 220_000, sub = "netflix"), term(20270114, 260_000, sub = "netflix"),
        term(20270118, 249_000, sub = "icloud"), term(20270120, 450_000, every = 4, unit = SubTerm.WEEK, pays = SubTerm.HAND, sub = "gym"), term(20270122, 2_000, currency = "USD", sub = "claude"),
        term(20270125, 59_000, sub = "spotify"), term(20270128, 149_000, sub = "youtube"), term(20270309, 16_900, unit = SubTerm.YEAR, currency = "USD", sub = "jetbrains"),
        term(20270620, 1_499_000, unit = SubTerm.YEAR, sub = "office"), term(20260202, 120_000, sub = "canva"), term(20260108, 130_000, sub = "medium"),
    )
    private val people = listOf(
        SubPerson(id = "minh", subId = "netflix", name = "Minh", paidUntil = 20270114), SubPerson(id = "lan", subId = "netflix", name = "Lan", paidUntil = 20261114),
        SubPerson(id = "hung", subId = "netflix", name = "Hùng", paidUntil = 20270414),
    ) + (1..4).map { SubPerson(id = "y$it", subId = "youtube", name = "Y$it", paidUntil = 20270128) }
    private val payments = listOf(payment(20270113, SubPayment.FAILED, sub = "figma"))

    private fun data(rates: List<com.vuhpquang.zentask.model.ExchangeRate> = listOf(rate("USD", "26000", 20270114))) =
        SubData(subs, terms, payments, people, listOf(visa), rates)

    private fun board(data: SubData = data(), prefs: SubPrefs = SubPrefs(), on: Int = today) = SubBoard.build(data, prefs, day(on), VN)

    @Test
    fun theFourGroupsInTheirOrder() {
        val b = board()
        assertEquals(listOf("Internet", "Figma", "Notion", "Duolingo"), b.needs.map { it.sub.name })
        assertEquals(listOf(SubNeed.LATE, SubNeed.FAILED, SubNeed.TRIAL, SubNeed.ASK), b.needs.map { it.need })
        assertEquals(listOf("Visa gold"), b.cards.map { it.card.name })
        assertEquals(5, b.needsCount)
        assertEquals(listOf("Netflix", "iCloud+ 2 TB", "Gym"), b.soon.map { it.sub.name })
        assertEquals(listOf("Claude", "Spotify", "YouTube Premium", "JetBrains", "Office 365"), b.later.map { it.sub.name })
        assertEquals(listOf("Canva Pro", "Medium"), b.cancelled.map { it.sub.name })
    }

    @Test
    fun whatTheRowsSay() {
        val b = board()
        fun line(name: String) = b.all.single { it.sub.name == name }.line
        assertEquals("2 days late", line("Internet"))
        assertEquals("Charge failed Wed 13 Jan", line("Figma"))
        assertEquals("Free until Sat 16 Jan", line("Notion"))
        assertEquals("Still using it?", line("Duolingo"))
        assertEquals("Paid today", line("Netflix"))
        assertEquals("Mon 18 Jan", line("iCloud+ 2 TB"))
        assertEquals("Usable until Tue 2 Feb", line("Canva Pro"))
        assertEquals("Ended 8 Dec", line("Medium"))
        val card = b.cards.single()
        assertEquals("Expires 31 Jan", card.line)
        assertEquals(5, card.toMove.size, "Figma, Notion, Duolingo, Netflix, iCloud; a cancelled one doesn't have to move")
        val netflix = b.soon.first()
        assertEquals(listOf<Any?>("260,000 ₫", null, "65,000 ₫"), listOf(netflix.price.text, netflix.homeText, netflix.partText))
        assertEquals(SubSign.CHECK, netflix.sign)
        val claude = b.later.first()
        assertEquals(listOf<Any?>("20 USD", "≈ 520,000 ₫", null), listOf(claude.price.text, claude.homeText, claude.partText))
        assertEquals(SubSign.REPEAT, claude.sign)
        assertEquals(SubSign.RING, b.soon.last().sign)
        assertEquals("C", claude.letter)
        assertTrue(claude.tone in com.vuhpquang.zentask.habits.HabitIcons.TONES)
    }

    @Test
    fun theLineAboveAddsUp() {
        val t = board().totals
        assertEquals("≈ 2,657,000 ₫", t.month.text)
        assertEquals("≈ 31,885,000 ₫", t.year.text)
        assertEquals("≈ 2,062,000 ₫", t.left.text)
        assertEquals(2_061_800, t.left.amount, "the sum underneath is kept in whole đồng")
    }

    @Test
    fun withEverythingInDongNoRateShows() {
        val vnd = SubData(subs, terms.filter { it.currency == "VND" }, emptyList(), people, emptyList(), emptyList())
        val b = board(vnd)
        assertFalse(b.totals.month.approx)
        assertFalse("≈" in b.totals.month.text + b.totals.year.text + b.totals.left.text)
        assertTrue(b.all.all { it.homeText == null })
        assertFalse(b.totals.foreign)
        assertTrue(board().totals.foreign)
    }

    @Test
    fun withNoRateTheAmountStaysInItsOwnCurrency() {
        val t = board(data(rates = emptyList())).totals
        // Figma 15 and Claude 20 a month, JetBrains 169 a year.
        assertEquals(listOf(Money(58_900, "USD")), t.year.missing)
        assertEquals("1,380,891 ₫ + 49.08 USD", t.month.text)
        assertFalse(t.month.approx)
        assertNull(board(data(rates = emptyList())).all.single { it.sub.id == "claude" }.homeText)
        val typed = board(data(rates = emptyList()), SubPrefs(rates = mapOf("USD" to "26000"))).totals
        assertEquals("≈ 2,657,000 ₫", typed.month.text)
    }

    @Test
    fun yearlyPlansAreSpreadButWhatIsLeftIsNot() {
        val d = SubData(listOf(sub("o", "Office")), listOf(term(20270120, 1_200_000, unit = SubTerm.YEAR, sub = "o")), emptyList(), emptyList(), emptyList(), emptyList())
        val t = board(d).totals
        assertEquals(listOf(100_000L, 1_200_000L, 1_200_000L), listOf(t.month.amount, t.year.amount, t.left.amount))
    }

    @Test
    fun theMonthSummary() {
        val t = board().totals
        // December: Netflix 220,000 shared by 4, Duolingo, Figma 15 USD at the only rate there is.
        assertEquals(55_000L + 89_000 + 390_000 + 120_000, t.spent(202612).amount)
        assertEquals(120_000L + 65_000, t.spent(202701).amount, "Canva on the 2nd, before it was cancelled, and Netflix today")
        assertEquals(listOf("Netflix"), t.rises(202701).map { it.sub.name })
        assertEquals("220,000 → 260,000 ₫", t.rises(202701).single().text)
        assertTrue(t.rises(202612).isEmpty())
        val feb = t.toPay(202702)
        assertEquals(9, feb.count, "a trial counts nothing until it ends")
        assertEquals("≈ 2,127,000 ₫", feb.total.text)
    }

    @Test
    fun aRateOrAnotherPeriodIsNoRise() {
        fun rises(vararg t: SubTerm) = board(SubData(listOf(sub("s", "S")), t.toList(), emptyList(), emptyList(), emptyList(), listOf(rate("USD", "25000", 20261201), rate("USD", "27000", 20270101)))).totals.rises(202701)
        assertTrue(rises(term(20261201, 2_000, currency = "USD")).isEmpty())
        assertTrue(rises(term(20261201, 20_000), term(20270101, 200_000, unit = SubTerm.YEAR)).isEmpty())
        assertTrue(rises(term(20261201, 20_000), term(20270101, 15_000)).isEmpty())
        assertTrue(rises(term(20261201, 20_000), term(20270101, 2_000, currency = "USD")).isEmpty())
        assertEquals(1, rises(term(20261101, 20_000), term(20261201, unit = SubTerm.NONE), term(20270101, 25_000)).size, "a pause in between doesn't hide it")
    }

    @Test
    fun stillUsingItComesThreeDaysBeforeOnceTheTimeIsUp() {
        fun need(on: Int, kept: Int? = null, ask: Int? = null, prefs: SubPrefs = SubPrefs(), every: Int = 1, from: Int = 20260917): SubNeed? {
            val s = Sub(id = "d", name = "D", createdAt = morning(20260917), keptOn = kept, askEvery = ask)
            return board(SubData(listOf(s), listOf(term(from, every = every, sub = "d")), emptyList(), emptyList(), emptyList(), emptyList()), prefs, on).all.single().need
        }
        assertNull(need(20261213), "not yet three months")
        assertEquals(SubNeed.ASK, need(20270114))
        assertNull(need(20270113), "four days before")
        assertEquals(SubNeed.ASK, need(20270116))
        assertNull(need(20270117), "the day itself: too late to save it")
        assertNull(need(20270114, kept = 20270114))
        assertNull(need(20270315, kept = 20270114))
        assertEquals(SubNeed.ASK, need(20270414, kept = 20270114))
        assertNull(need(20270114, ask = 0))
        assertNull(need(20270114, prefs = SubPrefs(askEvery = 0)))
        assertEquals(SubNeed.ASK, need(20270114, ask = 1, prefs = SubPrefs(askEvery = 0)))
        // A yearly plan: once, 30 days before.
        assertNull(need(20270817, every = 12))
        assertEquals(SubNeed.ASK, need(20270818, every = 12))
        assertNull(need(20270916, every = 12, kept = 20270818, ask = 1))
    }

    @Test
    fun aTrialAsksOnceAndThenBecomesANormalOne() {
        fun row(on: Int, kept: Int? = null, prefs: SubPrefs = SubPrefs(), remind: String? = null) = board(
            SubData(listOf(Sub(id = "n", name = "N", createdAt = made, trialEnds = 20270116, keptOn = kept, trialRemind = remind)), listOf(term(20270116, sub = "n")), emptyList(), emptyList(), emptyList(), emptyList()), prefs, on,
        ).all.single()
        assertNull(row(20270112).need)
        assertEquals("Free until Sat 16 Jan", row(20270112).line)
        assertEquals(SubNeed.TRIAL, row(20270113).need)
        assertEquals(SubNeed.TRIAL, row(20270109, remind = "7@09:00").need, "asked as early as its own reminder")
        assertEquals(SubNeed.TRIAL, row(20270111, prefs = SubPrefs(trialRemind = "5@20:00")).need)
        assertNull(row(20270114, kept = 20270114).need)
        assertEquals("Paid today", row(20270116).line)
        assertFalse(row(20270116).trial)
        assertEquals(0, board(SubData(listOf(Sub(id = "n", trialEnds = 20270116)), listOf(term(20270116, sub = "n")), emptyList(), emptyList(), emptyList(), emptyList()), on = 20270114).totals.year.amount)
    }

    @Test
    fun paidEarlyMovesTheRowToItsNextDate() {
        val d = SubData(listOf(sub("c", "Claude")), listOf(term(20270122, sub = "c")), listOf(payment(20270122, SubPayment.PAID, today, sub = "c")), emptyList(), emptyList(), emptyList())
        val row = board(d).later.single()
        assertEquals(20270222, row.due)
        assertEquals(0, board(d).totals.left.amount)
    }

    @Test
    fun cardsAreSaidThirtyDaysBeforeAndAfterTheyExpired() {
        fun cards(on: Int, card: PayCard = visa) = board(SubData(listOf(sub("c", "C", "visa")), listOf(term(20270125, sub = "c")), emptyList(), emptyList(), listOf(card), emptyList()), on = on).cards
        assertTrue(cards(20261231).isEmpty())
        assertEquals("Expires 31 Jan", cards(20270101).single().line)
        assertEquals("Expired 31 Jan", cards(20270201).single().line)
        assertTrue(cards(20270201, visa.copy(archived = true)).isEmpty())
        assertTrue(cards(20270201, visa.copy(expires = null)).isEmpty())
        assertTrue(cards(20270201, visa.copy(expires = 202713)).isEmpty())
    }

    @Test
    fun detailsOfASharedOne() {
        val d = SubDetails.of(data(), SubPrefs(), day(today), VN, "netflix")!!
        assertEquals("260,000 ₫ · monthly", d.plan)
        assertEquals("65,000 ₫", d.row.partText)
        assertEquals(20270214 to 31, d.next to d.nextDays)
        assertEquals(listOf("180,000 ₫" to "Mar 2024", "220,000 ₫" to "Oct 2025", "260,000 ₫" to "Jan 2027"), d.prices.map { it.price.text to it.since })
        assertEquals(listOf(20270114, 20261214, 20261114), d.payments.take(3).map { it.due })
        assertEquals(35, d.payments.size)
        assertEquals("Visa gold", d.card?.name)
        assertEquals("1 day before, 09:00", d.remind)
        // Lan's two parts are December's (220,000) and January's (260,000).
        assertEquals(listOf("Hùng" to "Paid to 14 Apr", "Lan" to "Owes 120,000 ₫", "Minh" to "Paid to 14 Jan"), d.people.map { it.person.name to it.line })
        assertEquals(listOf(false, true, false), d.people.map { it.owes.isNotEmpty() })
        assertEquals("65,000 ₫", d.month.text)
        val figma = SubDetails.of(data(), SubPrefs(), day(today), VN, "figma")!!
        assertEquals("≈ 390,000 ₫", figma.month.text)
        assertEquals("1 week before, 09:00", SubDetails.of(data(), SubPrefs(), day(today), VN, "office")!!.remind)
        assertNull(SubDetails.of(data(), SubPrefs(renewalDays = SubPrefs.OFF), day(today), VN, "gym")!!.remind)
        assertNull(SubDetails.of(data(), SubPrefs(), day(today), VN, "nope"))
    }

    @Test
    fun nothingAtAll() {
        val b = board(SubData(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList()))
        assertTrue(b.isEmpty)
        assertEquals("0 ₫", b.totals.month.text)
        // A record whose price hasn't arrived yet is still on the page.
        val half = board(SubData(listOf(sub("x", "X")), emptyList(), emptyList(), emptyList(), emptyList(), emptyList()))
        assertEquals(listOf("X"), half.later.map { it.sub.name })
        assertEquals("No date", half.later.single().line)
    }
}

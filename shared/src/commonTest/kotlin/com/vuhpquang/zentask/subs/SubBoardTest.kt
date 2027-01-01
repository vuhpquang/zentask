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
        term(20270112, 275_000, pays = SubTerm.HAND, sub = "internet"), term(20261213, 390_000, sub = "figma"), term(20270116, 260_000, sub = "notion"),
        term(20260917, 89_000, sub = "duolingo"), term(20240314, 180_000, sub = "netflix"), term(20251014, 220_000, sub = "netflix"), term(20270114, 260_000, sub = "netflix"),
        term(20270118, 249_000, sub = "icloud"), term(20270120, 450_000, every = 4, unit = SubTerm.WEEK, pays = SubTerm.HAND, sub = "gym"), term(20270122, 520_000, sub = "claude"),
        term(20270125, 59_000, sub = "spotify"), term(20270128, 149_000, sub = "youtube"), term(20270309, 4_394_000, unit = SubTerm.YEAR, sub = "jetbrains"),
        term(20270620, 1_499_000, unit = SubTerm.YEAR, sub = "office"), term(20260202, 120_000, sub = "canva"), term(20260108, 130_000, sub = "medium"),
    )
    private val people = listOf(
        SubPerson(id = "minh", subId = "netflix", name = "Minh", paidUntil = 20270114), SubPerson(id = "lan", subId = "netflix", name = "Lan", paidUntil = 20261114),
        SubPerson(id = "hung", subId = "netflix", name = "Hùng", paidUntil = 20270414),
    ) + (1..4).map { SubPerson(id = "y$it", subId = "youtube", name = "Y$it", paidUntil = 20270128) }
    private val payments = listOf(payment(20270113, SubPayment.FAILED, sub = "figma"))

    private fun data(currency: String? = "VND") = SubData(currency, subs, terms, payments, people, listOf(visa))

    private fun one(sub: Sub, vararg terms: SubTerm, payments: List<SubPayment> = emptyList(), people: List<SubPerson> = emptyList(), cards: List<PayCard> = emptyList()) =
        SubData("VND", listOf(sub), terms.toList(), payments, people, cards)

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
        assertEquals(listOf<Any?>("260,000 ₫", "65,000 ₫"), listOf(netflix.amountText, netflix.partText))
        assertEquals(SubSign.CHECK, netflix.sign)
        val claude = b.later.first()
        assertEquals(listOf<Any?>("520,000 ₫", null), listOf(claude.amountText, claude.partText))
        assertEquals(SubSign.REPEAT, claude.sign)
        assertEquals(SubSign.RING, b.soon.last().sign)
        assertEquals("C", claude.letter)
        assertTrue(claude.tone in com.vuhpquang.zentask.habits.HabitIcons.TONES)
    }

    @Test
    fun theOneLineOfMoney() {
        val t = board().totals!!
        assertEquals("2.7M ₫ a month · 31.9M ₫ a year", t.line)
        assertEquals(listOf(2_657_057L, 31_884_689L, 2_061_800L), listOf(t.month, t.year, t.left).map { it / 1000 })
        assertEquals(0, t.withoutAmount)
    }

    @Test
    fun withoutACurrencyThereIsOnlyThatChoice() {
        val b = board(data(currency = null))
        assertNull(b.currency)
        assertTrue(b.isEmpty && b.needsCount == 0)
        assertNull(b.totals)
        assertNull(SubDetails.of(data(currency = null), SubPrefs(), day(today), VN, "netflix"))
        assertNull(SubSummary.of(data(currency = null), SubPrefs(), day(today), VN))
        assertEquals("VND", board().currency)
    }

    /** The same page with every amount taken away: the same groups, lines and signs, and no money anywhere. */
    @Test
    fun withoutAmountsThePageIsTheSame() {
        val bare = SubData("VND", subs, terms.map { it.copy(amount = null) }, payments, people, listOf(visa))
        val (with, without) = board() to board(bare)
        fun seen(b: SubBoard) = listOf(b.needs, b.soon, b.later, b.cancelled).map { g -> g.map { listOf(it.sub.name, it.need, it.line, it.due, it.sign) } }
        assertEquals(seen(with), seen(without))
        assertTrue(without.all.all { it.amount == null && it.amountText == null && it.partText == null })
        assertNull(without.totals!!.line)
        assertEquals(12, without.totals.withoutAmount)
        // One of them without: left out, and the rest still adds up.
        val t = board(SubData("VND", subs, terms.map { if (it.subId == "claude") it.copy(amount = null) else it }, payments, people, listOf(visa))).totals!!
        assertEquals("2.1M ₫ a month · 25.6M ₫ a year", t.line)
        assertEquals(1, t.withoutAmount)
        val d = SubDetails.of(bare, SubPrefs(), day(today), VN, "netflix")!!
        assertEquals("monthly", d.plan)
        assertEquals(listOf("Paid to 14 Apr", "Owes 2 payments", "Paid to 14 Jan"), d.people.map { it.line })
        assertTrue(d.prices.isEmpty() && d.monthText == null)
        assertEquals(35, d.payments.size)
    }

    @Test
    fun yearlyPlansAreSpreadButWhatIsLeftIsNot() {
        val t = board(one(sub("o", "Office"), term(20270120, 1_200_000, unit = SubTerm.YEAR, sub = "o"))).totals!!
        assertEquals(listOf(100_000L, 1_200_000L, 1_200_000L), listOf(t.month, t.year, t.left).map { it / 1000 })
        assertEquals("100,000 ₫ a month · 1.2M ₫ a year", t.line)
    }

    @Test
    fun totalsAreRoundedToWhatTheCurrencyShows() {
        fun line(code: String) = board(SubData(code, listOf(sub("x", "X")), listOf(term(20270120, sub = "x", unit = SubTerm.YEAR).copy(amount = 100_000)))).totals!!.line
        assertEquals("\$8.33 a month · \$100 a year", line("USD"))
        assertEquals("8.333 KWD a month · 100 KWD a year", line("KWD"))
        assertEquals("¥8 a month · ¥100 a year", line("JPY"))
    }

    @Test
    fun theMonthSummarySaysWhatRenewsBeforeTheMoney() {
        val s = SubSummary.of(data(), SubPrefs(), day(20270201), VN)!!
        assertEquals("10 renew in February", s.title)
        assertEquals(listOf("4 need you: Internet, Gym, Figma, Visa gold", "Netflix went up", "January 1.4M ₫ · December 654,000 ₫"), s.lines)
        assertEquals(
            listOf("Internet: 20 days late", "Gym: 12 days late", "Figma: Charge failed Wed 13 Jan", "Visa gold: Expired, 5 to move"), s.needs.map { "${it.name}: ${it.line}" },
        )
        assertTrue(s.needs.all { it.late })
        assertEquals(listOf("Internet" to "Fri 12 Feb", "Figma" to "Sat 13 Feb", "Netflix" to "Sun 14 Feb"), s.first.map { it.sub.name to it.day })
        assertEquals("220,000 → 260,000 ₫", s.rises.single().text)
        assertEquals(listOf("Internet", "Fri 12 Feb", "275,000 ₫"), s.renews.first().let { listOf(it.sub.name, it.day, it.amountText) })
        assertEquals(listOf("Netflix"), s.rises.map { it.sub.name })
        // Without amounts: the same without the money.
        val bare = SubSummary.of(SubData("VND", subs, terms.map { it.copy(amount = null) }, payments, people, listOf(visa)), SubPrefs(), day(20270201), VN)!!
        assertEquals(s.title, bare.title)
        assertEquals(s.lines.take(1), bare.lines)
        assertNull(bare.money)
        assertTrue(bare.rises.isEmpty())
        // A trial renews nothing yet; what was cancelled neither.
        assertFalse(SubSummary.of(data(), SubPrefs(), day(today), VN)!!.renews.any { it.sub.id in setOf("notion", "canva") })
        assertEquals("1 renews in January", SubSummary.of(one(sub("s", "S"), term(20270125)), SubPrefs(), day(today), VN)!!.title)
        assertEquals("Nothing renews in January", SubSummary.of(one(sub("s", "S"), term(20261210, unit = SubTerm.YEAR)), SubPrefs(), day(today), VN)!!.title)
        assertNull(SubSummary.of(one(sub("s", "S"), term(20270609)), SubPrefs(), day(today), VN))
    }

    @Test
    fun onlyAHigherPriceForTheSamePeriodWentUp() {
        fun rises(vararg t: SubTerm) = SubSummary.of(one(sub("s", "S"), *t), SubPrefs(), day(20270201), VN)!!.rises.map { it.text }
        assertTrue(rises(term(20261201, 20_000)).isEmpty())
        assertTrue(rises(term(20261201, 20_000), term(20270101, 200_000, unit = SubTerm.YEAR)).isEmpty())
        assertTrue(rises(term(20261201, 20_000), term(20270101, 15_000)).isEmpty())
        assertTrue(rises(term(20261201, null), term(20270101, 15_000)).isEmpty(), "a price given for the first time is no rise")
        assertEquals(listOf("20,000 → 25,000 ₫"), rises(term(20261101, 20_000), term(20261201, unit = SubTerm.NONE), term(20270101, 25_000)), "a pause in between doesn't hide it")
    }

    @Test
    fun stillUsingItComesThreeDaysBeforeOnceTheTimeIsUp() {
        fun need(on: Int, kept: Int? = null, ask: Int? = null, prefs: SubPrefs = SubPrefs(), every: Int = 1, from: Int = 20260917): SubNeed? {
            val s = Sub(id = "d", name = "D", createdAt = morning(20260917), keptOn = kept, askEvery = ask)
            return board(one(s, term(from, every = every, sub = "d")), prefs, on).all.single().need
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
            one(Sub(id = "n", name = "N", createdAt = made, trialEnds = 20270116, keptOn = kept, trialRemind = remind), term(20270116, sub = "n")), prefs, on,
        ).all.single()
        assertNull(row(20270112).need)
        assertEquals("Free until Sat 16 Jan", row(20270112).line)
        assertEquals(SubNeed.TRIAL, row(20270113).need)
        assertEquals(SubNeed.TRIAL, row(20270109, remind = "7@09:00").need, "asked as early as its own reminder")
        assertEquals(SubNeed.TRIAL, row(20270111, prefs = SubPrefs(trialRemind = "5@20:00")).need)
        assertNull(row(20270114, kept = 20270114).need)
        assertEquals("Paid today", row(20270116).line)
        assertFalse(row(20270116).trial)
        assertEquals(0, board(one(Sub(id = "n", trialEnds = 20270116), term(20270116, sub = "n")), on = 20270114).totals!!.year)
    }

    @Test
    fun paidEarlyMovesTheRowToItsNextDate() {
        val d = one(sub("c", "Claude"), term(20270122, sub = "c"), payments = listOf(payment(20270122, SubPayment.PAID, today, sub = "c")))
        val row = board(d).later.single()
        assertEquals(20270222, row.due)
        assertEquals(0, board(d).totals!!.left)
    }

    @Test
    fun cardsAreSaidThirtyDaysBeforeAndAfterTheyExpired() {
        fun cards(on: Int, card: PayCard = visa) = board(one(sub("c", "C", "visa"), term(20270125, sub = "c"), cards = listOf(card)), on = on).cards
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
        assertEquals(listOf("180,000 ₫" to "Mar 2024", "220,000 ₫" to "Oct 2025", "260,000 ₫" to "Jan 2027"), d.prices.map { it.text to it.since })
        assertEquals(listOf(20270114, 20261214, 20261114), d.payments.take(3).map { it.due })
        assertEquals(35, d.payments.size)
        assertEquals("Visa gold", d.card?.name)
        assertEquals("1 day before, 9:00", d.remind)
        // Lan's two parts are December's (220,000) and January's (260,000).
        assertEquals(listOf("Hùng" to "Paid to 14 Apr", "Lan" to "Owes 120,000 ₫", "Minh" to "Paid to 14 Jan"), d.people.map { it.person.name to it.line })
        assertEquals(listOf(false, true, false), d.people.map { it.owes })
        assertEquals(listOf("Paid to 14 Apr" to null, "Owes since Dec" to "120,000 ₫", "Paid to 14 Jan" to null), d.people.map { it.status to it.owed })
        assertEquals("Shared by 4", d.shared)
        assertEquals("65,000 ₫", d.monthText, "shared: what is the owner's in a month")
        assertEquals(listOf("Paid", "Paid"), d.payments.take(2).map { it.line })
        val figma = SubDetails.of(data(), SubPrefs(), day(today), VN, "figma")!!
        assertNull(figma.monthText, "monthly and alone: that is the price")
        assertEquals(listOf("Failed", "Paid"), figma.payments.map { it.line })
        val office = SubDetails.of(data(), SubPrefs(), day(today), VN, "office")!!
        assertEquals(listOf("7 days before, 9:00", "124,917 ₫"), listOf(office.remind, office.monthText))
        assertEquals("On the day, 9:00", SubDetails.of(data(), SubPrefs(renewalDays = SubPrefs.OFF), day(today), VN, "gym")!!.remind)
        assertNull(SubDetails.of(data(), SubPrefs(renewalDays = SubPrefs.OFF), day(today), VN, "netflix")!!.remind)
        assertNull(SubDetails.of(data(), SubPrefs(), day(today), VN, "nope"))
    }

    /** What the details say around the numbers, in the canvas's words. */
    @Test
    fun theWordsOfTheDetails() {
        fun d(id: String, on: Int = today, prefs: SubPrefs = SubPrefs()) = SubDetails.of(data(), prefs, day(on), VN, id)!!
        val netflix = d("netflix")
        assertEquals(listOf<String?>("Every month, pays itself", "Renews Sun 14 Feb", "in 31 days", null, "Every 3 months", "netflix.com"), netflix.run { listOf(subtitle, nextText, nextAway, open, asked, cancelHost) })
        assertEquals(listOf("Today", "14 Dec", "14 Nov"), netflix.payments.take(3).map { it.day })
        val gym = d("gym")
        assertEquals(listOf<String?>("Every 4 weeks, by hand", "Due Wed 20 Jan", "in 6 days", "Only me", null), gym.run { listOf(subtitle, nextText, nextAway, shared, cancelHost) })
        val internet = d("internet")
        assertEquals(listOf<String?>("2 days late, due Tue 12 Jan", "Then Fri 12 Feb", "in 29 days", "Every day until paid, 9:00"), internet.run { listOf(open, nextText, nextAway, remind) })
        assertEquals("1 day before, 9:00", d("internet", prefs = SubPrefs(dailyUntilPaid = false)).remind)
        assertEquals("2 late, since Tue 12 Jan", d("internet", on = 20270213).open)
        assertEquals("Charge failed Wed 13 Jan", d("figma").open)
        val notion = d("notion")
        assertEquals(listOf<String?>("Free trial", "Then every month", null, "Fri 15 Jan, 9:00"), notion.run { listOf(subtitle, nextText, nextAway, remind) })
        assertEquals(SubTrial(20270116, "Free until Sat 16 Jan", "2 days", 1 - 2.0 / 14, true), notion.trial)
        assertEquals("Tomorrow", d("notion", on = 20270115).trial!!.left)
        assertNull(d("notion", on = 20270116).trial)
        assertEquals("Usable until Tue 2 Feb", d("canva").subtitle)
    }

    @Test
    fun aKnownServiceBringsItsIconAndItsCancelPage() {
        fun of(name: String) = SubServices.of(name)?.name
        assertEquals(listOf<String?>("Netflix", "iCloud+", "YouTube Premium", "Office 365", "Internet", "Mobile plan", "Electricity"), listOf("Netflix Premium", "iCloud+ 2 TB", "youtube", "Microsoft 365 Family", "Cáp quang FPT", "Gói cước Viettel", "Tiền điện").map(::of))
        for (none in listOf("", "Netflixes", "Office rental", "Gymnastics club", "Claudette")) assertNull(of(none).takeIf { it != "Gym" || none != "" }, none)
        val rows = board().all.associateBy { it.sub.name }
        assertEquals(listOf<String?>("drive", "dumbbell", null), listOf("iCloud+ 2 TB", "Gym", "Netflix").map { rows[it]!!.iconId })
        assertEquals("pink", rows["Netflix"]!!.tone)
        // What was picked wins, the letter too.
        val picked = board(one(sub("g", "Gym").copy(iconId = SubLook.LETTER, tone = "gold"), term(20270120, sub = "g"))).all.single()
        assertEquals(listOf<String?>(null, "gold", "G"), listOf(picked.iconId, picked.tone, picked.letter))
        assertEquals("https://a.example/x", SubServices.cancelUrl(sub("n", "Netflix").copy(cancelUrl = "https://a.example/x")))
        // The host on screen is always the one that opens: whatever can be read in two ways is no link, also in a synced record.
        listOf(
            "https://netflix.com@evil.example/cancel", "https://netflix.com:pass@evil.example", "https://evil.example\\@netflix.com/", "https://evil.example\\.netflix.com",
            "https://netflix.com\u0000.evil.example", "https://netflix.com/a\nb", "https://netflix.com /x", "https://", "https:///netflix.com", "https://localhost",
            "https://netflix.com:port/x", "https://.netflix.com", "https://-a.com", "http://netflix.com", "javascript:alert(1)", "https://n\u0435tflix.com",
        ).forEach {
            assertEquals(null, SubServices.cancelUrl(sub("n", "Netflix").copy(cancelUrl = it)), it)
            assertEquals("", SubServices.host(it), it)
        }
        assertEquals("netflix.com", SubServices.host("https://www.Netflix.com:443/cancelplan?a=b@c#d"))
        assertEquals("a.example", SubServices.host("HTTPS://a.example?next=https://b.example/"))
        for (s in SubServices.START) {
            assertEquals(s.name, of(s.name))
            assertTrue(s.iconId == null || com.vuhpquang.zentask.habits.HabitIcons.byId(s.iconId) != null, s.name)
            assertTrue(s.cancelUrl == null || s.cancelUrl.startsWith("https://"), s.name)
        }
    }

    @Test
    fun nothingAtAll() {
        val b = board(SubData("VND", emptyList(), emptyList()))
        assertTrue(b.isEmpty)
        assertNull(b.totals!!.line)
        // A record whose dates haven't arrived yet is still on the page.
        val half = board(SubData("VND", listOf(sub("x", "X")), emptyList()))
        assertEquals(listOf("X"), half.later.map { it.sub.name })
        assertEquals("No date", half.later.single().line)
    }
}

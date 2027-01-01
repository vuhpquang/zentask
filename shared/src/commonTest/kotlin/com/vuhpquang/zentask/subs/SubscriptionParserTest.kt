package com.vuhpquang.zentask.subs

import com.vuhpquang.zentask.model.SubTerm
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SubscriptionParserTest {
    private val today = day(20270101) // a Friday

    private fun parse(text: String, currency: String = "VND", ignored: Set<Int> = emptySet()) = SubscriptionParser.parse(text, today, currency, ignored)

    /** name · price · how often · first date, and what is out of the ordinary. */
    private fun say(text: String, currency: String = "VND"): String = parse(text, currency).let { p ->
        listOfNotNull(
            p.name, p.amountText ?: p.foreign?.let { "$it?" } ?: "no price", SubText.period(p.every, p.unit), p.from.toString(),
            p.trialEnds?.let { "trial" }, p.pays.takeIf { it == SubTerm.HAND },
        ).joinToString(" · ")
    }

    @Test
    fun theLinesOfTheSpec() {
        assertEquals("Netflix · 260,000 ₫ · monthly · 20270114", say("Netflix 260k ngày 14 hằng tháng"))
        assertEquals("Netflix · no price · monthly · 20270114", say("Netflix ngày 14 hằng tháng"))
        assertEquals("Claude · \$20? · monthly · 20270103", say("Claude \$20 monthly on the 3rd"))
        assertEquals("Adobe · 1,200,000 ₫ · yearly · 20270320", say("Adobe 1tr2 mỗi năm 20/3"))
        assertEquals("Office 365 · 1,499,000 ₫ · yearly · 20270101", say("Office 365 1.499.000đ hằng năm"))
        assertEquals("Gym · 450,000 ₫ · every 4 weeks · 20270101 · hand", say("Gym 450k every 4 weeks by hand"))
        assertEquals("Spotify · 59,000 ₫ · monthly · 20270120 · trial", say("Spotify free until 20/1 then 59k"))
    }

    @Test
    fun theSameInOtherWords() {
        for ((text, want) in listOf(
            "Netflix 260k on the 14th every month" to "Netflix · 260,000 ₫ · monthly · 20270114",
            "netflix 260.000đ/tháng ngày 14" to "netflix · 260,000 ₫ · monthly · 20270114",
            "Netflix 260 nghìn mỗi tháng từ 14/1" to "Netflix · 260,000 ₫ · monthly · 20270114",
            "Netflix 260,000 VND per month from 14 Jan" to "Netflix · 260,000 ₫ · monthly · 20270114",
            "Adobe 1,5 triệu hằng năm ngày 20 tháng 3" to "Adobe · 1,500,000 ₫ · yearly · 20270320",
            "Internet 275k hàng tháng tự trả" to "Internet · 275,000 ₫ · monthly · 20270101 · hand",
            "Điện 3 tháng một lần 500k" to "Điện · 500,000 ₫ · every 3 months · 20270101",
            "Gym 450k mỗi 4 tuần trả tay mai" to "Gym · 450,000 ₫ · every 4 weeks · 20270102 · hand",
            "VPN 100k quarterly tomorrow" to "VPN · 100,000 ₫ · every 3 months · 20270102",
            "Báo 30k hằng tuần thứ 2" to "Báo · 30,000 ₫ · weekly · 20270104",
            "Notion dùng thử đến 16/1" to "Notion · no price · monthly · 20270116 · trial",
            "Notion miễn phí 2 tuần rồi 250k" to "Notion · 250,000 ₫ · monthly · 20270115 · trial",
            "Rent 31" to "Rent 31 · no price · monthly · 20270101",
            "Netflix, 260 ngàn đồng, 1 tháng, từ 14/1" to "Netflix · 260,000 ₫ · monthly · 20270114",
            "iCloud 249k một tháng" to "iCloud · 249,000 ₫ · monthly · 20270101",
            "Rent 5tr on the 1st of every month" to "Rent · 5,000,000 ₫ · monthly · 20270101",
            "Internet by hand, next on day 3" to "Internet · no price · monthly · 20270103 · hand",
        )) assertEquals(want, say(text), text)
    }

    @Test
    fun withDollarsPicked() {
        for ((text, want) in listOf(
            "Claude \$20 monthly on the 3rd" to "Claude · \$20 · monthly · 20270103",
            "Claude 20 usd hàng tháng ngày 3" to "Claude · \$20 · monthly · 20270103",
            "Claude 20\$/month" to "Claude · \$20 · monthly · 20270101",
            "Claude USD 20" to "Claude · \$20 · monthly · 20270101",
            "Claude 20 đô mỗi tháng ngày 3" to "Claude · \$20 · monthly · 20270103",
            "JetBrains \$169 yearly on March 9" to "JetBrains · \$169 · yearly · 20270309",
            "Domain \$1,200.50 annually 2027-05-02" to "Domain · \$1,200.50 · yearly · 20270502",
            "Notion 7 days free then \$10 monthly" to "Notion · \$10 · monthly · 20270108 · trial",
            "Notion free trial until Jan 16 \$10" to "Notion · \$10 · monthly · 20270116 · trial",
            "iCloud+ 9.99 monthly" to "iCloud+ · \$9.99 · monthly · 20270101",
            "Netflix 260k đồng ngày 14" to "Netflix · 260k đồng? · monthly · 20270114",
            "Netflix 260.000đ/tháng" to "Netflix · 260.000đ? · monthly · 20270101",
        )) assertEquals(want, say(text, "USD"), text)
        assertEquals("Grab · S\$15 · monthly · 20270101", say("Grab \$15", "SGD"))
        assertEquals("Grab · US\$15? · monthly · 20270101", say("Grab US\$15", "SGD"))
    }

    @Test
    fun anotherCurrencyIsSaidAndNeverTaken() {
        for ((text, want) in listOf(
            "Claude 20 usd hàng tháng ngày 3" to "Claude · 20 usd? · monthly · 20270103",
            "iCloud+ 9.99€ monthly" to "iCloud+ · 9.99€? · monthly · 20270101",
            "Notion dùng thử đến 16/1 sau đó \$10" to "Notion · \$10? · monthly · 20270116 · trial",
            "Claude 20 đô mỗi tháng" to "Claude · 20 đô? · monthly · 20270101",
            "WeChat 30 tệ" to "WeChat · 30 tệ? · monthly · 20270101",
            "Claude \$1.2k yearly" to "Claude · \$1.2k? · yearly · 20270101",
            "Claude 520000 \$20" to "Claude 520000 · \$20? · monthly · 20270101",
            "Claude \$20 520k" to "Claude \$20 · 520,000 ₫ · monthly · 20270101",
            "Combo 3 đồ ăn" to "Combo 3 đồ ăn · no price · monthly · 20270101",
        )) assertEquals(want, say(text), text)
        val p = parse("Claude \$20 monthly")
        assertEquals(listOf(SubscriptionDraftText.Kind.FOREIGN to "\$20", SubscriptionDraftText.Kind.REPEAT to "monthly"), p.tokens.map { it.kind to it.label })
        assertEquals("\$20 isn't in ₫", p.foreignText)
        assertEquals("How much is \$20 in ₫?", p.foreignQuestion)
        assertEquals("Claude" to null, p.draft()!!.let { it.name to it.plan.amount }, "the rest is kept")
        // Dismissed, it is a part of the name like any other word.
        assertEquals("Claude \$20" to null, parse("Claude \$20 monthly", ignored = setOf(7)).let { it.name to it.foreign })
    }

    @Test
    fun namesWithNumbersStayNames() {
        assertEquals("Office 365 · no price · monthly · 20270101", say("Office 365"))
        assertEquals("365 · 99,000 ₫ · monthly · 20270101", say("365 99k"))
        assertEquals("1Password · 75,000 ₫ · monthly · 20270101", say("1Password 75k"))
        assertEquals("Data 4G · 90,000 ₫ · monthly · 20270101", say("Data 4G 90k"))
        assertEquals("Gói 100k · 90,000 ₫ · monthly · 20270101", say("Gói 100k 90k"), "the last one is the price")
        assertEquals("FPT Play · 260,000 ₫ · monthly · 20270101", say("FPT Play 260000"))
        assertEquals("Windows 11 · 1,499,000 ₫ · yearly · 20270101", say("Windows 11 1,499,000 yearly"))
        assertEquals("Netflix 4K · 260,000 ₫ · monthly · 20270101", say("Netflix 4K 260k"))
        assertEquals("Netflix 4K · no price · monthly · 20270101", say("Netflix 4K"), "not 4,000")
        assertEquals("The Daily · 50,000 ₫ · yearly · 20270101", say("The Daily 50k yearly"), "the last one counts")
        assertEquals("Sunday Times · 50,000 ₫ · monthly · 20270114", say("Sunday Times 50k ngày 14"))
        assertEquals("Một Thế Giới · 50,000 ₫ · monthly · 20270101", say("Một Thế Giới 50k"))
        assertEquals("Mai Linh · 50,000 ₫ · monthly · 20270101", say("Mai Linh 50k"))
    }

    @Test
    fun theDayIsKeptForShorterMonths() {
        val p = parse("Rent 5tr ngày 31 hằng tháng")
        assertEquals(20270131 to 31, p.from to p.plan.day)
        val feb = SubscriptionParser.parse("Rent 5tr ngày 31 hằng tháng", day(20270205), "VND")
        assertEquals(20270228 to 31, feb.from to feb.plan.day)
        assertEquals(20270114, SubscriptionParser.parse("Netflix 260k ngày 14", day(20270114), "VND").from, "today counts")
        assertEquals(20280101, parse("Domain 300k yearly 1/1/2028").from)
        assertEquals(20280229, SubscriptionParser.parse("X 1k yearly 29/2", day(20270301), "VND").from, "the next one there is")
    }

    @Test
    fun washedWordsCanBeTakenBack() {
        val text = "Gym 450k every 4 weeks by hand"
        val p = parse(text)
        assertEquals(listOf("450k", "every 4 weeks", "by hand"), p.tokens.map { text.substring(it.start, it.end) })
        assertEquals(listOf(SubscriptionDraftText.Kind.AMOUNT, SubscriptionDraftText.Kind.REPEAT, SubscriptionDraftText.Kind.PAYS), p.tokens.map { it.kind })
        val back = parse(text, ignored = setOf(p.tokens[1].start))
        assertEquals("Gym every 4 weeks", back.name)
        assertEquals("monthly", SubText.period(back.every, back.unit))
        val trial = "Spotify free until 20/1 then 59k"
        assertEquals(listOf("free until 20/1 then", "59k"), parse(trial).tokens.map { trial.substring(it.start, it.end) })
    }

    @Test
    fun whatIsMissingIsNotGuessed() {
        // A pasted page is no line: nothing is looked for in it.
        for (page in listOf("Netflix 1" + ".000".repeat(20_000), "Netflix monthly ".repeat(5_000))) assertTrue(parse(page).tokens.isEmpty())
        assertNull(parse("Netflix 0k").amount)
        assertEquals("", parse("").name)
        assertEquals("", parse("260k").name)
        assertNull(parse("260k").draft())
        val d = parse("Netflix 260k").draft()!!
        assertEquals(listOf<Any?>("Netflix", 260_000_000L, 20270101), listOf(d.name, d.plan.amount, d.from))
        assertEquals(SubDraft("Netflix", SubPlan(null, day = 1), 20270101), parse("Netflix").draft(), "complete without an amount")
    }

    @Test
    fun cardNumbersAreRefused() {
        for (text in listOf("Netflix 4111 1111 1111 1111 260k", "Netflix 4111111111111111", "Netflix 5500-0000-0000-0004 monthly")) {
            assertTrue(parse(text).cardNumber, text)
            assertNull(parse(text).draft(), text)
        }
        for (text in listOf("Internet 0901 234 567 1.499.000", "Office 365 1.499.000đ", "Domain 300k 2027-05-02")) assertFalse(parse(text).cardNumber, text)
        assertTrue(CardName.isNumber("Visa 4111") && CardName.isNumber("41 11") && CardName.isNumber("4.1-1 1"))
        assertFalse(CardName.isNumber("Visa 365") || CardName.isNumber("TP Bank 12 - 7") || CardName.isNumber("2 cards, 24 months, 1"))
    }
}

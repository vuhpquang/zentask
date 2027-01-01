package com.vuhpquang.zentask.subs

import com.vuhpquang.zentask.model.SubPerson
import com.vuhpquang.zentask.model.SubTerm
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AmountsTest {
    @Test
    fun amountsReadAsPeopleWriteThem() {
        assertEquals("260,000 ₫", AmountText.show(260_000_000, "VND"))
        assertEquals("\$20", AmountText.show(20_000, "USD"))
        assertEquals("\$9.99", AmountText.show(9_990, "USD"))
        assertEquals("\$9.90", AmountText.show(9_900, "USD"))
        assertEquals("€1,200.05", AmountText.show(1_200_050, "EUR"))
        assertEquals("¥1,250", AmountText.show(1_250_000, "JPY"))
        assertEquals("1.250 KWD", AmountText.show(1_250, "KWD"))
        assertEquals("0 ₫", AmountText.show(0, "VND"))
        assertEquals("129 kr", AmountText.show(129_000, "SEK"))
    }

    @Test
    fun anotherCurrencyAndBackChangesNoNumber() {
        for (amount in listOf(260_000_000L, 9_990L, 1_250L, AmountText.MAX)) for (code in listOf("VND", "USD", "KWD", "JPY")) {
            assertEquals(amount / 1000.0, AmountText.number(amount, code).replace(",", "").toDouble(), "$amount $code")
        }
        assertEquals("\$260,000", AmountText.show(260_000_000, "USD"))
        assertEquals("9.99 ₫", AmountText.show(9_990, "VND"))
    }

    @Test
    fun typedAmounts() {
        fun vnd(s: String) = AmountText.read(s, "VND")?.let { it / 1000 }
        for ((text, want) in listOf(
            "260k" to 260_000L, "260 K" to 260_000L, "1tr2" to 1_200_000L, "1tr25" to 1_250_000L, "1tr250" to 1_250_000L, "1,5tr" to 1_500_000L, "2 triệu" to 2_000_000L,
            "1.499.000" to 1_499_000L, "1,499,000" to 1_499_000L, "392,500" to 392_500L, "59.000đ" to 59_000L, "59 nghìn" to 59_000L, "260000" to 260_000L, "12.5k" to 12_500L,
            " 260.000 ₫ " to 260_000L, "260k VND" to 260_000L, "50 ngàn đồng" to 50_000L,
        )) assertEquals(want, vnd(text), text)
        fun usd(s: String) = AmountText.read(s, "USD")
        for ((text, want) in listOf(
            "20" to 20_000L, "9.99" to 9_990L, "9,99" to 9_990L, "9.9" to 9_900L, "1,200" to 1_200_000L, "1,200.50" to 1_200_500L, "1.200,50" to 1_200_500L,
            "$20" to 20_000L, "1.2k" to 1_200_000L, "US$ 20" to 20_000L, "20 usd" to 20_000L, "20 đô" to 20_000L,
        )) assertEquals(want, usd(text), text)
        assertEquals(1_250, AmountText.read("1.250", "KWD"))
        for (bad in listOf("", "abc", "0", "-5", "1.2.3", "1.5", "12,34,567", "99999999999", "1tr2tr", "k", "đ")) assertNull(vnd(bad), bad)
        assertNull(usd("9.999.9"))
        assertNull(usd("9.9995"), "finer than a cent")
        assertEquals(9_999_999_999L, vnd("9999999999"))
        assertNull(vnd("10000000000"), "over the limit")
        assertNull(vnd("1" + ".000".repeat(20_000)), "a whole page pasted")
    }

    @Test
    fun anotherCurrencysSignIsNoAmount() {
        for (text in listOf("$10", "10 usd", "10$", "€9.99", "10 đô", "10 tệ", "s$15")) assertNull(AmountText.read(text, "VND"), text)
        for (text in listOf("260k đ", "us$10", "a$10", "10 eur")) assertNull(AmountText.read(text, "SGD"), text)
        // A bare "$" is whichever dollar was picked, "¥" a yen or a yuan, and a currency's own code always fits.
        for (code in listOf("SGD", "AUD", "USD")) assertEquals(15_000, AmountText.read("$15", code), code)
        for (code in listOf("JPY", "CNY")) assertEquals(1_500_000, AmountText.read("¥1500", code), code)
        assertEquals(100_000, AmountText.read("100 php", "PHP"))
    }

    /** Whatever an amount is shown as can be typed back into its field. */
    @Test
    fun everySignIsReadBack() {
        for (code in CurrencyNames.BEFORE.keys + CurrencyNames.AFTER.keys + "KWD" + "CHF") assertEquals(1_234_000, AmountText.read(AmountText.show(1_234_000, code), code), code)
    }

    @Test
    fun aTotalTakesAFewCharacters() {
        fun vnd(whole: Long) = AmountText.short(whole * AmountText.ONE, "VND")
        assertEquals(listOf("0 ₫", "130,000 ₫", "999,999 ₫", "1M ₫", "2.6M ₫", "31.4M ₫", "100M ₫", "4.4B ₫"), listOf(0L, 130_000, 999_999, 1_000_000, 2_560_000, 31_440_000, 99_960_000, 4_400_000_000).map(::vnd))
        assertEquals("\$8.33", AmountText.short(8_333, "USD"))
        assertEquals("\$1.2M", AmountText.short(1_200_000_000, "USD"))
    }

    @Test
    fun currenciesAreFoundByNameCodeAndSign() {
        fun codes(text: String, region: String? = "VND", picked: String? = null) = CurrencyNames.find(text, region, picked).map { it.code }
        assertEquals(listOf("VND", "USD", "EUR", "GBP", "JPY"), codes(""))
        assertEquals(listOf("SGD", "VND", "USD", "EUR", "GBP"), codes("", "SGD"))
        assertEquals(listOf("VND", "USD", "EUR", "GBP", "CHF"), codes("  ", picked = "CHF"), "the picked one is always there")
        assertEquals(listOf("DKK", "ISK", "NOK", "KRW", "SEK"), codes("kr"))
        assertEquals(listOf("VND"), codes("dong"))
        assertEquals(listOf("PLN"), codes("zloty"), "without its accents")
        assertEquals(listOf("KPW", "KRW"), codes("won"))
        assertEquals(listOf("CHF"), codes("swiss"))
        assertTrue(codes("nothing like it").isEmpty())
        assertEquals("Vietnamese dong ₫", CurrencyNames.of("VND").title)
        assertEquals("Kuwaiti dinar", CurrencyNames.of("KWD").title)
        for (c in CurrencyNames.find("a", null, null) + CurrencyNames.find("s", null, null)) assertTrue(Currencies.isCode(c.code) && c.name.length > 3, c.toString())
    }

    @Test
    fun theCurrencyOfTheRegionComesFirst() {
        assertEquals(listOf("VND", "USD"), Currencies.choices("VND").take(2))
        assertEquals(listOf("SGD", "VND", "USD"), Currencies.choices("SGD").take(3))
        assertEquals("PHP", Currencies.choices("PHP").first())
        for (none in listOf(null, "", "XXX", "vnd")) assertEquals("VND", Currencies.choices(none).first())
        assertEquals(Currencies.choices("SGD").size, Currencies.choices("SGD").toSet().size)
    }

    @Test
    fun theLargestAmountDoesNotOverflow() {
        for (unit in listOf(SubTerm.DAY, SubTerm.WEEK, SubTerm.MONTH, SubTerm.YEAR)) {
            val terms = (1..20).map { SubTerm(id = "t$it", subId = "s$it", from = 20270101, amount = AmountText.MAX, unit = unit) }
            val t = SubTotals(SubData("VND", terms.map { com.vuhpquang.zentask.model.Sub(id = it.subId) }, terms), "VND", day(20270102))
            val year = mapOf(SubTerm.DAY to 73_049_999_992_695L, SubTerm.WEEK to 10_435_714_284_671L, SubTerm.MONTH to 2_399_999_999_760L, SubTerm.YEAR to 199_999_999_980L)
            assertEquals(year[unit], t.year / 1000, unit)
            assertTrue(t.month in 1..t.year)
        }
    }

    @Test
    fun partsAlwaysAddUp() {
        fun people(vararg parts: Long?) = parts.mapIndexed { i, p -> SubPerson(id = "p$i", subId = "s", part = p?.times(1000)) }
        for (code in listOf("VND", "USD", "KWD")) for (amount in listOf(260_000_000L, 100_001_000L, 9_990L, 7_000L, AmountText.MAX))
            for (who in listOf(people(), people(null), people(null, null, null), people(5L, null), people(5L, 2L, null, null), people(300_000L, null))) {
                val s = SubShare.of(amount, who, code)
                assertEquals(amount, s.own!! + s.parts.values.sumOf { it!! }, "$amount $code ${who.map { it.part }}")
                assertTrue(s.own >= 0 && s.parts.values.all { it!! >= 0 })
            }
        assertEquals(65_000_000, SubShare.of(260_000_000, people(null, null, null), "VND").own)
        assertEquals(33_335_000, SubShare.of(100_001_000, people(null, null), "VND").own, "whole đồng, and the owner gets the rest of the division")
        assertEquals(listOf<Long?>(3_340, 3_330), SubShare.of(10_000, people(null, null), "USD").let { listOf(it.own, it.parts["p0"]) })
        // Without an amount only what was fixed is known.
        val none = SubShare.of(null, people(50_000L, null), "VND")
        assertEquals(listOf(null, 50_000_000L, null), listOf(none.own, none.parts["p0"], none.parts["p1"]))
    }
}

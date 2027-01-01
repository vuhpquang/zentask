package com.vuhpquang.zentask.subs

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MoneyTest {
    @Test
    fun amountsReadAsPeopleWriteThem() {
        assertEquals("260,000 ₫", Money(260_000, "VND").text)
        assertEquals("20 USD", Money(2_000, "USD").text)
        assertEquals("9.99 USD", Money(999, "USD").text)
        assertEquals("1,200.05 EUR", Money(120_005, "EUR").text)
        assertEquals("1,250 JPY", Money(1_250, "JPY").text)
        assertEquals("1.250 KWD", Money(1_250, "KWD").text)
        assertEquals("0 ₫", Money(0, "VND").text)
    }

    @Test
    fun typedAmounts() {
        fun vnd(s: String) = AmountText.read(s, "VND")
        for ((text, want) in listOf(
            "260k" to 260_000L, "260 K" to 260_000L, "1tr2" to 1_200_000L, "1tr25" to 1_250_000L, "1tr250" to 1_250_000L, "1,5tr" to 1_500_000L, "2 triệu" to 2_000_000L,
            "1.499.000" to 1_499_000L, "1,499,000" to 1_499_000L, "392,500" to 392_500L, "59.000đ" to 59_000L, "59 nghìn" to 59_000L, "260000" to 260_000L, "12.5k" to 12_500L,
        )) assertEquals(want, vnd(text), text)
        fun usd(s: String) = AmountText.read(s, "USD")
        for ((text, want) in listOf("20" to 2_000L, "9.99" to 999L, "9,99" to 999L, "9.9" to 990L, "1,200" to 120_000L, "1,200.50" to 120_050L, "1.200,50" to 120_050L, "$20" to 2_000L, "1.2k" to 120_000L))
            assertEquals(want, usd(text), text)
        for (bad in listOf("", "abc", "0", "-5", "1.2.3", "1.5", "12,34,567", "99999999999", "1tr2tr")) assertNull(vnd(bad), bad)
        assertNull(usd("9.999.9"))
        assertEquals(9_999_999_999L, vnd("9999999999"))
        assertNull(vnd("10000000000"), "over the limit")
    }

    @Test
    fun multiplyAndDivideExactlyPastSixtyFourBits() {
        assertEquals(6, mulDiv(4, 3, 2))
        assertEquals(1, mulDiv(1, 1, 2), "half goes up")
        assertEquals(0, mulDiv(1, 1, 3))
        // 9,999,999,999 × 146,099,998,539 ÷ 2,800,000,000,000 = 521,785,709.01…: the product has 71 bits.
        assertEquals(521_785_709, mulDiv(9_999_999_999, 1_461L * 99_999_999, 2_800_000_000_000))
        assertEquals(9_999_999_999, mulDiv(9_999_999_999, 4_000_000_000_000_000_000, 4_000_000_000_000_000_000))
    }

    @Test
    fun theLargestAmountTimesTheLargestRateDoesNotOverflow() {
        val rates = SubRates(listOf(rate("USD", "26001.1234", 20270101), rate("KWD", "84512.5", 20270101), rate("JPY", "99999999", 20270101)), emptyMap())
        assertEquals(2_600_112_339_740, rates.home(Money(Currencies.MAX, "USD")))
        assertTrue(rates.home(Money(Currencies.MAX, "KWD"))!! > 0)
        assertTrue(rates.home(Money(Currencies.MAX, "JPY"))!! > 0)
        assertEquals(Currencies.MAX, rates.home(Money(Currencies.MAX, "VND")))
    }

    @Test
    fun ratesAreMonthlyAndTheTypedOneWins() {
        val records = listOf(rate("USD", "25763", 20261031), rate("USD", "26001", 20270101), rate("USD", "26100", 20261130).copy(deleted = true))
        val rates = SubRates(records, emptyMap())
        val ten = Money(1_000, "USD")
        assertEquals(260_010, rates.home(ten), "the newest one")
        assertEquals(260_010, rates.home(ten, 202701))
        assertEquals(257_630, rates.home(ten, 202610))
        assertEquals(257_630, rates.home(ten, 202611), "no record for that month: the one before it")
        assertEquals(257_630, rates.home(ten, 202501), "older than every record: the oldest")
        assertEquals(260_010, rates.home(ten, 202712))
        assertNull(rates.home(Money(1_000, "EUR")))
        val typed = SubRates(records, mapOf("USD" to "25000", "EUR" to "rubbish"))
        assertEquals(250_000, typed.home(ten))
        assertEquals(250_000, typed.home(ten, 202610))
        assertNull(typed.home(Money(1_000, "EUR")))
    }

    @Test
    fun partsAlwaysAddUp() {
        fun people(vararg parts: Long?) = parts.mapIndexed { i, p -> com.vuhpquang.zentask.model.SubPerson(id = "p$i", subId = "s", part = p) }
        for (amount in listOf(260_000L, 100_001L, 7L, 0L, Currencies.MAX)) for (who in listOf(people(), people(null), people(null, null, null), people(5L, null), people(5L, 2L, null, null))) {
            val s = SubShare.of(amount, who)
            if (amount >= who.sumOf { it.part ?: 0 }) assertEquals(amount, s.own + s.parts.values.sum(), "$amount ${who.map { it.part }}")
            assertTrue(s.own >= 0 && s.parts.values.all { it >= 0 })
        }
        assertEquals(65_000, SubShare.of(260_000, people(null, null, null)).own)
        assertEquals(33_335, SubShare.of(100_001, people(null, null)).own, "the owner gets the rest of the division")
        // What was really taken is shared the way the price is.
        assertEquals(130_833, SubShare.of(1_500, people(null, null)).ownOf(392_500, 1_500))
    }
}

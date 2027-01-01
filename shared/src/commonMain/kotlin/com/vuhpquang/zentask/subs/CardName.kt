package com.vuhpquang.zentask.subs

/** Cards are kept by name only. ZenTask never asks for a card number and refuses to store one. */
object CardName {
    const val REFUSED = "That looks like a card number. Use a name, not a number"

    private val GROUPS = listOf(Regex("""\d{4}[ -]\d{4}[ -]\d{4}[ -]\d{1,7}"""), Regex("""\d{4}[ -]\d{6}[ -]\d{5}"""))
    private val RUN = Regex("""\d{13,19}""")

    /** For a card's own name: four digits in a row, whatever spaces, dots and dashes are between them. */
    fun isNumber(name: String): Boolean {
        var run = 0
        for (c in name) {
            if (c.isDigit()) { if (++run == 4) return true } else if (!c.isWhitespace() && c !in ".-–") run = 0
        }
        return false
    }

    /** For any other text: a whole card number in it. Phone and customer numbers pass. */
    fun holdsNumber(text: String): Boolean =
        GROUPS.any { it.containsMatchIn(text) } || RUN.findAll(text).any { luhn(it.value) }

    private fun luhn(digits: String): Boolean = digits.reversed().foldIndexed(0) { i, sum, c ->
        val n = c.digitToInt() * (1 + i % 2)
        sum + if (n > 9) n - 9 else n
    } % 10 == 0
}

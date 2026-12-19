package com.vuhpquang.zentask.appearance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ThemePalettesTest {
    private val designed = (ThemePalettes.light + ThemePalettes.dark).filter { it.id != ThemePalettes.CLASSIC }

    private fun ThemePalette.colours() = listOf(
        window, card, sidebar, chip, line, text, secondary, rail, faint, accent, accentInk, selected, selectedRow,
        onAccent, high, medium, low, done, overdue,
    )

    @Test fun defaultsAreGraphiteAndDim() {
        assertEquals("graphite", ThemePalettes.light(null).id)
        assertEquals("dim", ThemePalettes.dark(null).id)
        assertEquals("graphite", ThemePalettes.light("nope").id)
        assertEquals("graphite", ThemePalettes.light("dim").id, "a dark id is not a light look")
        assertEquals("dim", ThemePalettes.dark("graphite").id)
        assertEquals("mocha", ThemePalettes.dark("mocha").id)
        assertEquals(ThemePalettes.CLASSIC, ThemePalettes.light(ThemePalettes.CLASSIC).id)
    }

    @Test fun eightDesignedLooksPlusClassic() {
        assertEquals(listOf("graphite", "slate", "warm", "sage", "plum", "classic"), ThemePalettes.light.map { it.id })
        assertEquals(listOf("dim", "ocean", "mocha", "classic"), ThemePalettes.dark.map { it.id })
        assertTrue(ThemePalettes.light.none { it.isDark })
        assertTrue(ThemePalettes.dark.all { it.isDark })
    }

    @Test fun everyColourIsHex() {
        val hex = Regex("^#[0-9A-F]{6}$")
        for (p in ThemePalettes.light + ThemePalettes.dark) for (c in p.colours()) assertTrue(hex.matches(c), "${p.id}: $c")
    }

    @Test fun textReadsOnEverySurface() {
        for (p in designed) {
            fun check(name: String, fg: String, bg: String, min: Double) {
                val r = ThemePalettes.contrast(fg, bg)
                assertTrue(r >= min, "${p.id} $name: ${(r * 10).toInt() / 10.0}:1 < $min")
            }
            check("text/card", p.text, p.card, 7.0)
            check("text/window", p.text, p.window, 7.0)
            check("secondary/card", p.secondary, p.card, 4.5)
            check("secondary/window", p.secondary, p.window, 4.5)
            check("rail/sidebar", p.rail, p.sidebar, 4.5)
            check("overdue/card", p.overdue, p.card, 4.5)
            check("onAccent/accent", p.onAccent, p.accent, 4.5)
            check("accentInk/selected", p.accentInk, p.selected, 4.5)
            check("accent/card", p.accent, p.card, 3.0)
            check("high/card", p.high, p.card, 3.0)
            check("done/card", p.done, p.card, 3.0)
            check("faint/card", p.faint, p.card, 3.0)
        }
    }

    @Test fun cardsStandOutFromTheWindow() {
        for (p in designed) {
            val card = ThemePalettes.luminance(p.card)
            val window = ThemePalettes.luminance(p.window)
            if (p.isDark) assertTrue(card > window, "${p.id}: dark cards sit lighter than the window")
            else assertTrue(card > window, "${p.id}: light cards sit lighter than the window")
            assertFalse(p.card == "#FFFFFF", "${p.id}: no pure white cards (glare)")
        }
    }
}

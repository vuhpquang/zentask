package com.vuhpquang.zentask.desktop.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.appearance.ThemePalette
import com.vuhpquang.zentask.appearance.ThemePalettes

/**
 * The colours of the Mac app's look, resolved from the shared palette (`ThemePalettes`): Graphite for light, Dim for dark,
 * the same as the Mac's defaults. Views read these through [Zen.colors], never hex literals.
 */
data class ZenColors(
    val window: Color,
    val card: Color,
    val sidebar: Color,
    val chip: Color,
    val line: Color,
    val text: Color,
    val secondary: Color,
    val rail: Color,
    val faint: Color,
    val accent: Color,
    val accentInk: Color,
    val selected: Color,
    val selectedRow: Color,
    val onAccent: Color,
    val high: Color,
    val medium: Color,
    val low: Color,
    val done: Color,
    val overdue: Color,
    val flame: Color,
    val flameInk: Color,
    val isDark: Boolean,
)

private fun String.hex(): Color {
    val v = removePrefix("#").toLong(16)
    return Color(red = ((v shr 16) and 0xFF) / 255f, green = ((v shr 8) and 0xFF) / 255f, blue = (v and 0xFF) / 255f)
}

private fun ThemePalette.toZen(dark: Boolean) = ZenColors(
    window = window.hex(), card = card.hex(), sidebar = sidebar.hex(), chip = chip.hex(), line = line.hex(),
    text = text.hex(), secondary = secondary.hex(), rail = rail.hex(), faint = faint.hex(), accent = accent.hex(),
    accentInk = accentInk.hex(), selected = selected.hex(), selectedRow = selectedRow.hex(), onAccent = onAccent.hex(),
    high = high.hex(), medium = medium.hex(), low = low.hex(), done = done.hex(), overdue = overdue.hex(),
    flame = if (dark) Color(0xFFF0A45E) else Color(0xFFE08A3C),
    flameInk = if (dark) Color(0xFFF3B57A) else Color(0xFFB8641E),
    isDark = dark,
)

val LightZen: ZenColors = ThemePalettes.graphite.toZen(dark = false)
val DarkZen: ZenColors = ThemePalettes.dim.toZen(dark = true)

val LocalZen = compositionLocalOf { LightZen }

object Zen {
    val colors: ZenColors
        @Composable get() = LocalZen.current

    /** Mac tokens (`Theme.Space`, `Theme.Card`, `Theme.Rail`, `Theme.Today`), in dp. */
    object Space {
        val xxs = 2.dp
        val xs = 4.dp
        val s = 8.dp
        val m = 12.dp
        val l = 16.dp
        val xl = 24.dp
        val xxl = 32.dp
    }

    object Card {
        val radius = 12.dp
        val border = 1.dp
        val rowHeight = 34.dp
        val rowPadding = 14.dp
        val captionGap = 6.dp
        val sectionGap = 22.dp
    }

    object Rail {
        val width = 78.dp
        val itemWidth = 60.dp
        val icon = 19.dp
        val radius = 10.dp
        val toolHit = 34.dp
        val toolIcon = 17.dp
    }

    object Today {
        val maxWidth = 960.dp
        val detailWidth = 360.dp
        val habitCardMin = 220.dp
        val habitRing = 30.dp
        val timeColumn = 48.dp
        val bar = 3.dp
        val ringSize = 16.dp
        val swatch = 10.dp
        val chipHeight = 26.dp
    }

    object AddButton {
        val size = 32.dp
        val radius = 8.dp
    }
}

@Composable
fun ZenTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val c = if (dark) DarkZen else LightZen
    val scheme = if (dark) {
        darkColorScheme(primary = c.accent, onPrimary = c.onAccent, background = c.window, surface = c.card, onSurface = c.text, outline = c.line)
    } else {
        lightColorScheme(primary = c.accent, onPrimary = c.onAccent, background = c.window, surface = c.card, onSurface = c.text, outline = c.line)
    }
    CompositionLocalProvider(LocalZen provides c) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.vuhpquang.zentask.appearance.ThemePalette
import com.vuhpquang.zentask.appearance.ThemePalettes

/** ZenTask's own palette (revamp round 4, spec 2026-12-19 §4): moderate contrast, accent #5357D6 / #8F92EE. */
object ZenColors {
    val accentLight = Color(0xFF5357D6)
    val accentDark = Color(0xFF8F92EE)
    val violet = Color(0xFF8B5CF6)
    val high = Color(0xFFD9534F)
    val medium = Color(0xFFCC8530)
    val low = Color(0xFF4F86D6)
    /** Done (habit check-ins, swipe-to-complete). */
    val done = Color(0xFF3E9D73)
    /** Overdue dates and the Overdue caption (light / dark). */
    val overdueLight = Color(0xFFA93D40)
    val overdueDark = Color(0xFFE8888A)
    /** Tasks without a priority (calendar blocks), as on the Mac. */
    val noPriority = Color(0xFF8E8E93)
    /** Captions and secondary text: darker than Material's default so it reads for long. */
    val secondaryLight = Color(0xFF4F5163)
    val secondaryDark = Color(0xFFA9AABB)
    val borderLight = Color(0xFFDEDEE8)
    val borderDark = Color(0xFF34343F)
    val selectedLight = Color(0xFFEFEFFB)
    val selectedDark = Color(0xFF2A2B45)
    /** Habit month map: done and missed days (fill, ink). */
    val doneDayLight = Color(0xFFDDF0E5)
    val doneDayInkLight = Color(0xFF234F37)
    val missedDayLight = Color(0xFFF7E6E6)
    val missedDayInkLight = Color(0xFF852F31)
    val missedRingLight = Color(0xFFDDAAAC)
    val doneDayDark = Color(0xFF21402F)
    val doneDayInkDark = Color(0xFFBFE6CF)
    val missedDayDark = Color(0xFF46282A)
    val missedDayInkDark = Color(0xFFF2C2C3)
    val missedRingDark = Color(0xFF8A4F52)

    fun priority(p: Int, fallback: Color): Color = when (p) {
        5 -> high
        3 -> medium
        1 -> low
        else -> fallback
    }

    /** `#RRGGBB` (list/tag colours); null when absent or malformed. */
    fun hex(s: String?): Color? {
        val v = s?.trim()?.removePrefix("#") ?: return null
        if (v.length != 6) return null
        return v.toLongOrNull(16)?.let { Color(0xFF000000 or it) }
    }
}

/** The palette of the look in use (Settings → Look), provided by [ZenTaskTheme]. */
val LocalPalette = staticCompositionLocalOf { ThemePalettes.graphite }

private fun c(hex: String): Color = ZenColors.hex(hex) ?: Color.Gray

/** Colours that depend on the chosen look (light/dark and its palette). */
object Zen {
    private val p: ThemePalette @Composable get() = LocalPalette.current
    val dark: Boolean @Composable get() = p.isDark
    /** The accent where there is no MaterialTheme (widgets). */
    val accent: Color @Composable get() = c(p.accent)
    /** The card where there is no MaterialTheme (widgets). */
    val card: Color @Composable get() = c(p.card)
    /** The window behind the cards, also on a sheet or column whose background is the card. */
    val window: Color @Composable get() = c(p.window)
    val secondary: Color @Composable get() = c(p.secondary)
    val border: Color @Composable get() = c(p.line)
    val selected: Color @Composable get() = c(p.selectedRow)
    /** The rail and the list of lists in a wide window, and what isn't selected on the rail. */
    val sidebar: Color @Composable get() = c(p.sidebar)
    val rail: Color @Composable get() = c(p.rail)
    val overdue: Color @Composable get() = c(p.overdue)
    val high: Color @Composable get() = c(p.high)
    val medium: Color @Composable get() = c(p.medium)
    val low: Color @Composable get() = c(p.low)
    val done: Color @Composable get() = c(p.done)
    /** Text and icons on an accent (or done) fill: white, or dark on a dark look's light accent. */
    val onAccent: Color @Composable get() = c(p.onAccent)
    /** Quiet fills on a card: empty day dots, tracks. */
    val chip: Color @Composable get() = c(p.chip)
    /** The track of a switch, ring, bar or heat map: on a dark card [chip] can't be told from the card. */
    val track: Color @Composable get() = if (dark) border else chip
    val doneDay: Color @Composable get() = if (dark) ZenColors.doneDayDark else ZenColors.doneDayLight
    val doneDayInk: Color @Composable get() = if (dark) ZenColors.doneDayInkDark else ZenColors.doneDayInkLight
    val missedDay: Color @Composable get() = if (dark) ZenColors.missedDayDark else ZenColors.missedDayLight
    val missedDayInk: Color @Composable get() = if (dark) ZenColors.missedDayInkDark else ZenColors.missedDayInkLight
    val missedRing: Color @Composable get() = if (dark) ZenColors.missedRingDark else ZenColors.missedRingLight
    /** Habits (spec 2026-12-28): good words, a clean day on dots and maps, its stronger steps on heat maps. */
    val good: Color @Composable get() = if (dark) Color(0xFF8FDDB9) else Color(0xFF1D5B3F)
    val goodSoft: Color @Composable get() = if (dark) Color(0xFF24453A) else Color(0xFFD3E7DC)
    val goodPale: Color @Composable get() = if (dark) Color(0xFF24332D) else Color(0xFFE9F1ED)
    val heatMid: Color @Composable get() = if (dark) Color(0xFF326650) else Color(0xFFB4D9C6)
    val heatHigh: Color @Composable get() = if (dark) Color(0xFF3F7F62) else Color(0xFF8CC4A8)
    /** A slip, going over a limit, and "Missed yesterday". */
    /** Best hours from Nightgrain: warm, so they never read as a task's block. */
    val best: Color @Composable get() = if (dark) Color(0xFF4A3A1C) else Color(0xFFF8E7BE)
    val bestInk: Color @Composable get() = if (dark) Color(0xFFF0C878) else Color(0xFF6B4A08)
    val slip: Color @Composable get() = if (dark) Color(0xFFE0924A) else Color(0xFFC06A20)
    val slipInk: Color @Composable get() = if (dark) Color(0xFFF2C08F) else Color(0xFF7A3F0C)
    val onSlip: Color @Composable get() = if (dark) Color(0xFF17181D) else Color.White
    /** The edge of a missed day's dot. */
    val missedDot: Color @Composable get() = if (dark) Color(0xFF7E5555) else Color(0xFFCFA3A3)
    /** The streak flame: numbers on its wash, and the wash. */
    val flame: Color @Composable get() = Color(0xFFE08A3C)
    val flameInk: Color @Composable get() = if (dark) Color(0xFFF0B27A) else Color(0xFFA85716)
    val flameWash: Color @Composable get() = if (dark) Color(0xFF4A3522) else Color(0xFFFBE9D6)

    @Composable
    fun priority(priority: Int, fallback: Color): Color = when (priority) {
        5 -> high
        3 -> medium
        1 -> low
        else -> fallback
    }
}

/** A Material scheme from a shared palette: background = window, containers = cards, outline = lines. */
fun colorScheme(p: ThemePalette): ColorScheme {
    val accent = c(p.accent)
    val base = if (p.isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = accent,
        onPrimary = c(p.onAccent),
        primaryContainer = c(p.selected),
        onPrimaryContainer = c(p.accentInk),
        secondary = c(p.accentInk),
        tertiary = c(p.done),
        background = c(p.window),
        onBackground = c(p.text),
        surface = c(p.window),
        onSurface = c(p.text),
        surfaceVariant = c(p.chip),
        onSurfaceVariant = c(p.secondary),
        surfaceContainerLowest = c(p.card),
        surfaceContainerLow = c(p.card),
        surfaceContainer = c(p.card),
        surfaceContainerHigh = c(p.card),
        surfaceContainerHighest = c(p.chip),
        secondaryContainer = c(p.selected),
        onSecondaryContainer = c(p.accentInk),
        outline = c(p.faint),
        outlineVariant = c(p.line),
        error = c(p.high),
    )
}

/** Widgets follow the chosen looks too (light and dark; the launcher picks by the system's mode). */
@Composable
fun widgetColors(zen: com.vuhpquang.zentask.android.ZenApp): androidx.glance.color.ColorProviders {
    val lightId by zen.themeLight.collectAsState()
    val darkId by zen.themeDark.collectAsState()
    return androidx.glance.material3.ColorProviders(
        light = colorScheme(ThemePalettes.light(lightId)),
        dark = colorScheme(ThemePalettes.dark(darkId)),
    )
}

@Composable
fun ZenTaskTheme(mode: String, lightId: String?, darkId: String?, content: @Composable () -> Unit) {
    val darkMode = when (mode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val palette = if (darkMode) ThemePalettes.dark(darkId) else ThemePalettes.light(lightId)
    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(colorScheme = colorScheme(palette), content = content)
    }
}

/**
 * Calm versions of a content colour (calendar, list, habit, countdown colours): a pastel [fill] to put text on, a
 * slightly stronger [fillStrong] and a deep [ink] of the same hue for that text. Same steps as the Mac's `Tone`
 * (`Theme.Tone`): hue kept, saturation scaled and capped, brightness fixed, so every colour lands at one lightness.
 */
data class Tone(val fill: Color, val fillStrong: Color, val ink: Color)

private class ToneStep(val saturation: Float, val max: Float, val brightness: Float, val neutralBrightness: Float = brightness)

/** Below this saturation a colour is a grey; greys sit darker (neutralBrightness) or they read as white. */
private const val TONE_NEUTRAL = 0.12f

private val toneLight = listOf(ToneStep(0.5f, 0.45f, 0.91f, 0.84f), ToneStep(0.65f, 0.58f, 0.86f, 0.78f), ToneStep(1f, 0.75f, 0.32f))
private val toneDark = listOf(ToneStep(0.5f, 0.42f, 0.34f), ToneStep(0.6f, 0.5f, 0.42f), ToneStep(0.35f, 0.3f, 0.96f))

/** Ink at this alpha for circles and capsules on a toned card. */
const val TONE_WASH = 0.1f

fun tone(color: Color, dark: Boolean): Tone {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(color.toArgb(), hsv)
    val steps = if (dark) toneDark else toneLight
    val neutral = hsv[1] < TONE_NEUTRAL
    fun make(s: ToneStep) = Color.hsv(hsv[0], minOf(hsv[1] * s.saturation, s.max), if (neutral) s.neutralBrightness else s.brightness)
    return Tone(make(steps[0]), make(steps[1]), make(steps[2]))
}

/** [tone] for the current appearance (the theme's background decides, so a forced light/dark theme wins). */
@Composable
fun tone(color: Color): Tone = tone(color, MaterialTheme.colorScheme.background.luminance() < 0.5f)

/** Calendar blocks and Today bars (round 4): a pale tinted fill, a stronger left bar and deep ink, as on the Mac. */
data class BlockTone(val fill: Color, val bar: Color, val ink: Color)

private val blockLight = listOf(ToneStep(0.15f, 0.14f, 0.97f, 0.94f), ToneStep(0.75f, 0.5f, 0.85f, 0.72f), ToneStep(1f, 0.7f, 0.43f, 0.3f))
private val blockDark = listOf(ToneStep(0.6f, 0.45f, 0.32f, 0.28f), ToneStep(0.6f, 0.5f, 0.75f), ToneStep(0.25f, 0.25f, 0.95f))

fun blockTone(color: Color, dark: Boolean): BlockTone {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(color.toArgb(), hsv)
    val steps = if (dark) blockDark else blockLight
    val neutral = hsv[1] < TONE_NEUTRAL
    fun make(s: ToneStep) = Color.hsv(hsv[0], minOf(hsv[1] * s.saturation, s.max), if (neutral) s.neutralBrightness else s.brightness)
    return BlockTone(make(steps[0]), make(steps[1]), make(steps[2]))
}

@Composable
fun blockTone(color: Color): BlockTone = blockTone(color, MaterialTheme.colorScheme.background.luminance() < 0.5f)

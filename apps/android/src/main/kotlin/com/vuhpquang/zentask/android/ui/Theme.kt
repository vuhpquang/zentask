package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb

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

/** Colours that depend on light/dark, read from the theme's background. */
object Zen {
    val dark: Boolean @Composable get() = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val secondary: Color @Composable get() = if (dark) ZenColors.secondaryDark else ZenColors.secondaryLight
    val border: Color @Composable get() = if (dark) ZenColors.borderDark else ZenColors.borderLight
    val selected: Color @Composable get() = if (dark) ZenColors.selectedDark else ZenColors.selectedLight
    val overdue: Color @Composable get() = if (dark) ZenColors.overdueDark else ZenColors.overdueLight
    val doneDay: Color @Composable get() = if (dark) ZenColors.doneDayDark else ZenColors.doneDayLight
    val doneDayInk: Color @Composable get() = if (dark) ZenColors.doneDayInkDark else ZenColors.doneDayInkLight
    val missedDay: Color @Composable get() = if (dark) ZenColors.missedDayDark else ZenColors.missedDayLight
    val missedDayInk: Color @Composable get() = if (dark) ZenColors.missedDayInkDark else ZenColors.missedDayInkLight
    val missedRing: Color @Composable get() = if (dark) ZenColors.missedRingDark else ZenColors.missedRingLight
}

internal val light = lightColorScheme(
    primary = ZenColors.accentLight,
    secondary = ZenColors.violet,
    tertiary = Color(0xFF2E9E88),
    background = Color(0xFFF3F3F8),
    surface = Color(0xFFF3F3F8),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE3E4F8),
    onSecondaryContainer = Color(0xFF33378F),
    onSurfaceVariant = ZenColors.secondaryLight,
    outlineVariant = ZenColors.borderLight,
)

internal val dark = darkColorScheme(
    primary = ZenColors.accentDark,
    secondary = Color(0xFFB59CFF),
    tertiary = Color(0xFF5CC8B0),
    background = Color(0xFF121218),
    surface = Color(0xFF121218),
    surfaceContainer = Color(0xFF1F1F26),
    surfaceContainerLow = Color(0xFF1F1F26),
    surfaceContainerHigh = Color(0xFF24242C),
    secondaryContainer = Color(0xFF2B2D52),
    onSecondaryContainer = Color(0xFFC9CAF7),
    onSurfaceVariant = ZenColors.secondaryDark,
    outlineVariant = ZenColors.borderDark,
)

@Composable
fun ZenTaskTheme(mode: String, content: @Composable () -> Unit) {
    val darkMode = when (mode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    MaterialTheme(colorScheme = if (darkMode) dark else light, content = content)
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

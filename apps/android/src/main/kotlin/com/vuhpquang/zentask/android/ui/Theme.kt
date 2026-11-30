package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb

/** ZenTask's own palette: blue → violet (accent #5B5FE9 light / #8B8CFF dark), never TickTick's. */
object ZenColors {
    val accentLight = Color(0xFF5B5FE9)
    val accentDark = Color(0xFF8B8CFF)
    val violet = Color(0xFF8B5CF6)
    val high = Color(0xFFE5484D)
    val medium = Color(0xFFF59E0B)
    val low = Color(0xFF3B82F6)
    /** Swipe-to-complete background. */
    val done = Color(0xFF10B981)
    /** Tasks without a priority (calendar blocks), as on the Mac. */
    val noPriority = Color(0xFF8E8E93)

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

internal val light = lightColorScheme(
    primary = ZenColors.accentLight,
    secondary = ZenColors.violet,
    tertiary = Color(0xFF2E9E88),
    background = Color(0xFFF8F8FC),
    surface = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF1F1F8),
)

internal val dark = darkColorScheme(
    primary = ZenColors.accentDark,
    secondary = Color(0xFFB59CFF),
    tertiary = Color(0xFF5CC8B0),
    background = Color(0xFF121218),
    surface = Color(0xFF17171F),
    surfaceContainer = Color(0xFF1F1F29),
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

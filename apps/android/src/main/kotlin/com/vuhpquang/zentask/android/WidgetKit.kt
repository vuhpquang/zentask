package com.vuhpquang.zentask.android

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider as DayNight
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.vuhpquang.zentask.android.ui.CheckLook
import com.vuhpquang.zentask.android.ui.HabitArt
import com.vuhpquang.zentask.android.ui.LocalPalette
import com.vuhpquang.zentask.android.ui.Zen
import com.vuhpquang.zentask.android.ui.ZenColors
import com.vuhpquang.zentask.android.ui.blockTone
import com.vuhpquang.zentask.android.ui.tone
import com.vuhpquang.zentask.android.ui.widgetColors
import com.vuhpquang.zentask.appearance.ThemePalettes
import com.vuhpquang.zentask.habits.HabitRow

/**
 * A widget in the colours of the chosen looks ([LocalInks]). [load] runs again on every data change and whenever
 * [ZenApp.widgetTick] says the clock moved on.
 */
abstract class InkWidget<T> : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val zen = (context.applicationContext as ZenTaskApplication).zen
        val first = load(zen)
        provideContent {
            // The session stays alive between updates: reload on every data change, not just once.
            val revision by zen.revision.collectAsState()
            val tick by zen.widgetTick.collectAsState()
            val data by produceState(first, revision, tick) { value = load(zen) }
            // Colours come in pairs, so the launcher switches them with the system even while the app sleeps. Only the
            // icons' own drawings are of one mode, until the next update.
            val dark = tick.let { LocalContext.current.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES }
            val lightId by zen.themeLight.collectAsState()
            val darkId by zen.themeDark.collectAsState()
            CompositionLocalProvider(LocalPalette provides ThemePalettes.dark(darkId)) {
                val night = shades()
                CompositionLocalProvider(LocalPalette provides ThemePalettes.light(lightId)) {
                    val inks = WidgetInks(shades(), night, dark)
                    CompositionLocalProvider(LocalInks provides inks) { GlanceTheme(colors = widgetColors(zen)) { Content(data) } }
                }
            }
        }
    }

    protected abstract suspend fun load(zen: ZenApp): T

    @Composable
    protected abstract fun Content(data: T)
}

/** The colours of one look that Glance's theme has no name for. */
internal class Shades(
    val card: Color, val good: Color, val goodSoft: Color, val done: Color, val onDone: Color, val track: Color, val open: Color, val missed: Color, val slip: Color,
    val high: Color, val medium: Color, val low: Color, val overdue: Color, val line: Color,
)

@Composable
private fun shades() = Shades(
    Zen.card, Zen.good, Zen.goodSoft, Zen.done, Zen.onAccent, Zen.track, Zen.accent, Zen.slip, Zen.slipInk, Zen.high, Zen.medium, Zen.low, Zen.overdue, Zen.border,
)

/** A tinted surface, the stronger shade of its edge and icons, and the text on it. */
internal class SurfaceInks(val fill: ColorProvider, val bar: ColorProvider, val ink: ColorProvider)

internal class WidgetInks(private val day: Shades, private val night: Shades, val dark: Boolean) {
    private fun pair(pick: (Shades) -> Color) = DayNight(pick(day), pick(night))
    val card = pair { it.card }
    val good = pair { it.good }
    val goodSoft = pair { it.goodSoft }
    val done = pair { it.done }
    val onDone = pair { it.onDone }
    val track = pair { it.track }
    val open = pair { it.open }
    val missed = pair { it.missed }
    val slip = pair { it.slip }
    val high = pair { it.high }
    val overdue = pair { it.overdue }
    /** Lines between things. */
    val line = pair { it.line }

    /** The ring of a task; null = no priority. */
    fun priority(p: Int): ColorProvider? = if (p in listOf(1, 3, 5)) pair { it.priority(p)!! } else null

    private fun Shades.priority(p: Int): Color? = when (p) { 5 -> high; 3 -> medium; 1 -> low; else -> null }

    /** Like Today's Schedule in the app: a task's priority, else its list's colour; the calendar's for an event. */
    private fun Shades.of(line: DayLine): Color = priority(line.priority) ?: ZenColors.hex(line.color) ?: open

    /** A calendar block. */
    fun block(line: DayLine): SurfaceInks {
        val d = blockTone(day.of(line), false)
        val n = blockTone(night.of(line), true)
        return SurfaceInks(DayNight(d.fill, n.fill), DayNight(d.bar, n.bar), DayNight(d.ink, n.ink))
    }

    /** A big card in the same colour. */
    fun tone(line: DayLine): SurfaceInks {
        val d = tone(day.of(line), false)
        val n = tone(night.of(line), true)
        return SurfaceInks(DayNight(d.fill, n.fill), DayNight(d.fillStrong, n.fillStrong), DayNight(d.ink, n.ink))
    }
}

internal val LocalInks = staticCompositionLocalOf<WidgetInks> { error("InkWidget only") }

/** The rounded card every widget lies on. */
internal val widgetCard: GlanceModifier @Composable get() = GlanceModifier.fillMaxSize().background(LocalInks.current.card).cornerRadius(24.dp)

@Composable
internal fun text(size: Int, color: ColorProvider = GlanceTheme.colors.onSurface, bold: Boolean = false, medium: Boolean = false) =
    TextStyle(color = color, fontSize = size.sp, fontWeight = if (bold) FontWeight.Bold else if (medium) FontWeight.Medium else FontWeight.Normal)

@Composable
private fun px(dp: Dp): Int = (dp.value * LocalContext.current.resources.displayMetrics.density).toInt()

/** How much room text takes at the device's font size, in dp: a widget can't ask its host. */
internal class Letters(context: Context) {
    private val metrics = context.resources.displayMetrics

    fun size(sp: Int): Float = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp.toFloat(), metrics) / metrics.density
    /** One line of text. */
    fun line(sp: Int): Float = size(sp) * 1.34f
    /** 1 at the normal font size, more when the owner wants bigger text. */
    val scale: Float = (size(14) / 14).coerceAtLeast(1f)

    fun paint(sp: Int, bold: Boolean = false) = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size(sp) * metrics.density
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    fun width(text: String, sp: Int, bold: Boolean = false): Float = paint(sp, bold).measureText(text) / metrics.density

    /** The biggest of [sizes] in which all of [text] fits, and its lines; the last one is cut off if need be. */
    fun fit(text: String, width: Float, height: Float, sizes: List<Int>): Pair<Int, Int> {
        for (sp in sizes) {
            val lines = android.text.StaticLayout.Builder.obtain(text, 0, text.length, paint(sp, bold = true), (width * metrics.density).toInt().coerceAtLeast(1)).build().lineCount
            if (lines <= 3 && lines * line(sp) <= height) return sp to lines
        }
        return sizes.last().let { it to (height / line(it)).toInt().coerceIn(1, 3) }
    }
}

/**
 * Glance keeps ten children of a box and drops the rest: more of them lie in layers of ten. What [draw] places with a padding must
 * also fill the box: TalkBack reads things of one size in their order, and larger ones (= further down) before smaller ones.
 */
@Composable
internal fun <T> Layers(items: List<T>, draw: @Composable (T) -> Unit) {
    for (part in items.chunked(10)) Box(GlanceModifier.fillMaxSize()) { for (item in part) draw(item) }
}

/** An icon in one colour, which follows light and dark by itself. */
@Composable
internal fun Glyph(@DrawableRes icon: Int, size: Dp, color: ColorProvider, description: String? = null) =
    Image(ImageProvider(icon), description, GlanceModifier.size(size), colorFilter = ColorFilter.tint(color))

@Composable
internal fun Tile(row: HabitRow, size: Dp) = Tile(row.iconId, row.habit.icon, row.tone, size)

/** [letter] = [icon] is the first letter of a name, for one without a drawn icon. */
@Composable
internal fun Tile(iconId: String?, icon: String?, tone: String, size: Dp, letter: Boolean = false) {
    val tile = HabitArt.data.let { DayNight(Color(it.tone(tone, false).tile), Color(it.tone(tone, true).tile)) }
    Box(GlanceModifier.size(size).background(tile).cornerRadius(size * HabitArt.TILE_RADIUS)) {
        Image(ImageProvider(HabitArt.tileBitmap(iconId, icon, tone, px(size), LocalInks.current.dark, tile = false, letter = letter)), null, GlanceModifier.size(size))
    }
}

/** One shape in one colour: a widget can't draw, and a tinted picture follows light and dark by itself. */
@Composable
private fun Shape(size: Dp, color: ColorProvider, grid: Float = size.value, draw: Canvas.(Paint, Float) -> Unit) {
    val side = px(size)
    val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = android.graphics.Color.WHITE; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    Canvas(bitmap).run { val s = side / grid; scale(s, s); draw(paint, grid) }
    Image(ImageProvider(bitmap), null, GlanceModifier.size(size), colorFilter = ColorFilter.tint(color))
}

/** [share] of a circle, clockwise from the top. */
@Composable
internal fun Arc(size: Dp, stroke: Float, share: Float, color: ColorProvider) {
    if (share > 0) Shape(size, color) { p, side ->
        p.strokeWidth = stroke
        drawArc(RectF(stroke / 2, stroke / 2, side - stroke / 2, side - stroke / 2), -90f, 360f * share.coerceAtMost(1f), false, p)
    }
}

/** The check of a habit is drawn on a grid of 30. */
private const val GRID = 30f

@Composable
private fun Plus(size: Dp, color: ColorProvider) = Shape(size, color, GRID) { p, _ -> p.strokeWidth = 2.2f; drawLine(15f, 10f, 15f, 20f, p); drawLine(10f, 15f, 20f, 15f, p) }

/** A habit's check: to do, partly done, done, or missed last time. [plus] = it wants a number. */
@Composable
internal fun HabitMark(size: Dp, look: CheckLook, share: Float, plus: Boolean) {
    val inks = LocalInks.current
    Box(GlanceModifier.size(size), contentAlignment = Alignment.Center) {
        when (look) {
            CheckLook.Partial -> { Arc(size, 3f, 1f, inks.track); Arc(size, 3f, share, inks.done); if (plus) Plus(size, inks.good) }
            CheckLook.Done -> {
                Shape(size, inks.done) { p, side -> p.style = Paint.Style.FILL; drawCircle(side / 2, side / 2, side / 2, p) }
                Shape(size, inks.onDone, GRID) { p, _ -> p.strokeWidth = 2.4f; drawPath(Path().apply { moveTo(9.5f, 15.5f); lineTo(13.3f, 19.2f); lineTo(20.5f, 11.5f) }, p) }
            }
            else -> {
                val color = if (look == CheckLook.Missed) inks.missed else inks.open
                Arc(size, if (look == CheckLook.Missed) 2.5f else 2f, 1f, color)
                if (plus) Plus(size, color)
            }
        }
    }
}

/** How much of today's amount is there, 0 to 1. */
internal val HabitRow.share: Float get() = if (habit.goal > 0) (todayValue / habit.goal).toFloat() else 0f

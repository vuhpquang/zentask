package com.vuhpquang.zentask.android.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.habits.HabitRow

/**
 * ZenTask's own drawings (habit and reward icons, badges, coin, flame) from the assets Gradle copies out of
 * `art/habits`. Parsed once, on first use ([warmUp] does it off the main thread), and never changed after.
 */
object HabitArt {
    const val GRID = 48f
    /** Shares of a tile. */
    const val TILE_RADIUS = 0.28f
    const val GLYPH = 0.74f
    const val ROUND_GLYPH = 0.68f
    const val EMOJI = 0.5f
    const val REWARD_RADIUS = 0.26f
    const val REWARD_GLYPH = 0.62f
    private const val REWARD_EDGE = 0.33f
    private const val BADGE_NUMBER = 14.5f
    private const val BADGE_NUMBER_Y = 87f

    private val heavy by lazy { Typeface.create(Typeface.DEFAULT, 800, false) }

    @Volatile private var app: Context? = null

    val data: HabitArtData by lazy {
        fun read(name: String) = app!!.assets.open("habits/$name.json").bufferedReader().use { it.readText() }
        HabitArtData.parse(read("habit-icons"), read("reward-icons"), read("art"))
    }

    fun start(context: Context) { app = context.applicationContext }

    fun warmUp() { data }

    fun newPaint() = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }

    /** Draws [icon] into the square at [left], [top] (pixels). */
    fun drawIcon(canvas: Canvas, icon: ArtIcon, tone: ArtTone, left: Float, top: Float, size: Float, paint: Paint) {
        canvas.save()
        canvas.translate(left, top)
        canvas.scale(size / GRID, size / GRID)
        for (l in icon.layers) {
            paint.color = when (l.ink) { ArtInk.Main -> tone.main; ArtInk.Ink -> tone.ink; ArtInk.Light -> tone.light }
            if (l.width == null) paint.style = Paint.Style.FILL else { paint.style = Paint.Style.STROKE; paint.strokeWidth = l.width }
            canvas.drawPath(l.drawn, paint)
        }
        canvas.restore()
    }

    /** Draws [picture] [width] pixels wide. [tagEdge] = the colour behind a badge, which its number tag is cut out with. */
    fun drawPicture(canvas: Canvas, picture: Picture, dark: Boolean, left: Float, top: Float, width: Float, paint: Paint, tagEdge: Int? = null, number: String = "", tag: Boolean = true) {
        canvas.save()
        canvas.translate(left, top)
        canvas.scale(width / picture.width, width / picture.width)
        canvas.translate(-picture.x, -picture.y)
        val layers = picture.layers(dark)
        layers.forEachIndexed { i, l ->
            val isTag = number.isNotEmpty() && i == layers.lastIndex
            if (isTag && !tag) return@forEachIndexed
            l.fill?.let { paint.style = Paint.Style.FILL; paint.color = it; canvas.drawPath(l.drawn, paint) }
            l.stroke?.let {
                paint.style = Paint.Style.STROKE; paint.strokeWidth = l.width; paint.color = if (isTag) tagEdge ?: it else it
                canvas.drawPath(l.drawn, paint)
            }
        }
        if (number.isNotEmpty() && tag) {
            paint.style = Paint.Style.FILL; paint.color = android.graphics.Color.WHITE
            paint.textSize = BADGE_NUMBER; paint.typeface = heavy; paint.textAlign = Paint.Align.CENTER
            canvas.drawText(number, 48f, BADGE_NUMBER_Y - (paint.ascent() + paint.descent()) / 2, paint)
        }
        canvas.restore()
    }

    /** A habit's tile as a picture for notifications and widgets, where Compose can't draw. */
    fun tileBitmap(iconId: String?, emoji: String?, tone: String, size: Int, dark: Boolean): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = newPaint()
        val t = data.tone(tone, dark)
        paint.color = t.tile
        val r = size * TILE_RADIUS
        canvas.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), r, r, paint)
        val icon = iconId?.let { data.icons[it] }
        if (icon != null) {
            val g = size * GLYPH
            drawIcon(canvas, icon, t, (size - g) / 2, (size - g) / 2, g, paint)
        } else if (!emoji.isNullOrEmpty()) {
            paint.style = Paint.Style.FILL; paint.textSize = size * EMOJI; paint.textAlign = Paint.Align.CENTER; paint.color = t.ink
            canvas.drawText(emoji, size / 2f, size / 2f - (paint.ascent() + paint.descent()) / 2, paint)
        }
        return bitmap
    }

    /** A progress ring as a picture (widgets): [share] of the circle in [color] over [track]. */
    fun ringBitmap(size: Int, stroke: Float, share: Float, color: Int, track: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = newPaint().apply { style = Paint.Style.STROKE; strokeWidth = stroke }
        val box = RectF(stroke / 2, stroke / 2, size - stroke / 2, size - stroke / 2)
        paint.color = track
        canvas.drawArc(box, 0f, 360f, false, paint)
        if (share > 0) { paint.color = color; canvas.drawArc(box, -90f, 360f * share.coerceIn(0f, 1f), false, paint) }
        return bitmap
    }

    internal val rewardEdge: Float get() = REWARD_EDGE
}

/** A tone for Compose: pale tile (also the wash of a day part), main and deep ink. */
class ToneColors(val tile: Color, val main: Color, val ink: Color)

@Composable
fun artTone(name: String): ToneColors = HabitArt.data.tone(name, Zen.dark).let { ToneColors(Color(it.tile), Color(it.main), Color(it.ink)) }

/** A drawn icon on its pale tile; [round] inside rings. An emoji without a drawing stays an emoji. */
@Composable
fun HabitIcon(iconId: String?, tone: String, size: Dp, modifier: Modifier = Modifier, emoji: String? = null, round: Boolean = false, radius: Dp = size * HabitArt.TILE_RADIUS, glyph: Float = if (round) HabitArt.ROUND_GLYPH else HabitArt.GLYPH) {
    val t = HabitArt.data.tone(tone, Zen.dark)
    val icon = iconId?.let { HabitArt.data.icons[it] }
    ArtTile(icon, t, size, if (round) CircleShape else RoundedCornerShape(radius), glyph, modifier, if (icon == null) emoji else null)
}

@Composable
fun HabitIcon(row: HabitRow, size: Dp, modifier: Modifier = Modifier, round: Boolean = false) =
    HabitIcon(row.iconId, row.tone, size, modifier, emoji = row.habit.icon, round = round)

/** A reward's icon: its tile has a thin edge of its own tone. */
@Composable
fun RewardIcon(id: String, tone: String, size: Dp, modifier: Modifier = Modifier) {
    val t = HabitArt.data.tone(tone, Zen.dark)
    val shape = RoundedCornerShape(size * HabitArt.REWARD_RADIUS)
    ArtTile(HabitArt.data.reward(id), t, size, shape, HabitArt.REWARD_GLYPH, modifier.border(1.dp, Color(t.main).copy(alpha = HabitArt.rewardEdge), shape))
}

@Composable
private fun ArtTile(icon: ArtIcon?, t: ArtTone, size: Dp, shape: androidx.compose.ui.graphics.Shape, glyph: Float, modifier: Modifier, emoji: String? = null) {
    val paint = remember { HabitArt.newPaint() }
    Box(
        modifier.size(size).clip(shape).background(Color(t.tile)).drawBehind {
            if (icon != null) drawIntoCanvas {
                val g = this.size.width * glyph
                HabitArt.drawIcon(it.nativeCanvas, icon, t, (this.size.width - g) / 2, (this.size.height - g) / 2, g, paint)
            }
        },
        contentAlignment = Alignment.Center,
    ) { if (!emoji.isNullOrEmpty()) Text(emoji, fontSize = with(LocalDensity.current) { (size * HabitArt.EMOJI).toSp() }) }
}

/** A drawn icon without its tile (the icon picker's cells keep the tile; New reward's grid doesn't). */
@Composable
fun ArtGlyph(icon: ArtIcon, tone: String, size: Dp, modifier: Modifier = Modifier) {
    val t = HabitArt.data.tone(tone, Zen.dark)
    val paint = remember { HabitArt.newPaint() }
    Box(modifier.size(size).drawBehind { drawIntoCanvas { HabitArt.drawIcon(it.nativeCanvas, icon, t, 0f, 0f, this.size.width, paint) } })
}

@Composable
private fun ArtPicture(picture: Picture, width: Dp, modifier: Modifier = Modifier, edge: Color? = null, number: String = "", tag: Boolean = true) {
    val dark = Zen.dark
    val paint = remember { HabitArt.newPaint() }
    Box(modifier.size(width, width * (picture.height / picture.width)).drawBehind {
        drawIntoCanvas { HabitArt.drawPicture(it.nativeCanvas, picture, dark, 0f, 0f, this.size.width, paint, edge?.toArgb(), number, tag) }
    })
}

@Composable
fun Coin(size: Dp, modifier: Modifier = Modifier) = ArtPicture(HabitArt.data.coin, size, modifier)

/** [height] tall; the drawing is narrower than it is high. */
@Composable
fun Flame(height: Dp, modifier: Modifier = Modifier) = HabitArt.data.flame.let { ArtPicture(it, height * (it.width / it.height), modifier) }

/** A badge by its id; [edge] is the colour it lies on. Without its [tag] it stands for its family, not for a number. */
@Composable
fun BadgeArt(id: String, width: Dp, modifier: Modifier = Modifier, locked: Boolean = false, edge: Color = MaterialTheme.colorScheme.surfaceContainer, tag: Boolean = true) {
    val b = HabitArt.data.badges[id] ?: return
    ArtPicture(if (locked) b.locked else b.earned, width, modifier, edge, b.number, tag)
}

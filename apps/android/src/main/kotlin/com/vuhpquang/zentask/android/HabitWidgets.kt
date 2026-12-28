package com.vuhpquang.zentask.android

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.ColorFilter
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.vuhpquang.zentask.android.ui.CheckLook
import com.vuhpquang.zentask.android.ui.HabitArt
import com.vuhpquang.zentask.android.ui.HabitLine
import com.vuhpquang.zentask.android.ui.HabitPage
import com.vuhpquang.zentask.android.ui.HabitWords
import com.vuhpquang.zentask.android.ui.LocalPalette
import com.vuhpquang.zentask.android.ui.Zen
import com.vuhpquang.zentask.android.ui.widgetColors
import com.vuhpquang.zentask.appearance.ThemePalettes
import com.vuhpquang.zentask.habits.HabitRow
import com.vuhpquang.zentask.habits.isAvoid
import com.vuhpquang.zentask.model.Habit

/** The three habit widgets read the same rows: live habits, in the owner's order. */
abstract class HabitWidgetBase : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val zen = (context.applicationContext as ZenTaskApplication).zen
        val first = load(zen)
        provideContent {
            // The session stays alive between updates: reload on every data change, not just once.
            val revision by zen.revision.collectAsState()
            val rows by produceState(first, revision) { value = load(zen) }
            // The drawings are bitmaps, so they take the system's mode of the moment (text follows by itself).
            val dark = LocalContext.current.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            val lightId by zen.themeLight.collectAsState()
            val darkId by zen.themeDark.collectAsState()
            CompositionLocalProvider(LocalPalette provides if (dark) ThemePalettes.dark(darkId) else ThemePalettes.light(lightId)) {
                GlanceTheme(colors = widgetColors(zen)) { Content(rows) }
            }
        }
    }

    private fun load(zen: ZenApp): List<HabitRow> = zen.core.habits.rows().filter { !it.archived }

    @Composable
    protected abstract fun Content(rows: List<HabitRow>)
}

private fun today(rows: List<HabitRow>) = rows.filter { !it.habit.isAvoid && (it.dueToday || it.doneToday) }

private fun open(page: String) = actionStartActivity<MainActivity>(actionParametersOf(TodayWidget.AREA_KEY to HABIT_PAGE + page))
private val openHabits get() = actionStartActivity<MainActivity>(actionParametersOf(TodayWidget.AREA_KEY to Area.Habits.name))

private val card: GlanceModifier @Composable get() = GlanceModifier.fillMaxSize().background(GlanceTheme.colors.surface).cornerRadius(24.dp)

@Composable
private fun text(size: Int, color: ColorProvider = GlanceTheme.colors.onSurface, bold: Boolean = false, medium: Boolean = false) =
    TextStyle(color = color, fontSize = size.sp, fontWeight = if (bold) FontWeight.Bold else if (medium) FontWeight.Medium else FontWeight.Normal)

@Composable
private fun px(dp: Dp): Int = (dp.value * LocalContext.current.resources.displayMetrics.density).toInt()

@Composable
private fun Tile(row: HabitRow, size: Dp) =
    Image(ImageProvider(HabitArt.tileBitmap(row.iconId, row.habit.icon, row.tone, px(size), Zen.dark)), null, GlanceModifier.size(size))

/** A ring of [share] with [size] and [stroke] in dp. */
@Composable
private fun ring(share: Float, size: Dp, stroke: Dp): Bitmap = WidgetArt.ring(share, px(size), px(stroke).toFloat(), Zen.chip.toArgb(), Zen.done.toArgb())

/** Today's habits: tap the check to check in, the name to open it. */
class HabitsWidget : HabitWidgetBase() {
    @Composable
    override fun Content(rows: List<HabitRow>) {
        val today = today(rows)
        Column(card.clickable(openHabits).padding(horizontal = 14.dp, vertical = 8.dp)) {
            Row(GlanceModifier.fillMaxWidth().height(42.dp).clickable(openHabits), verticalAlignment = Alignment.CenterVertically) {
                Text("Habits", GlanceModifier.defaultWeight().padding(start = 2.dp), style = text(16, bold = true))
                if (today.isNotEmpty()) Text("${today.count { it.doneToday }}/${today.size}", style = text(14, ColorProvider(Zen.good), bold = true))
                Box(GlanceModifier.size(48.dp).clickable(open(HabitPage.NEW)).semantics { contentDescription = "New habit" }, contentAlignment = Alignment.Center) {
                    Image(ImageProvider(R.drawable.ic_widget_add), null, GlanceModifier.size(24.dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.primary))
                }
            }
            if (today.isEmpty()) Text("No habits today", style = text(14, GlanceTheme.colors.onSurfaceVariant), modifier = GlanceModifier.padding(top = 8.dp).clickable(openHabits))
            else LazyColumn(GlanceModifier.fillMaxSize()) {
                items(today, itemId = { it.habit.id.hashCode().toLong() }) { row -> Line(row) }
            }
        }
    }

    @Composable
    private fun Line(row: HabitRow) {
        val line = HabitWords.line(row)
        val page = open(HabitPage.one(row.habit.id))
        Row(GlanceModifier.fillMaxWidth().height(54.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(GlanceModifier.defaultWeight().clickable(page), verticalAlignment = Alignment.CenterVertically) {
                Tile(row, 38.dp)
                Spacer(GlanceModifier.width(12.dp))
                Column {
                    Text(row.habit.name.ifBlank { "Habit" }, maxLines = 1, style = text(15, medium = true))
                    Text(line.text, maxLines = 1, style = text(13, if (line.tone == HabitLine.Mood.Slip) ColorProvider(Zen.slipInk) else GlanceTheme.colors.onSurfaceVariant))
                }
            }
            // A number to type needs the app.
            val check = if (HabitWords.asksAmount(row.habit)) page else actionRunCallback<CheckInHabitAction>(actionParametersOf(HABIT_KEY to row.habit.id))
            Box(GlanceModifier.size(48.dp).clickable(check).semantics { contentDescription = "Check in ${row.habit.name}" + if (row.doneToday) ", done" else "" }, contentAlignment = Alignment.CenterEnd) {
                val look = HabitWords.look(row)
                val open = if (look == CheckLook.Missed) Zen.slip else Zen.accent
                Image(ImageProvider(WidgetArt.check(look, if (row.habit.goal > 0) (row.todayValue / row.habit.goal).toFloat() else 0f, HabitWords.asksAmount(row.habit), px(30.dp),
                    open.toArgb(), Zen.done.toArgb(), Zen.onAccent.toArgb(), Zen.chip.toArgb(), Zen.good.toArgb())), null, GlanceModifier.size(30.dp))
            }
        }
    }

    companion object {
        val HABIT_KEY = ActionParameters.Key<String>("habitId")
    }
}

/** How much of today is done, and what comes next. */
class HabitRingWidget : HabitWidgetBase() {
    override val sizeMode = SizeMode.Exact

    @Composable
    override fun Content(rows: List<HabitRow>) {
        val today = today(rows)
        val done = today.count { it.doneToday }
        val size: DpSize = LocalSize.current
        val next = today.filter { !it.doneToday && !it.skippedToday }.take(((size.width.value - 24) / 38).toInt().coerceIn(1, 4))
        val icons = next.isNotEmpty() && size.height >= 130.dp
        val side = minOf(size.width.value - 28, size.height.value - 28 - if (icons) 48 else 0).coerceIn(48f, 120f).dp
        Column(card.clickable(openHabits).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
            Box(GlanceModifier.size(side).semantics { contentDescription = "$done of ${today.size} habits done" }, contentAlignment = Alignment.Center) {
                Image(ImageProvider(ring(if (today.isEmpty()) 0f else done.toFloat() / today.size, side, 10.dp)), null, GlanceModifier.size(side))
                Text("$done/${today.size}", style = text((side.value * 0.27f).toInt().coerceIn(14, 28), bold = true))
            }
            if (icons) Row(GlanceModifier.padding(top = 14.dp)) {
                next.forEachIndexed { i, r ->
                    if (i > 0) Spacer(GlanceModifier.width(6.dp))
                    Tile(r, 32.dp)
                }
            }
        }
    }
}

/** The first habit to quit (or keep under a limit): its clean days, and the wait timer one tap away. */
class HabitQuitWidget : HabitWidgetBase() {
    @Composable
    override fun Content(rows: List<HabitRow>) {
        val row = rows.firstOrNull { it.habit.kind == Habit.KIND_QUIT } ?: rows.firstOrNull { it.habit.isAvoid }
        if (row == null) {
            Box(card.clickable(open(HabitPage.NEW)).padding(14.dp), contentAlignment = Alignment.Center) { Text("Nothing to quit", style = text(14, GlanceTheme.colors.onSurfaceVariant)) }
            return
        }
        Column(card.clickable(open(HabitPage.one(row.habit.id))).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tile(row, 38.dp)
                Text(row.habit.name, GlanceModifier.padding(start = 10.dp), maxLines = 2, style = text(14, medium = true))
            }
            Row(GlanceModifier.padding(vertical = 6.dp), verticalAlignment = Alignment.Bottom) {
                Text(HabitWords.number(row), style = text(34, bold = true))
                Text(HabitWords.numberUnit(row), GlanceModifier.padding(start = 6.dp, bottom = 6.dp), maxLines = 1, style = text(14, GlanceTheme.colors.onSurfaceVariant))
            }
            Row(
                GlanceModifier.fillMaxWidth().height(48.dp).cornerRadius(24.dp).background(GlanceTheme.colors.primaryContainer).clickable(open(HabitPage.wait(row.habit.id))),
                horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(ImageProvider(R.drawable.ic_widget_timer), null, GlanceModifier.size(20.dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimaryContainer))
                Text("${HabitWords.wait(row.habit)} min", GlanceModifier.padding(start = 8.dp), style = text(15, GlanceTheme.colors.onPrimaryContainer, bold = true))
            }
        }
    }
}

class CheckInHabitAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[HabitsWidget.HABIT_KEY] ?: return
        (context.applicationContext as ZenTaskApplication).zen.checkIn(id)
        TodayWidget.refresh(context)
    }
}

class HabitsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HabitsWidget()
}

class HabitRingWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HabitRingWidget()
}

class HabitQuitWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HabitQuitWidget()
}

/** Rings and checks as pictures: a widget can't draw. */
private object WidgetArt {
    private fun stroke(width: Float, color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = width; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; this.color = color }

    fun ring(share: Float, size: Int, width: Float, track: Int, color: Int): Bitmap {
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val box = RectF(width / 2, width / 2, size - width / 2, size - width / 2)
        c.drawOval(box, stroke(width, track))
        if (share > 0) c.drawArc(box, -90f, 360 * share.coerceAtMost(1f), false, stroke(width, color))
        return b
    }

    fun check(look: CheckLook, share: Float, plus: Boolean, size: Int, open: Int, done: Int, onDone: Int, track: Int, good: Int): Bitmap {
        val s = size / 30f
        if (look == CheckLook.Partial) return ring(share, size, 3 * s, track, done).also { plus(it, s, good) }
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val mid = size / 2f
        if (look == CheckLook.Done) {
            c.drawCircle(mid, mid, mid, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = done })
            c.drawPath(android.graphics.Path().apply { moveTo(9.5f * s, 15.5f * s); lineTo(13.3f * s, 19.2f * s); lineTo(20.5f * s, 11.5f * s) }, stroke(2.4f * s, onDone))
        } else {
            val w = (if (look == CheckLook.Missed) 2.5f else 2f) * s
            c.drawCircle(mid, mid, mid - w / 2, stroke(w, open))
            if (plus) plus(b, s, open)
        }
        return b
    }

    private fun plus(b: Bitmap, s: Float, color: Int) {
        val c = Canvas(b); val p = stroke(2.2f * s, color)
        c.drawLine(15 * s, 10 * s, 15 * s, 20 * s, p); c.drawLine(10 * s, 15 * s, 20 * s, 15 * s, p)
    }
}

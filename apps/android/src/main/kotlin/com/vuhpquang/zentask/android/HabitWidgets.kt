package com.vuhpquang.zentask.android

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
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
import androidx.glance.color.ColorProvider as DayNight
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
            // Colours come in pairs, so the launcher switches them with the system even while the app sleeps. Only the
            // icons' own drawings are of one mode, until the next update.
            val dark = LocalContext.current.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            val lightId by zen.themeLight.collectAsState()
            val darkId by zen.themeDark.collectAsState()
            CompositionLocalProvider(LocalPalette provides ThemePalettes.dark(darkId)) {
                val night = shades()
                CompositionLocalProvider(LocalPalette provides ThemePalettes.light(lightId)) {
                    val inks = WidgetInks(shades(), night, dark)
                    CompositionLocalProvider(LocalInks provides inks) { GlanceTheme(colors = widgetColors(zen)) { Content(rows) } }
                }
            }
        }
    }

    private fun load(zen: ZenApp): List<HabitRow> = zen.core.habits.rows().filter { !it.archived }

    @Composable
    protected abstract fun Content(rows: List<HabitRow>)
}

/** The colours of one look that Glance's theme has no name for. */
private class Shades(val card: Color, val good: Color, val done: Color, val onDone: Color, val track: Color, val open: Color, val missed: Color, val slip: Color)

@Composable
private fun shades() = Shades(Zen.card, Zen.good, Zen.done, Zen.onAccent, Zen.track, Zen.accent, Zen.slip, Zen.slipInk)

private class WidgetInks(day: Shades, night: Shades, val dark: Boolean) {
    val card = DayNight(day.card, night.card)
    val good = DayNight(day.good, night.good)
    val done = DayNight(day.done, night.done)
    val onDone = DayNight(day.onDone, night.onDone)
    val track = DayNight(day.track, night.track)
    val open = DayNight(day.open, night.open)
    val missed = DayNight(day.missed, night.missed)
    val slip = DayNight(day.slip, night.slip)
}

private val LocalInks = staticCompositionLocalOf<WidgetInks> { error("Habit widgets only") }

private fun today(rows: List<HabitRow>) = rows.filter { !it.habit.isAvoid && (it.dueToday || it.doneToday) }

private fun open(page: String) = actionStartActivity<MainActivity>(actionParametersOf(TodayWidget.AREA_KEY to HABIT_PAGE + page))
private val openHabits get() = actionStartActivity<MainActivity>(actionParametersOf(TodayWidget.AREA_KEY to Area.Habits.name))

private val card: GlanceModifier @Composable get() = GlanceModifier.fillMaxSize().background(LocalInks.current.card).cornerRadius(24.dp)

@Composable
private fun text(size: Int, color: ColorProvider = GlanceTheme.colors.onSurface, bold: Boolean = false, medium: Boolean = false) =
    TextStyle(color = color, fontSize = size.sp, fontWeight = if (bold) FontWeight.Bold else if (medium) FontWeight.Medium else FontWeight.Normal)

@Composable
private fun px(dp: Dp): Int = (dp.value * LocalContext.current.resources.displayMetrics.density).toInt()

@Composable
private fun Tile(row: HabitRow, size: Dp) {
    val tile = HabitArt.data.let { DayNight(Color(it.tone(row.tone, false).tile), Color(it.tone(row.tone, true).tile)) }
    Box(GlanceModifier.size(size).background(tile).cornerRadius(size * HabitArt.TILE_RADIUS)) {
        Image(ImageProvider(HabitArt.tileBitmap(row.iconId, row.habit.icon, row.tone, px(size), LocalInks.current.dark, tile = false)), null, GlanceModifier.size(size))
    }
}

/** One shape in one colour: a widget can't draw, and a tinted picture follows light and dark by itself. */
@Composable
private fun Shape(size: Dp, color: ColorProvider, draw: Canvas.(Paint, Float) -> Unit) {
    val side = px(size)
    val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = android.graphics.Color.WHITE; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    Canvas(bitmap).run { val s = side / size.value; scale(s, s); draw(paint, size.value) }
    Image(ImageProvider(bitmap), null, GlanceModifier.size(size), colorFilter = ColorFilter.tint(color))
}

/** [share] of a circle, clockwise from the top. */
@Composable
private fun Arc(size: Dp, stroke: Float, share: Float, color: ColorProvider) {
    if (share > 0) Shape(size, color) { p, side ->
        p.strokeWidth = stroke
        drawArc(RectF(stroke / 2, stroke / 2, side - stroke / 2, side - stroke / 2), -90f, 360f * share.coerceAtMost(1f), false, p)
    }
}

@Composable
private fun Plus(color: ColorProvider) = Shape(CHECK, color) { p, _ -> p.strokeWidth = 2.2f; drawLine(15f, 10f, 15f, 20f, p); drawLine(10f, 15f, 20f, 15f, p) }

private val CHECK = 30.dp

@Composable
private fun Check(look: CheckLook, share: Float, plus: Boolean) {
    val inks = LocalInks.current
    Box(GlanceModifier.size(CHECK), contentAlignment = Alignment.Center) {
        when (look) {
            CheckLook.Partial -> { Arc(CHECK, 3f, 1f, inks.track); Arc(CHECK, 3f, share, inks.done); Plus(inks.good) }
            CheckLook.Done -> {
                Shape(CHECK, inks.done) { p, side -> p.style = Paint.Style.FILL; drawCircle(side / 2, side / 2, side / 2, p) }
                Shape(CHECK, inks.onDone) { p, _ -> p.strokeWidth = 2.4f; drawPath(Path().apply { moveTo(9.5f, 15.5f); lineTo(13.3f, 19.2f); lineTo(20.5f, 11.5f) }, p) }
            }
            else -> {
                val color = if (look == CheckLook.Missed) inks.missed else inks.open
                Arc(CHECK, if (look == CheckLook.Missed) 2.5f else 2f, 1f, color)
                if (plus) Plus(color)
            }
        }
    }
}

/** Today's habits: tap the check to check in, the name to open it. */
class HabitsWidget : HabitWidgetBase() {
    @Composable
    override fun Content(rows: List<HabitRow>) {
        val today = today(rows)
        Column(card.clickable(openHabits).padding(horizontal = 14.dp, vertical = 8.dp)) {
            Row(GlanceModifier.fillMaxWidth().height(42.dp).clickable(openHabits), verticalAlignment = Alignment.CenterVertically) {
                Text("Habits", GlanceModifier.defaultWeight().padding(start = 2.dp), style = text(16, bold = true))
                if (today.isNotEmpty()) Text("${today.count { it.doneToday }}/${today.size}", style = text(14, LocalInks.current.good, bold = true))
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
                    Text(line.text, maxLines = 1, style = text(13, if (line.tone == HabitLine.Mood.Slip) LocalInks.current.slip else GlanceTheme.colors.onSurfaceVariant))
                }
            }
            // A number to type needs the app.
            val check = if (HabitWords.asksAmount(row.habit)) page else actionRunCallback<CheckInHabitAction>(actionParametersOf(HABIT_KEY to row.habit.id))
            Box(GlanceModifier.size(48.dp).clickable(check).semantics { contentDescription = "Check in ${row.habit.name}" + if (row.doneToday) ", done" else "" }, contentAlignment = Alignment.CenterEnd) {
                Check(HabitWords.look(row), if (row.habit.goal > 0) (row.todayValue / row.habit.goal).toFloat() else 0f, HabitWords.asksAmount(row.habit))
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
                Arc(side, 10f, 1f, LocalInks.current.track)
                Arc(side, 10f, if (today.isEmpty()) 0f else done.toFloat() / today.size, LocalInks.current.done)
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

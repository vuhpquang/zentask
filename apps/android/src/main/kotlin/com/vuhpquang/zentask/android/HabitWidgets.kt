package com.vuhpquang.zentask.android

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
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
import androidx.glance.text.Text
import com.vuhpquang.zentask.android.ui.CheckLook
import com.vuhpquang.zentask.android.ui.HabitLine
import com.vuhpquang.zentask.android.ui.HabitPage
import com.vuhpquang.zentask.android.ui.HabitWords
import com.vuhpquang.zentask.habits.HabitRow
import com.vuhpquang.zentask.habits.isAvoid
import com.vuhpquang.zentask.model.Habit

/** The three habit widgets read the same rows: live habits, in the owner's order. */
abstract class HabitWidgetBase : InkWidget<List<HabitRow>>() {
    override suspend fun load(zen: ZenApp): List<HabitRow> = zen.core.habits.rows().filter { !it.archived }
}

private fun today(rows: List<HabitRow>) = rows.filter { !it.habit.isAvoid && (it.dueToday || it.doneToday) }

internal fun openHabitPage(page: String) = actionStartActivity<MainActivity>(actionParametersOf(TodayWidget.AREA_KEY to HABIT_PAGE + page))
internal val openHabits get() = actionStartActivity<MainActivity>(actionParametersOf(TodayWidget.AREA_KEY to Area.Habits.name))

/** Today's habits: tap the check to check in, the name to open it. */
class HabitsWidget : HabitWidgetBase() {
    @Composable
    override fun Content(data: List<HabitRow>) {
        val today = today(data)
        Column(widgetCard.clickable(openHabits).padding(horizontal = 14.dp, vertical = 8.dp)) {
            Row(GlanceModifier.fillMaxWidth().height(42.dp).clickable(openHabits), verticalAlignment = Alignment.CenterVertically) {
                Text("Habits", GlanceModifier.defaultWeight().padding(start = 2.dp), style = text(16, bold = true))
                if (today.isNotEmpty()) Text("${today.count { it.doneToday }}/${today.size}", style = text(14, LocalInks.current.good, bold = true))
                Box(GlanceModifier.size(48.dp).clickable(openHabitPage(HabitPage.NEW)).semantics { contentDescription = "New habit" }, contentAlignment = Alignment.Center) {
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
        val page = openHabitPage(HabitPage.one(row.habit.id))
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
                HabitMark(30.dp, HabitWords.look(row), row.share, plus = HabitWords.asksAmount(row.habit) || HabitWords.look(row) == CheckLook.Partial)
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
    override fun Content(data: List<HabitRow>) {
        val today = today(data)
        val done = today.count { it.doneToday }
        val size: DpSize = LocalSize.current
        val next = today.filter { !it.doneToday && !it.skippedToday }.take(((size.width.value - 24) / 38).toInt().coerceIn(1, 4))
        val icons = next.isNotEmpty() && size.height >= 130.dp
        val side = minOf(size.width.value - 28, size.height.value - 28 - if (icons) 48 else 0).coerceIn(48f, 120f).dp
        Column(widgetCard.clickable(openHabits).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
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
    override fun Content(data: List<HabitRow>) {
        val row = data.firstOrNull { it.habit.kind == Habit.KIND_QUIT } ?: data.firstOrNull { it.habit.isAvoid }
        if (row == null) {
            Box(widgetCard.clickable(openHabitPage(HabitPage.NEW)).padding(14.dp), contentAlignment = Alignment.Center) { Text("Nothing to quit", style = text(14, GlanceTheme.colors.onSurfaceVariant)) }
            return
        }
        Column(widgetCard.clickable(openHabitPage(HabitPage.one(row.habit.id))).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tile(row, 38.dp)
                Text(row.habit.name, GlanceModifier.padding(start = 10.dp), maxLines = 2, style = text(14, medium = true))
            }
            Row(GlanceModifier.padding(vertical = 6.dp), verticalAlignment = Alignment.Bottom) {
                Text(HabitWords.number(row), style = text(34, bold = true))
                Text(HabitWords.numberUnit(row), GlanceModifier.padding(start = 6.dp, bottom = 6.dp), maxLines = 1, style = text(14, GlanceTheme.colors.onSurfaceVariant))
            }
            Row(
                GlanceModifier.fillMaxWidth().height(48.dp).cornerRadius(24.dp).background(GlanceTheme.colors.primaryContainer).clickable(openHabitPage(HabitPage.wait(row.habit.id))),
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
        TodayWidget.answer(context)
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

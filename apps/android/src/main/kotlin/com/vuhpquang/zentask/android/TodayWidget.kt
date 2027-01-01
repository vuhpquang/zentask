package com.vuhpquang.zentask.android

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.CheckBox
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.ColorFilter
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.size
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.vuhpquang.zentask.android.ui.dateText
import com.vuhpquang.zentask.android.ui.widgetColors
import com.vuhpquang.zentask.tasks.SmartList
import com.vuhpquang.zentask.tasks.TaskFilter
import com.vuhpquang.zentask.tasks.isOpen

/** One open task on the widget. */
private data class WidgetRow(val id: String, val title: String, val detail: String?, val overdue: Boolean)

/**
 * Home-screen widget: today's open tasks (the Today smart list, overdue included), tick to complete,
 * tap to open the app. Refreshed by [ZenApp] after every data change.
 */
open class TodayWidget(private val list: SmartList = SmartList.TODAY, private val heading: String = "Today") : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val zen = (context.applicationContext as ZenTaskApplication).zen
        val first = load(context)
        provideContent {
            // The session stays alive between updates: reload on every data change, not just once.
            val revision by zen.revision.collectAsState()
            val rows by produceState(first, revision) { value = load(context) }
            GlanceTheme(colors = widgetColors(zen)) { Content(rows) }
        }
    }

    private suspend fun load(context: Context): List<WidgetRow> {
        val core = (context.applicationContext as ZenTaskApplication).zen.core
        val index = core.loadIndex()
        val filter = TaskFilter.Smart(list)
        val now = System.currentTimeMillis()
        return core.sections(index, filter, core.viewOptions(filter))
            .filter { !it.isCompleted }
            .flatMap { it.rows }
            .take(MAX_ROWS)
            .map { r ->
                val t = r.task
                val day = core.taskDayMillis(index, t)
                val due = t.dueDate ?: t.startDate
                WidgetRow(t.id, t.title.ifBlank { "Untitled" }, day?.let { dateText(it, t) }, overdue = due != null && due < now && !t.isAllDay)
            }
    }

    @Composable
    private fun Content(rows: List<WidgetRow>) {
        // Anywhere but a task or "+" opens this list; a tap on the title has the whole header row to land on.
        val openList = actionStartActivity<MainActivity>(actionParametersOf(LIST_KEY to "smart:${list.name}"))
        Column(
            GlanceModifier.fillMaxSize().clickable(openList).background(GlanceTheme.colors.surface).cornerRadius(20.dp).padding(12.dp),
        ) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(heading, style = TextStyle(color = GlanceTheme.colors.primary, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                    modifier = GlanceModifier.defaultWeight().padding(vertical = 6.dp).clickable(openList))
                Text(rows.size.toString(), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp))
                Spacer(GlanceModifier.width(10.dp))
                Box(
                    GlanceModifier.size(40.dp).cornerRadius(12.dp).background(GlanceTheme.colors.primary).clickable(actionStartActivity<QuickAddActivity>(
                        if (list == SmartList.TODAY) actionParametersOf(TODAY_KEY to "1") else actionParametersOf())),
                    contentAlignment = Alignment.Center,
                ) { Image(ImageProvider(R.drawable.ic_widget_add), "Add task", GlanceModifier.size(22.dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimary)) }
            }
            if (rows.isEmpty()) {
                Text(
                    if (list == SmartList.TODAY) "Nothing left for today" else "Nothing coming up",
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 14.sp),
                    modifier = GlanceModifier.padding(top = 12.dp).clickable(openList),
                )
            } else {
                LazyColumn(GlanceModifier.fillMaxSize().padding(top = 6.dp)) {
                    items(rows, itemId = { it.id.hashCode().toLong() }) { row ->
                        Row(GlanceModifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            CheckBox(
                                checked = false,
                                onCheckedChange = actionRunCallback<CompleteTaskAction>(actionParametersOf(TASK_KEY to row.id)),
                            )
                            Column(GlanceModifier.defaultWeight().clickable(actionStartActivity<MainActivity>(actionParametersOf(OPEN_KEY to row.id)))) {
                                Text(row.title, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp))
                                row.detail?.let {
                                    Text(it, maxLines = 1, style = TextStyle(color = if (row.overdue) GlanceTheme.colors.error else GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    companion object {
        private const val MAX_ROWS = 30
        val TASK_KEY = ActionParameters.Key<String>("taskId")
        /** Same name as [MainActivity.EXTRA_OPEN_TASK]: Glance passes start-activity parameters as extras. */
        val OPEN_KEY = ActionParameters.Key<String>(MainActivity.EXTRA_OPEN_TASK)
        val LIST_KEY = ActionParameters.Key<String>(MainActivity.EXTRA_OPEN_LIST)
        val AREA_KEY = ActionParameters.Key<String>(MainActivity.EXTRA_OPEN_AREA)

        val QUICK_ADD_KEY = ActionParameters.Key<String>(MainActivity.EXTRA_QUICK_ADD)
        val TODAY_KEY = ActionParameters.Key<String>(QuickAddActivity.EXTRA_TODAY)
        val MINUTE_KEY = ActionParameters.Key<String>(QuickAddActivity.EXTRA_MINUTE)

        /** After a tap on a widget: the two large ones read the day at once, not only when the change has gone round the app. */
        suspend fun answer(context: Context) {
            (context.applicationContext as ZenTaskApplication).zen.widgetTick.value += 1
            refreshNow(context)
            refresh(context)
        }

        /** Redraws every ZenTask widget (after a data change). */
        suspend fun refresh(context: Context) {
            TodayWidget().updateAll(context)
            UpcomingWidget().updateAll(context)
            HabitsWidget().updateAll(context)
            HabitRingWidget().updateAll(context)
            HabitQuitWidget().updateAll(context)
            CountdownWidget().updateAll(context)
            SubscriptionsWidget().updateAll(context)
            refreshNow(context)
        }

        /** The two that show what time it is. */
        suspend fun refreshNow(context: Context) {
            DayWidget().updateAll(context)
            NowWidget().updateAll(context)
        }
    }
}

class CompleteTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[TodayWidget.TASK_KEY] ?: return
        val zen = (context.applicationContext as ZenTaskApplication).zen
        zen.core.task(id)?.takeIf { it.isOpen && !it.deleted && it.trashedAt == null }?.let { zen.core.actions.complete(id) }
        TodayWidget.answer(context)
    }
}

/** "Move all to today", as on Today: times are kept. */
class MoveOverdueAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val core = (context.applicationContext as ZenTaskApplication).zen.core
        core.moveOverdueToToday(core.loadIndex())
        TodayWidget.answer(context)
    }
}

/** The next seven days (Next 7 days smart list). */
class UpcomingWidget : TodayWidget(SmartList.NEXT_7_DAYS, "Next 7 days")

class UpcomingWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = UpcomingWidget()
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()
}

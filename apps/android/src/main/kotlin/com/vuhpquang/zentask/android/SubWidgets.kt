package com.vuhpquang.zentask.android

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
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
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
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
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.Text
import com.vuhpquang.zentask.android.ui.SubPage
import com.vuhpquang.zentask.subs.DueState
import com.vuhpquang.zentask.subs.SubSign
import com.vuhpquang.zentask.subs.SubWidget
import com.vuhpquang.zentask.subs.SubWidgetRow

private val openSubs get() = actionStartActivity<MainActivity>(actionParametersOf(TodayWidget.AREA_KEY to Area.Subscriptions.name))
private fun openSub(id: String) = actionStartActivity<MainActivity>(actionParametersOf(TodayWidget.AREA_KEY to SUB_PAGE + SubPage.one(id)))

/**
 * Renewals (board C2WidAnd): a list where there is room for one, else the next one alone. No amounts: a home screen is in
 * everybody's view. A ring is paid with one press.
 */
class SubscriptionsWidget : InkWidget<SubWidget>() {
    override val sizeMode = SizeMode.Exact

    override suspend fun load(zen: ZenApp): SubWidget = zen.core.subscriptions.widget(0, ROWS).first()

    @Composable
    override fun Content(data: SubWidget) {
        val size = LocalSize.current
        when {
            !data.ready -> Alone("Pick a currency")
            data.next == null && data.rows.isEmpty() -> Alone("Nothing renews")
            size.width >= 220.dp && data.rows.isNotEmpty() -> Rows(data)
            else -> One(data.next ?: data.rows.first())
        }
    }

    @Composable
    private fun Alone(words: String) = Column(widgetCard.clickable(openSubs).padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
        Glyph(R.drawable.ic_widget_repeat, 28.dp, GlanceTheme.colors.primary)
        Text(words, GlanceModifier.padding(top = 8.dp), maxLines = 2, style = text(14, medium = true))
    }

    /** The next one: its tile as long as the words leave room for it. */
    @Composable
    private fun One(row: SubWidgetRow) {
        val letters = Letters(LocalContext.current)
        val left = LocalSize.current.height.value - 2 * EDGE - letters.line(16)
        val second = letters.line(14)
        Column(widgetCard.clickable(openSub(row.subId)).padding(EDGE.dp), verticalAlignment = Alignment.CenterVertically) {
            if (left >= 2 * second + TILE + 8) {
                Tile(row.iconId, row.letter, row.tone, TILE.dp, letter = true)
                Spacer(GlanceModifier.defaultWeight())
            }
            Text(row.name, maxLines = 1, style = text(16, bold = true))
            if (left >= 2 * second) Text(row.day, maxLines = 1, style = text(14))
            Text(if (row.late) row.line else row.away, maxLines = 1, style = text(14, if (row.late) LocalInks.current.overdue else GlanceTheme.colors.onSurfaceVariant))
        }
    }

    @Composable
    private fun Rows(data: SubWidget) = Column(widgetCard.clickable(openSubs).padding(horizontal = 14.dp, vertical = 8.dp)) {
        Row(GlanceModifier.fillMaxWidth().height((letters(16) + 10).coerceAtLeast(36f).dp).clickable(openSubs), verticalAlignment = Alignment.CenterVertically) {
            Text("Renewals", GlanceModifier.defaultWeight().padding(start = 2.dp), maxLines = 1, style = text(16, bold = true))
            data.needs?.let { Text(it, GlanceModifier.padding(end = 2.dp), maxLines = 1, style = text(14, GlanceTheme.colors.onSurfaceVariant)) }
        }
        LazyColumn(GlanceModifier.fillMaxSize()) { items(data.rows, itemId = { it.subId.hashCode().toLong() }) { Line(it) } }
    }

    @Composable
    private fun letters(sp: Int): Float = Letters(LocalContext.current).line(sp)

    @Composable
    private fun Line(row: SubWidgetRow) = Row(GlanceModifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        val page = openSub(row.subId)
        val ring = row.sign == SubSign.RING
        val press = if (ring) actionRunCallback<PaySubAction>(actionParametersOf(PaySubAction.SUB_KEY to row.subId, PaySubAction.DUE_KEY to row.due)) else page
        Box(GlanceModifier.size(width = 40.dp, height = 48.dp).clickable(press).semantics { contentDescription = row.name + if (ring) ", mark paid" else ", pays itself" }, contentAlignment = Alignment.CenterStart) {
            if (ring) Arc(24.dp, 2f, 1f, if (row.late) LocalInks.current.overdue else LocalInks.current.open) else Glyph(R.drawable.ic_widget_repeat, 22.dp, GlanceTheme.colors.onSurfaceVariant)
        }
        Row(GlanceModifier.defaultWeight().height(48.dp).clickable(page), verticalAlignment = Alignment.CenterVertically) {
            // In large text the name needs the room of its tile.
            val tile = LocalSize.current.width.value / LocalContext.current.resources.configuration.fontScale >= 190
            if (tile) Tile(row.iconId, row.letter, row.tone, 32.dp, letter = true)
            Text(row.name, GlanceModifier.defaultWeight().padding(start = if (tile) 10.dp else 0.dp, end = 8.dp), maxLines = 1, style = text(15, medium = true))
            Text(row.line, GlanceModifier.padding(end = 2.dp), maxLines = 1, style = text(14, if (row.late) LocalInks.current.overdue else GlanceTheme.colors.onSurfaceVariant))
        }
    }

    private companion object {
        const val ROWS = 12
        const val EDGE = 14
        const val TILE = 40
    }
}

/** The ring on the widget. What was settled elsewhere since it was drawn stays as it is. */
class PaySubAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[SUB_KEY] ?: return
        val due = parameters[DUE_KEY] ?: return
        val subs = (context.applicationContext as ZenTaskApplication).zen.core.subscriptions
        try {
            if (subs.schedule(id)?.on(due)?.state?.let { it != DueState.PAID && it != DueState.SKIPPED } == true) subs.actions.paid(id, due)
        } catch (e: IllegalArgumentException) {
            Log.w("ZenTask", "Nothing to pay from the widget any more", e)
        }
        TodayWidget.answer(context)
    }

    companion object {
        val SUB_KEY = ActionParameters.Key<String>("subId")
        val DUE_KEY = ActionParameters.Key<Int>("due")
    }
}

class SubscriptionsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SubscriptionsWidget()
}

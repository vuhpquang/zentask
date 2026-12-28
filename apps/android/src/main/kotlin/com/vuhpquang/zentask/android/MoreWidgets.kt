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
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.vuhpquang.zentask.android.ui.widgetColors

private data class CountdownItem(val name: String, val days: Int, val date: String)

/** The nearest countdowns, big number first. */
class CountdownWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val zen = (context.applicationContext as ZenTaskApplication).zen
        val first = load(context)
        provideContent {
            val revision by zen.revision.collectAsState()
            val rows by produceState(first, revision) { value = load(context) }
            GlanceTheme(colors = widgetColors(zen)) { Content(rows) }
        }
    }

    private fun load(context: Context): List<CountdownItem> {
        val core = (context.applicationContext as ZenTaskApplication).zen.core
        val fmt = java.time.format.DateTimeFormatter.ofPattern("EEE, d MMM")
        return core.countdownCards().filter { it.countdown.archivedAt == null && it.daysLeft >= 0 }.sortedBy { it.daysLeft }.take(6).map { c ->
            val date = java.time.Instant.ofEpochMilli(c.dateMillis).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            CountdownItem(c.countdown.name.ifBlank { "Countdown" }, c.daysLeft, date.format(fmt))
        }
    }

    @Composable
    private fun Content(rows: List<CountdownItem>) {
        Column(GlanceModifier.fillMaxSize().background(GlanceTheme.colors.surface).cornerRadius(20.dp).padding(12.dp).clickable(actionStartActivity<MainActivity>(actionParametersOf(TodayWidget.AREA_KEY to "tool:${Tool.Countdown.name}")))) {
            val next = rows.firstOrNull()
            if (next == null) {
                Text("No countdowns", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 14.sp))
                return@Column
            }
            Text(next.name, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurface, fontWeight = FontWeight.Bold, fontSize = 15.sp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(if (next.days == 0) "Today" else "${next.days}", style = TextStyle(color = GlanceTheme.colors.primary, fontWeight = FontWeight.Bold, fontSize = 34.sp))
                if (next.days > 0) Text(if (next.days == 1) " day" else " days", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 14.sp))
            }
            Text(next.date, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp))
            for (r in rows.drop(1)) {
                Row(GlanceModifier.fillMaxWidth().padding(top = 6.dp)) {
                    Text(r.name, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 13.sp), modifier = GlanceModifier.defaultWeight())
                    Text(if (r.days == 0) "today" else "${r.days}d", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp))
                }
            }
        }
    }
}

class CountdownWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CountdownWidget()
}

package com.vuhpquang.zentask.wear

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.remote.creation.compose.text.RemoteTextOverflow
import androidx.compose.remote.creation.compose.action.rememberPendingIntentAction
import androidx.compose.remote.creation.compose.capture.RemoteImageVector
import androidx.compose.remote.creation.compose.capture.vectorResource
import androidx.compose.remote.creation.compose.layout.RemoteAlignment
import androidx.compose.remote.creation.compose.layout.RemoteArrangement
import androidx.compose.remote.creation.compose.layout.RemoteBox
import androidx.compose.remote.creation.compose.layout.RemoteColumn
import androidx.compose.remote.creation.compose.layout.RemoteComposable
import androidx.compose.remote.creation.compose.layout.RemoteRow
import androidx.compose.remote.creation.compose.modifier.RemoteModifier
import androidx.compose.remote.creation.compose.modifier.background
import androidx.compose.remote.creation.compose.modifier.clickable
import androidx.compose.remote.creation.compose.modifier.fillMaxSize
import androidx.compose.remote.creation.compose.modifier.fillMaxWidth
import androidx.compose.remote.creation.compose.modifier.height
import androidx.compose.remote.creation.compose.modifier.padding
import androidx.compose.remote.creation.compose.modifier.size
import androidx.compose.remote.creation.compose.shapes.RemoteCircleShape
import androidx.compose.remote.creation.compose.shapes.RemoteRoundedCornerShape
import androidx.compose.remote.creation.compose.state.rc
import androidx.compose.remote.creation.compose.state.rdp
import androidx.compose.remote.creation.compose.state.rs
import androidx.glance.wear.AssociateWithGlanceWearWidget
import androidx.glance.wear.GlanceWearWidget
import androidx.glance.wear.GlanceWearWidgetService
import androidx.glance.wear.WearWidgetBrush
import androidx.glance.wear.WearWidgetData
import androidx.glance.wear.WearWidgetDocument
import androidx.glance.wear.color
import androidx.glance.wear.core.WearWidgetParams
import androidx.wear.compose.remote.material3.RemoteIcon
import androidx.wear.compose.remote.material3.RemoteMaterialTheme
import androidx.wear.compose.remote.material3.RemoteText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/*
 * ZenTask's cards for the tile stack of One UI 9 Watch / Wear OS 7 ("Wear Widgets": Glance + Remote Compose, alpha).
 * They sit next to the full round tiles (WearSurfaces.kt), which stay for One UI 8: these services only answer the
 * widget action, so older watches don't list them. Design: the "Widgets v2" board of the approved canvas.
 */

private object WidgetColours {
    val indigo = Color(0xFF4446C4)
    val indigoDeep = Color(0xFF2E2F96)
    val blue = Color(0xFF2D63C8)
    val blueDeep = Color(0xFF1D4497)
    val surface = Color(0xFF26252F)
    val chip = Color(0xFF3A3947)
    val white = Color(0xFFFFFFFF)
    val softAccent = Color(0xFFC9C8FF)
    val softBlue = Color(0xFFD6E4FF)
    val accent = Color(0xFF8B8CFF)
    val overdue = Color(0xFFFFB4A8)
}

/** Pushes new content to every ZenTask card on the watch (one at a time; the host times out after 10 s). */
object WearWidgets {
    private val mutex = Mutex()
    private val widgets: List<GlanceWearWidget> get() = listOf(AddTaskWidget, TodayWidget, NextTaskWidget)

    fun refresh(context: Context, scope: CoroutineScope) {
        val app = context.applicationContext
        scope.launch(Dispatchers.Default) {
            mutex.withLock {
                for (w in widgets) {
                    try {
                        w.triggerUpdateAll(app)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("ZenTaskWidgets", "Couldn't update ${w.javaClass.simpleName}", e)
                    }
                }
            }
        }
    }

    internal fun openIntent(ctx: Context, request: Int, add: Boolean, listId: String? = null): PendingIntent {
        val intent = Intent(ctx, WearActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        intent.putExtra(if (add) WearActivity.EXTRA_ADD else WearActivity.EXTRA_HOME, true)
        if (listId != null) intent.putExtra(WearActivity.EXTRA_LIST, listId)
        return PendingIntent.getActivity(ctx, request, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    internal fun tickIntent(ctx: Context, taskId: String): PendingIntent = PendingIntent.getBroadcast(
        ctx, taskId.hashCode(),
        Intent(ctx, WidgetTickReceiver::class.java).setAction(WidgetTickReceiver.ACTION).putExtra(WidgetTickReceiver.EXTRA_TASK, taskId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    internal suspend fun glance(context: Context): WearGlance =
        WearGlance.of((context.applicationContext as WearApplication).zen.snapshot())
}

/** A ring or check tapped on a card: complete the task; the reload that follows pushes new cards. */
class WidgetTickReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getStringExtra(EXTRA_TASK) ?: return
        val zen = (context.applicationContext as WearApplication).zen
        zen.completeNow(taskId)
    }

    companion object {
        const val ACTION = "com.vuhpquang.zentask.wear.WIDGET_TICK"
        const val EXTRA_TASK = "taskId"
    }
}

// ---- Small · Add task -----------------------------------------------------------------------------------------

object AddTaskWidget : GlanceWearWidget() {
    override suspend fun provideWidgetData(context: Context, params: WearWidgetParams): WearWidgetData =
        WearWidgetDocument(background = WearWidgetBrush.color(WidgetColours.indigo.rc)) { AddTaskCard() }
}

@AssociateWithGlanceWearWidget(AddTaskWidget::class)
class AddTaskWidgetService : GlanceWearWidgetService() {
    override val widget: GlanceWearWidget = AddTaskWidget
}

@RemoteComposable
@Composable
private fun AddTaskCard() {
    val open = rememberPendingIntentAction { ctx -> WearWidgets.openIntent(ctx, 200, add = false) }
    val speak = rememberPendingIntentAction { ctx -> WearWidgets.openIntent(ctx, 201, add = true) }
    RemoteRow(
        modifier = RemoteModifier.fillMaxSize().padding(10.rdp),
        horizontalArrangement = RemoteArrangement.spacedBy(10.rdp),
        verticalAlignment = RemoteAlignment.CenterVertically,
    ) {
        RemoteBox(
            modifier = RemoteModifier.size(40.rdp).background(WidgetColours.indigoDeep.rc, RemoteCircleShape).clickable(open),
            contentAlignment = RemoteAlignment.Center,
        ) {
            RemoteIcon(RemoteImageVector.vectorResource(R.drawable.ic_tile_mic), "Open ZenTask".rs, RemoteModifier.size(20.rdp), WidgetColours.white.rc)
        }
        RemoteColumn(verticalArrangement = RemoteArrangement.spacedBy(4.rdp)) {
            RemoteText("Add task".rs, color = WidgetColours.white.rc, style = RemoteMaterialTheme.typography.titleMedium)
            RemoteBox(
                modifier = RemoteModifier.height(26.rdp).background(WidgetColours.indigoDeep.rc, RemoteRoundedCornerShape(13.rdp)).clickable(speak).padding(12.rdp, 0.rdp),
                contentAlignment = RemoteAlignment.Center,
            ) {
                RemoteText("Speak".rs, color = WidgetColours.white.rc, style = RemoteMaterialTheme.typography.labelMedium)
            }
        }
    }
}

// ---- Large · Today ---------------------------------------------------------------------------------------------

object TodayWidget : GlanceWearWidget() {
    override suspend fun provideWidgetData(context: Context, params: WearWidgetParams): WearWidgetData {
        val g = WearWidgets.glance(context)
        return WearWidgetDocument(background = WearWidgetBrush.color(WidgetColours.surface.rc)) { TodayCard(g) }
    }
}

@AssociateWithGlanceWearWidget(TodayWidget::class)
class TodayWidgetService : GlanceWearWidgetService() {
    override val widget: GlanceWearWidget = TodayWidget
}

@RemoteComposable
@Composable
private fun TodayCard(g: WearGlance) {
    val open = rememberPendingIntentAction { ctx -> WearWidgets.openIntent(ctx, 210, add = false) }
    RemoteColumn(
        modifier = RemoteModifier.fillMaxSize().padding(14.rdp, 6.rdp),
        verticalArrangement = RemoteArrangement.spacedBy(4.rdp),
        horizontalAlignment = RemoteAlignment.CenterHorizontally,
    ) {
        // The whole header line opens the app. Not the whole card: a clickable parent takes the rows' taps.
        RemoteRow(
            modifier = RemoteModifier.fillMaxWidth().clickable(open).padding(0.rdp, 4.rdp),
            horizontalArrangement = RemoteArrangement.Center,
            verticalAlignment = RemoteAlignment.CenterVertically,
        ) {
            RemoteText(
                (if (g.left == 0) "All done" else "Today · ${g.left}").rs,
                color = WidgetColours.softAccent.rc,
                style = RemoteMaterialTheme.typography.titleSmall,
            )
            RemoteIcon(RemoteImageVector.vectorResource(R.drawable.ic_tile_open), "Open ZenTask".rs, RemoteModifier.size(14.rdp), WidgetColours.softAccent.rc)
        }
        if (g.rows.isEmpty()) {
            RemoteText("Nothing left for today".rs, color = WidgetColours.softAccent.rc, style = RemoteMaterialTheme.typography.bodySmall)
        }
        for (r in g.rows) TodayRow(r)
    }
}

@RemoteComposable
@Composable
private fun TodayRow(r: WearGlance.GlanceRow) {
    val tick = rememberPendingIntentAction { ctx -> WearWidgets.tickIntent(ctx, r.taskId) }
    RemoteRow(
        modifier = RemoteModifier.fillMaxWidth().clickable(tick),
        horizontalArrangement = RemoteArrangement.spacedBy(8.rdp),
        verticalAlignment = RemoteAlignment.CenterVertically,
    ) {
        RemoteIcon(
            RemoteImageVector.vectorResource(R.drawable.ic_tile_ring), "Tick".rs, RemoteModifier.size(16.rdp),
            (if (r.overdue) WidgetColours.overdue else WidgetColours.accent).rc,
        )
        RemoteText(r.title.rs, color = WidgetColours.white.rc, maxLines = 1, overflow = RemoteTextOverflow.Ellipsis, style = RemoteMaterialTheme.typography.bodyMedium)
    }
}

// ---- Small · Next task -----------------------------------------------------------------------------------------

object NextTaskWidget : GlanceWearWidget() {
    override suspend fun provideWidgetData(context: Context, params: WearWidgetParams): WearWidgetData {
        val g = WearWidgets.glance(context)
        return WearWidgetDocument(background = WearWidgetBrush.color(WidgetColours.blue.rc)) { NextCard(g) }
    }
}

@AssociateWithGlanceWearWidget(NextTaskWidget::class)
class NextTaskWidgetService : GlanceWearWidgetService() {
    override val widget: GlanceWearWidget = NextTaskWidget
}

@RemoteComposable
@Composable
private fun NextCard(g: WearGlance) {
    val open = rememberPendingIntentAction { ctx -> WearWidgets.openIntent(ctx, 220, add = false) }
    val nextId = g.nextTaskId
    RemoteRow(
        modifier = RemoteModifier.fillMaxSize().padding(14.rdp, 10.rdp),
        horizontalArrangement = RemoteArrangement.spacedBy(8.rdp),
        verticalAlignment = RemoteAlignment.CenterVertically,
    ) {
        RemoteColumn(modifier = RemoteModifier.clickable(open).weight(androidx.compose.remote.creation.compose.state.RemoteFloat(1f))) {
            RemoteText((g.nextLabel ?: "All done").rs, color = WidgetColours.softBlue.rc, style = RemoteMaterialTheme.typography.labelSmall)
            RemoteText((g.nextTitle ?: "Nothing left today").rs, color = WidgetColours.white.rc, maxLines = 1, overflow = RemoteTextOverflow.Ellipsis, style = RemoteMaterialTheme.typography.titleSmall)
        }
        if (nextId != null) {
            val tick = rememberPendingIntentAction { ctx -> WearWidgets.tickIntent(ctx, nextId) }
            RemoteBox(
                modifier = RemoteModifier.size(36.rdp).background(WidgetColours.blueDeep.rc, RemoteCircleShape).clickable(tick),
                contentAlignment = RemoteAlignment.Center,
            ) {
                RemoteIcon(RemoteImageVector.vectorResource(R.drawable.ic_zen_check), "Mark done".rs, RemoteModifier.size(18.rdp), WidgetColours.white.rc)
            }
        }
    }
}

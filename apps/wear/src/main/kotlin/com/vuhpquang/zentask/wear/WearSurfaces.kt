package com.vuhpquang.zentask.wear

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.concurrent.futures.SuspendToFutureAdapter
import androidx.wear.protolayout.ActionBuilders.launchAction
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.layout.column
import androidx.wear.protolayout.material3.ColorScheme
import androidx.wear.protolayout.material3.Typography
import androidx.wear.protolayout.material3.materialScope
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.material3.textEdgeButton
import androidx.wear.protolayout.modifiers.clickable
import androidx.wear.protolayout.types.LayoutColor
import androidx.wear.protolayout.types.layoutString
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import com.google.common.util.concurrent.ListenableFuture

/** What the tile and the complication show; they are only asked to redraw when this changes. */
data class WearGlance(val left: Int, val done: Int, val next: List<String>) {
    companion object {
        fun of(t: WearToday) = WearGlance(t.left, t.doneToday, (t.tasks + t.overdue).take(2).map { r -> r.task.title + (r.label?.let { " · $it" } ?: "") })
    }
}

object WearSurfaces {
    private var last: WearGlance? = null

    /** Asks the system to redraw the tile and the complication when what they show changed. */
    fun refresh(context: Context, today: WearToday) {
        val glance = WearGlance.of(today)
        if (glance == last) return
        last = glance
        runCatching { TileService.getUpdater(context).requestUpdate(TodayTileService::class.java) }
        runCatching { ComplicationDataSourceUpdateRequester.create(context, ComponentName(context, TodayComplicationService::class.java)).requestUpdateAll() }
    }

    /** Opens the app straight on the list picker (Add task). */
    fun addIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 1,
        Intent(context, WearActivity::class.java).putExtra(WearActivity.EXTRA_ADD, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

/** The "Today" tile: tasks left today, the next two, and a big Add along the bottom edge. */
class TodayTileService : TileService() {
    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        SuspendToFutureAdapter.launchFuture {
            val glance = WearGlance.of((application as WearApplication).zen.snapshot())
            val activity = ComponentName(this@TodayTileService, WearActivity::class.java)
            val layout = materialScope(this@TodayTileService, requestParams.deviceConfiguration, allowDynamicTheme = false, defaultColorScheme = SCHEME) {
                primaryLayout(
                    titleSlot = { text("ZenTask".layoutString) },
                    mainSlot = {
                        column(
                            text((if (glance.left == 0) "All done" else "${glance.left} left").layoutString, typography = Typography.DISPLAY_SMALL),
                            text(
                                (glance.next.joinToString("\n").ifEmpty { "Nothing left for today" }).layoutString,
                                typography = Typography.BODY_SMALL, maxLines = 2, color = LayoutColor(0xFFB9B7C6.toInt()),
                            ),
                        )
                    },
                    bottomSlot = {
                        textEdgeButton(
                            onClick = clickable(launchAction(activity, mapOf(WearActivity.EXTRA_ADD to androidx.wear.protolayout.ActionBuilders.booleanExtra(true))), "add"),
                            labelContent = { text("+ Add".layoutString) },
                        )
                    },
                    onClick = clickable(launchAction(activity), "open"),
                )
            }
            TileBuilders.Tile.Builder()
                .setResourcesVersion("1")
                .setFreshnessIntervalMillis(30 * 60 * 1000L)
                .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout as LayoutElementBuilders.LayoutElement))
                .build()
        }

    private companion object {
        val SCHEME = ColorScheme(primary = LayoutColor(0xFF8B8CFF.toInt()), onPrimary = LayoutColor(0xFF14143A.toInt()))
    }
}

/** Complication: tasks left today (the ring fills with what's done). Tap = Add task. */
class TodayComplicationService : SuspendingComplicationDataSourceService() {
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val t = (application as WearApplication).zen.snapshot()
        return data(request.complicationType, t.left, t.doneToday)
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? = data(type, left = 3, done = 2)

    private fun data(type: ComplicationType, left: Int, done: Int): ComplicationData? {
        val text = PlainComplicationText.Builder(left.toString()).build()
        val description = PlainComplicationText.Builder("$left tasks left today").build()
        val image = MonochromaticImage.Builder(Icon.createWithResource(this, R.drawable.ic_zen_check)).build()
        val tap = WearSurfaces.addIntent(this)
        return when (type) {
            ComplicationType.RANGED_VALUE -> {
                val total = (left + done).coerceAtLeast(1).toFloat()
                RangedValueComplicationData.Builder(done.toFloat(), 0f, total, description)
                    .setText(text).setMonochromaticImage(image).setTapAction(tap).build()
            }
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(text, description)
                .setMonochromaticImage(image).setTapAction(tap).build()
            else -> null
        }
    }
}

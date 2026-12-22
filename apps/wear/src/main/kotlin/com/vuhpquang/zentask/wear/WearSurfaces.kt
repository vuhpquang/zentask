package com.vuhpquang.zentask.wear

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.concurrent.futures.SuspendToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ActionBuilders.launchAction
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.layout.box
import androidx.wear.protolayout.layout.column
import androidx.wear.protolayout.layout.row
import androidx.wear.protolayout.layout.spacer
import androidx.wear.protolayout.material3.ButtonColors
import androidx.wear.protolayout.material3.ColorScheme
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.protolayout.material3.ProgressIndicatorColors
import androidx.wear.protolayout.material3.Typography
import androidx.wear.protolayout.material3.button
import androidx.wear.protolayout.material3.circularProgressIndicator
import androidx.wear.protolayout.material3.icon
import androidx.wear.protolayout.material3.iconEdgeButton
import androidx.wear.protolayout.material3.materialScope
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.material3.textButton
import androidx.wear.protolayout.material3.textEdgeButton
import androidx.wear.protolayout.modifiers.LayoutModifier
import androidx.wear.protolayout.modifiers.background
import androidx.wear.protolayout.modifiers.clickable
import androidx.wear.protolayout.modifiers.clip
import androidx.wear.protolayout.modifiers.contentDescription
import androidx.wear.protolayout.modifiers.padding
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

object WearSurfaces {
    private var last: WearGlance? = null

    /** Asks the system to redraw the tiles, the cards and the complication when what they show changed. */
    fun refresh(context: Context, today: WearToday, scope: kotlinx.coroutines.CoroutineScope) {
        val glance = WearGlance.of(today)
        if (glance == last) return
        last = glance
        for (tile in listOf(TodayTileService::class.java, QuickAddTileService::class.java, ProgressTileService::class.java)) {
            runCatching { TileService.getUpdater(context).requestUpdate(tile) }
        }
        runCatching { ComplicationDataSourceUpdateRequester.create(context, ComponentName(context, TodayComplicationService::class.java)).requestUpdateAll() }
        WearWidgets.refresh(context, scope)
    }

    /** Opens the app straight on the list picker (Add task). */
    fun addIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 1,
        Intent(context, WearActivity::class.java).putExtra(WearActivity.EXTRA_ADD, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

/** Shared look and pieces of the three tiles. */
internal object TileKit {
    const val RES_VERSION = "3"
    val accent = LayoutColor(0xFF8B8CFF.toInt())
    val onAccent = LayoutColor(0xFF14143A.toInt())
    val accentSoft = LayoutColor(0xFFC9C8FF.toInt())
    val muted = LayoutColor(0xFFB9B7C6.toInt())
    val overdue = LayoutColor(0xFFFFB4A8.toInt())
    val white = LayoutColor(0xFFF2F1F7.toInt())
    val row = LayoutColor(0xFF26252F.toInt())
    val slate = LayoutColor(0xFF3A3947.toInt())
    val indigo = LayoutColor(0xFF4446C4.toInt())
    val blue = LayoutColor(0xFF2D63C8.toInt())
    val streakBg = LayoutColor(0xFF1E3A2C.toInt())
    val streakText = LayoutColor(0xFFCDEFD9.toInt())
    val scheme = ColorScheme(primary = accent, onPrimary = onAccent)

    fun activity(context: Context) = ComponentName(context, WearActivity::class.java)

    /** The app on its Today screen, wherever it was left. */
    fun openApp(context: Context) = clickable(
        launchAction(activity(context), mapOf(WearActivity.EXTRA_HOME to ActionBuilders.booleanExtra(true))), "open",
    )

    fun openAdd(context: Context, listId: String? = null) = clickable(
        launchAction(
            activity(context),
            buildMap {
                put(WearActivity.EXTRA_ADD, ActionBuilders.booleanExtra(true))
                if (listId != null) put(WearActivity.EXTRA_LIST, ActionBuilders.stringExtra(listId))
            },
        ),
        "add" + (listId?.let { ":$it" } ?: ""),
    )

    fun tile(layout: LayoutElementBuilders.LayoutElement): TileBuilders.Tile = TileBuilders.Tile.Builder()
        .setResourcesVersion(RES_VERSION)
        .setFreshnessIntervalMillis(30 * 60 * 1000L)
        .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout))
        .build()

    fun resources(): ResourceBuilders.Resources {
        fun image(res: Int) = ResourceBuilders.ImageResource.Builder()
            .setAndroidResourceByResId(ResourceBuilders.AndroidImageResourceByResId.Builder().setResourceId(res).build())
            .build()
        return ResourceBuilders.Resources.Builder().setVersion(RES_VERSION)
            .addIdToImageMapping("ring", image(R.drawable.ic_tile_ring))
            .addIdToImageMapping("plus", image(R.drawable.ic_tile_plus))
            .addIdToImageMapping("more", image(R.drawable.ic_tile_more))
            .addIdToImageMapping("open", image(R.drawable.ic_tile_open))
            .addIdToImageMapping("mic", image(R.drawable.ic_tile_mic))
            .build()
    }

    /**
     * A primaryLayout that isn't the root of the tile: the system then doesn't add the app icon above the title,
     * which a 40 mm watch can't spare (the Progress tile is wrapped in a box for its ring anyway).
     */
    fun bare(layout: LayoutElementBuilders.LayoutElement): LayoutElementBuilders.LayoutElement =
        box(layout, width = expand(), height = expand())

    fun MaterialScope.plusEdge(context: Context) =
        iconEdgeButton(onClick = openAdd(context), iconContent = { icon("plus") })
}

/** Base for the tiles: data from the app, shared resources. */
abstract class ZenTileService : TileService() {
    protected val zen: WearZen get() = (application as WearApplication).zen

    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        SuspendToFutureAdapter.launchFuture { TileKit.resources() }
}

/**
 * Tile 1 · Today: the next three tasks (overdue first). Tapping a row ticks it right on the tile (a load action:
 * the system asks for the tile again with the row's id, the task is completed, the next one moves up).
 */
class TodayTileService : ZenTileService() {
    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        SuspendToFutureAdapter.launchFuture {
            val clicked = requestParams.currentState.lastClickableId
            val toComplete = TileClicks.taskToComplete(clicked, handled)
            val today = if (toComplete != null) {
                handled = clicked
                zen.completeNow(toComplete)
                zen.freshSnapshot()
            } else {
                zen.snapshot()
            }
            val g = WearGlance.of(today)
            val drawnAt = System.currentTimeMillis()
            val ctx = this@TodayTileService
            TileKit.tile(
                materialScope(ctx, requestParams.deviceConfiguration, allowDynamicTheme = false, defaultColorScheme = TileKit.scheme) {
                    // Laid out by hand, not with primaryLayout: its title slot leaves no room for a button on 40 mm.
                    box(
                        box(openPill(ctx, g.left), width = expand(), height = expand(), verticalAlignment = LayoutElementBuilders.VERTICAL_ALIGN_TOP,
                            modifier = LayoutModifier.padding(top = PILL_TOP, start = 0f, end = 0f, bottom = 0f)),
                        box(
                            if (g.rows.isEmpty()) {
                                text("All done for today".layoutString, color = TileKit.muted, typography = Typography.BODY_MEDIUM)
                            } else {
                                column(
                                    *g.rows.take(ROWS).mapIndexed { i, r ->
                                        listOfNotNull(
                                            if (i > 0) spacer(height = dp(4f)) else null,
                                            taskRow(r, TileClicks.done(r.taskId, drawnAt)),
                                        )
                                    }.flatten().toTypedArray(),
                                    width = expand(),
                                )
                            },
                            width = expand(),
                            height = expand(),
                            modifier = LayoutModifier.padding(start = SIDE, end = SIDE, top = PILL_TOP + PILL_HEIGHT, bottom = EDGE_HEIGHT),
                        ),
                        box(with(TileKit) { plusEdge(ctx) }, width = expand(), height = expand(), verticalAlignment = LayoutElementBuilders.VERTICAL_ALIGN_BOTTOM),
                        width = expand(),
                        height = expand(),
                        modifier = LayoutModifier.clickable(TileKit.openApp(ctx)),
                    )
                },
            )
        }

    /** "Today · 8 ›": a button, so it's clear that it opens the app. */
    private fun MaterialScope.openPill(ctx: Context, left: Int) = box(
        row(
            text((if (left == 0) "Today" else "Today · $left").layoutString, color = TileKit.accentSoft, typography = Typography.TITLE_SMALL),
            spacer(width = dp(2f)),
            icon("open", width = dp(14f), height = dp(14f), tintColor = TileKit.accentSoft),
        ),
        height = dp(PILL_HEIGHT),
        modifier = LayoutModifier.contentDescription("Open ZenTask").clickable(TileKit.openApp(ctx)).background(TileKit.slate).clip(PILL_HEIGHT / 2)
            .padding(start = 12f, end = 8f, top = 0f, bottom = 0f),
    )

    private fun MaterialScope.taskRow(r: WearGlance.GlanceRow, clickId: String): LayoutElementBuilders.LayoutElement {
        val tint = if (r.overdue) TileKit.overdue else TileKit.accent
        return button(
            onClick = clickable(ActionBuilders.LoadAction.Builder().build(), clickId),
            width = expand(),
            height = dp(ROW_HEIGHT),
            colors = ButtonColors(containerColor = TileKit.row, iconColor = tint, labelColor = TileKit.white, secondaryLabelColor = tint),
            iconContent = { icon("ring") },
            labelContent = { text(r.title.layoutString, maxLines = 1, typography = Typography.LABEL_MEDIUM) },
            secondaryLabelContent = r.label?.let { l -> { text(l.layoutString, maxLines = 1, typography = Typography.LABEL_SMALL) } },
        )
    }

    private companion object {
        /** The last tick handled, so a redraw that repeats the same id doesn't complete another task. */
        @Volatile var handled: String? = null

        /**
         * Two big rows, not three: on a 40 mm watch (192 dp) three rows plus the + only fit at 28 dp each, too small
         * to tap. The header's count says how many are left.
         */
        const val ROWS = 2
        const val ROW_HEIGHT = 44f

        /** 192 dp tall: 12 + 32 for the button, 92 for the rows, the rest for the "+" at the bottom edge. */
        const val PILL_TOP = 12f
        const val PILL_HEIGHT = 32f
        const val EDGE_HEIGHT = 50f
        const val SIDE = 14f
    }
}

/** Tile 2 · Quick add: four big circles, Personal, Works, the next list and More. A list opens voice input at once. */
class QuickAddTileService : ZenTileService() {
    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        SuspendToFutureAdapter.launchFuture {
            val g = WearGlance.of(zen.snapshot())
            val ctx = this@QuickAddTileService
            TileKit.tile(
                materialScope(ctx, requestParams.deviceConfiguration, allowDynamicTheme = false, defaultColorScheme = TileKit.scheme) {
                    val colours = listOf(TileKit.indigo, TileKit.blue, TileKit.slate)
                    val circles = g.quickLists.mapIndexed { i, l -> circle(ctx, l, colours.getOrElse(i) { TileKit.slate }) } + more(ctx)
                    TileKit.bare(primaryLayout(
                        titleSlot = { text("Add task".layoutString, color = TileKit.accentSoft) },
                        mainSlot = {
                            column(
                                row(circles[0], spacer(width = dp(5f)), circles.getOrElse(1) { spacer(width = dp(CIRCLE)) }),
                                spacer(height = dp(5f)),
                                row(circles.getOrElse(2) { spacer(width = dp(CIRCLE)) }, spacer(width = dp(5f)), circles.getOrElse(3) { spacer(width = dp(CIRCLE)) }),
                            )
                        },
                        onClick = TileKit.openApp(ctx),
                    ))
                },
            )
        }

    private fun MaterialScope.circle(ctx: Context, l: WearList, colour: LayoutColor) = textButton(
        onClick = TileKit.openAdd(ctx, l.id),
        width = dp(CIRCLE),
        height = dp(CIRCLE),
        shape = shapes.full,
        style = androidx.wear.protolayout.material3.TextButtonStyle.smallTextButtonStyle(),
        contentPadding = padding(2f),
        colors = ButtonColors(containerColor = colour, labelColor = LayoutColor(0xFFFFFFFF.toInt())),
        labelContent = {
            column(
                *listOfNotNull(
                    l.emoji.takeIf { it.isNotEmpty() }?.let { text(it.layoutString, typography = Typography.TITLE_MEDIUM) },
                    text(l.name.layoutString, maxLines = 1, typography = Typography.BODY_EXTRA_SMALL),
                ).toTypedArray(),
            )
        },
    )

    private fun MaterialScope.more(ctx: Context) = textButton(
        onClick = TileKit.openAdd(ctx),
        width = dp(CIRCLE),
        height = dp(CIRCLE),
        shape = shapes.full,
        style = androidx.wear.protolayout.material3.TextButtonStyle.smallTextButtonStyle(),
        contentPadding = padding(2f),
        colors = ButtonColors(containerColor = TileKit.slate, labelColor = LayoutColor(0xFFFFFFFF.toInt())),
        labelContent = { column(icon("more", tintColor = LayoutColor(0xFFFFFFFF.toInt())), text("More".layoutString, typography = Typography.BODY_EXTRA_SMALL)) },
    )

    private companion object {
        const val CIRCLE = 50f
    }
}

/** Tile 3 · Progress: a ring of today's done tasks around the edge, the streak and the next task. */
class ProgressTileService : ZenTileService() {
    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        SuspendToFutureAdapter.launchFuture {
            val g = WearGlance.of(zen.snapshot())
            val ctx = this@ProgressTileService
            TileKit.tile(
                materialScope(ctx, requestParams.deviceConfiguration, allowDynamicTheme = false, defaultColorScheme = TileKit.scheme) {
                    box(
                        circularProgressIndicator(
                            staticProgress = g.progress,
                            colors = ProgressIndicatorColors(indicatorColor = TileKit.accent, trackColor = LayoutColor(0xFF24232E.toInt())),
                            size = expand(),
                        ),
                        primaryLayout(
                            titleSlot = { text("Today".layoutString, color = TileKit.muted) },
                            mainSlot = {
                                column(
                                    *listOfNotNull(
                                        text(
                                            (if (g.total == 0) "No tasks" else "${g.done} / ${g.total} done").layoutString,
                                            typography = Typography.DISPLAY_SMALL, color = TileKit.white,
                                        ),
                                        if (g.streak > 0) text("${g.streak}-day streak".layoutString, typography = Typography.LABEL_MEDIUM, color = TileKit.streakText) else null,
                                        g.nextTitle?.let { spacer(height = dp(4f)) },
                                        g.nextLabel?.takeIf { g.nextTitle != null }?.let { text(it.layoutString, typography = Typography.LABEL_SMALL, color = TileKit.muted) },
                                        g.nextTitle?.let { text(it.layoutString, maxLines = 1, typography = Typography.BODY_SMALL, color = TileKit.white) },
                                    ).toTypedArray(),
                                )
                            },
                            bottomSlot = { textEdgeButton(onClick = TileKit.openAdd(ctx), labelContent = { text("+ Add".layoutString) }) },
                            onClick = TileKit.openApp(ctx),
                        ),
                        width = expand(),
                        height = expand(),
                    )
                },
            )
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

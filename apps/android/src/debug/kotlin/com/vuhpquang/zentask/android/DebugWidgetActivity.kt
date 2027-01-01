package com.vuhpquang.zentask.android

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.util.SizeF
import android.view.Gravity
import android.view.WindowInsets
import android.widget.FrameLayout

/**
 * Debug (.dev) only: a home screen with one widget of an exact size in dp, without dragging it into shape on the launcher.
 * Once per install: `adb shell appwidget grantbind --package com.vuhpquang.zentask.dev`. Then
 * `adb shell am start -S -n com.vuhpquang.zentask.dev/com.vuhpquang.zentask.android.DebugWidgetActivity --es show day:788x424`
 * (`day`, `now`, `habits`, `ring`, `quit`, `subs`, `today`). The widget is in the top left corner, 32 dp in.
 */
class DebugWidgetActivity : Activity() {
    private val host by lazy { AppWidgetHost(this, 7) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        show(intent)
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); show(intent) }

    private fun show(intent: Intent) {
        // `--es pin day`: asks the launcher to put it on the real home screen instead.
        intent.getStringExtra("pin")?.let { AppWidgetManager.getInstance(this).requestPinAppWidget(provider(it), null, null); return }
        val (kind, size) = (intent.getStringExtra("show") ?: "day:788x424").split(":")
        val (w, h) = size.split("x").map { it.toFloat() }
        val dp = resources.displayMetrics.density
        val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val root = FrameLayout(this).apply { setBackgroundColor(if (night) 0xFF2A3D45.toInt() else 0xFFB7D0C4.toInt()) }
        setContentView(root)
        window.insetsController?.hide(WindowInsets.Type.systemBars())
        val manager = AppWidgetManager.getInstance(this)
        host.appWidgetIds.forEach(host::deleteAppWidgetId)
        val id = host.allocateAppWidgetId()
        val options = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, w.toInt()); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, w.toInt())
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, h.toInt()); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, h.toInt())
            putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, arrayListOf(SizeF(w, h)))
        }
        check(manager.bindAppWidgetIdIfAllowed(id, provider(kind), options)) { "Run: adb shell appwidget grantbind --package $packageName" }
        val view = host.createView(applicationContext, id, manager.getAppWidgetInfo(id)).apply { setPadding(0, 0, 0, 0) }
        root.addView(view, FrameLayout.LayoutParams((w * dp).toInt(), (h * dp).toInt(), Gravity.TOP or Gravity.START).apply { leftMargin = (32 * dp).toInt(); topMargin = leftMargin })
        host.startListening()
    }

    private fun provider(kind: String) = ComponentName(this, when (kind) {
        "day" -> DayWidgetReceiver::class.java
        "now" -> NowWidgetReceiver::class.java
        "habits" -> HabitsWidgetReceiver::class.java
        "ring" -> HabitRingWidgetReceiver::class.java
        "quit" -> HabitQuitWidgetReceiver::class.java
        "subs" -> SubscriptionsWidgetReceiver::class.java
        else -> TodayWidgetReceiver::class.java
    })

    override fun onDestroy() {
        host.stopListening()
        if (isFinishing) host.deleteHost()
        super.onDestroy()
    }
}

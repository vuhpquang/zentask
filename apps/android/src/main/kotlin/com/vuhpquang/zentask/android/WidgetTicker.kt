package com.vuhpquang.zentask.android

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Moves the now line of [DayWidget] and the card of [NowWidget] along. One alarm at a time, set by the widgets themselves
 * whenever they read the day ([ZenApp.dayGlance]), so there is none without such a widget. It doesn't wake the device
 * (`RTC`, not `RTC_WAKEUP`): while the screen is off nothing is drawn, and what is due comes as soon as it is on again.
 * Inexact, so it can be a few minutes late.
 */
object WidgetTicker {
    /** The shortest one Android allows. */
    private const val WINDOW = 10 * 60_000L

    private fun intent(context: Context) = PendingIntent.getBroadcast(
        context, 0, Intent(context, WidgetTickReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun arm(context: Context, at: Long) {
        if (placed(context)) context.getSystemService(AlarmManager::class.java).setWindow(AlarmManager.RTC, at, WINDOW, intent(context))
    }

    fun placed(context: Context): Boolean = AppWidgetManager.getInstance(context).run {
        listOf(DayWidgetReceiver::class.java, NowWidgetReceiver::class.java).any { getAppWidgetIds(ComponentName(context, it)).isNotEmpty() }
    }
}

/** The alarm of [WidgetTicker], and the clock, the time zone or its 12 / 24 hour style being changed. */
class WidgetTickReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!WidgetTicker.placed(context)) return
        val zen = (context.applicationContext as ZenTaskApplication).zen
        val result = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                zen.widgetTick.value += 1
                TodayWidget.refreshNow(context)
            } finally {
                result.finish()
            }
        }
    }
}

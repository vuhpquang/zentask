package com.vuhpquang.zentask.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Debug (.dev) only: what the debug build does with Pulse events. `send` posts them to pulse.vuhpquang.com, `log`
 * (default) writes the payloads to logcat (tag `ZenTaskPulse`), `off` drops them.
 * `adb shell am broadcast -n com.vuhpquang.zentask.dev/com.vuhpquang.zentask.android.DebugPulseReceiver --es delivery send`
 */
class DebugPulseReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val value = intent.getStringExtra("delivery")?.takeIf { it in setOf("send", "log", "off") }
        context.getSharedPreferences(Telemetry.PREFS, Context.MODE_PRIVATE).edit()
            .putString(Telemetry.KEY_DEBUG_DELIVERY, value).apply()
    }
}

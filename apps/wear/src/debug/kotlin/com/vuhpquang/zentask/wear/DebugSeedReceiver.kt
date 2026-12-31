package com.vuhpquang.zentask.wear

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.vuhpquang.zentask.tasks.SmartList
import com.vuhpquang.zentask.tasks.TaskFilter

/**
 * Debug (.dev) only: Personal and Works lists with a few tasks for today, so the watch can be checked without signing in.
 * `adb shell am broadcast -n com.vuhpquang.zentask.dev/com.vuhpquang.zentask.wear.DebugSeedReceiver`
 * `--es remind "Title"` adds a task due in 70 s with an on-time reminder.
 * `--es server http://10.0.2.2:8099`: a server on this Mac instead of the real one, with an empty database of its own; `--es server ''` goes back.
 * With `--es pretend 0.1.0` it only makes the updater pretend to be that version (restart the app, Check for updates); `--es pretend ''` clears it.
 */
class DebugSeedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        intent.getStringExtra("pretend")?.let {
            val e = context.getSharedPreferences("zentask.updates", Context.MODE_PRIVATE).edit()
            (if (it.isBlank()) e.remove("pretendVersion") else e.putString("pretendVersion", it)).commit()
            return
        }
        intent.getStringExtra("server")?.let { url ->
            context.getSharedPreferences("zentask", Context.MODE_PRIVATE).edit().putString(WearZen.DEBUG_SERVER, url.ifBlank { null }).remove("server.token").commit()
            android.os.Process.killProcess(android.os.Process.myPid()) // The database and the server are chosen when the app starts.
            return
        }
        val core = (context.applicationContext as WearApplication).zen.core
        // `--es remind "Title"`: a task due in 70 s with an on-time reminder, to see the watch notification.
        intent.getStringExtra("remind")?.let { title ->
            val t = core.actions.create(title, null, due = System.currentTimeMillis() + 70_000L, allDay = false)
            core.actions.setReminders(t.id, listOf("TRIGGER:PT0S"))
            return
        }
        val today = TaskFilter.Smart(SmartList.TODAY)
        val personal = core.listActions.createList("🏠Personal", "#E39A52")
        val works = core.listActions.createList("🏢Works", "#5F8FE0")
        core.listActions.createList("🗓2026 Yearly Goal", "#9479E0")
        core.listActions.createList("🔁Routine", "#4CAF7A")
        core.listActions.createList("🛒Grocery", "#4CAF7A")
        val zone = java.time.ZoneId.systemDefault()
        val midnight = java.time.LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
        core.actions.create("Review the TechDay slides", null, projectId = works.id, due = midnight + 14 * 3_600_000L, allDay = false)
        core.actions.create("Take photos of the keepsakes", null, projectId = personal.id, due = midnight - 2 * 86_400_000L, allDay = true)
        core.actions.create("Check the savings rate", today, projectId = personal.id)
        core.actions.create("Update the CV", today, projectId = personal.id)
    }
}

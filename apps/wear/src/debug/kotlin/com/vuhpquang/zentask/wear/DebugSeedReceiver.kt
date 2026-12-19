package com.vuhpquang.zentask.wear

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.vuhpquang.zentask.tasks.SmartList
import com.vuhpquang.zentask.tasks.TaskFilter

/**
 * Debug (.dev) only: Personal and Works lists with a few tasks for today, so the watch can be checked without signing in.
 * `adb shell am broadcast -n com.vuhpquang.zentask.dev/com.vuhpquang.zentask.wear.DebugSeedReceiver`
 */
class DebugSeedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val core = (context.applicationContext as WearApplication).zen.core
        val today = TaskFilter.Smart(SmartList.TODAY)
        val personal = core.listActions.createList("🏠Personal", "#E39A52")
        val works = core.listActions.createList("🏢Works", "#5F8FE0")
        core.listActions.createList("🛒Grocery", "#4CAF7A")
        core.actions.create("Review the TechDay slides", today, projectId = works.id)
        core.actions.create("Check the savings rate", today, projectId = personal.id)
        core.actions.create("Update the CV", today, projectId = personal.id)
    }
}

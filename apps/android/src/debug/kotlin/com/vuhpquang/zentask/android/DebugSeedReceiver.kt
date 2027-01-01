package com.vuhpquang.zentask.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.vuhpquang.zentask.SampleData
import java.time.LocalDate
import java.time.ZoneId

/**
 * Debug (.dev) only: fills an empty emulator with sample lists, tasks, habits and calendar events, so screens can be
 * checked without signing in. `adb shell am broadcast -n com.vuhpquang.zentask.dev/com.vuhpquang.zentask.android.DebugSeedReceiver`
 */
class DebugSeedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val zen = (context.applicationContext as ZenTaskApplication).zen
        val core = zen.core
        // `--es server http://10.0.2.2:8099`: a server on this Mac instead of the real one, with an empty database of its own. "" goes back.
        intent.getStringExtra("server")?.let { url ->
            context.getSharedPreferences("zentask", Context.MODE_PRIVATE).edit().putString(ZenApp.DEBUG_SERVER, url.ifBlank { null }).remove("server.token").commit()
            android.os.Process.killProcess(android.os.Process.myPid()) // The database and the server are chosen when the app starts.
            return
        }
        // `--es notify all`: shows one notification of each habit kind, from what is already there.
        // `--es hours 17:15-19:15,12:30-14:30,22:45`: as if Nightgrain shared best, weakest and bedtime. "" takes them away.
        intent.getStringExtra("hours")?.let { words ->
            val day = LocalDate.now()
            fun ms(clock: String) = java.time.LocalTime.parse(clock).atDate(day).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val rows = words.split(',').filter { it.isNotBlank() }.zip(listOf("best", "weakest", "bedtime")).map { (span, kind) ->
                SharedHours.Row(kind, day.toString(), ms(span.substringBefore('-')), ms(span.substringAfter('-')), mark = true, suggest = true)
            }
            zen.hours.pretend(SharedHours.of(rows, day, ZoneId.systemDefault()))
            return
        }
        // `--es notify subs`: the same for subscriptions; `--es notify month`: only the month's summary.
        intent.getStringExtra("notify")?.let { what ->
            if (what == "subs" || what == "month") DebugSubs.notify(context, zen, onlyMonth = what == "month") else DebugHabits.notify(context, zen)
            return
        }
        // `--es subs seed`: made-up subscriptions in every state; `--es subs 200`: that many more.
        intent.getStringExtra("subs")?.let { what ->
            if (zen.signedIn.value || core.token != null) { Log.w("ZenTaskSeed", "Not seeded: signed in"); return }
            val pending = goAsync()
            kotlin.concurrent.thread { what.toIntOrNull()?.let { DebugSubs.many(core, it) } ?: DebugSubs.seed(core); pending.finish() }
            return
        }
        // `--ei many 400`: a list that long, for scrolling and page transitions.
        val many = intent.getIntExtra("many", 0)
        if (many > 0) {
            val pending = goAsync()
            kotlin.concurrent.thread {
                val list = core.listActions.createList("Books to read", "#2E9E88")
                for (i in 1..many) core.actions.create("Chapter $i", null, projectId = list.id, priority = if (i % 7 == 0) 3 else 0)
                pending.finish()
            }
            return
        }
        val zone = ZoneId.systemDefault()
        val midnight = LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
        // `--es day board`: instead of all this, one made-up day for the large widgets ([DebugDays]).
        intent.getStringExtra("day")?.let { scene ->
            // It deletes what is there, and a signed-in app would sync that: never on real data.
            if (zen.signedIn.value || core.token != null || scene !in DebugDays.SCENES) { Log.w("ZenTaskSeed", "Not seeded: signed in, or not one of ${DebugDays.SCENES}"); return }
            val pending = goAsync()
            kotlin.concurrent.thread { DebugDays(core, midnight).seed(scene); pending.finish() }
            return
        }
        fun at(days: Int, hours: Double = 0.0) = midnight + days * 86_400_000L + (hours * 3_600_000).toLong()
        SampleData.addCalendar(core, midnight)
        val personal = core.listActions.createList("Personal", "#E39A52")
        val works = core.listActions.createList("Works", "#5F8FE0")
        core.listActions.createList("2026 Yearly Goal", "#9479E0")
        val review = core.actions.create("Review the TechDay slides", null, projectId = works.id, priority = 5, due = at(0, 14.0), allDay = false)
        core.actions.addItem(review.id, "Collect every team's slides")
        core.actions.addItem(review.id, "Check the timing of each part")
        core.actions.create("Check the savings rate", null, projectId = personal.id, due = at(0), allDay = true)
        core.actions.create("Update the CV", null, projectId = personal.id, due = at(0), allDay = true)
        core.actions.create("Apply the dynamic UI flow", null, projectId = works.id, due = at(-12), allDay = true)
        core.actions.create("Take photos of the keepsakes", null, projectId = personal.id, priority = 1, due = at(-9), allDay = true)
        // Without a date: Today's Suggestions.
        for (title in listOf("Widget for ZenTask", "Update GoodReads", "Learn to drive")) core.actions.create(title, null, projectId = personal.id)
        for (title in listOf("Weekly report", "Review the portfolio template", "Clean up old branches")) core.actions.create(title, null, projectId = works.id)
        DebugHabits.seed(core)
    }
}

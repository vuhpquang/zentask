package com.vuhpquang.zentask.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.vuhpquang.zentask.SampleData
import java.time.LocalDate
import java.time.ZoneId

/**
 * Debug (.dev) only: fills an empty emulator with sample lists, tasks, habits and calendar events, so screens can be
 * checked without signing in. `adb shell am broadcast -n com.vuhpquang.zentask.dev/com.vuhpquang.zentask.android.DebugSeedReceiver`
 */
class DebugSeedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val core = (context.applicationContext as ZenTaskApplication).zen.core
        val zone = ZoneId.systemDefault()
        val midnight = LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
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
        val read = core.habitActions.create("Read 20 pages", null, "#5357D6", "BOOLEAN", 1.0, 1.0, "", "RRULE:FREQ=DAILY;INTERVAL=1")
        core.habitActions.create("Drink water", null, "#5F8FE0", "REAL", 8.0, 1.0, "cups", "RRULE:FREQ=DAILY;INTERVAL=1")
        core.habitActions.create("Gym", null, "#DD78A8", "BOOLEAN", 1.0, 1.0, "", "RRULE:FREQ=WEEKLY;TT_TIMES=3")
        for (back in listOf(0, 1, 2, 4, 5, 8, 9)) {
            val d = LocalDate.now(zone).minusDays(back.toLong())
            core.habitCheckIn(read.id, d.year * 10_000 + d.monthValue * 100 + d.dayOfMonth)
        }
    }
}

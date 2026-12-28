package com.vuhpquang.zentask.android

import android.content.Context
import android.content.Intent
import com.vuhpquang.zentask.ZenTaskCore
import com.vuhpquang.zentask.android.ui.HabitArt
import com.vuhpquang.zentask.android.ui.HabitPage
import com.vuhpquang.zentask.android.ui.HabitWords
import com.vuhpquang.zentask.habits.HabitIcons
import com.vuhpquang.zentask.habits.HabitScript
import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.model.HabitCheckin
import com.vuhpquang.zentask.model.Place
import com.vuhpquang.zentask.notify.NotificationPlanner
import com.vuhpquang.zentask.notify.ReminderRule
import com.vuhpquang.zentask.notify.RuleKind
import com.vuhpquang.zentask.notify.RulePlanner
import com.vuhpquang.zentask.tasks.PlannedReminder
import com.vuhpquang.zentask.tasks.TaskIndex
import java.time.LocalTime
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus

/**
 * Habit notifications that need more than a planned alarm: the evening question of quit and limit habits, the next
 * habit in a stack, rules that depend on where the phone is, and scripts the Mac ran. The rules themselves are the
 * shared core's; this only says when to ask it and shows the answer.
 */
object HabitNotices {
    /** An alarm that only looks whether a rule with "while I am there" holds; its id ends with the epoch minute. */
    const val KIND_LIVE = "live"
    private const val LIVE_ID = "zt.l."
    private const val PREFS = "zentask.habitNotices"
    private const val LIVE_SHOWN = "live.shown"
    private const val SCRIPTS_TOLD = "scripts.told"
    private const val LIVE_DAYS = 2

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ---- Rules that need to know where the phone is ----

    private fun ReminderRule.isLive() = cards.any { c -> c.any { it.k == RuleKind.AT } }

    /** The minutes in the next two days when a rule with "while I am there" may come true. */
    fun liveTimes(core: ZenTaskCore, index: TaskIndex): List<PlannedReminder> {
        val zone = TimeZone.currentSystemDefault()
        val now = System.currentTimeMillis()
        val today = Stamp.date(core.todayStamp()) ?: return emptyList()
        val fires = mutableSetOf<Long>()
        for (row in core.habitRows()) {
            val rule = ReminderRule.parse(row.habit.remindWhen)?.takeIf { !row.archived && it.isLive() } ?: continue
            for (i in 0 until LIVE_DAYS) RulePlanner.habitFires(row.habit, rule, today.plus(i, DateTimeUnit.DAY), zone, live = true).mapTo(fires) { it.second }
        }
        for (t in index.allTasks) {
            val rule = ReminderRule.parse(t.remindWhen)?.takeIf { it.isLive() } ?: continue
            RulePlanner.taskFires(t, rule, zone, now, now + LIVE_DAYS * 86_400_000L, live = true).mapTo(fires) { it.second }
        }
        return fires.filter { it > now }.sorted().map { PlannedReminder("$LIVE_ID${it / 60_000}", "", "", it, kind = KIND_LIVE) }
    }

    /** One of those minutes came (the alarm may be a little late). */
    fun liveTime(c: Context, zen: ZenApp, id: String) {
        val late = (System.currentTimeMillis() / 60_000 - (id.removePrefix(LIVE_ID).toLongOrNull() ?: return)).coerceIn(0, 60)
        checkLive(c, zen, minuteNow() - late.toInt())
    }

    /** The phone just got somewhere. */
    fun arrived(c: Context, zen: ZenApp) = checkLive(c, zen, minuteNow())

    private fun minuteNow() = LocalTime.now().let { it.hour * 60 + it.minute }

    @Synchronized
    private fun checkLive(c: Context, zen: ZenApp, fromMinute: Int) {
        val day = zen.core.todayStamp().toString()
        // Shown today: the core gives a reminder the same id all day long.
        val shown = prefs(c).getStringSet(LIVE_SHOWN, null).orEmpty().filter { it.startsWith("$day ") }.toSet()
        val due = zen.core.habits.liveReminders(LocationReminders.insidePlaces(c).toList(), fromMinute.coerceAtLeast(0)).filter { "$day ${it.id}" !in shown }
        prefs(c).edit().putStringSet(LIVE_SHOWN, shown + due.map { "$day ${it.id}" }).commit()
        for (r in due) show(c, zen, r)
    }

    private fun show(c: Context, zen: ZenApp, r: PlannedReminder) = ReminderReceiver.fire(c, zen, Reminders.fireIntent(c, r))

    // ---- Finished on this phone ----

    /** [habitId] was just done: call up the next in its stack and whoever waits for it by rule. */
    fun finished(c: Context, zen: ZenApp, habitId: String) {
        val core = zen.core
        if (!core.notificationPrefs().habits) return
        val rows = core.habits.rows()
        val done = rows.firstOrNull { it.habit.id == habitId }?.habit ?: return
        val body = "${done.name} is done"
        val next = core.habits.nextInStack(habitId).map { reminder(it.habit, it.todayStamp, body) }
        val waiting = core.habits.doneReminders(habitId).map { if (it.kind == PlannedReminder.KIND_HABIT) it.copy(body = body) else it }
        for (r in (next + waiting).distinctBy { it.habitId.ifEmpty { it.taskId } }) show(c, zen, r)
    }

    private fun reminder(h: Habit, stamp: Int, body: String, minute: Int = minuteNow()) =
        NotificationPlanner.habitReminder(h, stamp, minute, System.currentTimeMillis(), HabitScript.parse(h.script), loud = false).copy(title = h.name, body = body)

    // ---- Places ----

    /** Habits reminded by a place today (the core marks them). */
    fun placeMarked(zen: ZenApp): Set<String> = zen.core.todayStamp().let { s -> zen.core.habitRows().filter { it.habit.placeRemindedOn == s }.mapTo(HashSet()) { it.habit.id } }

    /** A single habit reminded by arriving somewhere gets its own notification, with Check in. False when it isn't one. */
    fun atPlace(c: Context, zen: ZenApp, marked: Set<String>, placeId: String, trigger: String): Boolean {
        val id = marked.singleOrNull() ?: return false
        val h = zen.core.habitRows().firstOrNull { it.habit.id == id }?.habit ?: return false
        val place = zen.core.placeActions.list().firstOrNull { it.id == placeId }?.name ?: return false
        show(c, zen, reminder(h, zen.core.todayStamp(), HabitWords.place(place, leaving = trigger == Place.LEAVE)).copy(placeId = placeId, loud = ReminderRule.parse(h.remindWhen)?.loud == true))
        return true
    }

    // ---- Scripts: the Mac runs them, the phone hears that it did ----

    /** Says once when the Mac has done a habit by its script today. The first look only takes note. */
    @Synchronized
    fun scriptsDone(c: Context, zen: ZenApp) {
        val rows = zen.core.habitRows().filter { !it.archived && it.doneToday && HabitWords.hasScript(it.habit) }
        val told = prefs(c).getStringSet(SCRIPTS_TOLD, null)
        val now = rows.associateBy { "${it.habit.id}:${it.todayStamp}" }
        if (now.keys == told) return
        prefs(c).edit().putStringSet(SCRIPTS_TOLD, now.keys.toSet()).commit()
        if (told == null || !zen.core.notificationPrefs().habits) return
        for ((key, row) in now) if (key !in told) {
            val r = reminder(row.habit, row.todayStamp, HabitWords.doneOnMac(row))
            Notices.post(c, Reminders.fireIntent(c, r), row.habit.name, r.body, sound = false, page = HabitPage.one(row.habit.id), icon = icon(c, zen, row.habit))
        }
    }

    /** Ticked by hand on this phone: nothing to tell. */
    @Synchronized
    fun checkedHere(c: Context, habitId: String, stamp: Int) {
        val told = prefs(c).getStringSet(SCRIPTS_TOLD, null) ?: return
        prefs(c).edit().putStringSet(SCRIPTS_TOLD, told + "$habitId:$stamp").commit()
    }

    // ---- Showing them ----

    fun icon(c: Context, zen: ZenApp, h: Habit): android.graphics.Bitmap? = runCatching {
        val dark = when (zen.themeMode.value) {
            "dark" -> true
            "light" -> false
            else -> c.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        }
        HabitArt.tileBitmap(HabitIcons.idFor(h), h.icon, HabitIcons.toneFor(h), (48 * c.resources.displayMetrics.density).toInt(), dark)
    }.getOrNull()

    /** Whether [h]'s day has an answer already: done, skipped, or (quit, limit) anything logged. */
    fun isSettled(core: ZenTaskCore, h: Habit, stamp: Int, ask: Boolean): Boolean {
        val day = Stamp.date(stamp) ?: return true
        return core.habitActions.checkins(h.id, day).any { if (ask) it.status != HabitCheckin.NONE else it.status == HabitCheckin.DONE || it.status == HabitCheckin.SKIPPED }
    }

    /** A habit's reminder, or the evening question. */
    fun fire(c: Context, zen: ZenApp, intent: Intent, ask: Boolean) {
        val core = zen.core
        val stamp = intent.getIntExtra(Reminders.EXTRA_STAMP, 0)
        // Planned earlier; skip if it has since been answered, archived or deleted.
        val h = core.habitRows().firstOrNull { it.habit.id == intent.getStringExtra(Reminders.EXTRA_HABIT) }?.habit ?: return
        if (h.archivedAt != null || isSettled(core, h, stamp, ask)) return
        val prefs = core.notificationPrefs()
        val page = HabitPage.one(h.id)
        if (ask) {
            val answers = if (h.kind == Habit.KIND_LIMIT) HabitWords.quickAmounts(h).map { HabitWords.amount(it, h.unit) to it.toString() }
                else listOf("Clean" to Reminders.ANSWER_CLEAN, "I slipped" to Reminders.ANSWER_SLIP)
            Notices.post(c, intent, h.name, HabitWords.ask(h, yesterday = stamp < core.todayStamp()), prefs.sound, page = page, icon = icon(c, zen, h),
                buttons = answers.map { (label, answer) -> Notices.Button(label, Reminders.ACTION_ANSWER) { putExtra(Reminders.EXTRA_ANSWER, answer) } })
            return
        }
        // The place condition may have changed since this was armed (marker synced from the Mac, AND set).
        if (h.remindWhen == null && intent.getStringExtra(Reminders.EXTRA_PLACE).isNullOrEmpty() && NotificationPlanner.habitMutedByPlace(h, stamp)) return
        val script = HabitScript.parse(h.script)
        // The Mac runs it by itself; there is nothing to do here.
        if (script?.isAutomatic == true) return
        val body = if (script?.asks == true) "Not done yet" else intent.getStringExtra(Reminders.EXTRA_BODY).orEmpty()
        // A number to type opens the habit; the rest can be done from here.
        val done = if (HabitWords.asksAmount(h)) emptyList() else listOf(Notices.Button("Check in", Reminders.ACTION_CHECK_IN))
        Notices.post(c, intent, h.name.ifBlank { intent.getStringExtra(Reminders.EXTRA_TITLE).orEmpty() }, body, prefs.sound, page = page, icon = icon(c, zen, h),
            loud = intent.getBooleanExtra(Reminders.EXTRA_LOUD, false), buttons = done + Notices.IN_AN_HOUR)
    }

    /** A button of the evening question. */
    fun answer(zen: ZenApp, habitId: String, stamp: Int, answer: String) {
        val core = zen.core
        val h = core.habitRows().firstOrNull { it.habit.id == habitId }?.habit ?: return
        when (answer) {
            Reminders.ANSWER_CLEAN -> core.habits.clean(habitId, stamp)
            // Once: a second tap on an old notification must not count another slip.
            Reminders.ANSWER_SLIP -> if (!isSettled(core, h, stamp, ask = true)) core.habits.slip(habitId, stamp)
            else -> answer.toDoubleOrNull()?.let { zen.setAmount(h, stamp, it) }
        }
    }
}

package com.vuhpquang.zentask.android

import android.content.Context
import com.vuhpquang.zentask.ZenTaskCore
import com.vuhpquang.zentask.habits.HabitIcons
import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.habits.isAvoid
import com.vuhpquang.zentask.model.EntityTypes
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.model.HabitCheckin
import com.vuhpquang.zentask.model.Place
import com.vuhpquang.zentask.model.Preference
import com.vuhpquang.zentask.notify.NotificationPlanner
import com.vuhpquang.zentask.notify.ReminderRule
import com.vuhpquang.zentask.notify.RuleKind
import com.vuhpquang.zentask.notify.RuleLine
import com.vuhpquang.zentask.tasks.PlannedReminder
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus

/** Made-up habits of every kind with three months behind them, a stack, a place, rewards and coins. */
object DebugHabits {
    private const val DAILY = "RRULE:FREQ=DAILY;INTERVAL=1"

    fun seed(core: ZenTaskCore) {
        val today = Stamp.date(core.todayStamp())!!
        val zone = java.time.ZoneId.systemDefault()
        fun millis(d: LocalDate, minutes: Int) = java.time.LocalDate.of(d.year, d.month.ordinal + 1, d.day).atStartOfDay(zone).toInstant().toEpochMilli() + minutes * 60_000L
        fun habit(name: String, icon: String, began: Int, rule: String = DAILY, change: (Habit) -> Habit = { it }): Habit {
            val tone = HabitIcons.toneFor(Habit(id = "", iconId = icon))
            val h = core.habitActions.create(name, HabitIcons.emojiFor(icon), HabitIcons.TONE_HEX[tone], Habit.TYPE_BOOLEAN, 1.0, 1.0, "", rule)
            val full = change(h.copy(iconId = icon, tone = tone, createdAt = millis(today.minus(began, DateTimeUnit.DAY), 8 * 60)))
            core.habitActions.edit(h, full)
            return full
        }
        fun log(h: Habit, back: Int, value: Double = 1.0, status: Int = HabitCheckin.DONE, minutes: Int = 21 * 60 + 5) {
            val d = today.minus(back, DateTimeUnit.DAY)
            val at = if (back == 0) System.currentTimeMillis() - 40 * 60_000L else millis(d, minutes)
            core.store.put(EntityTypes.habitCheckin, HabitCheckin(id = "chk_${h.id}_${Stamp.of(d)}", createdAt = at, habitId = h.id, stamp = Stamp.of(d), value = value, goal = h.goal, status = status, checkinAt = at))
        }
        fun rule(vararg cards: List<RuleLine>, then: String = ReminderRule.ONCE) = ReminderRule(cards.toList(), then)
        fun line(k: String, vararg v: String) = RuleLine(k, v.toList())
        // A made-up place, nowhere near anyone.
        val home = core.placeActions.create("Home", Place.KIND_HOME, 10.0, 106.0)

        val read = habit("Read 20 pages", "book", 95) { it.copy(dayPart = "morning", tiny = "1 page") }
        for (i in 0..90) if (i <= 6 || i % 9 != 0) log(read, i, minutes = 7 * 60 + 30)
        val journal = habit("Daily journal", "clip", 95) { it.copy(dayPart = "morning") }
        for (i in 2..90) if (i % 7 != 1) log(journal, i)
        val water = habit("Drink water", "glass", 60) { it.copy(type = Habit.TYPE_REAL, goal = 8.0, unit = "cups", dayPart = "afternoon") }
        log(water, 0, 5.0, HabitCheckin.PARTIAL)
        for (i in 1..58) if (i % 4 != 3) log(water, i, 8.0) else log(water, i, 5.0, HabitCheckin.PARTIAL)
        val watch = habit("Charge the watch", "watch", 60) { it.copy(kind = Habit.KIND_CHORE, repeatFrom = "last", repeatRule = "RRULE:FREQ=DAILY;INTERVAL=3", dayPart = "evening") }
        for (i in 3..57 step 3) log(watch, i)
        habit("Clean the kitchen", "sponge", 30) { it.copy(kind = Habit.KIND_CHORE, repeatFrom = "last", repeatRule = "RRULE:FREQ=DAILY;INTERVAL=7", dayPart = "evening") }
            .let { for (i in 5..28 step 7) log(it, i) }
        val plan = habit("Weekly plan", "folder", 90, "RRULE:FREQ=WEEKLY;BYDAY=${listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")[today.dayOfWeek.isoDayNumber - 1]}") { it.copy(dayPart = "evening") }
        for (i in 7..84 step 7) log(plan, i)
        val games = habit("Claim free games", "game", 250, "RRULE:FREQ=WEEKLY;TT_TIMES=1") { it.copy(script = com.vuhpquang.zentask.habits.HabitScript(cmd = "npm run claim").encode()) }
        for (i in 4..242 step 7) log(games, i)
        val scroll = habit("Doom scrolling", "phone", 70) { it.copy(kind = Habit.KIND_QUIT, reminders = listOf("21:30"), insteadId = read.id, repeatRule = null) }
        log(scroll, 13, 1.0, HabitCheckin.SLIPPED)
        log(scroll, 31, 2.0, HabitCheckin.SLIPPED)
        val social = habit("Social media", "chat", 60) { it.copy(kind = Habit.KIND_LIMIT, type = Habit.TYPE_REAL, goal = 30.0, step = 5.0, unit = "min", reminders = listOf("21:30"), repeatRule = null) }
        log(social, 0, 18.0)
        for (i in 1..50) (if (i % 11 == 0) 45.0 else 10.0 + i % 4 * 5).let { log(social, i, it, if (it > 30) HabitCheckin.SLIPPED else HabitCheckin.DONE) }
        val save = habit("Save for a camera", "piggy", 60) { it.copy(kind = Habit.KIND_GOAL, type = Habit.TYPE_REAL, goal = 900.0, step = 20.0, unit = "usd", endDate = Stamp.of(LocalDate(today.year + 1, 3, 31)), repeatRule = null) }
        for (i in listOf(3, 10, 17, 24, 31, 45)) log(save, i, 60.0)
        val sleep = habit("Sleep", "moon", 40) { it.copy(kind = Habit.KIND_TRACK, type = Habit.TYPE_REAL, unit = "hours") }
        for (i in 1..38) log(sleep, i, 6.5 + i % 4 * 0.5)

        core.habits.link(journal.id, read.id)
        core.habits.link(plan.id, watch.id)
        core.habits.setHabitRule(watch.id, rule(listOf(line(RuleKind.PLACE, Place.ARRIVE, home.id), line(RuleKind.SPAN, "18:00", "")), listOf(line(RuleKind.TIME, "21:00"), line(RuleKind.UNDONE))))
        core.habits.setHabitRule(water.id, rule(listOf(line(RuleKind.EVERY, "2"), line(RuleKind.SPAN, "09:00", "20:00"), line(RuleKind.UNDONE)), listOf(line(RuleKind.MAC, RuleKind.MAC_FIRST))))
        core.habits.setHabitRule(read.id, rule(listOf(line(RuleKind.TIME, "07:30"), line(RuleKind.DAYS, "1", "2", "3", "4", "5"))))

        // Coins since two months ago.
        core.store.put(EntityTypes.preference, Preference(id = "rewards.since", key = "rewards.since", value = Stamp.of(today.minus(60, DateTimeUnit.DAY)).toString()))
        for ((name, icon, tone, price, again) in listOf(
            Quint("Bubble tea", "boba", "amber", 80, true), Quint("Eat out", "bowl", "pink", 200, true), Quint("Movie night", "movie", "violet", 150, true),
            Quint("New Steam game", "game", "blue", 5000, false), Quint("Weekend trip", "plane", "teal", 9000, false),
        )) core.habits.saveReward(null, name, icon, tone, price, again)
        core.habits.rewards().store.firstOrNull { it.name == "Movie night" }?.let { core.habits.buy(it.id) }
        core.habits.settle()
    }

    private data class Quint(val name: String, val icon: String, val tone: String, val price: Int, val again: Boolean)

    fun notify(context: Context, zen: ZenApp) {
        val rows = zen.core.habits.rows()
        val stamp = zen.core.todayStamp()
        fun show(r: PlannedReminder) = ReminderReceiver.fire(context, zen, Reminders.fireIntent(context, r))
        for (r in rows.filter { it.habit.isAvoid }) show(PlannedReminder("zt.q.${r.habit.id}.$stamp", "", r.habit.name, 0, kind = PlannedReminder.KIND_ASK, habitId = r.habit.id, stamp = stamp))
        for ((name, body) in listOf("Claim free games" to "", "Daily journal" to "Read 20 pages is done", "Charge the watch" to "You are home")) {
            val h = rows.firstOrNull { it.habit.name == name }?.habit ?: continue
            show(NotificationPlanner.habitReminder(h, stamp, 0, 0, com.vuhpquang.zentask.habits.HabitScript.parse(h.script), loud = false).copy(body = body.ifEmpty { "Run the script now?" }))
        }
    }
}

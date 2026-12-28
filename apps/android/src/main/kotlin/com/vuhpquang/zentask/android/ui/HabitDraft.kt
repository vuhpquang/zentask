package com.vuhpquang.zentask.android.ui

import com.vuhpquang.zentask.habits.HabitIcons
import com.vuhpquang.zentask.habits.HabitKinds
import com.vuhpquang.zentask.habits.HabitSchedule
import com.vuhpquang.zentask.habits.HabitStacks
import com.vuhpquang.zentask.habits.isAvoid
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.model.Place
import com.vuhpquang.zentask.notify.ReminderRule
import com.vuhpquang.zentask.notify.RuleKind
import com.vuhpquang.zentask.notify.RuleLine
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** A habit while it is being made or edited. Pure: [on] puts it on a habit, the editor saves the difference. */
data class HabitDraft(
    val kind: String = Habit.KIND_BUILD,
    val name: String = "",
    val iconId: String? = null,
    val emoji: String? = null,
    val tone: String? = null,
    val color: String? = null,
    val repeat: String? = DAILY,
    /** Chores: counted from the last time it was done. */
    val fromLast: Boolean = false,
    /** An amount rather than done or not. */
    val amount: Boolean = false,
    val goal: Double = 1.0,
    val unit: String = "",
    /** What one tap adds. */
    val step: Double = 1.0,
    /** Limits: per week, not per day. */
    val week: Boolean = false,
    val endDate: Int? = null,
    val after: String? = null,
    val insteadId: String? = null,
    val wait: Int = HabitKinds.DEFAULT_WAIT,
    /** Quit and limit: "HH:mm", null = don't ask. */
    val askAt: String? = null,
    val tiny: String = "",
    val reminder: ReminderRule = ReminderRule(emptyList()),
) {
    val avoid: Boolean get() = kind == Habit.KIND_QUIT || kind == Habit.KIND_LIMIT

    /** Whether what the kind needs is there. */
    val ready: Boolean get() = name.isNotBlank() && (kind != Habit.KIND_LIMIT && kind != Habit.KIND_GOAL || goal > 0)

    /** [h] with everything on this draft but its stack link and reminder rule, which have their own actions. */
    fun on(h: Habit): Habit {
        val number = kind == Habit.KIND_LIMIT || kind == Habit.KIND_GOAL || kind == Habit.KIND_TRACK || (amount && kind != Habit.KIND_QUIT)
        val counts = kind == Habit.KIND_BUILD || kind == Habit.KIND_CHORE || kind == Habit.KIND_TRACK
        val out = h.copy(
            kind = kind, name = name.trim(), iconId = iconId, tone = tone,
            // Clients that don't know drawn icons and tones keep an emoji and a colour.
            icon = iconId?.let(HabitIcons::emojiFor) ?: emoji, color = tone?.let(HabitIcons.TONE_HEX::get) ?: color,
            type = if (number) Habit.TYPE_REAL else Habit.TYPE_BOOLEAN,
            goal = if (number && kind != Habit.KIND_TRACK) goal else 1.0, unit = if (number) unit.trim() else "", step = if (number) step.coerceAtLeast(0.01) else 1.0,
            repeatRule = if (counts) repeat else DAILY, repeatFrom = if (kind == Habit.KIND_CHORE && fromLast) "last" else null,
            limitPeriod = if (kind == Habit.KIND_LIMIT && week) HabitKinds.WEEK else null, endDate = if (kind == Habit.KIND_GOAL) endDate else null,
            tiny = if (kind == Habit.KIND_BUILD) tiny.trim() else "", insteadId = if (avoid) insteadId else null,
            waitMinutes = if (avoid) wait.takeIf { it != HabitKinds.DEFAULT_WAIT } else null,
        )
        if (!avoid) return if (h.isAvoid) out.copy(reminders = emptyList()) else out
        // "Ask me at" is the one reminder of a habit to stop.
        return out.copy(reminders = listOfNotNull(askAt), remindWhen = null, remindFrom = null, placeId = null, placeTrigger = null, placeMode = null, placeFrom = null, placeTo = null)
    }

    /** What picking a kind changes: the values of its first preset; a name of one's own and its icon stay. */
    fun turn(kind: String, presets: List<HabitPreset>, own: Boolean): HabitDraft {
        if (kind == this.kind) return this
        val first = presets.firstOrNull()?.draft ?: HabitDraft(kind = kind)
        return if (own) first.copy(name = name, iconId = iconId, emoji = emoji, tone = tone, color = color) else first
    }

    companion object {
        const val DAILY = "RRULE:FREQ=DAILY;INTERVAL=1"

        fun of(h: Habit): HabitDraft = HabitDraft(
            kind = h.kind, name = h.name, iconId = h.iconId, emoji = h.icon, tone = h.tone, color = h.color, repeat = h.repeatRule, fromLast = h.repeatFrom == "last",
            amount = h.type == Habit.TYPE_REAL, goal = h.goal, unit = h.unit, step = h.step, week = h.limitPeriod == HabitKinds.WEEK, endDate = h.endDate,
            after = h.after, insteadId = h.insteadId, wait = HabitWords.wait(h), askAt = if (h.isAvoid) h.reminders.firstOrNull() else null, tiny = h.tiny,
            reminder = if (h.isAvoid) ReminderRule(emptyList()) else ReminderRule.of(h),
        )
    }
}

/** How often, as the repeat dialog edits it; [rule] writes TickTick's format. */
sealed interface Repeat {
    data class Days(val days: Set<Int>) : Repeat
    data class Every(val days: Int) : Repeat
    data class Week(val times: Int) : Repeat
    data class Month(val times: Int) : Repeat

    fun rule(): String = when (this) {
        is Days -> if (days.size == 7 || days.isEmpty()) HabitDraft.DAILY else "RRULE:FREQ=WEEKLY;BYDAY=" + days.sorted().joinToString(",") { CODES[it - 1] }
        is Every -> "RRULE:FREQ=DAILY;INTERVAL=$days"
        is Week -> "RRULE:FREQ=WEEKLY;TT_TIMES=$times"
        is Month -> "RRULE:FREQ=MONTHLY;TT_TIMES=$times"
    }

    companion object {
        private val CODES = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")
        val ALL_DAYS = (1..7).toSet()

        fun of(rule: String?): Repeat {
            val h = Habit(id = "", repeatRule = rule)
            HabitSchedule.monthTarget(h)?.let { return Month(it) }
            HabitSchedule.weekTarget(h)?.let { return Week(it) }
            val p = rule.orEmpty().removePrefix("RRULE:").split(';').mapNotNull { x -> x.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].uppercase() to it[1] } }.toMap()
            if (p["FREQ"] == "WEEKLY") return Days(p["BYDAY"].orEmpty().split(',').map { CODES.indexOf(it.trim().uppercase()) + 1 }.filter { it > 0 }.toSet().ifEmpty { ALL_DAYS })
            val n = p["INTERVAL"]?.toIntOrNull() ?: 1
            return if (n > 1) Every(n) else Days(ALL_DAYS)
        }

        /** A chore's rule when it starts counting from the last time done ([last]), or goes back to fixed days. */
        fun counted(rule: String?, last: Boolean, weekday: Int): String = when (val r = of(rule)) {
            is Days -> if (!last) rule ?: HabitDraft.DAILY else Every(if (r.days.size == 7) 1 else (7 / r.days.size).coerceAtLeast(1)).rule()
            is Week -> if (last) Every((7 / r.times).coerceAtLeast(1)).rule() else rule!!
            is Month -> if (last) Every((30 / r.times).coerceAtLeast(1)).rule() else rule!!
            is Every -> if (last) rule!! else if (r.days == 7) Days(setOf(weekday)).rule() else if (r.days == 30) Month(1).rule() else rule!!
        }
    }
}

/** A habit ready to pick: what it is called and how it is set up. */
class HabitPreset(val line: String, val draft: HabitDraft) {
    val name: String get() = draft.name
}

object HabitPresets {
    private fun line(k: String, vararg v: String) = RuleLine(k, v.toList())
    private fun rule(vararg cards: List<RuleLine>) = ReminderRule(cards.filter { it.isNotEmpty() })
    private fun at(time: String) = rule(listOf(line(RuleKind.TIME, time), line(RuleKind.UNDONE)))
    private fun on(day: Int, time: String) = rule(listOf(line(RuleKind.DAYS, "$day"), line(RuleKind.TIME, time)))

    /** The last day of the month [months] from [today]. */
    private fun monthsOn(today: LocalDate, months: Int): Int {
        val d = LocalDate(today.year, today.month, 1).plus(months + 1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY)
        return com.vuhpquang.zentask.habits.Stamp.of(d)
    }

    /**
     * Six per kind, shown two by two. [home] = the saved Home, when there is one; [time] = Settings' reminder time for
     * new habits, used instead of the presets' own; [instead] = the habit offered to do instead.
     */
    fun of(kind: String, today: LocalDate, home: String? = null, time: String? = null, instead: String? = null): List<HabitPreset> {
        val yearEnd = (if (today.month.ordinal >= 6) today.year + 1 else today.year) * 10_000 + 1231
        fun p(line: String, icon: String, tone: String, name: String, d: HabitDraft) = HabitPreset(line, d.copy(kind = kind, name = name, iconId = icon, tone = tone))
        fun build(times: String) = at(time ?: times)
        val getHome = home?.let { listOf(line(RuleKind.PLACE, Place.ARRIVE, it)) }.orEmpty()
        return when (kind) {
            Habit.KIND_QUIT -> {
                fun q(icon: String, tone: String, name: String, ask: String, wait: Int) = p("Ask at $ask", icon, tone, name, HabitDraft(askAt = ask, wait = wait, insteadId = instead))
                listOf(q("phone", "pink", "Doom scrolling", "22:00", 5), q("fries", "amber", "Junk food", "20:00", 10), q("can", "teal", "Sugary drinks", "20:00", 5),
                    q("smoke", "gold", "Smoking", "22:00", 10), q("moon", "violet", "Late nights", "08:00", 2), q("cart", "green", "Impulse buying", "21:00", 15))
            }
            Habit.KIND_LIMIT -> {
                fun l(icon: String, tone: String, name: String, goal: Int, unit: String, step: Int = 1, week: Boolean = false) =
                    p(HabitWords.atMost(goal.toDouble(), unit, week), icon, tone, name, HabitDraft(amount = true, goal = goal.toDouble(), unit = unit, step = step.toDouble(), week = week, askAt = "22:00", insteadId = instead))
                listOf(l("chat", "blue", "Social media", 30, "min", 5), l("news", "amber", "Reading the news", 2, "times"), l("tv", "violet", "YouTube", 45, "min", 15),
                    l("game", "violet", "Games", 60, "min", 15), l("coffee", "amber", "Coffee", 2, "cups"), l("beer", "gold", "Beer", 2, "cans", week = true))
            }
            Habit.KIND_CHORE -> listOf(
                p("Every Thursday", "game", "violet", "Epic free games", HabitDraft(repeat = Repeat.Days(setOf(4)).rule(), reminder = on(4, "23:30"))),
                p("Every day", "watch", "teal", "Recharge Watch", HabitDraft(reminder = rule(getHome, listOf(line(RuleKind.TIME, "21:30"), line(RuleKind.UNDONE))))),
                p("Every week", "washer", "blue", "Laundry", HabitDraft(repeat = Repeat.Every(7).rule(), fromLast = true, reminder = on(6, "09:00"))),
                p("Every 3 days", "plant", "green", "Water the plants", HabitDraft(repeat = Repeat.Every(3).rule(), fromLast = true, reminder = if (getHome.isEmpty()) at("18:00") else rule(getHome))),
                p("Every 2 weeks", "bed", "violet", "Change the sheets", HabitDraft(repeat = Repeat.Every(14).rule(), fromLast = true, reminder = on(7, "10:00"))),
                p("Every month", "drive", "teal", "Back up the Mac", HabitDraft(repeat = Repeat.Month(1).rule(), reminder = on(7, "10:00"))),
            )
            Habit.KIND_GOAL -> {
                fun g(icon: String, tone: String, name: String, goal: Int, unit: String, by: Int) =
                    p("By " + com.vuhpquang.zentask.habits.Stamp.date(by)!!.let { "${HabitWords.day(it)} ${it.year}" }, icon, tone, name, HabitDraft(amount = true, goal = goal.toDouble(), unit = unit, endDate = by, reminder = on(7, "20:00")))
                listOf(g("book", "amber", "Read 12 books", 12, "books", yearEnd), g("shoe", "green", "Run 100 km", 100, "km", monthsOn(today, 3)), g("speak", "teal", "English 50 hours", 50, "hours", monthsOn(today, 6)),
                    g("save", "gold", "Save 50 million", 50, "million", yearEnd), g("swim", "blue", "Swim 20 times", 20, "times", monthsOn(today, 8)), g("movie", "violet", "Watch 30 films", 30, "films", yearEnd))
            }
            Habit.KIND_TRACK -> {
                val sunday = Repeat.Days(setOf(7)).rule()
                listOf(
                    p("kg, every week", "scale", "blue", "Weight", HabitDraft(amount = true, unit = "kg", repeat = sunday, reminder = on(7, "07:30"))),
                    p("1 to 5, every day", "smile", "gold", "Mood", HabitDraft(amount = true, unit = "of 5", reminder = at("21:30"))),
                    p("Hours, every day", "moon", "violet", "Sleep", HabitDraft(amount = true, unit = "hours", reminder = at("08:00"))),
                    p("₫, every day", "wallet", "green", "Spending", HabitDraft(amount = true, unit = "₫", reminder = at("21:30"))),
                    p("Every day", "steps", "teal", "Steps", HabitDraft(amount = true, unit = "steps", reminder = at("22:00"))),
                    p("bpm, every week", "heart", "pink", "Resting heart rate", HabitDraft(amount = true, unit = "bpm", repeat = sunday, reminder = on(7, "07:30"))),
                )
            }
            else -> {
                fun a(goal: Int, unit: String, step: Int = goal) = HabitDraft(amount = true, goal = goal.toDouble(), unit = unit, step = step.toDouble())
                val coffee = HabitStacks.MOMENT + "coffee"
                listOf(
                    p("20 pages a day", "book", "amber", "Read", a(20, "pages").copy(after = coffee, tiny = "1 page", reminder = build("08:00"))),
                    p("3 times a week", "shoe", "green", "Run", a(30, "min").copy(repeat = Repeat.Week(3).rule(), tiny = "Put my shoes on", reminder = build("17:30"))),
                    p("8 cups a day", "glass", "blue", "Drink water", a(8, "cups", 1).copy(tiny = "1 cup",
                        reminder = if (time != null) at(time) else rule(listOf(line(RuleKind.EVERY, "2"), line(RuleKind.UNDONE))))),
                    p("10 min a day", "calm", "violet", "Meditate", a(10, "min").copy(after = coffee, tiny = "1 min", reminder = build("07:00"))),
                    p("15 min a day", "speak", "teal", "English", a(15, "min").copy(tiny = "1 sentence", reminder = build("21:00"))),
                    p("Every evening", "pen", "pink", "Journal", HabitDraft(tiny = "1 line", reminder = build("22:00"))),
                )
            }
        }
    }
}

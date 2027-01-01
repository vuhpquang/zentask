package com.vuhpquang.zentask.notify

import com.vuhpquang.zentask.habits.HabitSchedule
import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.habits.isAvoid
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.model.Place
import com.vuhpquang.zentask.model.Task
import com.vuhpquang.zentask.model.ZenJson
import com.vuhpquang.zentask.tasks.PlaceWindow
import com.vuhpquang.zentask.tasks.PlannedReminder
import com.vuhpquang.zentask.tasks.ReminderPlanner
import com.vuhpquang.zentask.tasks.isAndPlace
import com.vuhpquang.zentask.tasks.isOpen
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlin.time.Instant

/** One line of a reminder card: a kind ([RuleKind]) and its values. */
@Serializable
data class RuleLine(val k: String, val v: List<String> = emptyList())

/** Persisted names of the kinds: add, never rename. */
object RuleKind {
    /** "HH:mm". */
    const val TIME = "time"
    /** Hours between reminders. */
    const val EVERY = "every"
    /** From, to ("HH:mm"; either may be empty). */
    const val SPAN = "span"
    /** ISO weekdays, 1 = Monday. */
    const val DAYS = "days"
    /** Minutes before a timed task starts (0 = when it starts). */
    const val BEFORE = "before"
    /** All-day tasks: days before, "HH:mm". */
    const val LEAD = "lead"
    /** [Place.ARRIVE] or [Place.LEAVE], place id. */
    const val PLACE = "place"
    /** Place id. */
    const val AT = "at"
    /** [MAC_FIRST] or [MAC_ANY]. */
    const val MAC = "mac"
    /** [POWER_CHARGING] or [POWER_LOW]; phones only. */
    const val POWER = "power"
    const val UNDONE = "undone"
    /** Habit id. */
    const val AFTER = "after"

    const val MAC_FIRST = "first"
    const val MAC_ANY = "any"
    const val POWER_CHARGING = "charging"
    const val POWER_LOW = "low"

    /** Kinds that happen at a moment nobody can plan. */
    val EVENTS = setOf(PLACE, MAC, POWER, AFTER)
}

/** A piece of the rule in words. [tone] = "" plain, "time", "place", "state" or "device" (highlighted). */
data class RulePart(val text: String, val tone: String)

/** One moment a rule fires at: minutes after midnight. */
data class RuleFire(val card: Int, val minute: Int, val nag: Int)

/** What is true right now, for the lines that can't be planned ahead. */
data class RuleContext(val day: LocalDate, val minute: Int, val inside: Set<String>)

/**
 * When to remind: any of the [cards], each when all its lines hold (spec 2026-12-28-habits-overhaul). Stored as JSON
 * in [Habit.remindWhen] / [Task.remindWhen]; null there means the older reminder times and place fields.
 */
data class ReminderRule(val cards: List<List<RuleLine>>, val then: String = ONCE) {
    val loud: Boolean get() = then == LOUD

    fun encode(): String = ZenJson.encodeToString(Stored.serializer(), Stored(cards, then))

    /** Every weekday the rule names; empty = not about weekdays. */
    fun weekdays(): Set<Int> = cards.flatMap { c -> c.filter { it.k == RuleKind.DAYS }.flatMap { it.v }.mapNotNull { it.toIntOrNull()?.takeIf { d -> d in 1..7 } } }.toSet()

    /** The earliest time of day the rule names, in minutes. */
    fun firstMinute(): Int? = cards.flatten().mapNotNull {
        when (it.k) {
            RuleKind.TIME, RuleKind.SPAN -> PlaceWindow.minutes(it.v.firstOrNull())
            RuleKind.LEAD -> PlaceWindow.minutes(it.v.getOrNull(1))
            else -> null
        }
    }.minOrNull()

    /** Whether the times of card [index] can be planned ahead (no event, no "while I am at"). */
    fun isPlannable(index: Int): Boolean = cards[index].let { c -> isKnown(c) && c.none { it.k in RuleKind.EVENTS || it.k == RuleKind.AT } }

    /** Whether card [index] waits for an event. */
    fun event(index: Int): RuleLine? = cards[index].takeIf(::isKnown)?.firstOrNull { it.k in RuleKind.EVENTS }

    /**
     * The minutes of [day] a card without an event fires at. Lines about the task's own start ([RuleKind.BEFORE],
     * [RuleKind.LEAD]) are left to the task planner. Repeats ([NAG]) follow every 30 minutes while the span lasts.
     */
    fun minutes(index: Int, day: LocalDate, nagging: Boolean = true): List<RuleFire> {
        val c = cards[index]
        if (!isKnown(c) || c.isEmpty() || event(index) != null || !dayFits(c, day)) return emptyList()
        val (from, to) = window(c)
        if (from > to) return emptyList()
        val every = c.firstOrNull { it.k == RuleKind.EVERY }?.v?.firstOrNull()?.toIntOrNull()?.takeIf { it in 1..12 }
        val times = c.filter { it.k == RuleKind.TIME }.mapNotNull { PlaceWindow.minutes(it.v.firstOrNull()) }.distinct()
        val base = when {
            times.isNotEmpty() -> times.filter { it in from..to }
            every != null -> {
                // Without its own hours, "every N hours" keeps to the day.
                val a = if (from > 0) from else DAY_START
                val b = if (to < LAST) to else DAY_END
                generateSequence(a) { it + every * 60 }.takeWhile { it <= b }.toList()
            }
            else -> listOf(if (from > 0) from else DAY_START).filter { it in from..to }
        }
        return base.flatMap { m ->
            val again = if (nagging && then == NAG) (1..NAG_TIMES).map { RuleFire(index, m + it * NAG_MINUTES, it) }.filter { it.minute <= minOf(to, LAST) } else emptyList()
            listOf(RuleFire(index, m, 0)) + again
        }.distinctBy { it.minute }.sortedBy { it.minute }
    }

    /** Whether everything but the event and the clock times of card [index] holds in [now]. Beside an event, a time means "from then on". */
    fun holds(index: Int, now: RuleContext): Boolean {
        val c = cards[index]
        if (!isKnown(c) || !dayFits(c, now.day)) return false
        val (from, to) = window(c)
        if (now.minute !in from..to) return false
        if (c.any { it.k == RuleKind.AT && it.v.firstOrNull() !in now.inside }) return false
        return event(index) == null || c.filter { it.k == RuleKind.TIME }.all { l -> PlaceWindow.minutes(l.v.firstOrNull())?.let { now.minute >= it } == true }
    }

    /** Cards that fire on [trigger] at [placeId] now. */
    fun onPlace(placeId: String, trigger: String, now: RuleContext): Boolean =
        cards.indices.any { i -> event(i)?.let { it.k == RuleKind.PLACE && it.v == listOf(trigger, placeId) } == true && holds(i, now) }

    fun onMac(first: Boolean, now: RuleContext): Boolean =
        cards.indices.any { i -> event(i)?.let { it.k == RuleKind.MAC && (first || it.v.firstOrNull() == RuleKind.MAC_ANY) } == true && holds(i, now) }

    fun onDone(habitId: String, now: RuleContext): Boolean =
        cards.indices.any { i -> event(i)?.let { it.k == RuleKind.AFTER && it.v.firstOrNull() == habitId } == true && holds(i, now) }

    /** Places the rule is about, with the trigger to watch (null = only being there matters). */
    fun places(): List<Pair<String, String?>> = cards.flatten().mapNotNull {
        when (it.k) {
            RuleKind.PLACE -> it.v.getOrNull(1)?.let { id -> id to it.v[0] }
            RuleKind.AT -> it.v.firstOrNull()?.let { id -> id to null }
            else -> null
        }
    }

    private fun dayFits(c: List<RuleLine>, day: LocalDate) =
        c.filter { it.k == RuleKind.DAYS }.all { l -> day.dayOfWeek.isoDayNumber.toString() in l.v }

    /** All spans of a card together, in minutes. */
    private fun window(c: List<RuleLine>): Pair<Int, Int> {
        val spans = c.filter { it.k == RuleKind.SPAN }
        return (spans.mapNotNull { PlaceWindow.minutes(it.v.getOrNull(0)) }.maxOrNull() ?: 0) to
            (spans.mapNotNull { PlaceWindow.minutes(it.v.getOrNull(1)) }.minOrNull() ?: LAST)
    }

    @Serializable
    private data class Stored(val any: List<List<RuleLine>> = emptyList(), val then: String = ONCE)

    companion object {
        const val ONCE = "once"
        /** Again every 30 minutes until it is done. */
        const val NAG = "nag"
        const val LOUD = "loud"
        const val NAG_MINUTES = 30
        const val NAG_TIMES = 6
        private const val DAY_START = 9 * 60
        private const val DAY_END = 21 * 60
        private const val LAST = 23 * 60 + 59

        /** The rule in [json]; null when there is none or it can't be read. */
        fun parse(json: String?): ReminderRule? {
            if (json.isNullOrBlank()) return null
            return runCatching { ZenJson.decodeFromString(Stored.serializer(), json) }.getOrNull()?.let { s ->
                ReminderRule(s.any.filter { it.isNotEmpty() }, s.then)
            }
        }

        /** A card with a kind this version doesn't know, or values it can't read, never fires. */
        private fun isKnown(c: List<RuleLine>): Boolean = c.all { l ->
            when (l.k) {
                RuleKind.TIME -> PlaceWindow.minutes(l.v.firstOrNull()) != null
                RuleKind.EVERY -> l.v.firstOrNull()?.toIntOrNull()?.let { it in 1..12 } == true
                RuleKind.SPAN -> l.v.size == 2 && l.v.all { it.isEmpty() || PlaceWindow.minutes(it) != null }
                RuleKind.DAYS -> l.v.isNotEmpty() && l.v.all { it.toIntOrNull()?.let { d -> d in 1..7 } == true }
                RuleKind.BEFORE -> l.v.firstOrNull()?.toIntOrNull()?.let { it >= 0 } == true
                RuleKind.LEAD -> l.v.firstOrNull()?.toIntOrNull()?.let { it >= 0 } == true && PlaceWindow.minutes(l.v.getOrNull(1)) != null
                RuleKind.PLACE -> l.v.size == 2 && l.v[0] in setOf(Place.ARRIVE, Place.LEAVE)
                RuleKind.AT, RuleKind.AFTER -> !l.v.firstOrNull().isNullOrEmpty()
                RuleKind.MAC -> l.v.firstOrNull() in setOf(RuleKind.MAC_FIRST, RuleKind.MAC_ANY)
                RuleKind.POWER -> l.v.firstOrNull() in setOf(RuleKind.POWER_CHARGING, RuleKind.POWER_LOW)
                RuleKind.UNDONE -> true
                else -> false
            }
        }

        // ---- Older reminders ↔ rules ----

        /** The habit's rule, or its older times and place as one. */
        fun of(h: Habit): ReminderRule = parse(h.remindWhen) ?: ReminderRule(
            (if (h.isAndPlace()) emptyList() else h.reminders.map { listOf(RuleLine(RuleKind.TIME, listOf(it)), RuleLine(RuleKind.UNDONE)) }) +
                place(h.placeId, h.placeTrigger, if (h.isAndPlace()) h.placeFrom ?: h.reminders.minOrNull() else null, if (h.isAndPlace()) h.placeTo else null),
        )

        fun of(t: Task): ReminderRule = parse(t.remindWhen) ?: ReminderRule(
            (if (t.isAndPlace()) emptyList() else t.reminders.mapNotNull { trigger(it, t.isAllDay) }.map { listOf(it) }) +
                place(t.placeId, t.placeTrigger, if (t.isAndPlace()) t.placeFrom else null, if (t.isAndPlace()) t.placeTo else null),
        )

        private fun place(id: String?, trigger: String?, from: String?, to: String?): List<List<RuleLine>> {
            if (id == null) return emptyList()
            val line = RuleLine(RuleKind.PLACE, listOf(if (trigger == Place.LEAVE) Place.LEAVE else Place.ARRIVE, id))
            return listOf(if (from == null && to == null) listOf(line) else listOf(line, RuleLine(RuleKind.SPAN, listOf(from.orEmpty(), to.orEmpty()))))
        }

        private fun trigger(text: String, allDay: Boolean): RuleLine? {
            val ms = ReminderPlanner.offsetMillis(text) ?: return null
            if (!allDay) return RuleLine(RuleKind.BEFORE, listOf((-ms / 60_000L).coerceAtLeast(0).toString()))
            val day = 86_400_000L
            val minute = (ms.mod(day) / 60_000L).toInt().let { if (it == 0) 9 * 60 else it }
            return RuleLine(RuleKind.LEAD, listOf((-(ms.floorDiv(day))).coerceAtLeast(0).toString(), PlaceWindow.text(minute)))
        }

        /** Reminder times ("HH:mm") an older client can keep: cards with a time and nothing it can't check. */
        fun legacyTimes(rule: ReminderRule): List<String> = rule.cards.filter { c -> c.any { it.k == RuleKind.TIME } && c.all { it.k in PLAIN } }
            .flatMap { c -> c.filter { it.k == RuleKind.TIME }.mapNotNull { PlaceWindow.minutes(it.v.firstOrNull())?.let(PlaceWindow::text) } }.distinct().sorted()

        /** Task triggers for older clients. */
        fun legacyTriggers(rule: ReminderRule): List<String> = rule.cards.filter { c -> c.all { it.k in PLAIN } }.flatMap { c ->
            c.mapNotNull { l ->
                when (l.k) {
                    RuleKind.BEFORE -> l.v.firstOrNull()?.toIntOrNull()?.let { if (it == 0) "TRIGGER:PT0S" else "TRIGGER:-PT${it}M" }
                    RuleKind.LEAD -> {
                        val days = l.v.firstOrNull()?.toIntOrNull() ?: return@mapNotNull null
                        val m = PlaceWindow.minutes(l.v.getOrNull(1)) ?: return@mapNotNull null
                        if (days == 0) "TRIGGER:P0DT${m / 60}H${m % 60}M0S"
                        else (days * 24 * 60 - m).let { "TRIGGER:-P${it / 1440}DT${it % 1440 / 60}H${it % 60}M0S" }
                    }
                    else -> null
                }
            }
        }.distinct()

        /** The place part for older clients: place id, trigger, mode, from, to. Null when no card is about arriving or leaving. */
        fun legacyPlace(rule: ReminderRule): LegacyPlace? {
            val c = rule.cards.firstOrNull { c -> c.any { it.k == RuleKind.PLACE } } ?: return null
            val line = c.first { it.k == RuleKind.PLACE }
            val span = c.firstOrNull { it.k == RuleKind.SPAN }?.v
            // An older client's window silences its times, so it only gets one when there are none.
            val window = span?.takeIf { rule.cards.none { x -> x !== c && x.any { l -> l.k == RuleKind.TIME || l.k == RuleKind.BEFORE || l.k == RuleKind.LEAD } } }
            return LegacyPlace(line.v[1], line.v[0], if (window != null) Place.MODE_AND else null, window?.getOrNull(0)?.ifEmpty { null }, window?.getOrNull(1)?.ifEmpty { null })
        }

        private val PLAIN = setOf(RuleKind.TIME, RuleKind.UNDONE, RuleKind.BEFORE, RuleKind.LEAD, RuleKind.DAYS)

        // ---- In words ----

        private val SHORT = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        private val LONG = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

        fun daysText(v: List<String>): String {
            val d = v.mapNotNull { it.toIntOrNull() }.filter { it in 1..7 }.distinct().sorted()
            return when {
                d == listOf(1, 2, 3, 4, 5) -> "a weekday"
                d == listOf(6, 7) -> "a weekend day"
                d.size == 1 -> LONG[d[0] - 1]
                else -> d.joinToString(", ") { SHORT[it - 1] }
            }
        }

        fun spanText(v: List<String>): String {
            val from = v.getOrNull(0).orEmpty(); val to = v.getOrNull(1).orEmpty()
            return when {
                from.isEmpty() -> "before $to"
                to.isEmpty() -> "after $from"
                else -> "$from to $to"
            }
        }

        fun leadText(minutes: Int): String = when {
            minutes == 0 -> "when it starts"
            minutes % 1440 == 0 -> if (minutes == 1440) "1 day" else "${minutes / 1440} days"
            minutes % 60 == 0 -> if (minutes == 60) "1 hour" else "${minutes / 60} hours"
            else -> "$minutes min"
        }
    }
}

data class LegacyPlace(val placeId: String, val trigger: String, val mode: String?, val from: String?, val to: String?)

/** A rule in words. [names] = place and habit names by id. */
object RuleText {
    private fun name(names: Map<String, String>, id: String?, fallback: String) = names[id]?.takeIf { it.isNotBlank() } ?: fallback

    /** One card as text parts, the parts that matter highlighted. */
    fun parts(card: List<RuleLine>, names: Map<String, String>): List<RulePart> {
        val out = mutableListOf<RulePart>()
        card.forEachIndexed { i, l ->
            if (i > 0) out += RulePart(" and ", "")
            val v = l.v.firstOrNull().orEmpty()
            when (l.k) {
                RuleKind.TIME -> out += listOf(RulePart("it is ", ""), RulePart(v, "time"))
                RuleKind.EVERY -> out += listOf(RulePart("it has been ", ""), RulePart(if (v == "1") "1 hour" else "$v hours", "time"))
                RuleKind.SPAN -> {
                    val t = ReminderRule.spanText(l.v)
                    val word = t.substringBefore(' ').takeIf { it == "after" || it == "before" }
                    out += RulePart("it is " + (word?.let { "$it " } ?: ""), "")
                    out += RulePart(word?.let { t.removePrefix("$it ") } ?: t, "time")
                }
                RuleKind.DAYS -> out += listOf(RulePart("it is ", ""), RulePart(ReminderRule.daysText(l.v), "time"))
                RuleKind.BEFORE -> {
                    val m = v.toIntOrNull() ?: 0
                    if (m == 0) out += listOf(RulePart("it ", ""), RulePart("starts", "time"))
                    else out += listOf(RulePart("it is ", ""), RulePart(ReminderRule.leadText(m), "time"), RulePart(" before it starts", ""))
                }
                RuleKind.LEAD -> out += listOf(RulePart("it is ", ""), RulePart(leadDay(v), "time"), RulePart(" at ", ""), RulePart(l.v.getOrNull(1).orEmpty(), "time"))
                RuleKind.PLACE -> out += listOf(RulePart(if (v == Place.LEAVE) "I leave " else "I arrive at ", ""), RulePart(name(names, l.v.getOrNull(1), "a place"), "place"))
                RuleKind.AT -> out += listOf(RulePart("I am at ", ""), RulePart(name(names, v, "a place"), "place"))
                RuleKind.MAC -> {
                    out += listOf(RulePart("I open ", ""), RulePart("the Mac", "device"))
                    if (v == RuleKind.MAC_FIRST) out += RulePart(" for the first time today", "")
                }
                RuleKind.POWER -> out += listOf(RulePart("my phone ", ""), RulePart(if (v == RuleKind.POWER_LOW) "drops below 20%" else "starts charging", "device"))
                RuleKind.UNDONE -> out += listOf(RulePart("it is ", ""), RulePart("still not done", "state"))
                RuleKind.AFTER -> out += listOf(RulePart(name(names, v, "a habit"), "state"), RulePart(" is done", ""))
                else -> out += RulePart("something newer than this version", "")
            }
        }
        return out
    }

    fun leadDay(days: String): String = when (days) { "0" -> "the day"; "1" -> "1 day before"; else -> "$days days before" }

    /** The whole rule on one line: "08:00 if still not done, or I arrive at Home after 18:00". */
    fun short(rule: ReminderRule, names: Map<String, String>): String =
        rule.cards.joinToString(", or ") { c -> card(c, names) }.replaceFirstChar { it.uppercase() }

    private fun card(c: List<RuleLine>, names: Map<String, String>): String {
        val days = c.filter { it.k == RuleKind.DAYS }.joinToString(" ") { ReminderRule.daysText(it.v) }
        val rest = c.filter { it.k != RuleKind.DAYS && it.k != RuleKind.UNDONE }.sortedBy { if (it.k in RuleKind.EVENTS) 0 else 1 }
        val lead = rest.firstOrNull()?.k
        val words = rest.mapIndexed { i, l ->
            val v = l.v.firstOrNull().orEmpty()
            when (l.k) {
                RuleKind.TIME -> if (i == 0) (if (days.isNotEmpty()) "at $v" else v) else "from $v"
                RuleKind.EVERY -> if (v == "1") "every hour" else "every $v hours"
                RuleKind.SPAN -> (if (lead == RuleKind.EVERY) ", " else "") + ReminderRule.spanText(l.v)
                RuleKind.BEFORE -> (v.toIntOrNull() ?: 0).let { if (it == 0) "when it starts" else ReminderRule.leadText(it) + " before" }
                RuleKind.LEAD -> (if (v == "0") "on the day" else leadDay(v)) + " at " + l.v.getOrNull(1).orEmpty()
                RuleKind.PLACE -> (if (v == Place.LEAVE) "I leave " else "I get to ") + name(names, l.v.getOrNull(1), "a place")
                RuleKind.AT -> "at " + name(names, v, "a place")
                RuleKind.MAC -> "I open the Mac"
                RuleKind.POWER -> if (v == RuleKind.POWER_LOW) "phone below 20%" else "phone charging"
                RuleKind.AFTER -> "after " + name(names, v, "a habit")
                else -> "…"
            }
        }.joinToString(" ").replace(" , ", ", ")
        val undone = c.any { it.k == RuleKind.UNDONE } && c.size > 1 || c.all { it.k == RuleKind.UNDONE }
        return listOf(days, words, if (undone) "if still not done" else "").filter { it.isNotEmpty() }.joinToString(" ")
    }
}

/** Turns rules into notifications. Pure; used by [NotificationPlanner] and [ReminderPlanner]. */
object RulePlanner {
    private fun at(day: LocalDate, minutes: Int, zone: TimeZone) = day.atStartOfDayIn(zone).toEpochMilliseconds() + minutes * 60_000L

    /**
     * A habit's planned times on [day]: every card that needs no event. With [live], only the cards that also need to
     * know where the device is (checked when the time comes); without it, only the others.
     */
    fun habitFires(h: Habit, rule: ReminderRule, day: LocalDate, zone: TimeZone, live: Boolean = false): List<Pair<RuleFire, Long>> =
        rule.cards.indices.filter { rule.event(it) == null && rule.isPlannable(it) != live }
            .flatMap { rule.minutes(it, day) }.distinctBy { it.minute }.map { it to at(day, it.minute, zone) }

    /** Whether a card has a line about the task's own start. */
    fun countsFromStart(c: List<RuleLine>): Boolean = c.any { it.k == RuleKind.BEFORE || it.k == RuleKind.LEAD }

    /** When the lines of [c] about the start of [t] fire; null without such a line or a day. */
    fun startFire(t: Task, c: List<RuleLine>, zone: TimeZone): Long? {
        val anchor = t.startDate ?: t.dueDate ?: return null
        val day = Instant.fromEpochMilliseconds(anchor).toLocalDateTime(zone).date
        return c.filter { it.k == RuleKind.BEFORE || it.k == RuleKind.LEAD }.maxOfOrNull { l ->
            if (l.k == RuleKind.BEFORE) anchor - l.v[0].toInt() * 60_000L
            else at(day.minus(l.v[0].toInt(), DateTimeUnit.DAY), PlaceWindow.minutes(l.v[1])!!, zone)
        }
    }

    /**
     * A task's planned times in [from]..[until]. Lines about its start count from it; plain times fire on its day, or
     * with "still not done" every day from then on. A task without a day reminds every day until it is done. One with a
     * "start reminding" day ([Task.remindFrom]) reminds every day from that day on; lines about its start then give the
     * time of day, the earliest one.
     */
    fun taskFires(t: Task, rule: ReminderRule, zone: TimeZone, from: Long, until: Long, live: Boolean = false): List<Pair<String, Long>> {
        if (t.deleted || t.trashedAt != null || !t.isOpen || from > until) return emptyList()
        val anchor = t.startDate ?: t.dueDate
        val anchorDay = anchor?.let { Instant.fromEpochMilliseconds(it).toLocalDateTime(zone).date }
        val firstDay = Instant.fromEpochMilliseconds(from).toLocalDateTime(zone).date
        val lastDay = Instant.fromEpochMilliseconds(until).toLocalDateTime(zone).date
        val startDay = anchorDay?.let { ReminderPlanner.startDay(t.remindFrom, t.repeatRule, it) }
        val aboutStart = mutableListOf<Long>()
        val out = LinkedHashMap<Long, String>()
        for (i in rule.cards.indices) {
            if (rule.event(i) != null || rule.isPlannable(i) == live) continue
            val c = rule.cards[i]
            if (countsFromStart(c)) {
                val base = startFire(t, c, zone) ?: continue
                val nags = if (rule.then == ReminderRule.NAG) ReminderRule.NAG_TIMES else 0
                for (n in 0..nags) out.getOrPut(base + n * ReminderRule.NAG_MINUTES * 60_000L) { "zt.r.${t.id}.${base / 60_000L}.$n" }
                aboutStart += base
                continue
            }
            val stays = anchorDay == null || startDay != null || c.any { it.k == RuleKind.UNDONE }
            var d = maxOf(firstDay, startDay ?: anchorDay ?: firstDay)
            val end = if (stays) lastDay else anchorDay!!
            while (d <= minOf(end, lastDay)) {
                for (f in rule.minutes(i, d)) out.getOrPut(at(d, f.minute, zone)) { "zt.r.${t.id}.${Stamp.of(d)}.${f.minute}" }
                d = d.plus(1, DateTimeUnit.DAY)
            }
        }
        if (startDay != null && aboutStart.isNotEmpty()) {
            fun day(ms: Long) = Instant.fromEpochMilliseconds(ms).toLocalDateTime(zone).date
            val onDay = aboutStart.filter { day(it) == anchorDay }
            val time = Instant.fromEpochMilliseconds(onDay.minOrNull() ?: aboutStart.min()).toLocalDateTime(zone).time
            val minute = time.hour * 60 + time.minute
            var d = maxOf(firstDay, startDay)
            while (d <= lastDay) {
                if (d != anchorDay || onDay.isEmpty()) out.getOrPut(at(d, minute, zone)) { "zt.r.${t.id}.${Stamp.of(d)}.$minute" }
                d = d.plus(1, DateTimeUnit.DAY)
            }
        }
        return out.filterKeys { it in from..until }.map { (ms, id) -> id to ms }.sortedBy { it.second }
    }

    /** "Ask me at": quit and limit habits, once a day until the day has an answer. A morning time asks about the day before. */
    fun asks(h: Habit, answered: Set<Int>, today: LocalDate, zone: TimeZone, from: Long, days: Int): List<PlannedReminder> {
        if (!h.isAvoid || h.deleted || h.archivedAt != null) return emptyList()
        val minute = h.reminders.firstNotNullOfOrNull(NotificationPlanner::clockMinutes) ?: return emptyList()
        val before = minute < 12 * 60
        return (0 until days).mapNotNull { i ->
            val day = today.plus(i, DateTimeUnit.DAY)
            val about = if (before) day.minus(1, DateTimeUnit.DAY) else day
            val stamp = Stamp.of(about)
            val fire = at(day, minute, zone)
            if (fire <= from || stamp in answered || HabitSchedule.startDay(h, zone)?.let { about < it } == true) return@mapNotNull null
            val body = if (h.kind == Habit.KIND_LIMIT) "How much ${if (before) "yesterday" else "today"}?" else "Did ${if (before) "yesterday" else "today"} stay clean?"
            PlannedReminder("zt.q.${h.id}.$stamp", "", h.name.ifBlank { "Habit" }, fire, kind = PlannedReminder.KIND_ASK, body = body, habitId = h.id, stamp = stamp)
        }
    }
}

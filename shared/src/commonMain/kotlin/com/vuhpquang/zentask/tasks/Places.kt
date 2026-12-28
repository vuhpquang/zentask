package com.vuhpquang.zentask.tasks

import com.vuhpquang.zentask.habits.HabitSchedule
import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.model.EntityTypes
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.model.HabitCheckin
import com.vuhpquang.zentask.model.Place
import com.vuhpquang.zentask.model.Task
import com.vuhpquang.zentask.notify.NotificationPlanner
import com.vuhpquang.zentask.notify.ReminderRule
import com.vuhpquang.zentask.notify.RuleContext
import com.vuhpquang.zentask.store.ZenStore
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.time.Clock
import kotlin.uuid.Uuid

/** Saved places for location reminders. */
class PlaceActions(
    private val store: ZenStore,
    private val wall: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    fun list(): List<Place> = store.list(EntityTypes.place).filter { !it.deleted }
        .sortedWith(compareBy({ kindOrder(it.kind) }, { it.sortOrder }, { it.name.lowercase() }))

    private fun kindOrder(kind: String) = when (kind) { Place.KIND_HOME -> 0; Place.KIND_WORK -> 1; else -> 2 }

    fun create(name: String, kind: String, latitude: Double, longitude: Double, radius: Double = 150.0, wifi: List<String> = emptyList()): Place {
        val p = Place(
            id = Uuid.random().toString(), createdAt = wall(), name = name.trim().ifEmpty { defaultName(kind) }, kind = kind,
            latitude = latitude, longitude = longitude, radius = radius.coerceIn(50.0, 5000.0), wifi = cleanWifi(wifi),
            sortOrder = (list().maxOfOrNull { it.sortOrder } ?: 0) + (1L shl 32),
        )
        store.put(EntityTypes.place, p)
        return p
    }

    fun update(original: Place, name: String, kind: String, latitude: Double, longitude: Double, radius: Double, wifi: List<String>) {
        val edited = original.copy(name = name.trim().ifEmpty { defaultName(kind) }, kind = kind, latitude = latitude, longitude = longitude,
            radius = radius.coerceIn(50.0, 5000.0), wifi = cleanWifi(wifi))
        if (store.get(EntityTypes.place, original.id)?.deleted == false) store.put(EntityTypes.place, edited, base = original)
    }

    /** Deletes the place and clears it from the tasks and habits that reminded there. */
    fun delete(id: String) {
        store.inTransaction {
            store.idsWhere(EntityTypes.task, "placeId", id).forEach { tid ->
                store.update(EntityTypes.task, tid) { it.copy(placeId = null, placeTrigger = null, placeMode = null, placeFrom = null, placeTo = null, placeRemindedOn = null) }
            }
            store.idsWhere(EntityTypes.habit, "placeId", id).forEach { hid ->
                store.update(EntityTypes.habit, hid) { it.copy(placeId = null, placeTrigger = null, placeMode = null, placeFrom = null, placeTo = null, placeRemindedOn = null) }
            }
            store.delete(EntityTypes.place, id)
        }
    }

    private fun cleanWifi(names: List<String>) = names.map(String::trim).filter(String::isNotEmpty).distinct().take(10)

    companion object {
        fun defaultName(kind: String) = when (kind) { Place.KIND_HOME -> "Home"; Place.KIND_WORK -> "Work"; else -> "Place" }
    }
}

/** A task's or habit's place condition, cleaned for storing: mode or/and, and a valid From < To window (else none). */
data class PlaceWindow(val mode: String?, val from: String?, val to: String?) {
    companion object {
        private val CLOCK = Regex("""^(\d{1,2}):(\d{2})$""")

        /** "HH:mm" → minutes after midnight, or null. */
        fun minutes(text: String?): Int? = text?.let { CLOCK.matchEntire(it.trim()) }?.let { m ->
            val h = m.groupValues[1].toInt(); val min = m.groupValues[2].toInt()
            if (h in 0..23 && min in 0..59) h * 60 + min else null
        }

        fun text(minutes: Int): String = "${(minutes / 60).toString().padStart(2, '0')}:${(minutes % 60).toString().padStart(2, '0')}"

        fun clean(mode: String?, from: String?, to: String?): PlaceWindow {
            val m = mode?.takeIf { it == Place.MODE_AND || it == Place.MODE_OR }
            // Unreadable times are dropped one by one; a window whose start isn't before its end is dropped whole.
            val f = minutes(from); val t = minutes(to)
            val ok = (f ?: 0) < (t ?: 23 * 60 + 59)
            return PlaceWindow(m, f?.takeIf { ok }?.let(::text), t?.takeIf { ok }?.let(::text))
        }
    }
}

fun Task.isAndPlace(): Boolean = placeId != null && placeMode == Place.MODE_AND
fun Habit.isAndPlace(): Boolean = placeId != null && placeMode == Place.MODE_AND

/** What to watch and what to say when a place is reached or left. Pure. */
object LocationPlanner {
    /** One region to watch: a place and which transitions have open tasks waiting on them. */
    data class Watch(val place: Place, val arrive: Boolean, val leave: Boolean)

    private fun open(t: Task) = !t.deleted && t.trashedAt == null && t.status == com.vuhpquang.zentask.model.TaskStatus.OPEN
    private fun live(h: Habit) = !h.deleted && h.archivedAt == null

    // A reminder rule replaces the place fields (they are only kept for older clients).
    private fun waiting(t: Task) = open(t) && t.placeId != null && ReminderRule.parse(t.remindWhen) == null
    private fun watching(h: Habit) = live(h) && h.placeId != null && ReminderRule.parse(h.remindWhen) == null

    private fun rulePlaces(rule: ReminderRule?): List<Pair<String, String?>> = rule?.places().orEmpty()

    /**
     * Places with open tasks or live habits reminding on arrival and/or on leaving (Android watches at most 100
     * regions). A habit's place is watched every day; whether it is due is decided when the place is reached.
     */
    fun watches(tasks: List<Task>, places: List<Place>, max: Int = 100, habits: List<Habit> = emptyList()): List<Watch> {
        val triggers = tasks.filter(::waiting).map { it.placeId!! to it.placeTrigger } +
            habits.filter(::watching).map { it.placeId!! to it.placeTrigger } +
            tasks.filter(::open).flatMap { rulePlaces(ReminderRule.parse(it.remindWhen)) } +
            habits.filter(::live).flatMap { rulePlaces(ReminderRule.parse(it.remindWhen)) }
        val byPlace = triggers.groupBy({ it.first }, { it.second })
        return places.filter { !it.deleted && it.id in byPlace }.map { p ->
            val ts = byPlace.getValue(p.id)
            // "While I am at" needs both, to know whether the device is there.
            Watch(p, ts.any { it != Place.LEAVE }, ts.any { it != Place.ARRIVE })
        }.take(max)
    }

    /**
     * Open tasks waiting on [trigger] at [placeId]. With [now] (millis), the place condition applies:
     * - time or place (default): a task with time reminders is skipped once the place reminded today
     *   ([Task.placeRemindedOn]) or one of its time reminders fired earlier today; tasks without one always remind;
     * - at the place inside a window ([Place.MODE_AND]): only within [Task.placeFrom]–[Task.placeTo], from its day on
     *   (its start-reminding day if it has one), once a day.
     */
    fun due(tasks: List<Task>, placeId: String, trigger: String, now: Long? = null, zone: TimeZone = TimeZone.UTC, allDayMinutes: Int = 9 * 60): List<Task> {
        val waitingHere = tasks.filter { waiting(it) && it.placeId == placeId && it.placeTrigger == trigger }
        if (now == null) return waitingHere
        val local = Instant.fromEpochMilliseconds(now).toLocalDateTime(zone)
        val today = local.date
        val stamp = Stamp.of(today)
        val minute = local.hour * 60 + local.minute
        val dayStart = today.atStartOfDayIn(zone).toEpochMilliseconds()
        val context = RuleContext(today, minute, if (trigger == Place.ARRIVE) setOf(placeId) else emptySet())
        val byRule = tasks.filter { t ->
            open(t) && t.placeRemindedOn != stamp && (anchorDay(t, zone)?.let { today >= it } ?: true) &&
                ReminderRule.parse(t.remindWhen)?.onPlace(placeId, trigger, context) == true
        }
        return byRule + waitingHere.filter { t ->
            if (t.isAndPlace()) {
                t.placeRemindedOn != stamp && remindsToday(t, today, zone) &&
                    inWindow(t.placeFrom, t.placeTo, defaultFrom(t, zone, allDayMinutes), minute)
            } else {
                !hasTimeReminders(t) ||
                    (t.placeRemindedOn != stamp && ReminderPlanner.fireTimes(t, zone, allDayMinutes, dayStart, now).isEmpty())
            }
        }
    }

    /** Whether a task has time reminders (a date and at least one readable trigger). */
    fun hasTimeReminders(t: Task): Boolean =
        (t.startDate ?: t.dueDate) != null && t.reminders.any { ReminderPlanner.offsetMillis(it) != null }

    private fun anchorDay(t: Task, zone: TimeZone): LocalDate? =
        (t.startDate ?: t.dueDate)?.let { Instant.fromEpochMilliseconds(it).toLocalDateTime(zone).date }

    /** An AND task reminds from its day (or its start-reminding day) on while open; an undated one every day. */
    private fun remindsToday(t: Task, today: LocalDate, zone: TimeZone): Boolean {
        val day = anchorDay(t, zone) ?: return true
        val first = ReminderPlanner.startDay(t.remindFrom, t.repeatRule, day) ?: day
        return today >= first
    }

    /** Window start when [Task.placeFrom] is unset: the time of its earliest reminder on its day, else midnight. */
    fun defaultFrom(t: Task, zone: TimeZone, allDayMinutes: Int): Int {
        val day = anchorDay(t, zone) ?: return 0
        val start = day.atStartOfDayIn(zone).toEpochMilliseconds()
        val first = ReminderPlanner.fireTimes(t.copy(remindFrom = null, status = com.vuhpquang.zentask.model.TaskStatus.OPEN), zone, allDayMinutes, start, start + 86_400_000L - 1)
            .minOfOrNull { it.second } ?: return 0
        val l = Instant.fromEpochMilliseconds(first).toLocalDateTime(zone)
        return l.hour * 60 + l.minute
    }

    /** Window start when [Habit.placeFrom] is unset: its earliest reminder time, else midnight. */
    fun defaultFrom(h: Habit): Int = h.reminders.mapNotNull(PlaceWindow::minutes).minOrNull() ?: 0

    /**
     * Whether [minuteOfDay] is inside [from]–[to] (both inclusive; unset from = [defaultFrom], unset to = 23:59). A
     * default start at or after the end (reminder 20:00, To 19:00) starts at midnight instead of leaving no window.
     */
    fun inWindow(from: String?, to: String?, defaultFrom: Int, minuteOfDay: Int): Boolean =
        minuteOfDay in windowStart(from, to, defaultFrom)..(PlaceWindow.minutes(to) ?: (23 * 60 + 59))

    /** Start of a window in minutes, see [inWindow]. */
    fun windowStart(from: String?, to: String?, defaultFrom: Int): Int {
        val end = PlaceWindow.minutes(to) ?: (23 * 60 + 59)
        return (PlaceWindow.minutes(from) ?: defaultFrom).let { if (it >= end) 0 else it }
    }

    /**
     * Habits reminding on [trigger] at [placeId] that are due on [today] and not done yet (same rules as their timed
     * reminders: scheduled that day and past [Habit.remindFrom]). With [now], the place condition applies as for
     * tasks: time or place = quiet once the place reminded today or a reminder time passed today; AND = inside the
     * window, once a day.
     */
    fun dueHabits(habits: List<Habit>, checkins: List<HabitCheckin>, placeId: String, trigger: String, today: LocalDate, zone: TimeZone, now: Long? = null): List<Habit> {
        val stamp = Stamp.of(today)
        val minute = now?.let { Instant.fromEpochMilliseconds(it).toLocalDateTime(zone) }?.let { it.hour * 60 + it.minute }
        val byRule = if (minute == null) emptyList() else habits.filter { h ->
            live(h) && h.placeRemindedOn != stamp && ReminderRule.parse(h.remindWhen)
                ?.onPlace(placeId, trigger, RuleContext(today, minute, if (trigger == Place.ARRIVE) setOf(placeId) else emptySet())) == true &&
                NotificationPlanner.reminds(h, today, stamp, checkins.filter { !it.deleted && it.habitId == h.id && it.status in SETTLED }.mapTo(HashSet()) { it.stamp }, zone)
        }
        return byRule + habits.filter { watching(it) && it.placeId == placeId && it.placeTrigger == trigger }.filter { h ->
            val done = checkins.filter { !it.deleted && it.status == 2 && it.habitId == h.id }.mapTo(HashSet()) { it.stamp }
            stamp !in done && HabitSchedule.isScheduled(h, today, zone, done) && HabitSchedule.remindsOn(h, today) && when {
                minute == null -> true
                h.isAndPlace() -> h.placeRemindedOn != stamp && inWindow(h.placeFrom, h.placeTo, defaultFrom(h), minute)
                else -> {
                    val times = h.reminders.mapNotNull(PlaceWindow::minutes)
                    times.isEmpty() || (h.placeRemindedOn != stamp && times.none { it <= minute })
                }
            }
        }
    }

    /**
     * When AND + arrive windows open in the next [days] days (from [now]), one alarm per place and time:
     * `zw.<placeId>.<yyyyMMdd>.<HHmm>`. Being already at the place then reminds (Android checks its inside-set).
     */
    fun windowOpenings(
        tasks: List<Task>, habits: List<Habit>, checkins: List<HabitCheckin>, places: List<Place>,
        now: Instant, zone: TimeZone, allDayMinutes: Int, days: Int = 2,
    ): List<PlannedReminder> {
        val live = places.filter { !it.deleted }.associateBy { it.id }
        val from = now.toEpochMilliseconds()
        val today = now.toLocalDateTime(zone).date
        val out = LinkedHashMap<String, PlannedReminder>()
        fun add(placeId: String, day: LocalDate, minute: Int) {
            val place = live[placeId] ?: return
            val fire = day.atStartOfDayIn(zone).toEpochMilliseconds() + minute * 60_000L
            if (fire <= from) return
            val id = "zw.$placeId.${Stamp.of(day)}.${PlaceWindow.text(minute).replace(":", "")}"
            out.getOrPut(id) { PlannedReminder(id, "", place.name, fire, kind = PlannedReminder.KIND_PLACE_WINDOW, placeId = placeId) }
        }
        for (i in 0 until days) {
            val day = today.plus(i, DateTimeUnit.DAY)
            val stamp = Stamp.of(day)
            for (t in tasks) {
                if (!waiting(t) || !t.isAndPlace() || t.placeTrigger != Place.ARRIVE || t.placeRemindedOn == stamp || !remindsToday(t, day, zone)) continue
                add(t.placeId!!, day, windowStart(t.placeFrom, t.placeTo, defaultFrom(t, zone, allDayMinutes)))
            }
            for (h in habits) {
                if (!watching(h) || !h.isAndPlace() || h.placeTrigger != Place.ARRIVE || h.placeRemindedOn == stamp) continue
                val done = checkins.filter { !it.deleted && it.status == 2 && it.habitId == h.id }.mapTo(HashSet()) { it.stamp }
                if (stamp in done || !HabitSchedule.isScheduled(h, day, zone, done) || !HabitSchedule.remindsOn(h, day)) continue
                add(h.placeId!!, day, windowStart(h.placeFrom, h.placeTo, defaultFrom(h)))
            }
        }
        return out.values.sortedBy { it.fireAt }
    }

    private val SETTLED = setOf(HabitCheckin.DONE, HabitCheckin.SKIPPED)

    /** Notification text for those tasks at [place]. */
    fun message(place: Place, trigger: String, tasks: List<Task>): Pair<String, String> =
        messageFor(place, trigger, tasks.map { it.title.ifBlank { "Untitled" } })

    /** Notification text for these task and habit names at [place]. */
    fun messageFor(place: Place, trigger: String, names: List<String>): Pair<String, String> {
        val title = (if (trigger == Place.ARRIVE) "At " else "Leaving ") + place.name
        val body = if (names.size <= 3) names.joinToString(", ") else names.take(3).joinToString(", ") + " and ${names.size - 3} more"
        return title to body
    }

    /**
     * Arrivals and departures between two "inside" sets of place ids (from geofences or Wi‑Fi): every source updates
     * one set, so a place reached by both GPS and Wi‑Fi still reminds once.
     */
    fun changes(before: Set<String>, after: Set<String>): List<Pair<String, String>> =
        (after - before).map { it to Place.ARRIVE } + (before - after).map { it to Place.LEAVE }

    /** The place whose Wi‑Fi list has [ssid], if any (Wi‑Fi = "here" without GPS). */
    fun placeForWifi(places: List<Place>, ssid: String?): Place? =
        ssid?.trim()?.takeIf { it.isNotEmpty() }?.let { s -> places.firstOrNull { p -> !p.deleted && p.wifi.any { it.equals(s, ignoreCase = false) } } }

    /** Metres between two points (haversine). */
    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        fun rad(d: Double) = d * kotlin.math.PI / 180
        val dLat = rad(lat2 - lat1)
        val dLon = rad(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) + cos(rad(lat1)) * cos(rad(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * r * atan2(sqrt(a), sqrt(1 - a))
    }
}

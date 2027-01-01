package com.vuhpquang.zentask.habits

import com.vuhpquang.zentask.model.CoinEntry
import com.vuhpquang.zentask.model.EntityTypes
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.model.HabitCheckin
import com.vuhpquang.zentask.model.Place
import com.vuhpquang.zentask.model.Preference
import com.vuhpquang.zentask.model.Reward
import com.vuhpquang.zentask.model.Task
import com.vuhpquang.zentask.notify.NotificationPlanner
import com.vuhpquang.zentask.notify.ReminderRule
import com.vuhpquang.zentask.notify.RuleContext
import com.vuhpquang.zentask.notify.RuleKind
import com.vuhpquang.zentask.notify.RulePlanner
import com.vuhpquang.zentask.store.ZenStore
import com.vuhpquang.zentask.tasks.PlannedReminder
import com.vuhpquang.zentask.tasks.ReminderPlanner
import com.vuhpquang.zentask.tasks.isOpen
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * The habits area for the apps: boards to draw, and the actions behind stacks, rewards and reminder rules. Days are
 * yyyyMMdd stamps, minutes count from midnight, both in the device's zone.
 */
class HabitCenter(
    private val store: ZenStore,
    private val clock: () -> Instant = { Clock.System.now() },
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    private fun now() = clock().toLocalDateTime(zone())
    private fun today(): LocalDate = now().date
    private fun minute(): Int = now().let { it.hour * 60 + it.minute }
    private fun wall(): Long = clock().toEpochMilliseconds()

    private fun habits(): List<Habit> = store.list(EntityTypes.habit).filter { !it.deleted }
    fun habit(id: String): Habit? = store.get(EntityTypes.habit, id)?.takeIf { !it.deleted }

    // ---- Boards ----

    fun rows(): List<HabitRow> = rowsOn(today())

    fun rowsOn(day: LocalDate): List<HabitRow> =
        HabitBoard.rows(store.list(EntityTypes.habit), store.list(EntityTypes.habitCheckin), day, zone(), history().guards)

    fun day(rows: List<HabitRow>): HabitDayBoard = HabitDayBoard.build(rows, today(), minute(), zone())

    fun rewards(): RewardsBoard = RewardsBoard.build(history(), store.list(EntityTypes.reward))

    fun coins(): Int = HabitCoins.balance(history()).coerceAtLeast(0)

    /** The week or month holding [stamp]. */
    fun review(stamp: Int, month: Boolean): HabitReview = HabitReview.of(history(), Stamp.date(stamp) ?: today(), month)

    /** The day whose week or month Review opens on ([HabitReview.opening]). */
    fun reviewStart(month: Boolean): Int = Stamp.of(HabitReview.opening(today(), month))

    /** First day of the week or month [by] steps from the one holding [stamp]. */
    fun reviewStep(stamp: Int, month: Boolean, by: Int): Int {
        var d = HabitReview.start(Stamp.date(stamp) ?: today(), month)
        repeat(kotlin.math.abs(by)) {
            d = if (by > 0) HabitReview.next(d, month) else HabitReview.start(LocalDate.fromEpochDays(d.toEpochDays() - 1), month)
        }
        return Stamp.of(d)
    }

    private fun history(): HabitHistory = today().let { t ->
        HabitHistory(store.list(EntityTypes.habit), store.list(EntityTypes.habitCheckin), store.list(EntityTypes.coinEntry), t, zone(), since() ?: LocalDate(t.year, t.month, 1))
    }

    // ---- Coins ----

    private fun since(): LocalDate? = store.get(EntityTypes.preference, SINCE)?.takeIf { !it.deleted }?.value?.toIntOrNull()?.let(Stamp::date)

    /** Coins count from the first day of the month this is first called in. */
    fun startRewards() {
        if (since() != null) return
        val first = Stamp.of(today().let { LocalDate(it.year, it.month, 1) }).toString()
        if (store.get(EntityTypes.preference, SINCE) == null) store.put(EntityTypes.preference, Preference(id = SINCE, key = SINCE, value = first))
        else store.update(EntityTypes.preference, SINCE) { it.copy(value = first, deleted = false) }
    }

    /**
     * Writes what follows from the check-ins: +10 for a whole stack today (taken back when one is undone), and a streak
     * shield for a long run yesterday would have ended. Safe to call after every change; returns whether it wrote.
     */
    fun settle(): Boolean = store.inTransaction {
        val x = history()
        val stamp = Stamp.of(x.today)
        var wrote = false
        val rows = rowsOn(x.today).filter { !it.archived }.associateBy { it.habit.id }
        val parents = HabitStacks.parents(x.habits)
        val whole = x.active.groupBy { HabitStacks.root(it.id, parents) }.filter { (_, members) ->
            val due = members.mapNotNull { rows[it.id] }.filter { !it.habit.treat && !it.skippedToday && (it.doneToday || it.dueToday) }
            due.size >= 2 && due.all { it.doneToday }
        }.keys
        val had = x.entries.filter { it.kind == CoinEntry.STACK && it.stamp == stamp }
        for (e in had) if (e.refId !in whole) { store.delete(EntityTypes.coinEntry, e.id); wrote = true }
        for (root in whole - had.map { it.refId }.toSet()) { entry("stack_${root}_$stamp", CoinEntry.STACK, HabitCoins.STACK, root, "", stamp); wrote = true }

        for (h in HabitCoins.toGuard(x)) {
            val yesterday = Stamp.of(LocalDate.fromEpochDays(x.today.toEpochDays() - 1))
            // The day is part of the id, so a guard is spent once whichever device gets there first.
            entry("guard_${h.id}_$yesterday", CoinEntry.GUARD, 0, h.id, h.name, yesterday)
            wrote = true
        }
        wrote
    }

    private fun entry(id: String, kind: String, amount: Int, refId: String, name: String, stamp: Int) {
        if (store.get(EntityTypes.coinEntry, id) == null) {
            store.put(EntityTypes.coinEntry, CoinEntry(id = id, createdAt = wall(), kind = kind, amount = amount, refId = refId, name = name, stamp = stamp))
        } else {
            store.update(EntityTypes.coinEntry, id) { it.copy(kind = kind, amount = amount, refId = refId, name = name, stamp = stamp, deleted = false) }
        }
    }

    /** Takes a finished quest's coins; false when it isn't finished or was taken already. */
    fun claim(questId: String): Boolean = store.inTransaction {
        val x = history()
        val q = HabitQuests.of(x).firstOrNull { it.id == questId && it.ready } ?: return@inTransaction false
        entry(HabitQuests.entryId(HabitReview.start(x.today, month = false), q.id), CoinEntry.QUEST, q.coins, q.id, q.title, Stamp.of(x.today))
        true
    }

    /** Buys a reward or a shield; the entry's id (for [undoBuy]), or null when it can't be bought. */
    fun buy(itemId: String): String? = store.inTransaction {
        val item = rewards().store.firstOrNull { it.id == itemId && it.affordable && !it.owned } ?: return@inTransaction null
        val id = Uuid.random().toString()
        entry(id, CoinEntry.BUY, -item.price, item.id, item.name, Stamp.of(today()))
        id
    }

    fun undoBuy(entryId: String) {
        if (store.get(EntityTypes.coinEntry, entryId)?.kind == CoinEntry.BUY) store.delete(EntityTypes.coinEntry, entryId)
    }

    /** An urge waited out. The first [HabitCoins.URGES_A_DAY] a day pay; returns the coins earned. */
    fun urgeWon(habitId: String): Int = store.inTransaction {
        val stamp = Stamp.of(today())
        val before = store.list(EntityTypes.coinEntry).count { !it.deleted && it.kind == CoinEntry.URGE && it.refId == habitId && it.stamp == stamp }
        entry(Uuid.random().toString(), CoinEntry.URGE, HabitCoins.URGE, habitId, "", stamp)
        if (before < HabitCoins.URGES_A_DAY) HabitCoins.URGE else 0
    }

    fun reward(id: String): Reward? = store.get(EntityTypes.reward, id)?.takeIf { !it.deleted }

    /** Creates ([id] null) or edits a reward. */
    fun saveReward(id: String?, name: String, icon: String, tone: String, price: Int, again: Boolean) {
        val clean = name.trim()
        val cost = price.coerceIn(1, 1_000_000)
        if (id == null) {
            val last = store.list(EntityTypes.reward).maxOfOrNull { it.sortOrder } ?: 0
            store.put(EntityTypes.reward, Reward(id = Uuid.random().toString(), createdAt = wall(), name = clean, icon = icon, tone = tone, price = cost, again = again, sortOrder = last + (1L shl 32)))
        } else {
            store.update(EntityTypes.reward, id) { it.copy(name = clean, icon = icon, tone = tone, price = cost, again = again) }
        }
    }

    /** Removes it from the store; what was bought stays bought. */
    fun deleteReward(id: String) = store.delete(EntityTypes.reward, id)

    // ---- Stacks ----

    /** Drops [id] into column [part] at [index], counted without [id] itself. */
    fun move(id: String, part: String, index: Int) = store.inTransaction {
        val board = day(rows())
        val from = board.columns.firstOrNull { c -> c.items.any { it.id == id } } ?: return@inTransaction
        val slots = slots(from)
        val at = slots.indexOfFirst { it.id == id }
        if (from.part == part) {
            write(part, slots, HabitStacks.move(slots, at, index.coerceIn(0, slots.size - 1)))
        } else {
            val to = slots(board.columns.first { it.part == part })
            // Moving it to the end first closes the gap it leaves.
            write(from.part, slots, HabitStacks.move(slots, at, slots.size - 1).dropLast(1))
            write(part, to, HabitStacks.insert(to, id, index))
        }
    }

    /** The link button between two cards: ties [id] to the one above it, or cuts it loose. */
    fun toggleLink(id: String) = store.inTransaction {
        val c = day(rows()).columns.firstOrNull { c -> c.items.any { it.id == id } } ?: return@inTransaction
        val old = slots(c)
        val i = old.indexOfFirst { it.id == id }
        if (i > 0) write(c.part, old, old.toMutableList().also { it[i] = it[i].copy(linked = !it[i].linked) })
    }

    /** "After" in the editor and the list: a habit id, a moment key, or null for nothing. */
    fun link(id: String, after: String?) = store.inTransaction {
        HabitStacks.link(id, after, habits()).forEach { (habitId, to) ->
            store.update(EntityTypes.habit, habitId) { linked(it, to) }
        }
    }

    private fun slots(c: DayColumn) = c.items.map { StackSlot(it.id, it.linked) }

    private fun linked(h: Habit, after: String?): Habit = h.copy(after = after, linkedOn = if (after != null) h.linkedOn ?: Stamp.of(today()) else h.linkedOn)

    /** Saves a column: links that changed on screen, the column itself, and the order. */
    private fun write(part: String, old: List<StackSlot>, new: List<StackSlot>) {
        fun above(slots: List<StackSlot>) = slots.mapIndexed { i, s -> s.id to if (s.linked && i > 0) slots[i - 1].id else null }.toMap()
        val before = above(old); val after = above(new)
        val ids = new.map { it.id }.filter { !it.startsWith(HabitStacks.MOMENT) }
        val orders = ids.mapNotNull { habit(it)?.sortOrder }.sorted().toMutableList()
        for (i in 1 until orders.size) if (orders[i] <= orders[i - 1]) orders[i] = orders[i - 1] + 1
        ids.forEachIndexed { i, id ->
            val to = after[id]
            val changed = id !in before || before[id] != to
            store.update(EntityTypes.habit, id) { h ->
                val moved = if (!changed) h else linked(h, to).copy(dayPart = if (to == null || to.startsWith(HabitStacks.MOMENT)) part else null)
                moved.copy(sortOrder = orders.getOrElse(i) { h.sortOrder })
            }
        }
    }

    /** What to say once [habitId] is done: the next ones in its stack, due today and still open. */
    fun nextInStack(habitId: String): List<HabitRow> {
        val rows = rows().filter { !it.archived }
        val ids = HabitStacks.next(habitId, rows.map { it.habit }).map { it.id }
        return rows.filter { it.habit.id in ids && it.dueToday && !it.doneToday && !it.skippedToday }
    }

    // ---- Check-ins ----

    private val actions = HabitActions(store, ::wall)

    fun slip(habitId: String, stamp: Int) { Stamp.date(stamp)?.let { actions.slip(habitId, it) } }

    fun skip(habitId: String, stamp: Int) { Stamp.date(stamp)?.let { actions.skip(habitId, it) } }

    fun tiny(habitId: String, stamp: Int) { Stamp.date(stamp)?.let { actions.checkInTiny(habitId, it) } }

    /** Quit habits: "yes, that day stayed clean". */
    fun clean(habitId: String, stamp: Int) {
        val day = Stamp.date(stamp) ?: return
        if (actions.checkins(habitId, day).none { it.status == HabitCheckin.DONE }) actions.checkIn(habitId, day, null)
    }

    // ---- Reminder rules ----

    /** Saves the rule on a habit, and the nearest thing older clients can keep. */
    fun setHabitRule(id: String, rule: ReminderRule) {
        val place = ReminderRule.legacyPlace(rule)
        val times = ReminderRule.legacyTimes(rule)
        store.update(EntityTypes.habit, id) {
            it.copy(
                remindWhen = rule.encode(), reminders = times, placeId = place?.placeId, placeTrigger = place?.trigger, placeMode = place?.mode,
                placeFrom = place?.from, placeTo = place?.to, placeRemindedOn = if (place == null) null else it.placeRemindedOn,
                // The rule's weekdays say it now.
                remindFrom = if (rule.weekdays().isEmpty()) it.remindFrom else null,
            )
        }
    }

    fun setTaskRule(id: String, rule: ReminderRule) {
        val place = ReminderRule.legacyPlace(rule)
        val triggers = ReminderRule.legacyTriggers(rule)
        store.update(EntityTypes.task, id) {
            it.copy(
                remindWhen = if (rule.cards.isEmpty()) null else rule.encode(), reminders = triggers, placeId = place?.placeId, placeTrigger = place?.trigger,
                placeMode = place?.mode, placeFrom = place?.from, placeTo = place?.to, placeRemindedOn = if (place == null) null else it.placeRemindedOn,
            )
        }
    }

    /** Names for the ids a rule can hold: places and habits. */
    fun ruleNames(): Map<String, String> =
        store.list(EntityTypes.place).filter { !it.deleted }.associate { it.id to it.name } + habits().associate { it.id to it.name }

    /** Whether any rule needs this Mac to keep looking (being at a place, opening the Mac). */
    fun hasLiveRules(): Boolean =
        (habits().filter { it.archivedAt == null }.mapNotNull { ReminderRule.parse(it.remindWhen) } + store.list(EntityTypes.task).filter { it.remindWhen != null && !it.deleted && it.isOpen }.mapNotNull { ReminderRule.parse(it.remindWhen) })
            .any { r -> r.cards.any { c -> c.any { it.k == RuleKind.AT || it.k == RuleKind.MAC } } }

    /**
     * Reminders whose time has come but couldn't be planned, because they depend on where this Mac is ([inside] =
     * place ids). Call every minute with the minutes since the last call; the ids are the same all day, so the caller
     * drops the ones it already showed.
     */
    fun liveReminders(inside: List<String>, fromMinute: Int): List<PlannedReminder> = remind(early = true) { rule, c, task ->
        val here = c.copy(inside = inside.toSet())
        rule.cards.indices.firstNotNullOfOrNull { i ->
            val card = rule.cards[i]
            if (rule.event(i) != null || rule.isPlannable(i) || !rule.holds(i, here)) return@firstNotNullOfOrNull null
            // "30 min before it starts" may be the day before; anything else waits for the task's day.
            if (task != null && RulePlanner.countsFromStart(card)) {
                val base = RulePlanner.startFire(task, card, zone()) ?: return@firstNotNullOfOrNull null
                val again = if (rule.then == ReminderRule.NAG) ReminderRule.NAG_TIMES else 0
                return@firstNotNullOfOrNull (0..again).map { Instant.fromEpochMilliseconds(base + it * ReminderRule.NAG_MINUTES * 60_000L).toLocalDateTime(zone()) }
                    .filter { it.date == here.day }.map { it.hour * 60 + it.minute }.lastOrNull { it in fromMinute..here.minute }
            }
            if (task != null && !begun(task, here.day, zone())) return@firstNotNullOfOrNull null
            // With a clock time it has to be there at that time; otherwise the moment it gets there counts too.
            if (card.none { it.k == RuleKind.TIME || it.k == RuleKind.EVERY }) i * 10_000
            else rule.minutes(i, here.day).lastOrNull { it.minute in fromMinute..here.minute }?.minute
        }
    }

    /** The Mac was opened or woken; [first] = for the first time today. */
    fun macReminders(first: Boolean): List<PlannedReminder> = remind { rule, c, _ -> if (rule.onMac(first, c)) MAC_ID else null }

    /** [habitId] was just done: whoever waits for it by rule. */
    fun doneReminders(habitId: String): List<PlannedReminder> = remind { rule, c, _ -> if (rule.onDone(habitId, c)) DONE_ID else null }

    /** This Mac arrived at or left a place: reminders of habits with a script (the others are named together). */
    fun placeScripts(placeId: String, trigger: String): List<PlannedReminder> = remind { rule, c, _ ->
        if (rule.onPlace(placeId, trigger, c.copy(inside = if (trigger == Place.ARRIVE) setOf(placeId) else emptySet()))) PLACE_ID else null
    }.filter { it.script == HabitScript.ASK || it.script == HabitScript.AUTO }

    /** Automatic scripts whose planned time today has passed (also while the Mac slept), with that time in the id. */
    fun scriptsDue(): List<PlannedReminder> {
        val day = today(); val stamp = Stamp.of(day); val minute = minute(); val z = zone()
        val settled = settled()
        return habits().filter { it.archivedAt == null && !it.isAvoid }.mapNotNull { h ->
            val script = HabitScript.parse(h.script)?.takeIf { it.isAutomatic } ?: return@mapNotNull null
            if (!NotificationPlanner.reminds(h, day, stamp, settled[h.id].orEmpty(), z)) return@mapNotNull null
            val rule = ReminderRule.of(h)
            val last = rule.cards.indices.filter(rule::isPlannable).flatMap { rule.minutes(it, day, nagging = false) }.map { it.minute }.filter { it <= minute }.maxOrNull()
                ?: return@mapNotNull null
            NotificationPlanner.habitReminder(h, stamp, last, wall(), script, rule.loud)
        }
    }

    private fun settled(): Map<String, Set<Int>> = store.list(EntityTypes.habitCheckin)
        .filter { !it.deleted && (it.status == HabitCheckin.DONE || it.status == HabitCheckin.SKIPPED) }
        .groupBy({ it.habitId }, { it.stamp }).mapValues { it.value.toSet() }

    /** Every open habit and task whose rule [pick]s a moment now (the number makes the id); [early] = also tasks of later days. */
    private fun remind(early: Boolean = false, pick: (ReminderRule, RuleContext, Task?) -> Int?): List<PlannedReminder> {
        val day = today(); val stamp = Stamp.of(day); val z = zone()
        val context = RuleContext(day, minute(), emptySet())
        val settled = settled()
        val fromHabits = habits().filter { it.archivedAt == null && !it.isAvoid }.mapNotNull { h ->
            val rule = ReminderRule.parse(h.remindWhen) ?: return@mapNotNull null
            if (!NotificationPlanner.reminds(h, day, stamp, settled[h.id].orEmpty(), z)) return@mapNotNull null
            pick(rule, context, null)?.let { NotificationPlanner.habitReminder(h, stamp, it, wall(), HabitScript.parse(h.script), rule.loud) }
        }
        val fromTasks = store.list(EntityTypes.task).filter { it.remindWhen != null && !it.deleted && it.trashedAt == null && it.isOpen && (early || begun(it, day, z)) }.mapNotNull { t ->
            val rule = ReminderRule.parse(t.remindWhen) ?: return@mapNotNull null
            pick(rule, context, t)?.let { PlannedReminder("zt.r.${t.id}.$stamp.$it", t.id, t.title, wall(), loud = rule.loud) }
        }
        return fromHabits + fromTasks
    }

    /** A task with a day reminds by events from that day (or its start-reminding day) on; one without, any day. */
    private fun begun(t: Task, day: LocalDate, z: TimeZone): Boolean =
        (t.startDate ?: t.dueDate)?.let { ReminderPlanner.firstDay(t, Instant.fromEpochMilliseconds(it).toLocalDateTime(z).date) <= day } ?: true

    private companion object {
        const val SINCE = "rewards.since"
        const val MAC_ID = 90_001
        const val DONE_ID = 90_002
        const val PLACE_ID = 90_003
    }
}

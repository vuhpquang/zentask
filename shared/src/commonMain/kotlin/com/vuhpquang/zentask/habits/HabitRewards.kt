package com.vuhpquang.zentask.habits

import com.vuhpquang.zentask.model.CoinEntry
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.model.HabitCheckin
import com.vuhpquang.zentask.model.Reward
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** Everything the rewards, the review and the badges are worked out from. */
class HabitHistory(
    habits: List<Habit>,
    checkins: List<HabitCheckin>,
    entries: List<CoinEntry>,
    val today: LocalDate,
    val zone: TimeZone,
    /** First day coins count from. */
    val since: LocalDate,
) {
    val habits: List<Habit> = habits.filter { !it.deleted }.sortedWith(compareBy({ it.sortOrder }, { it.id }))
    val active: List<Habit> get() = habits.filter { it.archivedAt == null }
    val checkins: Map<String, List<HabitCheckin>> = checkins.filter { !it.deleted }.groupBy { it.habitId }
    val entries: List<CoinEntry> = entries.filter { !it.deleted }

    private val done = HashMap<String, Set<LocalDate>>()
    private val slips = HashMap<String, Set<LocalDate>>()

    fun done(h: Habit): Set<LocalDate> = done.getOrPut(h.id) {
        if (h.isAvoid) emptySet() else checkins[h.id].orEmpty().filter { it.status == HabitCheckin.DONE }.mapNotNullTo(HashSet()) { Stamp.date(it.stamp) }
    }

    fun slips(h: Habit): Set<LocalDate> = slips.getOrPut(h.id) { if (h.isAvoid) HabitKinds.slips(h, checkins[h.id].orEmpty()) else emptySet() }

    /** Days covered by a shield: a day that was done after all doesn't use one. */
    val guards: Map<String, Set<Int>> by lazy {
        val byId = this.habits.associateBy { it.id }
        this.entries.filter { it.kind == CoinEntry.GUARD }.groupBy { it.refId }
            .mapValues { (id, es) -> es.map { it.stamp }.filter { s -> byId[id]?.let { h -> Stamp.date(s) !in done(h) } == true }.toSet() }
    }

    private val excused = HashMap<String, Set<LocalDate>>()

    fun excused(h: Habit): Set<LocalDate> = excused.getOrPut(h.id) {
        (checkins[h.id].orEmpty().filter { it.status == HabitCheckin.SKIPPED }.map { it.stamp } + guards[h.id].orEmpty()).mapNotNullTo(HashSet()) { Stamp.date(it) } - done(h)
    }

    fun first(h: Habit): LocalDate = listOfNotNull(HabitSchedule.startDay(h, zone), done(h).minOrNull(), slips(h).minOrNull()).minOrNull() ?: today

    /** Build and chore habits due on one certain day: the ones a perfect day is made of. */
    fun isDue(h: Habit, d: LocalDate): Boolean =
        (h.kind == Habit.KIND_BUILD || h.kind == Habit.KIND_CHORE) && !h.treat && d >= first(h) && HabitCoins.isDayBased(h) && HabitSchedule.isDue(h, d, zone) && d !in excused(h)

    /** Whether everything that counted on [d] went well (and something did). */
    fun isPerfect(d: LocalDate): Boolean {
        val due = active.filter { isDue(it, d) }
        return due.isNotEmpty() && due.all { d in done(it) } && active.none { it.isAvoid && d in slips(it) }
    }
}

/** Coins from check-ins: worked out, never stored, so undoing one takes them back. Pure. */
object HabitCoins {
    const val DONE = 10
    const val BACK = 20
    const val TINY = 5
    const val CLEAN = 5
    const val URGE = 5
    const val URGES_A_DAY = 3
    const val STACK = 10
    const val SHIELD_PRICE = 50
    const val SHIELDS_TO_START = 2
    /** A run at least this long is worth a shield. */
    const val SHIELD_FROM = 7

    /** Due on certain days (not "3 times a week" or "a week after the last time"). */
    fun isDayBased(h: Habit): Boolean =
        HabitSchedule.weekTarget(h) == null && HabitSchedule.monthTarget(h) == null && HabitSchedule.fromLast(h) == null

    /** Whether the due day before [day] was missed. The very first check-in isn't a comeback. */
    fun missedBefore(h: Habit, day: LocalDate, done: Set<LocalDate>, excused: Set<LocalDate>, zone: TimeZone): Boolean {
        if ((h.kind != Habit.KIND_BUILD && h.kind != Habit.KIND_CHORE) || !isDayBased(h)) return false
        val first = done.minOrNull() ?: return false
        var d = day.minus(1, DateTimeUnit.DAY)
        while (d > first) {
            if (d !in excused && HabitSchedule.isDue(h, d, zone)) return d !in done
            d = d.minus(1, DateTimeUnit.DAY)
        }
        return false
    }

    /** Coins [h] earned per day, from [HabitHistory.since] on. */
    fun byDay(h: Habit, x: HabitHistory): Map<LocalDate, Int> {
        val out = HashMap<LocalDate, Int>()
        if (h.isAvoid) {
            var d = maxOf(x.since, x.first(h))
            while (d < x.today) {
                if (d !in x.slips(h)) out[d] = CLEAN
                d = d.plus(1, DateTimeUnit.DAY)
            }
        } else if (!h.treat) {
            val tiny = x.checkins[h.id].orEmpty().filter { it.tiny && it.status == HabitCheckin.DONE }.mapTo(HashSet()) { it.stamp }
            val done = x.done(h); val excused = x.excused(h)
            for (d in done) {
                if (d < x.since || d > x.today) continue
                out[d] = if (Stamp.of(d) in tiny) TINY else if (missedBefore(h, d, done, excused, x.zone)) BACK else DONE
            }
        }
        return out
    }

    /** Coins from entries, urges capped per habit and day. */
    fun fromEntries(entries: List<CoinEntry>): Int =
        entries.filter { it.kind != CoinEntry.URGE }.sumOf { it.amount } +
            entries.filter { it.kind == CoinEntry.URGE }.groupBy { it.refId to it.stamp }.values.sumOf { es -> es.sortedBy { it.createdAt }.take(URGES_A_DAY).sumOf { it.amount } }

    fun balance(x: HabitHistory): Int = x.habits.sumOf { byDay(it, x).values.sum() } + fromEntries(x.entries)

    fun earned(x: HabitHistory, from: LocalDate, to: LocalDate): Int =
        x.habits.sumOf { h -> byDay(h, x).filterKeys { it in from..to }.values.sum() } +
            fromEntries(x.entries.filter { it.amount > 0 && Stamp.date(it.stamp)?.let { d -> d in from..to } == true })

    fun shields(x: HabitHistory): Int =
        SHIELDS_TO_START + x.entries.count { it.kind == CoinEntry.BUY && it.refId == CoinEntry.SHIELD } - x.guards.values.sumOf { it.size }

    /** Runs that yesterday would end and a shield can save, longest first, as far as the shields go. */
    fun toGuard(x: HabitHistory): List<Habit> {
        val yesterday = x.today.minus(1, DateTimeUnit.DAY)
        if (yesterday < x.since) return emptyList()
        return x.active.filter { x.isDue(it, yesterday) && yesterday !in x.done(it) }
            .map { it to HabitStats.of(it, x.done(it), yesterday, x.zone, x.excused(it)).currentStreak }
            .filter { it.second >= SHIELD_FROM }.sortedByDescending { it.second }.take(shields(x).coerceAtLeast(0)).map { it.first }
    }
}

/** A goal for this week. [id] is part of the claim's id, so it is claimed once however many devices ask. */
data class HabitQuest(val id: String, val iconId: String?, val emoji: String?, val tone: String, val title: String, val done: Int, val goal: Int, val coins: Int, val claimed: Boolean) {
    val ready: Boolean get() = done >= goal && !claimed
}

/** Three quests a week, the same all week. Pure. */
object HabitQuests {
    fun entryId(monday: LocalDate, id: String) = "quest_${Stamp.of(monday)}_$id"

    fun of(x: HabitHistory): List<HabitQuest> {
        val monday = x.today.minus(x.today.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)
        val week = (0 until 7).map { monday.plus(it, DateTimeUnit.DAY) }
        val number = monday.toEpochDays().toInt() / 7
        val claimed = x.entries.filter { it.kind == CoinEntry.QUEST }.mapTo(HashSet()) { it.id }
        fun quest(id: String, iconId: String?, emoji: String?, tone: String, title: String, done: Int, goal: Int, coins: Int) =
            HabitQuest(id, iconId, emoji, tone, title, minOf(done, goal), goal, coins, entryId(monday, id) in claimed)

        val out = mutableListOf<HabitQuest>()
        // Habits due at least five days this week; which two take turns, week by week.
        val daily = x.active.filter { h -> (h.kind == Habit.KIND_BUILD || h.kind == Habit.KIND_CHORE) && !h.treat && HabitCoins.isDayBased(h) && week.count { HabitSchedule.isDue(h, it, x.zone) } >= 5 }
        val build = daily.filter { it.kind == Habit.KIND_BUILD }.ifEmpty { daily }
        val first = if (build.isEmpty()) null else build[number.mod(build.size)]
        first?.let { h ->
            val goal = minOf(6, week.count { HabitSchedule.isDue(h, it, x.zone) })
            out += quest("days_${h.id}", HabitIcons.idFor(h), h.icon, HabitIcons.toneFor(h), "${h.name}, $goal days", week.count { it in x.done(h) }, goal, 50)
        }
        val others = daily.filter { it.id != first?.id }.let { o -> o.filter { it.kind == Habit.KIND_CHORE }.ifEmpty { o } }
        if (others.isNotEmpty()) others[number.mod(others.size)].let { h ->
            out += quest("days_${h.id}", HabitIcons.idFor(h), h.icon, HabitIcons.toneFor(h), "${h.name}, 5 days", week.count { it in x.done(h) }, 5, 40)
        }
        val avoid = x.active.filter { it.isAvoid }
        if (avoid.isNotEmpty()) {
            val clean = week.count { d -> d < x.today && avoid.all { d >= x.first(it) && d !in x.slips(it) } } +
                (if (x.today == week.last() && avoid.all { x.today !in x.slips(it) && x.today >= x.first(it) }) 1 else 0)
            out += quest("clean", HabitIcons.idFor(avoid[0]), avoid[0].icon, HabitIcons.toneFor(avoid[0]), "7 clean days", clean, 7, 60)
        } else if (daily.isNotEmpty()) {
            out += quest("perfect", "sun", null, "gold", "3 perfect days", week.count { it <= x.today && x.isPerfect(it) }, 3, 60)
        }
        return out
    }
}

/** One of the 20 badges; [id] names its drawing in `art/habits/art.json`. */
data class HabitBadge(val id: String, val family: String, val number: Int, val name: String, val earned: Boolean, val progress: Int, val goal: Int)

object HabitBadges {
    const val STREAK = "streak"
    const val DONE = "done"
    const val CLEAN = "clean"
    const val SPECIAL = "special"
    private const val EARLY = 7 * 60

    /** Every badge as it stood at the end of [day] (progress counts up to then). */
    fun on(x: HabitHistory, day: LocalDate = x.today): List<HabitBadge> {
        var row = 0; var times = 0; var clean = 0
        for (h in x.habits) {
            if (h.isAvoid) {
                if (h.limitPeriod != HabitKinds.WEEK && x.first(h) <= day) clean = maxOf(clean, HabitKinds.cleanStats(h, x.slips(h).filterTo(HashSet()) { it <= day }, day, x.zone).longestStreak)
            } else if (h.kind != Habit.KIND_GOAL && h.kind != Habit.KIND_TRACK) {
                val done = x.done(h).filterTo(HashSet()) { it <= day }
                if (done.isEmpty()) continue
                row = maxOf(row, HabitStats.of(h, done, day, x.zone, x.excused(h)).longestStreak)
                times += done.size
            }
        }
        fun family(prefix: String, family: String, steps: List<Int>, value: Int, name: (String) -> String) = steps.map { n ->
            HabitBadge("${prefix}_$n", family, n, name(if (n >= 1000) "${n / 1000},${(n % 1000).toString().padStart(3, '0')}" else "$n"), value >= n, minOf(value, n), n)
        }
        fun special(id: String, name: String, earned: Boolean) = HabitBadge(id, SPECIAL, 0, name, earned, if (earned) 1 else 0, 1)
        return family("row", STREAK, listOf(7, 30, 66, 100, 365), row) { "$it in a row" } +
            family("times", DONE, listOf(10, 100, 365, 500, 1000), times) { "$it times" } +
            family("clean", CLEAN, listOf(3, 7, 30, 90, 365), clean) { "$it clean days" } +
            special("perfect_week", "Perfect week", perfectWeek(x, day)) +
            special("came_back", "Came back", x.habits.any { h -> x.done(h).any { it <= day && HabitCoins.missedBefore(h, it, x.done(h), x.excused(h), x.zone) } }) +
            special("first_stack", "First stack", x.habits.any { h -> h.linkedOn?.let { it <= Stamp.of(day) } == true }) +
            special("early_bird", "Early bird", x.checkins.values.any { cs -> cs.any { it.status == HabitCheckin.DONE && it.stamp <= Stamp.of(day) && isEarly(it, x.zone) } }) +
            special("whole_month", "Whole month", x.habits.any { wholeMonth(it, x, day) })
    }

    private fun isEarly(c: HabitCheckin, zone: TimeZone): Boolean {
        val t = c.checkinAt?.let { Instant.fromEpochMilliseconds(it).toLocalDateTime(zone) } ?: return false
        return Stamp.of(t.date) == c.stamp && t.hour * 60 + t.minute < EARLY
    }

    private fun perfectWeek(x: HabitHistory, day: LocalDate): Boolean {
        val first = x.habits.mapNotNull { x.done(it).minOrNull() }.minOrNull() ?: return false
        var m = first.minus(first.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)
        while (m.plus(6, DateTimeUnit.DAY) <= day) {
            if ((0 until 7).all { x.isPerfect(m.plus(it, DateTimeUnit.DAY)) }) return true
            m = m.plus(7, DateTimeUnit.DAY)
        }
        return false
    }

    /** Every due day of a whole calendar month done, for a habit due at least 20 of them. */
    private fun wholeMonth(h: Habit, x: HabitHistory, day: LocalDate): Boolean {
        if (h.isAvoid || !HabitCoins.isDayBased(h)) return false
        val done = x.done(h)
        return done.groupBy { it.year * 100 + it.month.number }.filterValues { it.size >= 20 }.keys.any { ym ->
            val first = LocalDate(ym / 100, ym % 100, 1)
            val last = first.plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY)
            last <= day && generateSequence(first) { it.plus(1, DateTimeUnit.DAY) }.takeWhile { it <= last }.all { it in done || !HabitSchedule.isDue(h, it, x.zone) }
        }
    }
}

/** Something in the Habit Store. [id] is the reward's id, or [CoinEntry.SHIELD]. */
data class StoreItem(
    val id: String, val name: String, val icon: String, val tone: String, val price: Int, val again: Boolean,
    /** Bought, and it can't be bought again. */
    val owned: Boolean,
    val affordable: Boolean,
    /** How far the coins go, 0…1. */
    val progress: Double,
)

/** The Rewards area, ready to draw. */
data class RewardsBoard(val coins: Int, val shields: Int, val quests: List<HabitQuest>, val store: List<StoreItem>, val badges: List<HabitBadge>, val perDay: Int) {
    val earnedBadges: Int get() = badges.count { it.earned }

    /** Earned ones, then the locked ones closest to done. */
    val shelf: List<HabitBadge> get() =
        badges.filter { it.earned }.sortedBy { it.family == HabitBadges.SPECIAL } + badges.filter { !it.earned }.sortedByDescending { it.progress.toDouble() / it.goal }

    /** About how many days of habits [price] coins take. */
    fun daysFor(price: Int): Int = ((price + perDay - 1) / perDay.coerceAtLeast(1)).coerceAtLeast(1)

    companion object {
        fun build(x: HabitHistory, rewards: List<Reward>): RewardsBoard {
            val coins = HabitCoins.balance(x).coerceAtLeast(0)
            val bought = x.entries.filter { it.kind == CoinEntry.BUY }.mapTo(HashSet()) { it.refId }
            fun item(id: String, name: String, icon: String, tone: String, price: Int, again: Boolean) = StoreItem(
                id, name, icon, tone, price, again, owned = !again && id in bought, affordable = coins >= price,
                progress = if (price <= 0) 1.0 else (coins.toDouble() / price).coerceIn(0.0, 1.0),
            )
            val store = listOf(item(CoinEntry.SHIELD, "Streak shield", "shield", "teal", HabitCoins.SHIELD_PRICE, true)) +
                rewards.filter { !it.deleted }.sortedWith(compareBy({ it.sortOrder }, { it.id })).map { item(it.id, it.name, it.icon, it.tone, it.price, it.again) }
            // A normal day: what the habits due every day bring in.
            val perDay = x.active.sumOf { h ->
                (when {
                    h.isAvoid -> HabitCoins.CLEAN.toDouble()
                    h.treat || h.kind == Habit.KIND_GOAL -> 0.0
                    HabitSchedule.weekTarget(h) != null -> HabitCoins.DONE * HabitSchedule.weekTarget(h)!! / 7.0
                    HabitSchedule.monthTarget(h) != null -> HabitCoins.DONE * HabitSchedule.monthTarget(h)!! / 30.0
                    else -> HabitCoins.DONE * (0 until 14).count { HabitSchedule.isDue(h, x.today.plus(it, DateTimeUnit.DAY), x.zone) } / 14.0
                })
            }.toInt().coerceAtLeast(HabitCoins.DONE)
            return RewardsBoard(coins, HabitCoins.shields(x).coerceAtLeast(0), HabitQuests.of(x), store, HabitBadges.on(x), perDay)
        }
    }
}

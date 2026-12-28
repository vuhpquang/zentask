package com.vuhpquang.zentask.habits

import com.vuhpquang.zentask.store.createSqlDriver
import com.vuhpquang.zentask.model.CoinEntry
import com.vuhpquang.zentask.model.EntityTypes
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.model.HabitCheckin
import com.vuhpquang.zentask.store.ZenStore
import kotlinx.datetime.LocalDate
import kotlinx.datetime.atStartOfDayIn
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

class HabitRewardsTest {
    private val store = ZenStore(createSqlDriver(null))
    private val center = HabitCenter(store, { DAY.atStartOfDayIn(UTC) + 8.hours }, { UTC })
    private val read = Habit(id = "r", name = "Read", repeatRule = "RRULE:FREQ=DAILY;INTERVAL=1", targetStartDate = stamp(60))
    private val quit = Habit(id = "q", name = "News", kind = Habit.KIND_QUIT, targetStartDate = stamp(60))

    @AfterTest
    fun close() = store.close()

    private fun history(habits: List<Habit>, checkins: List<HabitCheckin>, entries: List<CoinEntry> = emptyList(), since: LocalDate = LocalDate(2026, 12, 1)) =
        HabitHistory(habits, checkins, entries, DAY, UTC, since)

    @Test
    fun checkInsPayAndComingBackPaysDouble() {
        val x = history(listOf(read), listOf(check("r", 40), check("r", 5), check("r", 4), check("r", 2), check("r", 1, tiny = true)))
        // 5 days ago: after a gap (20); 4: 10; 2: after a miss (20); 1: tiny (5). 40 days ago is before the start.
        assertEquals(mapOf(ago(5) to 20, ago(4) to 10, ago(2) to 20, ago(1) to 5), HabitCoins.byDay(read, x))
        assertEquals(55, HabitCoins.balance(x))
        assertEquals(mapOf(ago(3) to 10), HabitCoins.byDay(read, history(listOf(read), listOf(check("r", 3)))), "the very first one isn't a comeback")
    }

    @Test
    fun cleanDaysPayOnceTheyAreOver() {
        val x = history(listOf(quit), listOf(check("q", 3, HabitCheckin.SLIPPED)))
        assertEquals((27 - 1) * 5, HabitCoins.balance(x), "1 to 27 December, less the slip")
    }

    @Test
    fun urgesPayThreeTimesADay() {
        repeat(3) { assertEquals(5, center.urgeWon("q")) }
        assertEquals(0, center.urgeWon("q"))
        assertEquals(15, center.coins())
    }

    @Test
    fun buyingNeedsTheCoinsAndCanBeUndone() {
        store.put(EntityTypes.habit, read)
        center.saveReward(null, " Bubble tea ", "boba", "amber", 80, again = false)
        val id = center.rewards().store.last().id
        assertNull(center.buy(id))
        (1..9).forEach { store.put(EntityTypes.habitCheckin, check("r", it)) }
        assertEquals(90, center.coins())
        assertEquals("Bubble tea", center.reward(id)!!.name)
        val bought = assertNotNull(center.buy(id))
        assertEquals(10, center.coins())
        assertTrue(center.rewards().store.last().owned)
        assertNull(center.buy(id), "once")
        center.undoBuy(bought)
        assertEquals(90, center.coins())
        assertNotNull(center.buy(CoinEntry.SHIELD))
        assertEquals(3, center.rewards().shields)
    }

    @Test
    fun aShieldSavesALongRunAndComesBackWhenTheCheckInArrives() {
        store.put(EntityTypes.habit, read)
        (2..9).forEach { store.put(EntityTypes.habitCheckin, check("r", it)) }
        assertEquals(0, center.rows().single().stats.currentStreak)
        assertTrue(center.settle())
        assertEquals(8, center.rows().single().stats.currentStreak)
        assertEquals(DayState.EXCUSED, center.rows().single().day(stamp(1)))
        assertEquals(1, center.rewards().shields)
        assertFalse(center.settle())
        store.put(EntityTypes.habitCheckin, check("r", 1)) // synced late from the phone
        assertEquals(9, center.rows().single().stats.currentStreak)
        assertEquals(2, center.rewards().shields)
    }

    @Test
    fun shortRunsGetNoShield() {
        store.put(EntityTypes.habit, read)
        (2..7).forEach { store.put(EntityTypes.habitCheckin, check("r", it)) }
        assertFalse(center.settle())
    }

    @Test
    fun questsAreClaimedOnce() {
        store.put(EntityTypes.habit, read.copy(repeatRule = "RRULE:FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR"))
        val sunday = HabitCenter(store, { LocalDate(2027, 1, 3).atStartOfDayIn(UTC) + 8.hours }, { UTC })
        val q = sunday.rewards().quests.first()
        assertEquals("Read, 5 days", q.title); assertEquals(50, q.coins)
        assertFalse(sunday.claim(q.id))
        (0..4).forEach { store.put(EntityTypes.habitCheckin, HabitCheckin(id = "w$it", habitId = "r", stamp = if (it < 4) 20261228 + it else 20270101, status = 2, value = 1.0)) }
        val before = sunday.coins()
        assertTrue(sunday.claim(q.id)); assertFalse(sunday.claim(q.id))
        assertEquals(before + 50, sunday.coins())
        assertTrue(sunday.rewards().quests.first().claimed)
    }

    @Test
    fun badges() {
        val linked = read.copy(linkedOn = stamp(3))
        val x = history(listOf(linked, quit), (1..7).map { check("r", it) } + check("r", 9) + check("q", 20, HabitCheckin.SLIPPED))
        val got = HabitBadges.on(x).filter { it.earned }.map { it.id }.toSet()
        assertEquals(setOf("row_7", "clean_3", "clean_7", "clean_30", "perfect_week", "came_back", "first_stack"), got)
        assertEquals(20, HabitBadges.on(x).size)
        assertFalse(HabitBadges.on(x, ago(2)).first { it.id == "row_7" }.earned, "not yet two days ago")
    }

    @Test
    fun nothingAtAllIsFine() {
        val b = center.rewards()
        assertEquals(0, b.coins); assertEquals(emptyList(), b.quests); assertEquals(2, b.shields)
        assertEquals(1, b.daysFor(5)); assertTrue(b.badges.none { it.earned })
        val r = center.review(stamp(0), month = false)
        assertEquals("Nothing yet", r.headline); assertNull(r.change)
    }

    @Test
    fun aWeekInReview() {
        // Last week, Monday 21 to Sunday 27: read on 6 of 7 days, one slip.
        val x = history(listOf(read, quit), (listOf(1, 2, 3, 4, 5, 6) + (8..14)).map { check("r", it) } + check("q", 2, HabitCheckin.SLIPPED))
        val r = HabitReview.of(x, ago(1), month = false)
        assertEquals(stamp(7), r.firstStamp); assertEquals(stamp(1), r.lastStamp)
        assertEquals(86, r.percent); assertEquals(-14, r.change)
        assertEquals(5, r.perfect, "the slip and the missed day aren't perfect"); assertEquals(6, r.bestRun); assertEquals(6, r.clean)
        assertEquals(listOf("r", "q"), r.rows.map { it.habitId }); assertTrue(r.rows[0].best); assertEquals(6, r.rows[0].good); assertEquals(7, r.rows[0].count)
        assertTrue(r.hasNext)
        assertEquals(ago(7), HabitReview.opening(DAY, month = false), "Monday: last week")
        assertEquals(DAY, HabitReview.opening(ago(-2), month = false)); assertEquals(ago(27), HabitReview.opening(DAY, month = true))
        val now = HabitReview.of(x, DAY, month = false)
        assertEquals("A strong week so far", now.headline, "never the best one while it runs")
        assertEquals(6, now.days.count { it.future }); assertFalse(now.hasNext)
        assertEquals(100, now.percent, "today isn't lost yet")
        val today = now.days.first { it.stamp == stamp(0) }
        assertFalse(today.full, "a clean day so far, but reading is still open"); assertEquals(0.5, today.share)
        assertEquals(31, HabitReview.of(x, DAY, month = true).days.size)
        assertEquals(20261214, center.reviewStep(stamp(0), month = false, by = -2)); assertEquals(20270101, center.reviewStep(stamp(0), month = true, by = 1))
    }
}

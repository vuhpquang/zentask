package com.vuhpquang.zentask.habits

import com.vuhpquang.zentask.store.createSqlDriver
import com.vuhpquang.zentask.model.EntityTypes
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.store.ZenStore
import kotlinx.datetime.atStartOfDayIn
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

class HabitStacksTest {
    private var hour = 8
    private val store = ZenStore(createSqlDriver(null))
    private val center = HabitCenter(store, { DAY.atStartOfDayIn(UTC) + hour.hours }, { UTC })
    private val daily = "RRULE:FREQ=DAILY;INTERVAL=1"

    @AfterTest
    fun close() = store.close()

    private fun add(id: String, order: Long, after: String? = null, part: String? = null, change: (Habit) -> Habit = { it }) =
        store.put(EntityTypes.habit, change(Habit(id = id, name = id, sortOrder = order, after = after, dayPart = part, repeatRule = daily, targetStartDate = stamp(30))))

    private fun habit(id: String) = store.get(EntityTypes.habit, id)!!
    private fun column(part: String) = center.day(center.rows()).columns.first { it.part == part }.items.joinToString(" ") { (if (it.linked) "+" else "") + it.id }

    @Test
    fun stacksFollowTheirHead() {
        add("a", 1, HabitStacks.MOMENT + "coffee"); add("b", 2, "a"); add("c", 3, "b"); add("d", 4, part = "evening")
        assertEquals("moment:coffee +a +b +c", column("morning"))
        assertEquals("d", column("evening"))
        assertEquals(listOf("a", "b", "c"), HabitStacks.chain("b", center.rows().map { it.habit }).map { it.id })
    }

    @Test
    fun loopsAndMissingLinksDoNotHang() {
        add("a", 1, "b"); add("b", 2, "a"); add("c", 3, "gone"); add("d", 4, "d")
        assertEquals("+", column("morning").filter { it == '+' })
        assertEquals(4, center.day(center.rows()).columns[0].items.size)
        assertEquals(2, HabitStacks.chain("a", center.rows().map { it.habit }).size)
    }

    @Test
    fun draggingIntoAStackJoinsItAndTheGapCloses() {
        add("a", 1); add("b", 2, "a"); add("c", 3, "b"); add("d", 4)
        center.move("d", "morning", 1)
        assertEquals("a +d +b +c", column("morning"))
        assertEquals(stamp(0), habit("d").linkedOn)
        center.move("d", "morning", 3)
        assertEquals("a +b +c d", column("morning"))
        center.move("a", "morning", 3)
        assertEquals("b +c d a", column("morning"), "the head left: the next one heads the stack")
        assertNull(habit("b").after)
    }

    @Test
    fun draggingToAnotherColumnMovesOnlyThatOne() {
        add("a", 1); add("b", 2, "a"); add("c", 3, "b"); add("e", 4, part = "evening")
        center.move("b", "evening", 0)
        assertEquals("a +c", column("morning"))
        assertEquals("b e", column("evening"))
        center.move("a", "evening", 2)
        assertEquals("c", column("morning"))
        assertEquals("b e a", column("evening"))
    }

    @Test
    fun theLinkButtonTiesAndCuts() {
        add("a", 1); add("b", 2); add("c", 3, "b")
        center.toggleLink("b")
        assertEquals("a +b +c", column("morning"))
        center.toggleLink("b")
        assertEquals("a b +c", column("morning"))
        center.toggleLink("a")
        assertNull(habit("a").after, "nothing above it")
    }

    @Test
    fun linkingFromTheEditorInserts() {
        add("a", 1); add("b", 2, "a"); add("x", 3)
        center.link("x", "a")
        assertEquals("a +x +b", column("morning"))
        center.link("x", null)
        assertEquals("a +b x", column("morning"))
        center.link("a", HabitStacks.MOMENT + "bed")
        assertEquals("moment:bed +a +b", column("evening"))
        // Its follower can't become its leader without closing the gap first.
        center.link("a", "b")
        assertEquals("b", habit("a").after); assertEquals(HabitStacks.MOMENT + "bed", habit("b").after)
        center.link("x", "b")
        assertEquals("moment:bed +b +x +a", column("evening"), "put in between")
    }

    @Test
    fun aHabitThatIsNotDueTodayDoesNotBreakTheStack() {
        add("a", 1); add("b", 2, "a") { it.copy(repeatRule = "RRULE:FREQ=WEEKLY;BYDAY=TU") }; add("c", 3, "b")
        assertEquals("a +c", column("morning"))
        center.move("c", "morning", 1)
        assertEquals("b", habit("c").after, "nothing changed on screen, nothing is written")
    }

    @Test
    fun columnsComeFromTheFirstReminder() {
        add("m", 1) { it.copy(reminders = listOf("11:59")) }; add("n", 2) { it.copy(reminders = listOf("12:00")) }; add("e", 3) { it.copy(reminders = listOf("18:00")) }
        assertEquals(listOf("m", "n", "e"), HabitStacks.PARTS.map(::column))
    }

    @Test
    fun thisWeekHoldsWhatHasNoDayYet() {
        add("p", 1) { it.copy(repeatRule = "RRULE:FREQ=WEEKLY;TT_TIMES=1", remindFrom = 5) }
        add("g", 2) { it.copy(kind = Habit.KIND_GOAL, type = Habit.TYPE_REAL, goal = 10.0) }
        add("q", 3) { it.copy(kind = Habit.KIND_QUIT) }
        add("far", 4) { it.copy(kind = Habit.KIND_CHORE, repeatRule = "RRULE:FREQ=DAILY;INTERVAL=30", repeatFrom = "last") }
        center.clean("far", stamp(0)) // done today: next in 30 days
        val b = center.day(center.rows())
        assertEquals(listOf("p", "g"), b.week.map { it.habit.id })
        assertEquals(listOf("q"), b.strip.map { it.habit.id })
        assertEquals("far", column("morning"))
        assertEquals("morning", b.now); hour = 19; assertEquals("evening", center.day(center.rows()).now)
    }

    @Test
    fun finishingOneNamesTheNextAndTheWholeStackPays() {
        add("a", 1); add("b", 2, "a"); add("t", 3, "b") { it.copy(treat = true) }
        assertEquals(listOf("b"), center.nextInStack("a").map { it.habit.id })
        center.startRewards()
        center.clean("a", stamp(0))
        assertFalse(center.settle())
        center.clean("b", stamp(0))
        assertTrue(center.settle()); assertFalse(center.settle(), "only once")
        assertEquals(30, center.coins())
        HabitActions(store).clear("b", DAY)
        assertTrue(center.settle())
        assertEquals(10, center.coins())
    }
}

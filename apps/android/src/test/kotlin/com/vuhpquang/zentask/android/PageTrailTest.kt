package com.vuhpquang.zentask.android

import com.vuhpquang.zentask.android.ui.PageStack
import com.vuhpquang.zentask.android.ui.PageTrail
import com.vuhpquang.zentask.android.ui.PageTrail.Fate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PageTrailTest {
    private val tabs = PageTrail(listOf("tabs"))
    private fun PageTrail.keys() = pages.map { it.key }
    private fun PageTrail.live() = pages.filter { it.fate == Fate.Here }.map { it.key }

    @Test fun aPageOpensOnTopAndBackReturnsToTheOneItWasOpenedFrom() {
        val task = tabs.open("search").open("task:1")
        assertEquals(listOf("tabs", "search", "task:1"), task.live())
        val left = task.back()
        assertEquals("search", left.top.key)
        // Still drawn while it moves away, then gone.
        assertEquals(listOf("tabs", "search", "task:1"), left.keys())
        assertEquals(listOf("tabs", "search"), left.settled(task.top.id).keys())
    }

    @Test fun aDoubleTapOpensOnePage() {
        val one = tabs.open("task:1", from = tabs.top.id)
        assertSame(one, one.open("task:1", from = tabs.top.id))
        // The second tap landed on another row of the page already covered.
        assertSame(one, one.open("task:2", from = tabs.top.id))
        // A reminder tapped twice.
        assertSame(one, one.open("task:1"))
    }

    @Test fun aSecondTapOnBackLeavesTheNextPageAlone() {
        val deep = tabs.open("habit:one").open("habit:edit")
        val edit = deep.top.id
        val once = deep.back(edit)
        assertSame(once, once.back(edit))
        assertEquals("habit:one", once.top.key)
    }

    @Test fun backTwiceQuicklyGoesTwoPagesBackAndStopsAtTheFirst() {
        val deep = tabs.open("settings").open("places")
        val gone = deep.back().back()
        assertEquals(listOf("tabs"), gone.live())
        assertSame(gone, gone.back())
        val clean = gone.settled(2).settled(1)
        assertEquals(listOf("tabs"), clean.keys())
        // In the other order too.
        assertEquals(listOf("tabs"), gone.settled(1).settled(2).keys())
    }

    @Test fun aPageOpenedWhileAnotherLeavesLiesOverIt() {
        val t = tabs.open("task:1").back().open("task:1")
        assertEquals(listOf("tabs", "task:1", "task:1"), t.keys())
        assertEquals("task:1", t.top.key)
        assertEquals(3, t.pages.map { it.id }.distinct().size)
        assertEquals(listOf("tabs", "task:1"), t.settled(1).keys())
    }

    @Test fun homeKeepsOnlyThePageThatCanBeSeenLeaving() {
        val t = tabs.open("settings").open("places").home()
        assertEquals(listOf("tabs", "places"), t.keys())
        assertEquals("tabs", t.top.key)
        assertSame(tabs, tabs.home())
        assertEquals(1, tabs.home().depth)
    }

    @Test fun aListReplacedByAnotherStaysUnderItUntilCovered() {
        val lists = PageTrail(listOf("home", "smart:INBOX"))
        val t = lists.swap("project:1")
        assertEquals(listOf("home", "smart:INBOX", "project:1"), t.keys())
        assertEquals(listOf("home", "project:1"), t.live())
        assertEquals(listOf("home", "project:1"), t.settled(t.top.id).keys())
        assertEquals("home", t.back().top.key)
        assertSame(lists, lists.swap("smart:INBOX"))
        assertEquals(listOf("home", "project:1"), PageTrail(listOf("home")).swap("project:1").live())
    }

    @Test fun aReplacedPageGoesEvenWhenItsSuccessorLeavesFirst() {
        val t = PageTrail(listOf("home", "a")).swap("b").back()
        assertEquals(listOf("home", "b"), t.keys())
        assertEquals(listOf("home"), t.settled(2).keys())
    }

    @Test fun savedWithoutThePagesMovingAwayAndIdsAreNeverUsedAgain() {
        val t = tabs.open("search").open("task:a b:c").open("places").back()
        val back = PageTrail.restore(t.save())
        assertEquals(listOf("tabs", "search", "task:a b:c"), back.keys())
        assertEquals(t.top.id, back.top.id)
        assertFalse(back.open("x").top.id in t.pages.map { it.id })
    }

    @Test fun theStackSaysWhetherBackDidAnything() {
        val stack = PageStack(tabs)
        assertFalse(stack.back())
        stack.open("settings")
        assertTrue(stack.covered)
        assertTrue(stack.back(1))
        assertFalse(stack.back(1))
        stack.settled(1)
        assertFalse(stack.covered)
    }

    @Test fun besideAPageStillInUseTheNextOneTakesThePlaceOfTheLast() {
        val from = tabs.top.id
        val one = tabs.beside("task:1", from)
        assertEquals(listOf("tabs", "task:1"), one.live())
        val two = one.beside("task:2", from)
        assertEquals(listOf("tabs", "task:2"), two.live())
        // Drawn under the new one until that covers it, then gone; Back is the list again.
        assertEquals(listOf("tabs", "task:1", "task:2"), two.keys())
        assertEquals(listOf("tabs", "task:2"), two.settled(two.top.id).keys())
        assertEquals("tabs", two.back().top.key)
        // The row that is already open, tapped again.
        assertSame(two, two.beside("task:2", from))
    }

    @Test fun besideClosesWhatWasOpenedFromThatColumn() {
        val deep = tabs.open("habit:one:1").open("habit:edit:1").beside("habit:one:2", tabs.top.id)
        assertEquals(listOf("tabs", "habit:one:2"), deep.live())
        assertEquals("tabs", deep.back().top.key)
    }
}

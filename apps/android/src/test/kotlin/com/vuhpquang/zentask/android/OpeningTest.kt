package com.vuhpquang.zentask.android

import com.vuhpquang.zentask.android.ui.toolColumns
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Names kept since before Rewards became a tool still open what they named. */
class OpeningTest {
    @Test fun everyTabOpensItself() {
        for (a in Area.entries) assertEquals(Opening(a), opening(a.name, emptySet()))
        assertEquals(listOf("Today", "Calendar", "Habits", "Subs", "Lists"), Area.entries.map { it.title })
    }

    @Test fun whoWasOnRewardsOpensOnRewards() {
        assertEquals(Opening(Area.Habits, "tool:Rewards"), opening("Rewards", emptySet()))
        assertEquals(Opening(Area.Today, "tool:Rewards"), opening("Rewards", setOf("Habits")))
        assertEquals(Opening(Area.Habits), opening("Rewards", setOf("Rewards")))
    }

    @Test fun aHiddenOrUnknownTabIsToday() {
        assertEquals(Opening(Area.Today), opening("Subscriptions", setOf("Subscriptions")))
        for (name in listOf("", "Countdown", "Something")) assertEquals(Opening(Area.Today), opening(name, emptySet()), name)
        assertTrue(Area.Today in shownAreas(setOf("Today")))
    }

    /** "Rewards" in `tabs.hidden` was about the tab; now it is about the tool of the same name. */
    @Test fun whatWasHiddenStaysHidden() {
        assertEquals(Area.entries.toList(), shownAreas(setOf("Rewards", "Countdown")))
        assertFalse(Tool.entries.any { t -> Area.entries.any { it.name == t.name } })
        assertEquals(listOf("Rewards", "Countdown", "Focus", "Matrix"), Tool.entries.map { it.name })
    }

    @Test fun toolsStandInOneRowWhileTheirNamesFit() {
        assertEquals(4, toolColumns(4, 328f, 1f))
        assertEquals(2, toolColumns(4, 328f, 2f))
        assertEquals(3, toolColumns(3, 328f, 1.3f))
        assertEquals(4, toolColumns(4, 700f, 2f))
    }
}

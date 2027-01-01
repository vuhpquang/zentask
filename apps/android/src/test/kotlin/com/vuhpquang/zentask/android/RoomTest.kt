package com.vuhpquang.zentask.android

import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.ui.PagePlace
import com.vuhpquang.zentask.android.ui.Room
import com.vuhpquang.zentask.android.ui.keepsOpen
import com.vuhpquang.zentask.android.ui.pagePlace
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What a window of each size gets. The phone's layout must never change, whichever way it is held. */
class RoomTest {
    private fun room(w: Int, h: Int) = Room(w.dp, h.dp)
    private val pages = listOf("task:1", "progress", "settings", "search", "habit:one:1", "habit:wait:1", "habit:edit:1", "habit:new", "habit:review", "tool:Matrix", "tool:Rewards", "sub:one:1", "sub:payments:1", "sub:edit:1", "sub:cards", "settings:subs")

    @Test
    fun aPhoneIsAPhoneEitherWay() {
        for (r in listOf(room(360, 780), room(411, 891), room(480, 1040), room(780, 360), room(891, 411), room(1000, 470))) {
            assertFalse(r.rail || r.panes || r.sidebar || r.three, "$r")
            for (a in Area.entries) for (p in pages) assertEquals(PagePlace.Full, pagePlace(p, TABS, r, a), "$p on $a in $r")
        }
    }

    @Test
    fun aTabletGetsColumnsByItsWidth() {
        val portrait = room(720, 1152)
        assertTrue(portrait.rail); assertFalse(portrait.panes)
        val landscape = room(1152, 720)
        assertTrue(landscape.panes && landscape.sidebar); assertFalse(landscape.three)
        assertTrue(room(1280, 800).three)
        // Half of it in split screen is a phone again.
        assertFalse(room(571, 720).rail)
    }

    @Test
    fun columnsAlwaysLeaveTheListRoom() {
        for (w in 840..1700 step 20) {
            val r = room(w, 720)
            for (a in Area.entries) assertTrue(r.width - Room.RAIL_WIDTH - r.pane(a) >= 380.dp, "$a at $w")
        }
    }

    @Test
    fun aTaskSlidesInUntilThereIsAColumnForIt() {
        val portrait = room(720, 1152); val landscape = room(1152, 720)
        assertEquals(PagePlace.Side, pagePlace("task:1", TABS, portrait, Area.Today))
        assertEquals(PagePlace.Pane, pagePlace("task:1", TABS, landscape, Area.Today))
        assertEquals(PagePlace.Pane, pagePlace("task:1", TABS, landscape, Area.Lists))
        // The calendar keeps its week; Search and the Matrix are pages of their own.
        assertEquals(PagePlace.Side, pagePlace("task:1", TABS, landscape, Area.Calendar))
        assertEquals(PagePlace.Side, pagePlace("task:1", "search", landscape, Area.Today))
        for (p in listOf("settings", "search", "habit:review", "tool:Matrix")) assertEquals(PagePlace.Full, pagePlace(p, TABS, landscape, Area.Today), p)
    }

    @Test
    fun aHabitIsBesideItsListAndItsFormsAreNot() {
        val r = room(1152, 720)
        assertEquals(PagePlace.Pane, pagePlace("habit:one:1", TABS, r, Area.Habits))
        assertEquals(PagePlace.Side, pagePlace("habit:one:1", TABS, r, Area.Today))
        for (p in listOf("habit:edit:1", "habit:rule:1", "habit:new")) {
            assertEquals(PagePlace.Side, pagePlace(p, TABS, r, Area.Habits), p)
            assertTrue(keepsOpen(p), p)
        }
        assertFalse(keepsOpen("task:1") || keepsOpen("habit:one:1"))
    }

    @Test
    fun aSubscriptionIsAPaneInItsOwnTab() {
        val portrait = room(720, 1152); val landscape = room(1152, 720)
        for (p in listOf("sub:one:1", "sub:payments:1")) {
            assertEquals(PagePlace.Side, pagePlace(p, TABS, portrait, Area.Subscriptions), p)
            assertEquals(PagePlace.Pane, pagePlace(p, TABS, landscape, Area.Subscriptions), p)
            assertEquals(PagePlace.Side, pagePlace(p, TABS, landscape, Area.Today), p)
            assertFalse(keepsOpen(p), p)
        }
        assertEquals(PagePlace.Side, pagePlace("sub:edit:1", TABS, landscape, Area.Subscriptions))
        assertTrue(keepsOpen("sub:edit:1"))
    }
}

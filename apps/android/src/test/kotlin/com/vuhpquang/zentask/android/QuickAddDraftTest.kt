package com.vuhpquang.zentask.android

import com.vuhpquang.zentask.android.ui.restoreChips
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class QuickAddDraftTest {
    private val today = LocalDate.of(2026, 12, 20)

    @Test fun noTextMeansNoChips() {
        val r = restoreChips("", "w", 5, listOf("work"), today, today)
        assertNull(r.listId); assertEquals(0, r.priority); assertEquals(emptyList(), r.tags); assertNull(r.date)
    }

    @Test fun pastDateIsDropped() {
        val r = restoreChips("Call mom", "w", 5, listOf("work"), today.minusDays(1), today)
        assertEquals("w", r.listId); assertEquals(5, r.priority); assertEquals(listOf("work"), r.tags); assertNull(r.date)
        assertEquals(today, restoreChips("Call mom", null, 0, emptyList(), today, today).date)
    }
}

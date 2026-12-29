package com.vuhpquang.zentask.android

import android.view.KeyEvent
import android.view.MotionEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DeskKeysTest {
    private fun ctrl(key: Int) = DeskKeys.of(key, ctrl = true, others = false)

    @Test fun shortcutsNeedCtrlAndNothingElse() {
        assertEquals(DeskKeys.Shortcut.Add, ctrl(KeyEvent.KEYCODE_N))
        assertEquals(DeskKeys.Shortcut.Search, ctrl(KeyEvent.KEYCODE_K))
        assertNull(DeskKeys.of(KeyEvent.KEYCODE_N, ctrl = false, others = false))
        assertNull(DeskKeys.of(KeyEvent.KEYCODE_N, ctrl = true, others = true))
        assertNull(ctrl(KeyEvent.KEYCODE_C))
    }

    @Test fun numbersAreTheTabsInOrder() {
        assertEquals(DeskKeys.Shortcut.Tab(0), ctrl(KeyEvent.KEYCODE_1))
        assertEquals(DeskKeys.Shortcut.Tab(4), ctrl(KeyEvent.KEYCODE_5))
        assertNull(ctrl(KeyEvent.KEYCODE_6))
        assertNull(ctrl(KeyEvent.KEYCODE_0))
    }

    @Test fun samsungsPenButtonTouchesBecomeNormalOnes() {
        assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_CANCEL), (211..214).map(SamsungPen::action))
        assertNull(SamsungPen.action(MotionEvent.ACTION_DOWN))
        assertNull(SamsungPen.action(MotionEvent.ACTION_HOVER_MOVE))
    }
}

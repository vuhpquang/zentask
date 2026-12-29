package com.vuhpquang.zentask.android

import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity

/** The shortcuts of a hardware keyboard: Ctrl+N adds, Ctrl+K searches, Ctrl+1 … 5 are the tabs (in [Area]'s order). */
internal class DeskKeys {
    sealed interface Shortcut {
        data object Add : Shortcut
        data object Search : Shortcut
        data class Tab(val index: Int) : Shortcut
    }

    var run: ((Shortcut) -> Unit)? = null

    companion object {
        fun of(key: Int, ctrl: Boolean, others: Boolean): Shortcut? = when {
            !ctrl || others -> null
            key == KeyEvent.KEYCODE_N -> Shortcut.Add
            key == KeyEvent.KEYCODE_K -> Shortcut.Search
            key in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_5 -> Shortcut.Tab(key - KeyEvent.KEYCODE_1)
            else -> null
        }
    }
}

/** Esc closes what is open, like Back, but never leaves the app. True when [event] was Esc. */
internal fun ComponentActivity.escCloses(event: KeyEvent): Boolean {
    if (event.keyCode != KeyEvent.KEYCODE_ESCAPE) return false
    if (event.action == KeyEvent.ACTION_UP && !event.isCanceled && onBackPressedDispatcher.hasEnabledCallbacks()) onBackPressedDispatcher.onBackPressed()
    return true
}

/**
 * Samsung reports a touch of the S Pen with its button held as actions of its own (211 to 214), which nothing in Compose
 * knows. They become a normal touch with the button down, so holding the button and tapping opens a task's menu.
 */
internal object SamsungPen {
    fun action(raw: Int): Int? = when (raw) {
        211 -> MotionEvent.ACTION_DOWN
        212 -> MotionEvent.ACTION_UP
        213 -> MotionEvent.ACTION_MOVE
        214 -> MotionEvent.ACTION_CANCEL
        else -> null
    }

    /** [event] as a normal one, for the caller to recycle; null when it already is. */
    fun plain(event: MotionEvent): MotionEvent? {
        val action = action(event.action) ?: return null
        val count = event.pointerCount
        val pointers = Array(count) { i -> MotionEvent.PointerProperties().also { event.getPointerProperties(i, it) } }
        val points = Array(count) { i -> MotionEvent.PointerCoords().also { event.getPointerCoords(i, it) } }
        return MotionEvent.obtain(event.downTime, event.eventTime, action, count, pointers, points, event.metaState, event.buttonState or MotionEvent.BUTTON_STYLUS_PRIMARY,
            event.xPrecision, event.yPrecision, event.deviceId, event.edgeFlags, event.source, event.flags)
    }
}

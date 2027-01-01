package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.Area
import com.vuhpquang.zentask.android.HABIT_PAGE
import com.vuhpquang.zentask.android.SUB_PAGE
import com.vuhpquang.zentask.android.TABS

/**
 * How much room the window has. Layouts follow this and never the kind of device: half a tablet's screen is a phone, a DeX
 * window is whatever it was dragged to. Narrower than [RAIL] (or as low as a phone on its side) everything is as on a phone.
 */
@Immutable
data class Room(val width: Dp, val height: Dp) {
    /** The rail on the left instead of the bottom tabs; details slide in from the right. */
    val rail: Boolean get() = width >= RAIL && height >= LOW
    /** Columns: what is picked shows beside its list. */
    val panes: Boolean get() = rail && width >= PANES
    /** Lists keeps its own list of lists on screen. */
    val sidebar: Boolean get() = rail && width >= SIDEBAR
    /** Today keeps its timeline beside an open task. */
    val three: Boolean get() = rail && width >= THREE

    /** The detail column of [area]. */
    internal fun pane(area: Area): Dp = when (area) {
        Area.Today, Area.Subscriptions -> (width * 0.3125f).coerceIn(340.dp, 400.dp)
        Area.Lists -> (width * 0.35f).coerceIn(340.dp, 460.dp)
        else -> (width * 0.28f).coerceIn(320.dp, 380.dp)
    }
    /** A sheet from the right. */
    val side: Dp get() = minOf(440.dp, width * 0.8f)

    companion object {
        val RAIL = 600.dp
        val LOW = 480.dp
        val PANES = 840.dp
        val SIDEBAR = 1000.dp
        val THREE = 1280.dp
        val RAIL_WIDTH = 80.dp
        /** Text pages (Settings, Search, Statistics…) stay this narrow in the middle of a wide window. */
        val READING = 720.dp
    }
}

val LocalRoom = compositionLocalOf { Room(400.dp, 800.dp) }

@Composable
fun windowRoom(): Room {
    val size = LocalWindowInfo.current.containerSize
    return with(LocalDensity.current) { Room(size.width.toDp(), size.height.toDp()) }
}

/** Habit pages with something half typed: a sheet of their own even where there are columns, so another tap can't take their place. */
private val HABIT_FORMS = setOf("edit", "rule", HabitPage.NEW)
private val HABIT_DETAILS = setOf("one", "wait") + HABIT_FORMS

/** Subscription pages that stand beside the list, and the ones that slide in over it. */
private val SUB_DETAILS = setOf("one", "payments")
private val SUB_SHEETS = setOf("edit", "cards")

/** Settings → Timeline over Today, from its timeline, and Settings → Subscriptions over its page. */
internal const val TIMELINE_SETTINGS = "settings:timeline"
internal const val SUB_SETTINGS = "settings:subs"

/** Where the page [key] shows when it is opened from [host], on the tab [area]. */
internal fun pagePlace(key: String, host: String, room: Room, area: Area): PagePlace {
    if (!room.rail) return PagePlace.Full
    val habit = if (key.startsWith(HABIT_PAGE)) key.removePrefix(HABIT_PAGE).substringBefore(':') else null
    val sub = if (key.startsWith(SUB_PAGE)) key.removePrefix(SUB_PAGE).substringBefore(':') else null
    val settings = key == TIMELINE_SETTINGS || key == SUB_SETTINGS
    val detail = key.startsWith("task:") || key == "progress" || settings || habit in HABIT_DETAILS || sub in SUB_DETAILS || sub in SUB_SHEETS
    if (!detail) return PagePlace.Full
    val beside = room.panes && host == TABS && when (area) {
        Area.Today -> habit == null && sub == null && !settings
        Area.Lists -> key.startsWith("task:")
        Area.Habits -> habit != null && habit !in HABIT_FORMS
        Area.Subscriptions -> sub in SUB_DETAILS
        else -> false
    }
    return if (beside) PagePlace.Pane else PagePlace.Side
}

/** A form's ✕ and Save close it; a tap beside it doesn't, so nothing typed is lost by accident. */
internal fun keepsOpen(key: String): Boolean =
    key.startsWith(HABIT_PAGE) && key.removePrefix(HABIT_PAGE).substringBefore(':') in HABIT_FORMS || key.startsWith("${SUB_PAGE}edit:")

/** A tab with a layout of its own for a wide window: each of the two keeps its scroll while the window has the size of the other. */
@Composable
fun PerLayout(content: @Composable (wide: Boolean) -> Unit) {
    val wide = LocalRoom.current.rail
    rememberSaveableStateHolder().SaveableStateProvider(wide) { content(wide) }
}

/** Keeps a page of text readable in a wide window; as wide as the window on a phone. */
@Composable
fun Reading(narrow: Boolean = true, content: @Composable () -> Unit) {
    val wide = LocalRoom.current.rail && narrow
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = if (wide) Room.READING else Dp.Unspecified).fillMaxHeight()) { content() }
    }
}

/** What "+" adds on the tab being shown: a button of its own on a phone, the rail's "+" and Ctrl+N in a wide window. */
@Stable
class AddActions {
    class Action(val label: String, /** On a page over the tabs, which it adds to. */ val here: Boolean, val run: () -> Unit)
    private val all = mutableStateListOf<Action>()
    val now: Action? get() = all.lastOrNull()
    fun add(a: Action) { all.add(a) }
    fun remove(a: Action) { all.remove(a) }
}

val LocalAddActions = staticCompositionLocalOf<AddActions?> { null }

/** The tab's "add" action; [shown] = false hides the phone's button for now. */
@Composable
fun AddButton(label: String, shown: Boolean = true, here: Boolean = false, onClick: () -> Unit) {
    val actions = LocalAddActions.current
    val run by rememberUpdatedState(onClick)
    if (LocalRoom.current.rail && actions != null) DisposableEffect(actions, label) {
        val a = AddActions.Action(label, here) { run() }
        actions.add(a)
        onDispose { actions.remove(a) }
    } else if (shown) AddFab(label, onClick)
}

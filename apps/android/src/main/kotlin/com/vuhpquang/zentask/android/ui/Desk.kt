package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.Telemetry
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.model.Task
import com.vuhpquang.zentask.tasks.isDone
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Somewhere a dragged task can be let go. Positions are in the window; [over] is null when it leaves or is let go. */
class DropPlace(val over: (Offset?) -> Unit, val drop: (Task, Offset) -> Unit) {
    internal var at: LayoutCoordinates? = null
}

/**
 * What a wide window shares between its columns: the task being dragged from one to another, and changing a task from its
 * row (quick buttons, menu, drops), each with Undo in the window's own message bar.
 */
@Stable
class TaskDesk(private val app: ZenApp, private val scope: CoroutineScope) {
    val snackbar = SnackbarHostState()

    /** The task in the hand, and where the pointer is in the window. */
    var held by mutableStateOf<Task?>(null)
        private set
    var pointer by mutableStateOf(Offset.Zero)
        private set
    private val places = ArrayList<DropPlace>()
    private var over: DropPlace? = null

    fun add(p: DropPlace) { places.add(p) }
    fun remove(p: DropPlace) { places.remove(p); if (over === p) over = null }

    fun pick(task: Task, at: Offset) { held = task; move(at) }
    fun move(at: Offset) {
        pointer = at
        // The place added last is the one on top.
        val now = places.lastOrNull { p -> p.at?.takeIf { it.isAttached }?.boundsInWindow()?.contains(at) == true }
        if (now !== over) over?.over?.invoke(null)
        over = now
        now?.over?.invoke(at)
    }
    fun letGo() {
        val task = held
        val place = over
        drop()
        if (task != null && place != null) place.drop(task, pointer)
    }
    fun drop() { over?.over?.invoke(null); over = null; held = null }

    fun say(text: String, undo: () -> Unit) { scope.launch { if (snackbar.undo(text)) undo() } }

    /** The task with this id as it is now, for Undo. */
    private fun now(task: Task): Task = app.index.value?.task(task.id) ?: task

    fun toDay(task: Task, day: LocalDate) {
        val before = now(task)
        app.core.actions.moveToDay(task.id, day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli())
        say("Moved to ${dayName(day)}") { app.core.actions.restoreDates(before) }
    }
    /** That day, at no time. */
    fun allDay(task: Task, day: LocalDate) {
        val before = now(task)
        app.core.actions.setDue(task.id, day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(), true)
        say("Moved to ${dayName(day)}, all day") { app.core.actions.restoreDates(before) }
    }
    fun noDate(task: Task) {
        val before = now(task)
        app.core.actions.setDue(task.id, null, false)
        say("Date removed") { app.core.actions.restoreDates(before) }
    }
    /** A time, [minute]s after midnight; the length the task has, or the one new times get. */
    fun toTime(task: Task, day: LocalDate, minute: Int) {
        val length = lengthOf(task)
        val start = day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() + minute * 60_000L
        val before = app.core.placeOnTimeline(task.id, start, start + length * 60_000L) ?: return
        say("${dayName(day).replaceFirstChar { it.uppercase() }}, %02d:%02d".format(minute / 60, minute % 60)) { app.core.actions.restoreDates(before) }
    }
    fun lengthOf(task: Task): Int {
        val s = task.startDate; val e = task.dueDate
        return if (!task.isAllDay && s != null && e != null && e > s && e - s < 86_400_000L) ((e - s) / 60_000).toInt() else app.core.timelinePrefs().dropMinutes
    }
    fun toList(task: Task, id: String, name: String) {
        val before = now(task).projectId
        if (before == id) return
        app.core.actions.move(task.id, id)
        say("Moved to $name") { app.core.actions.move(task.id, before) }
    }
    fun trash(task: Task) = app.core.actions.trash(task.id).also { offerUndoTrash(app, task, snackbar, scope) }
}

/** Null on a phone, where rows are changed by swiping them and on the task's page. */
val LocalDesk = staticCompositionLocalOf<TaskDesk?> { null }

/** The task open beside the list, so its row shows it. */
val LocalOpenTask = androidx.compose.runtime.compositionLocalOf<String?> { null }

/**
 * A task's line in a card. On a phone a [CardRow] that opens it; in a wide window it can also be dragged and has the menu
 * ([TaskSpot]). [content] gets whether a mouse or pen is over it and what "More" does.
 */
@Composable
fun TaskCardRow(app: ZenApp, task: Task?, open: (() -> Unit)?, content: @Composable androidx.compose.foundation.layout.RowScope.(hovered: Boolean, more: () -> Unit) -> Unit) {
    if (LocalDesk.current == null || task == null || open == null) CardRow(onClick = open) { content(false) {} }
    else TaskSpot(app, task, open = open) { hovered, more -> CardRow(selected = LocalOpenTask.current == task.id) { content(hovered, more) } }
}

internal fun dayName(d: LocalDate, today: LocalDate = LocalDate.now()): String = when (d) {
    today -> "today"
    today.plusDays(1) -> "tomorrow"
    else -> d.format(DateTimeFormatter.ofPattern(if (kotlin.math.abs(d.toEpochDay() - today.toEpochDay()) < 180) "EEE d MMM" else "d MMM yyyy"))
}

/** A place to let a dragged task go ([DropPlace]); nothing on a phone. */
@Composable
fun Modifier.dropPlace(over: (Offset?) -> Unit, drop: (Task, Offset) -> Unit): Modifier {
    val desk = LocalDesk.current ?: return this
    val onOver by rememberUpdatedState(over)
    val onDrop by rememberUpdatedState(drop)
    val place = remember { DropPlace({ onOver(it) }, { t, at -> onDrop(t, at) }) }
    DisposableEffect(desk) { desk.add(place); onDispose { desk.remove(place) } }
    return onGloballyPositioned { place.at = it }
}

/** A mouse's right button, or the button on the pen (Android calls that one the pen's primary button). */
private fun PointerEvent.asksMenu(down: PointerInputChange) = buttons.isSecondaryPressed || (down.type == PointerType.Stylus && buttons.isPrimaryPressed)

/** A right click, or a tap with the pen's button. */
@Composable
fun Modifier.secondaryClick(act: (() -> Unit)?): Modifier {
    val run by rememberUpdatedState(act)
    return if (act == null) this else pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            if (!currentEvent.asksMenu(down)) return@awaitEachGesture
            while (true) { val e = awaitPointerEvent(); e.changes.forEach { it.consume() }; if (e.changes.none { it.pressed }) break }
            run?.invoke()
        }
    }
}

/** What a pointer does to a task besides a tap. */
private class RowGestures(val desk: TaskDesk, val task: () -> Task?, val hold: () -> (() -> Unit)?, val menu: (Offset) -> Unit, val tick: () -> Unit)

/**
 * Picks the task up: a pen or a mouse as soon as it moves, a finger after a long press (it scrolls before that). A long press
 * let go in place, a right click and a tap with the pen's button open the menu.
 */
private suspend fun PointerInputScope.taskGestures(g: RowGestures, coords: () -> LayoutCoordinates?) {
    awaitEachGesture {
        // Before the row's own buttons: they come up under a pen that hovers, and its button still means the menu there.
        val first = awaitFirstDown(requireUnconsumed = false, PointerEventPass.Initial)
        if (currentEvent.asksMenu(first)) {
            first.consume()
            // On the way up, so the menu isn't closed by the same click.
            while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); e.changes.forEach { it.consume() }; if (e.changes.none { it.pressed }) break }
            g.menu(first.position)
            return@awaitEachGesture
        }
        val down = awaitFirstDown(requireUnconsumed = false)
        if (down.type == PointerType.Touch && down.isConsumed) return@awaitEachGesture
        val task = g.task() ?: return@awaitEachGesture
        fun PointerInputChange.inWindow() = coords()?.takeIf { it.isAttached }?.localToWindow(position) ?: Offset.Zero
        val finger = down.type == PointerType.Touch
        val start = if (finger) awaitLongPressOrCancellation(down.id)?.also { g.tick() } else awaitTouchSlopOrCancellation(down.id) { c, _ -> c.consume() }
        if (start == null) return@awaitEachGesture
        val hold = g.hold().takeIf { finger }
        if (hold != null) {
            hold()
            while (true) { val e = awaitPointerEvent(); e.changes.forEach { it.consume() }; if (e.changes.none { it.pressed }) break }
            return@awaitEachGesture
        }
        var moved = !finger
        if (moved) g.desk.pick(task, start.inWindow())
        var far = Offset.Zero
        try {
            val ended = drag(start.id) { c ->
                far += c.positionChange()
                c.consume()
                if (!moved && far.getDistance() > viewConfiguration.touchSlop) { moved = true; g.desk.pick(task, c.inWindow()) }
                else if (moved) g.desk.move(c.inWindow())
            }
            if (!moved) { currentEvent.changes.forEach { if (it.changedToUp()) it.consume() }; if (ended) g.menu(start.position) }
            else if (ended) g.desk.letGo()
        } finally { if (g.desk.held === task) g.desk.drop() }
    }
}

/** Taps without the grey a ripple lays under a hovering pointer: [TaskSpot] shows that itself. */
private class NoHover(private val taps: MutableInteractionSource = MutableInteractionSource()) : MutableInteractionSource by taps {
    override suspend fun emit(interaction: Interaction) { if (interaction !is HoverInteraction) taps.emit(interaction) }
    override fun tryEmit(interaction: Interaction) = interaction is HoverInteraction || taps.tryEmit(interaction)
}

/**
 * Everything a task can do from where it is drawn in a wide window: a tap opens it, it can be dragged ([drag]) and has the menu.
 * On a phone only the tap. [content] gets whether a mouse or pen is over it, and what "More" should do.
 */
@Composable
fun TaskSpot(
    app: ZenApp, task: Task?, modifier: Modifier = Modifier, drag: Boolean = true, /** A mouse or pen over it washes it, like the open one. */ wash: Boolean = true, /** A finger's long press, instead of picking the task up. */ hold: (() -> Unit)? = null, open: () -> Unit,
    content: @Composable androidx.compose.foundation.layout.BoxScope.(hovered: Boolean, more: () -> Unit) -> Unit,
) {
    val desk = LocalDesk.current
    if (desk == null || task == null || task.trashedAt != null) {
        Box(modifier.clickable(onClick = open)) { content(false) {} }
        return
    }
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val haptic = LocalHapticFeedback.current
    var menuAt by remember { mutableStateOf<Offset?>(null) }
    val now by rememberUpdatedState(task)
    val canDrag by rememberUpdatedState(drag && !task.isDone)
    val onHold by rememberUpdatedState(hold)
    val taps = remember { NoHover() }
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val gestures = remember(desk) { RowGestures(desk, { now.takeIf { canDrag } }, { onHold }, { menuAt = it; Telemetry.feature("task_menu") }) { haptic.performHapticFeedback(HapticFeedbackType.LongPress) } }
    Box(
        modifier.graphicsLayer { alpha = if (desk.held?.id == task.id) 0.35f else 1f }
            .onGloballyPositioned { coords[0] = it }
            .then(if (wash && (hovered || menuAt != null)) Modifier.background(Zen.selected) else Modifier)
            .hoverable(source).clickable(taps, androidx.compose.foundation.LocalIndication.current, onClick = open)
            .pointerInput(gestures) { taskGestures(gestures) { coords[0] } },
    ) {
        content(hovered || menuAt != null) { menuAt = coords[0]?.let { Offset(it.size.width.toFloat(), it.size.height * 0.75f) } }
        menuAt?.let { at -> Box(Modifier.offset { IntOffset(at.x.toInt(), at.y.toInt()) }) { TaskActionsMenu(app, desk, task) { menuAt = null } } }
    }
}

/** Today, Tomorrow, a date, the priority flags, another list, Trash: the same menu for a row and a calendar block. */
@Composable
private fun TaskActionsMenu(app: ZenApp, desk: TaskDesk, task: Task, close: () -> Unit) {
    var lists by remember { mutableStateOf(false) }
    var dating by remember { mutableStateOf(false) }
    if (dating) { DueDialog(app, task, close); return }
    DropdownMenu(expanded = true, onDismissRequest = close, modifier = Modifier.width(232.dp)) {
        @Composable fun item(text: String, icon: ImageVector, tint: Color? = null, act: () -> Unit) =
            DropdownMenuItem(text = { Text(text, color = tint ?: MaterialTheme.colorScheme.onSurface) }, leadingIcon = { Icon(icon, null, tint = tint ?: Zen.secondary) }, onClick = act)
        if (lists) {
            val index by app.index.collectAsState()
            ListItems(index, task) { id, name -> close(); desk.toList(task, id, name) }
            return@DropdownMenu
        }
        val today = LocalDate.now()
        item("Today", Icons.Outlined.WbSunny) { close(); desk.toDay(task, today) }
        item("Tomorrow", Icons.Filled.WbTwilight) { close(); desk.toDay(task, today.plusDays(1)) }
        item("Pick a date", Icons.Filled.EditCalendar) { dating = true }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            for ((p, name) in listOf(5 to "High", 3 to "Medium", 1 to "Low", 0 to "None")) {
                val on = p == task.priority
                Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).then(if (on) Modifier.background(MaterialTheme.colorScheme.primaryContainer) else Modifier)
                        .clickable(role = Role.Button) { close(); app.core.actions.setPriority(task.id, p) },
                    contentAlignment = Alignment.Center,
                ) { Icon(if (p == 0) Icons.Outlined.Flag else Icons.Filled.Flag, if (p == 0) "No priority" else "$name priority", Modifier.size(22.dp), tint = Zen.priority(p, Zen.secondary)) }
            }
        }
        item("Move to list", Icons.AutoMirrored.Outlined.DriveFileMove) { lists = true }
        item("Trash", Icons.Outlined.Delete, Zen.high) { close(); desk.trash(task) }
    }
}

/** The quick buttons at the end of a hovered row: Tomorrow, a date, priority, more. Only "more" with less room than [from]: the title stays readable, and the place to tap. */
@Composable
fun RowActions(app: ZenApp, task: Task, from: Dp = 260.dp, more: () -> Unit) = BoxWithConstraints {
    val desk = LocalDesk.current ?: return@BoxWithConstraints
    val all = maxWidth >= from
    var dating by remember { mutableStateOf(false) }
    var flags by remember { mutableStateOf(false) }
    val ink = MaterialTheme.colorScheme.onPrimaryContainer
    @Composable fun button(says: String, icon: ImageVector, tint: Color = ink, act: () -> Unit) = Hint(says) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = act), contentAlignment = Alignment.Center) { Icon(icon, says, Modifier.size(20.dp), tint = tint) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (all) {
            button("Tomorrow", Icons.Filled.WbTwilight) { desk.toDay(task, LocalDate.now().plusDays(1)) }
            button("Pick a date", Icons.Filled.EditCalendar) { dating = true }
            Box {
                button("Priority", if (task.priority > 0) Icons.Filled.Flag else Icons.Outlined.Flag, Zen.priority(task.priority, ink)) { flags = true }
                DropdownMenu(flags, { flags = false }) {
                    for ((p, name) in listOf(5 to "High", 3 to "Medium", 1 to "Low", 0 to "None")) DropdownMenuItem(text = { Text(name) },
                        leadingIcon = { Icon(if (p == 0) Icons.Outlined.Flag else Icons.Filled.Flag, null, tint = Zen.priority(p, Zen.secondary)) }, onClick = { flags = false; app.core.actions.setPriority(task.id, p) })
                }
            }
        }
        button("More", Icons.Outlined.MoreHoriz, act = more)
    }
    if (dating) DueDialog(app, task) { dating = false }
}

/** The dragged task under the pointer, over everything. */
@Composable
fun HeldTask(app: ZenApp, desk: TaskDesk) {
    val task = desk.held ?: return
    val index by app.index.collectAsState()
    val shape = RoundedCornerShape(12.dp)
    val window = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
    Row(
        // Under the pointer to its left, so the place it is over stays readable; above it near the bottom of the window.
        Modifier.offset {
            val low = desk.pointer.y > window.height - 150.dp.toPx()
            IntOffset((desk.pointer.x - 190.dp.toPx()).toInt().coerceAtLeast(0), (desk.pointer.y + (if (low) -96 else 18).dp.toPx()).toInt())
        }
            .graphicsLayer { rotationZ = -1.5f }.width(248.dp).height(44.dp).shadow(12.dp, shape).background(MaterialTheme.colorScheme.surfaceContainer, shape)
            .border(2.dp, MaterialTheme.colorScheme.primary, shape).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(18.dp).border(1.8.dp, Zen.priority(task.priority, MaterialTheme.colorScheme.outline), androidx.compose.foundation.shape.CircleShape))
        Text(task.title.ifEmpty { "Untitled" }, Modifier.weight(1f).padding(horizontal = 10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
        ZenColors.hex(index?.projects?.firstOrNull { it.id == task.projectId }?.color)?.let { Swatch(it, 8.dp) }
    }
}

/** While a task is dragged: the coming week along the bottom, a date to pick, and no date. */
@Composable
fun DayBar(app: ZenApp, modifier: Modifier = Modifier) {
    val desk = LocalDesk.current ?: return
    var dating by remember { mutableStateOf<Task?>(null) }
    dating?.let { DueDialog(app, it) { dating = null } }
    if (desk.held == null) return
    val shape = RoundedCornerShape(18.dp)
    val today = LocalDate.now()
    Row(modifier.fillMaxWidth().shadow(12.dp, shape).background(MaterialTheme.colorScheme.surfaceContainer, shape).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (i in 0L..6L) {
            val d = today.plusDays(i)
            DropTile(Modifier.weight(1.4f), { desk.toDay(it, d) }) { ink ->
                Text(when (i) { 0L -> "Today"; 1L -> "Tomorrow"; else -> d.format(DateTimeFormatter.ofPattern("EEE")) }, style = MaterialTheme.typography.labelMedium, color = ink, maxLines = 1)
                Text("${d.dayOfMonth}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = ink)
            }
        }
        DropTile(Modifier.weight(1f), { dating = it }) { Icon(Icons.Filled.EditCalendar, "Pick a date", tint = it) }
        DropTile(Modifier.weight(1f), { desk.noDate(it) }) { Icon(Icons.Outlined.EventBusy, "No date", tint = it) }
    }
}

@Composable
private fun DropTile(modifier: Modifier, drop: (Task) -> Unit, content: @Composable (Color) -> Unit) {
    var over by remember { mutableStateOf(false) }
    val line = if (over) MaterialTheme.colorScheme.primary else Zen.border
    androidx.compose.foundation.layout.Column(
        modifier.height(56.dp).dropPlace({ over = it != null }) { t, _ -> drop(t) }.clip(RoundedCornerShape(12.dp))
            .then(if (over) Modifier.background(MaterialTheme.colorScheme.primaryContainer).border(2.dp, line, RoundedCornerShape(12.dp)) else Modifier.dashedBorder(line, 12.dp)),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) { content(if (over) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface) }
}

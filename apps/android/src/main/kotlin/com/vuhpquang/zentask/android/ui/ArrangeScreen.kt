package com.vuhpquang.zentask.android.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.habits.DayItem
import com.vuhpquang.zentask.habits.HabitStacks
import kotlin.math.roundToInt

/** The day's habits as cards to drag between its parts, with the link buttons that make stacks. Saved with Done. */
@Composable
fun ArrangeScreen(app: ZenApp, close: () -> Unit) {
    val day = loaded(Unit) { app.core.habits.day(app.core.habits.rows()) } ?: return
    val items = remember(day) { day.columns.flatMap { it.items }.associateBy { it.id } }
    var board by remember(day) { mutableStateOf(ArrangeBoard.of(day)) }
    /** What was done, replayed on the real thing by Done. */
    val steps = remember(day) { mutableStateListOf<() -> Unit>() }
    var dragged by remember { mutableStateOf<String?>(null) }
    /** The dragged card's top (dp), following the finger; the page scrolls under it near the edges. */
    var y by remember { mutableFloatStateOf(0f) }
    var start by remember { mutableStateOf(board) }
    var drop by remember { mutableStateOf<ArrangeBoard.Drop?>(null) }
    var height by remember { mutableIntStateOf(0) }
    val scroll = rememberScrollState()
    val density = LocalDensity.current.density
    val haptics = LocalHapticFeedback.current

    fun follow() {
        val id = dragged ?: return
        val next = start.nearest(id, y)
        if (next.part != drop?.part || next.index != drop?.index) { drop = next; board = next.board }
    }
    fun release(id: String) {
        val d = drop
        if (d != null && d.board != start) steps += { app.core.habits.move(id, d.part, d.index) }
        dragged = null; drop = null
    }
    /** Picks up the card at [at] dp down the page; the moment that heads a part stays. */
    fun lift(at: Float) {
        val id = board.tops().entries.firstOrNull { (id, top) -> at in top..top + ArrangeBoard.CARD && items[id]?.row != null }?.key ?: return
        start = board; y = board.tops().getValue(id); dragged = id
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    LaunchedEffect(dragged) {
        while (dragged != null) {
            val top = y * density - scroll.value
            val edge = 72 * density
            val by = when {
                top < edge / 2 && scroll.value > 0 -> -8f
                top + ArrangeBoard.CARD * density > height - edge / 2 && scroll.value < scroll.maxValue -> 8f
                else -> 0f
            }
            if (by != 0f) { val moved = scroll.scrollBy(by * density / 2); y += moved / density; follow() }
            withFrameNanos {}
        }
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { PageBar("Arrange", close, making = true) { BarButton("Done") { steps.forEach { it() }; close() } } },
    ) { padding ->
        Column(Modifier.padding(padding).onSizeChanged { height = it.height }.verticalScroll(scroll, enabled = dragged == null).padding(horizontal = 12.dp).padding(bottom = 24.dp)
            // On the page, not on the card: a card that enters another part is a new node there, which would end its own drag.
            .pointerInput(day) {
                detectDragGesturesAfterLongPress(onDragStart = { lift(it.y / density) }, onDragEnd = { dragged?.let(::release) }, onDragCancel = { dragged?.let(::release) }) { change, by ->
                    if (dragged != null) { change.consume(); y += by.y / density; follow() }
                }
            }, verticalArrangement = Arrangement.spacedBy(ArrangeBoard.BETWEEN.dp)) {
            for (part in HabitStacks.PARTS) {
                val slots = board.parts[part].orEmpty()
                val t = partTone(part)
                val shape = RoundedCornerShape(20.dp)
                Column(Modifier.fillMaxWidth().zIndex(if (slots.any { it.id == dragged }) 1f else 0f).background(t.tile, shape).border(1.dp, Zen.border, shape)) {
                    PartHeader(part) { tone ->
                        Spacer(Modifier.weight(1f))
                        val n = board.stack(part)
                        if (n > 1) Row(Modifier.height(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Link, null, Modifier.size(15.dp), tint = tone.ink)
                            Spacer(Modifier.width(6.dp))
                            Text("Stack of $n", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = tone.ink)
                        }
                    }
                    Column(Modifier.padding(start = 8.dp, end = 8.dp, bottom = ArrangeBoard.PAD.dp)) {
                        if (slots.isEmpty()) Box(Modifier.fillMaxWidth().height(ArrangeBoard.CARD.dp).dashedBorder(t.main, 14.dp))
                        slots.forEachIndexed { i, slot ->
                            val item = items[slot.id] ?: return@forEachIndexed
                            if (i > 0) LinkGap(slot.linked, t, shown = item.row != null && dragged == null, name = name(item)) { board = board.toggleLink(slot.id); steps += { app.core.habits.toggleLink(slot.id) } }
                            key(slot.id) {
                                val lifted = dragged == slot.id
                                ArrangeCard(
                                    item, lifted,
                                    Modifier.offset { IntOffset(0, if (lifted) ((y - board.tops().getValue(slot.id)) * density).roundToInt() else 0) }
                                        .zIndex(if (lifted) 1f else 0f)
                                        .then(if (item.row == null) Modifier else Modifier.semantics {
                                            fun step(by: Int): Boolean {
                                                val to = i + by
                                                if (to !in slots.indices) return false
                                                board = board.place(slot.id, part, to); steps += { app.core.habits.move(slot.id, part, to) }
                                                return true
                                            }
                                            customActions = listOf(CustomAccessibilityAction("Move up") { step(-1) }, CustomAccessibilityAction("Move down") { step(1) })
                                        }),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun name(item: DayItem) = item.row?.habit?.name ?: item.moment?.name.orEmpty()

@Composable
private fun ArrangeCard(item: DayItem, lifted: Boolean, modifier: Modifier) {
    val shape = RoundedCornerShape(14.dp)
    val shadow by animateDpAsState(if (lifted) 10.dp else 0.dp, label = "lift")
    Row(
        modifier.graphicsLayer { if (lifted) { scaleX = 1.03f; scaleY = 1.03f } }.shadow(shadow, shape).fillMaxWidth().height(ArrangeBoard.CARD.dp).background(MaterialTheme.colorScheme.surfaceContainer, shape)
            .border(1.dp, if (lifted) MaterialTheme.colorScheme.primary else Zen.border, shape).padding(start = 10.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (item.row != null) HabitIcon(item.row!!, 38.dp) else item.moment?.let { HabitIcon(it.iconId, it.tone, 38.dp) }
        Spacer(Modifier.width(12.dp))
        Text(name(item), style = HabitText.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (item.row != null) Icon(Icons.Filled.DragIndicator, null, Modifier.size(22.dp), tint = Zen.secondary)
    }
}

/** The space between two cards, with the button that ties them or cuts them loose. */
@Composable
private fun LinkGap(linked: Boolean, t: ToneColors, shown: Boolean, name: String, toggle: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(ArrangeBoard.GAP.dp).zIndex(0.5f)) {
        if (linked) Box(Modifier.padding(start = 47.dp).width(3.dp).fillMaxHeight().background(t.main))
        // Taller than the gap on purpose: 48 dp to touch, over the edges of both cards.
        if (shown) Box(Modifier.offset(24.dp, 0.dp).width(48.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
            Box(
                Modifier.requiredSize(48.dp).clip(CircleShape).clickable(role = Role.Switch, onClick = toggle).semantics { contentDescription = if (linked) "Unlink $name" else "Link $name" },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(30.dp).clip(CircleShape).background(if (linked) t.main else MaterialTheme.colorScheme.surfaceContainer)
                        .then(if (linked) Modifier else Modifier.border(1.5.dp, t.main, CircleShape)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.Link, null, Modifier.size(16.dp), tint = if (!linked) t.ink else if (Zen.dark) t.tile else Color.White) }
            }
        }
    }
}

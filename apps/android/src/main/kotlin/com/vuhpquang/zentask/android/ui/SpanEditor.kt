package com.vuhpquang.zentask.android.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.tasks.MinuteSpan
import com.vuhpquang.zentask.tasks.SpanDrag

private val HANDLE_HIT = 44.dp
private val HANDLE_DOT = 16.dp
private val HANDLE_INSET = 26.dp
val BLOCK_RADIUS = 6.dp

/**
 * A block whose time is being changed: drag it to move it, the round handle at its top right changes the start, the one at
 * its bottom left the end. Steps and limits come from the shared [SpanDrag]. Place it in a day column (minute 0 at the
 * top); [change] runs while dragging, [commit] on release.
 */
@Composable
fun SpanEditor(span: MinuteSpan, hourHeight: Dp, x: Dp, width: Dp, change: (MinuteSpan) -> Unit, commit: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val top = hourHeight * (span.start / 60f)
    val height = hourHeight * (span.minutes / 60f)
    Box(
        Modifier.offset(x, top).width(width).height(height)
            .spanDrag(span, hourHeight, change, commit) { s, d -> SpanDrag.move(s, d) },
    ) {
        content()
        Box(Modifier.fillMaxSize().border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(BLOCK_RADIUS)))
    }
    val inset = minOf(HANDLE_INSET, width / 4)
    Handle("Start time", Modifier.offset(x + width - inset - HANDLE_HIT / 2, top - HANDLE_HIT / 2), span, hourHeight, change, commit) { s, d -> SpanDrag.start(s, d) }
    Handle("End time", Modifier.offset(x + inset - HANDLE_HIT / 2, top + height - HANDLE_HIT / 2), span, hourHeight, change, commit) { s, d -> SpanDrag.end(s, d) }
}

@Composable
private fun Handle(label: String, modifier: Modifier, span: MinuteSpan, hourHeight: Dp, change: (MinuteSpan) -> Unit, commit: () -> Unit, edit: (MinuteSpan, Double) -> MinuteSpan) {
    var held by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (held) 1.35f else 1f, label = "handle")
    Box(
        modifier.size(HANDLE_HIT).semantics { contentDescription = label }
            .spanDrag(span, hourHeight, change, commit, { held = it }, edit),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.scale(scale).size(HANDLE_DOT).background(MaterialTheme.colorScheme.surfaceContainer, CircleShape)
                .border(3.dp, MaterialTheme.colorScheme.primary, CircleShape),
        )
    }
}

/** The top and bottom edge of a block under a mouse or a hovering pen: a small bar to pull ([SpanDrag]). */
@Composable
fun EdgePill(label: String, modifier: Modifier, span: MinuteSpan, hourHeight: Dp, change: (MinuteSpan) -> Unit, commit: () -> Unit, held: (Boolean) -> Unit, edit: (MinuteSpan, Double) -> MinuteSpan) {
    Box(
        modifier.size(EDGE_HIT, EDGE_HIT / 2).semantics { contentDescription = label }.spanDrag(span, hourHeight, change, commit, held, edit),
        contentAlignment = Alignment.Center,
    ) { Box(Modifier.size(28.dp, 7.dp).background(MaterialTheme.colorScheme.primary, CircleShape)) }
}

private val EDGE_HIT = 40.dp

@Composable
private fun Modifier.spanDrag(
    span: MinuteSpan, hourHeight: Dp, change: (MinuteSpan) -> Unit, commit: () -> Unit, held: (Boolean) -> Unit = {}, edit: (MinuteSpan, Double) -> MinuteSpan,
): Modifier {
    val now by rememberUpdatedState(span)
    val onChange by rememberUpdatedState(change)
    val onCommit by rememberUpdatedState(commit)
    val hourPx by rememberUpdatedState(with(LocalDensity.current) { hourHeight.toPx() })
    val haptic = LocalHapticFeedback.current
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val base = now
            var dy = 0f
            fun pull(by: Float) {
                dy += by
                val next = edit(base, (dy / hourPx * 60).toDouble())
                if (next != now) { haptic.performHapticFeedback(HapticFeedbackType.SegmentTick); onChange(next) }
            }
            // A pen or mouse pulls at once: while it waited, the grid would take the pen's stroke for writing.
            val first = if (down.type == PointerType.Touch) awaitTouchSlopOrCancellation(down.id) { c, over -> c.consume(); dy = over.y } ?: return@awaitEachGesture else down.also { it.consume() }
            held(true)
            pull(0f)
            drag(first.id) { pull(it.positionChange().y); it.consume() }
            held(false)
            onCommit()
        }
    }
}

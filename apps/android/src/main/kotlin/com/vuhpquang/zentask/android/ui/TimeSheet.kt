package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.tasks.Durations
import com.vuhpquang.zentask.tasks.MinuteSpan
import com.vuhpquang.zentask.tasks.SpanDrag
import com.vuhpquang.zentask.tasks.SuggestedSlot
import com.vuhpquang.zentask.tasks.TaskRow
import com.vuhpquang.zentask.tasks.TodayBoard
import java.time.LocalDate
import java.time.ZoneId

private val HOUR = 64.dp
private val GUTTER = 48.dp
private const val DAY = 24 * 60

fun todayStart(): Long = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

/** Minutes after today's midnight, kept inside the day. */
fun minuteOfToday(ms: Long): Int = ((ms - todayStart()) / 60_000).coerceIn(0, DAY.toLong()).toInt()

/** The next quarter of an hour, with room for [length] minutes before midnight. */
fun nextQuarter(length: Int): Int = ((minuteOfToday(System.currentTimeMillis()) + 14) / 15 * 15).coerceAtMost(DAY - length)

/** A dashed rounded edge (suggested blocks). */
fun Modifier.dashedBorder(color: Color, radius: Dp, width: Dp = 1.dp): Modifier = drawBehind {
    val w = width.toPx()
    drawRoundRect(
        color, topLeft = androidx.compose.ui.geometry.Offset(w / 2, w / 2), size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w),
        cornerRadius = CornerRadius(radius.toPx()), style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
    )
}

/**
 * Picks a time today for [row]: length chips and today's hours with the task as a block to drag or resize (a tap on a free
 * spot moves it there). [slot] is set when an existing suggestion is being changed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeSheet(app: ZenApp, row: TaskRow, board: TodayBoard, slot: SuggestedSlot?, others: List<SuggestedSlot>, listColor: Color, close: () -> Unit, add: (Long, Long) -> Unit) {
    val length = remember { app.core.timelineMinutes(row.task).coerceIn(15, DAY) }
    var span by remember {
        mutableStateOf(slot?.let { MinuteSpan(minuteOfToday(it.start), minuteOfToday(it.start) + it.minutes) } ?: nextQuarter(length).let { MinuteSpan(it, it + length) })
    }
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    LaunchedEffect(Unit) { scroll.scrollTo(with(density) { (HOUR * ((span.start - 90).coerceAtLeast(0) / 60f)).roundToPx() }) }
    val first = todayStart()
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.background, dragHandle = null) {
        Column(Modifier.padding(horizontal = 20.dp).padding(top = 20.dp, bottom = 12.dp)) {
            Text(row.task.title.ifEmpty { "Untitled" }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Swatch(listColor)
                Spacer(Modifier.width(6.dp))
                Text(row.projectName, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Zen.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${Durations.clock(span.start)} – ${Durations.clock(span.end)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
            Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (m in listOf(15, 30, 45, 60, 90)) Pill(Durations.label(m), on = span.minutes == m) {
                    val start = span.start.coerceAtMost(DAY - m)
                    span = MinuteSpan(start, start + m)
                }
            }
        }
        HorizontalDivider(color = Zen.border)
        Box(Modifier.fillMaxWidth().height((LocalConfiguration.current.screenHeightDp * 0.5f).dp).verticalScroll(scroll)) {
            BoxWithConstraints(Modifier.fillMaxWidth().height(HOUR * 24)) {
                val hourHeight = HOUR
                for (h in 1 until 24) {
                    Text("%02d:00".format(h), style = MaterialTheme.typography.labelMedium, color = Zen.secondary, modifier = Modifier.offset(x = 10.dp, y = hourHeight * h - 8.dp))
                    HorizontalDivider(Modifier.offset(y = hourHeight * h).padding(start = GUTTER + 8.dp, end = 16.dp), color = Zen.border)
                }
                val x = GUTTER + 8.dp
                val w = maxWidth - x - 16.dp
                Box(Modifier.offset(x = x).width(w).height(HOUR * 24).pointerInput(Unit) {
                    detectTapGestures { p -> span = SpanDrag.move(MinuteSpan(0, span.minutes), (p.y / hourHeight.toPx() * 60).toDouble() - 7) }
                })
                for (item in board.schedule) {
                    val from = minuteOfToday(item.start)
                    val to = if (item.end > item.start) minuteOfToday(item.end) else (from + 30).coerceAtMost(DAY)
                    if (to <= from) continue
                    val t = blockTone(item.row?.task?.takeIf { it.priority > 0 }?.let { Zen.priority(it.priority, listColor) } ?: ZenColors.hex(item.color) ?: MaterialTheme.colorScheme.primary)
                    Row(Modifier.offset(x, hourHeight * (from / 60f)).width(w).height(hourHeight * ((to - from) / 60f) - 2.dp).clip(RoundedCornerShape(BLOCK_RADIUS)).background(t.fill)) {
                        Box(Modifier.width(3.dp).fillMaxSize().background(t.bar))
                    }
                    Text(item.title.ifEmpty { "Untitled" }, color = t.ink, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.offset(x + 12.dp, hourHeight * (from / 60f) + 2.dp).width(w - 20.dp))
                }
                for (o in others) {
                    val from = minuteOfToday(o.start)
                    Box(Modifier.offset(x, hourHeight * (from / 60f)).width(w).height(hourHeight * (o.minutes / 60f) - 2.dp).dashedBorder(Zen.secondary, BLOCK_RADIUS).padding(horizontal = 12.dp),
                        contentAlignment = Alignment.CenterStart) {
                        Text(o.row.task.title, style = MaterialTheme.typography.labelMedium, color = Zen.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                SpanEditor(span, hourHeight, x, w, change = { span = it }, commit = {}) {
                    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(BLOCK_RADIUS)).background(MaterialTheme.colorScheme.primary).padding(horizontal = 48.dp), contentAlignment = Alignment.Center) {
                        Text(row.task.title.ifEmpty { "Untitled" }, color = Zen.onAccent, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        HorizontalDivider(color = Zen.border)
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = close) { Text("Cancel") }
            Button(onClick = { add(first + span.start * 60_000L, first + span.end * 60_000L) }, Modifier.weight(1f).height(48.dp)) {
                Text("Add at ${Durations.clock(span.start)}", fontWeight = FontWeight.SemiBold, color = Zen.onAccent)
            }
        }
    }
}

/** A choice chip: accent-tinted when chosen, else an outline. */
@Composable
fun Pill(text: String, on: Boolean, modifier: Modifier = Modifier, pick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier.height(40.dp).clip(shape)
            .then(if (on) Modifier.background(MaterialTheme.colorScheme.primaryContainer) else Modifier.border(1.dp, Zen.border, shape))
            .clickable(onClick = pick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1,
            color = if (on) MaterialTheme.colorScheme.onPrimaryContainer else Zen.secondary)
    }
}

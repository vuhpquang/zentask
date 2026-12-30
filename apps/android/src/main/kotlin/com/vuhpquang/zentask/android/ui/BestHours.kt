package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.outlined.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.HourWindow
import com.vuhpquang.zentask.android.SharedHours
import com.vuhpquang.zentask.android.minutes
import com.vuhpquang.zentask.tasks.MinuteSpan
import com.vuhpquang.zentask.tasks.SuggestedSlot
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// Hours shared by Nightgrain (canvas "Eve-zen"): a band behind the hours, a line in the Schedule, one suggested task.

/** What Today does with the hours; [slot] = the one task suggested for the best ones, [answer] = not again today. */
class BestHours(val hours: SharedHours?, val slot: SuggestedSlot?, val answer: () -> Unit) {
    /** The lines of the Schedule, by when they start. */
    val marks: List<Mark> get() = hours?.takeIf { it.mark }?.let { h ->
        listOfNotNull(h.best?.let { Mark(Mark.Kind.Best, it) }, h.weakest?.let { Mark(Mark.Kind.Weakest, it) }, h.bedtime?.let { Mark(Mark.Kind.Bedtime, HourWindow(it, it)) })
    }.orEmpty()
}

data class Mark(val kind: Kind, val window: HourWindow) {
    enum class Kind(val title: String) { Best("Best hours"), Weakest("Weakest hours"), Bedtime("Bedtime") }
}

private val Mark.Kind.icon: ImageVector get() = when (this) {
    Mark.Kind.Best -> Icons.Outlined.WbSunny
    Mark.Kind.Weakest -> Icons.Outlined.WbTwilight
    Mark.Kind.Bedtime -> Icons.Outlined.Bedtime
}
private val Mark.Kind.ink: Color @Composable get() = if (this == Mark.Kind.Best) Zen.bestInk else Zen.secondary
private val Mark.Kind.wash: Color @Composable get() = if (this == Mark.Kind.Best) Zen.best else Zen.chip

private fun clock(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))

@Composable
internal fun MarkLine(mark: Mark) {
    val ink = mark.kind.ink
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp).clip(RoundedCornerShape(10.dp)).background(mark.kind.wash).padding(horizontal = 10.dp, vertical = 8.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(mark.kind.icon, null, Modifier.size(20.dp), tint = ink)
        Spacer(Modifier.width(10.dp))
        Text(mark.kind.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = ink)
        Text(if (mark.window.end > mark.window.start) "${clock(mark.window.start)} – ${clock(mark.window.end)}" else clock(mark.window.start), style = MaterialTheme.typography.bodyMedium, color = ink)
    }
}

/** Behind the blocks of the day the hours belong to. Takes no taps: an empty hour still opens the add card. */
@Composable
internal fun HourBands(hours: SharedHours, busy: List<MinuteSpan>, hourHeight: Dp) {
    val zone = ZoneId.systemDefault()
    for (mark in BestHours(hours, null) {}.marks) {
        val span = mark.window.minutes(hours.date, zone)
        if (span.first >= 24 * 60) continue
        val ink = mark.kind.ink
        val top = hourHeight * (span.first / 60f)
        if (mark.kind == Mark.Kind.Bedtime) {
            Row(Modifier.offset(y = top).fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Box(Modifier.weight(1f).height(2.dp).background(ink.copy(alpha = 0.6f)))
                Icon(mark.kind.icon, "Bedtime ${clock(mark.window.start)}", Modifier.padding(horizontal = 4.dp).size(16.dp), tint = ink)
            }
            continue
        }
        val end = minOf(span.last, 24 * 60)
        val label = freeSpot(span.first, end, (24.dp / hourHeight * 60).toInt() + 1, busy)
        BoxWithConstraints(
            Modifier.offset(y = top).fillMaxWidth().height(hourHeight * ((end - span.first) / 60f)).clip(RoundedCornerShape(10.dp)).background(mark.kind.wash)
                .semantics { contentDescription = "${mark.kind.title}, ${clock(mark.window.start)} to ${clock(mark.window.end)}" },
        ) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(if (mark.kind == Mark.Kind.Best) ink else ink.copy(alpha = 0.4f)))
            if (label != null) Row(Modifier.align(Alignment.TopEnd).offset(y = hourHeight * ((label - span.first) / 60f)).padding(horizontal = 6.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(mark.kind.icon, null, Modifier.size(16.dp), tint = ink)
                if (this@BoxWithConstraints.maxWidth > 140.dp) Text(mark.kind.title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1)
            }
        }
    }
}

/** The first minute from [from] on with [length] minutes no block covers, so the title is never cut; null when there is none. */
internal fun freeSpot(from: Int, to: Int, length: Int, busy: List<MinuteSpan>): Int? {
    var at = from
    for (block in busy.sortedBy { it.start }) if (block.start < at + length && block.end > at) at = block.end
    return at.takeIf { it + length <= to }
}

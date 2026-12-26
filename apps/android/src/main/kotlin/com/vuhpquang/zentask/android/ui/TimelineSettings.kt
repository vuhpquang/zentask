package com.vuhpquang.zentask.android.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.model.Project
import com.vuhpquang.zentask.tasks.Durations
import com.vuhpquang.zentask.tasks.SuggestHours
import com.vuhpquang.zentask.tasks.TimelinePrefs

/** Settings → Timeline: block lengths, and the days and hours times are suggested in. Synced with the Mac. */
@Composable
fun TimelineSettingsPage(app: ZenApp, openHours: (String) -> Unit) {
    val revision by app.revision.collectAsState()
    val index by app.index.collectAsState()
    var prefs by remember(revision) { mutableStateOf(app.core.timelinePrefs()) }
    fun save(p: TimelinePrefs) { prefs = p; app.core.setTimelinePrefs(p) }
    Caption("Task length")
    CardBox {
        LengthRow("Suggested times", prefs.suggestMinutes) { save(prefs.withSuggestMinutes(it)) }
        LengthRow("Times you pick yourself", prefs.dropMinutes) { save(prefs.withDropMinutes(it)) }
    }
    Note("A task that already has a length keeps it")
    Caption("Suggest times between", modifier = Modifier.padding(top = 10.dp))
    CardBox {
        HoursRow("All lists", MaterialTheme.colorScheme.primary, prefs.hours, prefs.hours) { openHours(ALL_LISTS) }
        for ((id, name, color) in timelineLists(index)) {
            HoursRow(name, ZenColors.hex(color) ?: MaterialTheme.colorScheme.primary, prefs.ownHours(id), prefs.hours) { openHours(id) }
        }
    }
    Note("Only for suggestions. You can still choose any time")
    Caption("Show in Suggestions", modifier = Modifier.padding(top = 10.dp))
    CardBox {
        for ((id, name, color) in timelineLists(index)) {
            Row(
                Modifier.fillMaxWidth().toggleable(prefs.suggestsFrom(id)) { save(prefs.withSuggestions(id, it)) }.padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Swatch(ZenColors.hex(color) ?: MaterialTheme.colorScheme.primary, 12.dp)
                Spacer(Modifier.width(12.dp))
                Text(name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Switch(checked = prefs.suggestsFrom(id), onCheckedChange = null)
            }
        }
    }
    Note("Lists turned off never appear under Suggestions in Today")
    CardBox(Modifier.padding(top = 10.dp)) {
        Row(
            Modifier.fillMaxWidth().toggleable(prefs.keepLunch) { save(prefs.withLunch(it)) }.padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Keep lunch free", Modifier.weight(1f))
            Text("${Durations.clock(prefs.lunchFrom)} – ${Durations.clock(prefs.lunchTo)}", style = MaterialTheme.typography.bodyMedium, color = Zen.secondary)
            Spacer(Modifier.width(12.dp))
            Switch(checked = prefs.keepLunch, onCheckedChange = null)
        }
    }
}

/** Every list with timeline settings (id, name, colour), Inbox last. */
fun timelineLists(index: com.vuhpquang.zentask.tasks.TaskIndex?): List<Triple<String, String, String?>> =
    liveLists(index).map { Triple(it.id, it.name, it.color) } +
        Triple(Project.INBOX_ID, "Inbox", index?.projects?.firstOrNull { it.id == Project.INBOX_ID }?.color)

const val ALL_LISTS = "all"

/** Days and hours of one list ([id] = [ALL_LISTS] for the default ones). */
@Composable
fun TimelineHoursPage(app: ZenApp, id: String) {
    val context = LocalContext.current
    val revision by app.revision.collectAsState()
    val index by app.index.collectAsState()
    var prefs by remember(revision) { mutableStateOf(app.core.timelinePrefs()) }
    val project = id.takeIf { it != ALL_LISTS }
    val hours = if (project == null) prefs.hours else prefs.hoursFor(project)
    fun save(h: SuggestHours?) { prefs = prefs.withHours(project, h); app.core.setTimelinePrefs(prefs) }
    val color = project?.let { p -> ZenColors.hex(index?.projects?.firstOrNull { it.id == p }?.color) } ?: MaterialTheme.colorScheme.primary
    Caption("Days")
    CardBox {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            for (day in 1..7) {
                val on = day in hours.days
                val name = java.time.DayOfWeek.of(day).getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(if (on) MaterialTheme.colorScheme.primary else Zen.chip)
                        .toggleable(on) { save(hours.withDay(day, it)) }.semantics { contentDescription = name },
                    contentAlignment = Alignment.Center,
                ) { Text(name.take(1), fontWeight = FontWeight.SemiBold, color = if (on) Zen.onAccent else Zen.secondary) }
            }
        }
    }
    Caption("Hours", modifier = Modifier.padding(top = 10.dp))
    CardBox {
        for ((label, minute, set) in listOf(
            Triple("From", hours.from) { m: Int -> save(hours.withFrom(m)) },
            Triple("To", hours.to) { m: Int -> save(hours.withTo(if (m == 0) 24 * 60 else m)) },
        )) {
            CardRow(onClick = { TimePickerDialog(context, { _, h, m -> set(h * 60 + m) }, minute / 60 % 24, minute % 60, true).show() }) {
                Text(label, Modifier.weight(1f))
                Text(Durations.clock(minute), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            }
        }
        HoursBar(hours, color, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp))
    }
    Note(if (project == null) "Lists without their own hours use these" else "Tasks from this list are suggested only inside these hours")
    if (project != null && prefs.ownHours(project) != null) TextButton(onClick = { save(null) }) { Text("Use All lists hours") }
}

@Composable
private fun Note(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = Zen.secondary, modifier = Modifier.padding(horizontal = 16.dp))

@Composable
private fun LengthRow(title: String, minutes: Int, pick: (Int) -> Unit) {
    Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
        Text(title, Modifier.padding(bottom = 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (m in TimelinePrefs.LENGTHS) Pill(Durations.label(m), on = m == minutes, Modifier.weight(1f)) { pick(m) }
        }
    }
}

@Composable
private fun HoursRow(name: String, color: Color, own: SuggestHours?, shared: SuggestHours, open: () -> Unit) {
    CardRow(onClick = open) {
        Swatch(color, 12.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(own?.label() ?: "Same as All lists", style = MaterialTheme.typography.bodySmall, color = Zen.secondary)
        }
        HoursBar(own ?: shared, if (own == null) color.copy(alpha = 0.45f) else color, Modifier.width(72.dp))
        Spacer(Modifier.width(8.dp))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Zen.secondary)
    }
}

/** The hours as a part of the day. */
@Composable
private fun HoursBar(hours: SuggestHours, color: Color, modifier: Modifier, height: Dp = 8.dp) {
    BoxWithConstraints(modifier.height(height).clip(CircleShape).background(Zen.chip)) {
        if (hours.days.isNotEmpty()) {
            Box(Modifier.offset(x = maxWidth * (hours.from / 1440f)).width(maxWidth * ((hours.to - hours.from) / 1440f)).fillMaxHeight().clip(CircleShape).background(color))
        }
    }
}

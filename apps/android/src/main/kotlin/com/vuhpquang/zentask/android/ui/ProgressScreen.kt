package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.tasks.DailyProgress
import com.vuhpquang.zentask.tasks.ProgressDay
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// Daily motivation (spec 2026-12-19-progress): streak, this week, daily goal, the month and completed per day.

private val flame = Color(0xFFE08A3C)
private val flameInkLight = Color(0xFFB8641E)
private val flameInkDark = Color(0xFFF3B57A)
private val flameWashLight = Color(0xFFFBE9D6)
private val flameWashDark = Color(0xFF4A3018)

private val flameInk: Color @Composable get() = if (Zen.dark) flameInkDark else flameInkLight
private val flameWash: Color @Composable get() = if (Zen.dark) flameWashDark else flameWashLight
private val track: Color @Composable get() = Zen.chip

/** The slim strip on Today: streak, this week's days, today's goal ring. Tap = Progress. */
@Composable
fun ProgressStrip(p: DailyProgress, open: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceContainer).border(1.dp, Zen.border, shape)
            .clickable(onClick = open).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.LocalFireDepartment, null, tint = flame, modifier = Modifier.size(28.dp))
        Column(Modifier.padding(start = 4.dp)) {
            Text("${p.streak}", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = flameInk, lineHeight = 20.sp)
            Text(if (p.streak == 1) "day" else "days", style = MaterialTheme.typography.labelSmall, color = Zen.secondary)
        }
        Spacer(Modifier.width(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) { for (d in p.week) WeekDot(d, 18.dp) }
        Spacer(Modifier.weight(1f))
        GoalRing(p.doneToday, p.goal, 28.dp)
    }
}

/** The same for the header of a wide Today: number, days, ring. */
@Composable
fun ProgressPill(p: DailyProgress, open: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainer).border(1.dp, Zen.border, shape).clickable(onClickLabel = "Progress", onClick = open).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.LocalFireDepartment, null, tint = flame, modifier = Modifier.size(26.dp))
        Text("${p.streak}", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = flameInk, modifier = Modifier.padding(start = 10.dp, end = 14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) { for (d in p.week) WeekDot(d, 18.dp) }
        Spacer(Modifier.width(14.dp))
        GoalRing(p.doneToday, p.goal, 26.dp)
    }
}

@Composable
private fun WeekDot(d: ProgressDay, size: Dp) {
    Box(
        Modifier.size(size).clip(CircleShape).then(
            when {
                d.active -> Modifier.background(flameWash).then(if (d.today) Modifier.border(2.dp, flame, CircleShape) else Modifier)
                d.today -> Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                else -> Modifier.background(track)
            },
        ),
        contentAlignment = Alignment.Center,
    ) { if (d.active) Icon(Icons.Filled.LocalFireDepartment, null, tint = flame, modifier = Modifier.size(size * 0.6f)) }
}

@Composable
private fun GoalRing(done: Int, goal: Int, size: Dp) {
    if (done >= goal) {
        Box(Modifier.size(size).clip(CircleShape).background(Zen.done), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Check, "Goal reached", tint = Zen.onAccent, modifier = Modifier.size(size * 0.55f))
        }
    } else {
        androidx.compose.material3.CircularProgressIndicator(
            progress = { done.toFloat() / goal.coerceAtLeast(1) }, modifier = Modifier.size(size), color = Zen.done, trackColor = track,
            strokeWidth = 4.dp, strokeCap = StrokeCap.Round,
        )
    }
}

/** What to say under the streak. */
private fun line(p: DailyProgress): String = when {
    p.isRecord -> "New record: your best so far"
    p.streak == 0 -> if (p.best > 0) "Best ${p.best} days · reach today's goal to start again" else "Reach today's goal to start a streak"
    p.streak == p.best && !p.goalMet -> "Best ${p.best} · finish today to set a record"
    else -> "Best ${plural(p.best, "day")}"
}

/** [close] null = the third column of a wide Today, always there. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgressScreen(app: ZenApp, close: (() -> Unit)?) {
    val index by app.index.collectAsState()
    val revision by app.revision.collectAsState()
    var month by remember { mutableStateOf(LocalDate.now().withDayOfMonth(1)) }
    var goalVersion by remember { mutableStateOf(0) }
    val p = loaded(index, revision, month, goalVersion) {
        index?.let { app.core.progress(it, month.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()) }
    }
    Scaffold(containerColor = MaterialTheme.colorScheme.background, topBar = {
        if (close == null) ColumnTitle("Progress") else TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            title = { Text("Progress", fontWeight = FontWeight.Bold) },
            navigationIcon = { CloseButton(close) },
        )
    }) { padding ->
        if (p == null) return@Scaffold
        Column(Modifier.padding(if (close == null) androidx.compose.foundation.layout.PaddingValues(top = padding.calculateTopPadding()) else padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CardBox {
                Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.LocalFireDepartment, null, tint = flame, modifier = Modifier.size(56.dp))
                    Text("${p.streak}", fontSize = 52.sp, fontWeight = FontWeight.ExtraBold, color = flameInk, lineHeight = 52.sp)
                    Text("day streak", color = Zen.secondary)
                    Text(line(p), style = MaterialTheme.typography.bodySmall, color = Zen.secondary, modifier = Modifier.padding(top = 6.dp))
                }
            }
            CardBox {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Caption("This week", trailing = { Text("${p.activeThisWeek} of 7 days", style = MaterialTheme.typography.bodySmall, color = Zen.secondary) })
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        p.week.forEachIndexed { i, d ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("MTWTFSS"[i].toString(), style = MaterialTheme.typography.labelSmall, color = if (d.today) flameInk else Zen.secondary)
                                WeekDot(d, 32.dp)
                            }
                        }
                    }
                    Text("A day counts when you reach your daily goal.", style = MaterialTheme.typography.bodySmall, color = Zen.secondary)
                }
            }
            CardBox {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Caption("Daily goal")
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                        GoalRing(p.doneToday, p.goal, 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("${p.doneToday} of ${p.goal} done today", fontWeight = FontWeight.SemiBold)
                            Text(if (p.goalMet) "Goal reached" else "${p.goal - p.doneToday} more to keep your streak",
                                style = MaterialTheme.typography.bodySmall, color = if (p.goalMet) Zen.done else Zen.secondary)
                        }
                    }
                    Text("Tasks to finish each day", style = MaterialTheme.typography.bodySmall, color = Zen.secondary)
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(20.dp)).background(track).padding(4.dp)) {
                        for (n in DailyProgress.GOALS) {
                            val on = n == p.goal
                            Box(
                                Modifier.weight(1f).height(34.dp).clip(RoundedCornerShape(17.dp)).background(if (on) Zen.done else Color.Transparent)
                                    .clickable { app.core.setDailyGoal(n); goalVersion++ },
                                contentAlignment = Alignment.Center,
                            ) { Text("$n", fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, color = if (on) Zen.onAccent else Zen.secondary) }
                        }
                    }
                }
            }
            CardBox {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        IconButton(onClick = { month = month.minusMonths(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month") }
                        IconButton(onClick = { month = month.plusMonths(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month") }
                    }
                    MonthGrid(p, month)
                }
            }
            CardBox {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Caption("Completed per day")
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("${p.monthTotal}", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        Text("  done in ${month.format(DateTimeFormatter.ofPattern("MMMM"))}", style = MaterialTheme.typography.bodySmall, color = Zen.secondary,
                            modifier = Modifier.padding(bottom = 4.dp))
                    }
                    p.busiest?.let { b ->
                        Text("Busiest: ${b.stamp % 100} ${month.format(DateTimeFormatter.ofPattern("MMM"))} (${b.done})", style = MaterialTheme.typography.bodySmall, color = flameInk)
                    }
                    Bars(p.month, 110.dp)
                }
            }
        }
    }
}

@Composable
private fun MonthGrid(p: DailyProgress, month: LocalDate) {
    val lead = month.dayOfWeek.value - 1
    val top = (p.month.maxOfOrNull { it.done } ?: 1).coerceAtLeast(1)
    val cells: List<ProgressDay?> = List(lead) { null } + p.month
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row { for (l in "MTWTFSS") Text(l.toString(), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = Zen.secondary) }
        for (week in cells.chunked(7)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (i in 0 until 7) {
                    val d = week.getOrNull(i)
                    Box(Modifier.weight(1f).height(40.dp)) {
                        if (d != null) {
                            val shade = if (d.done == 0) 0f else 0.25f + 0.55f * d.done / top
                            val shape = RoundedCornerShape(8.dp)
                            Column(
                                Modifier.matchParentSize().clip(shape).background(MaterialTheme.colorScheme.primary.copy(alpha = shade * 0.45f))
                                    .border(if (d.today) 2.dp else 1.dp, if (d.today) MaterialTheme.colorScheme.primary else Zen.border, shape),
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                            ) {
                                Text("${d.stamp % 100}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                                    color = if (d.future) Zen.secondary.copy(alpha = 0.6f) else MaterialTheme.colorScheme.onSurface)
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    repeat(minOf(d.done, 3)) { Box(Modifier.size(4.dp).clip(CircleShape).background(Zen.done)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Bars(days: List<ProgressDay>, height: Dp) {
    val top = (days.maxOfOrNull { it.done } ?: 1).coerceAtLeast(2)
    Row(Modifier.fillMaxWidth().height(height).padding(top = 8.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for (d in days) {
            Box(
                Modifier.weight(1f).height(if (d.done > 0) maxOf(6.dp, height * (d.done.toFloat() / top)) else 2.dp)
                    .clip(RoundedCornerShape(2.dp)).background(if (d.done > 0) Zen.done else if (d.future) track else Zen.border),
            )
        }
    }
    Row(Modifier.fillMaxWidth()) {
        Text("1", style = MaterialTheme.typography.labelSmall, color = Zen.secondary)
        Spacer(Modifier.weight(1f))
        Text("${days.size}", style = MaterialTheme.typography.labelSmall, color = Zen.secondary)
    }
}

/** "New record", once a day while today makes the longest streak so far. */
@Composable
fun RecordDialog(p: DailyProgress, close: () -> Unit) {
    AlertDialog(
        onDismissRequest = close,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        icon = { Icon(Icons.Filled.LocalFireDepartment, null, tint = flame, modifier = Modifier.size(72.dp)) },
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text("${p.streak}", fontSize = 56.sp, fontWeight = FontWeight.ExtraBold, color = flameInk, lineHeight = 56.sp)
                Text("day streak", style = MaterialTheme.typography.bodyMedium, color = Zen.secondary)
                Text("New record", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
            }
        },
        text = { Text("${plural(p.streak, "day")} in a row, your best so far.", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(), color = Zen.secondary) },
        confirmButton = { Button(onClick = close, modifier = Modifier.fillMaxWidth()) { Text("Keep going") } },
    )
}

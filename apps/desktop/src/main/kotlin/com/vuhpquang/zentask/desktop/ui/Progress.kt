package com.vuhpquang.zentask.desktop.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.border

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vuhpquang.zentask.ZenTaskCore
import com.vuhpquang.zentask.tasks.DailyProgress
import com.vuhpquang.zentask.tasks.ProgressDay
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle as JTextStyle
import java.util.Locale

/**
 * The right column of Today when no task is selected (Mac `ProgressPanel`): streak, this week, daily goal and the
 * completed-per-day chart for this month. Numbers come from the shared `DailyProgress`.
 */
@Composable
fun ProgressPanel(core: ZenTaskCore, p: DailyProgress, modifier: Modifier) {
    Column(
        modifier
            .background(Zen.colors.card)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Streak(p)
        Divider()
        ThisWeek(p)
        Divider()
        DailyGoal(core, p)
        Divider()
        CompletedPerDay(p)
    }
}

@Composable
private fun Divider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Zen.colors.line))
}

@Composable
private fun Streak(p: DailyProgress) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.LocalFireDepartment, contentDescription = null, tint = Zen.colors.flame, modifier = Modifier.size(34.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("${p.streak}", color = Zen.colors.flameInk, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(6.dp))
                Text(if (p.streak == 1) "day streak" else "day streak", color = Zen.colors.secondary, fontSize = 13.sp)
            }
            Text("Best ${p.best} ${if (p.best == 1) "day" else "days"}", color = Zen.colors.secondary, fontSize = 10.sp)
        }
    }
}

@Composable
private fun ThisWeek(p: DailyProgress) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CardCaption("This week") {
            Text("${p.activeThisWeek} of ${p.week.size} days", color = Zen.colors.secondary, fontSize = 10.sp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val letters = listOf("M", "T", "W", "T", "F", "S", "S")
            p.week.forEachIndexed { i, day ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(letters.getOrElse(i) { "" }, color = Zen.colors.secondary, fontSize = 10.sp)
                    WeekDot(day)
                }
            }
        }
    }
}

@Composable
private fun WeekDot(day: ProgressDay) {
    val base = Modifier.size(28.dp).clip(CircleShape)
    when {
        day.active -> Box(base.background(Zen.colors.done), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = Zen.colors.onAccent, modifier = Modifier.size(12.dp))
        }
        day.today -> Box(base.background(Zen.colors.card).padding(0.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(24.dp).clip(CircleShape).background(Zen.colors.flame.copy(alpha = 0.18f)))
            Box(Modifier.size(28.dp).clip(CircleShape).background(Color.Transparent).border(2.dp, Zen.colors.flame, CircleShape))
        }
        else -> Box(base.background(Zen.colors.chip))
    }
}

@Composable
private fun DailyGoal(core: ZenTaskCore, p: DailyProgress) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CardCaption("Daily goal")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(if (p.goalMet) Zen.colors.done else Zen.colors.chip),
                contentAlignment = Alignment.Center,
            ) {
                if (p.goalMet) Icon(Icons.Filled.Check, contentDescription = null, tint = Zen.colors.onAccent, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text("${p.doneToday} of ${p.goal} done today", color = Zen.colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(if (p.goalMet) "Goal reached" else "Keep going", color = if (p.goalMet) Zen.colors.done else Zen.colors.secondary, fontSize = 10.sp)
            }
        }
        Text("Tasks to finish each day", color = Zen.colors.secondary, fontSize = 10.sp)
        Row(
            Modifier.fillMaxWidth().height(26.dp).clip(RoundedCornerShape(8.dp)).background(Zen.colors.chip),
        ) {
            DailyProgress.GOALS.forEach { goal ->
                val on = goal == p.goal
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(if (on) Zen.colors.done else Color.Transparent)
                        .clickable { core.setDailyGoal(goal) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "$goal",
                        color = if (on) Zen.colors.onAccent else Zen.colors.secondary,
                        fontSize = 12.sp,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

@Composable
private fun CompletedPerDay(p: DailyProgress) {
    val days = p.month
    val peak = (days.maxOfOrNull { it.done } ?: 0).coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CardCaption("Completed per day") {
            Text("${p.monthTotal} this month", color = Zen.colors.secondary, fontSize = 10.sp)
        }
        Row(
            Modifier.fillMaxWidth().height(64.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            days.forEach { day ->
                val h = if (day.done == 0 || day.future) 2.dp else (6.dp + (58.dp * day.done / peak))
                Box(
                    Modifier
                        .weight(1f)
                        .height(h)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (day.done > 0) Zen.colors.done else Zen.colors.chip),
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("1", color = Zen.colors.secondary, fontSize = 10.sp)
            Text("${days.size}", color = Zen.colors.secondary, fontSize = 10.sp)
        }
        Text("See the month", color = Zen.colors.accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

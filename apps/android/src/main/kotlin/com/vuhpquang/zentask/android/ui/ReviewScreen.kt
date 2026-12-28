package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.habits.HabitReview
import com.vuhpquang.zentask.habits.ReviewDay
import com.vuhpquang.zentask.habits.ReviewRow
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private fun date(stamp: Int): LocalDate = LocalDate.of(stamp / 10_000, stamp / 100 % 100, stamp % 100)

/** How a week or a month of habits went. */
@Composable
fun ReviewScreen(app: ZenApp, back: () -> Unit) {
    val revision by app.revision.collectAsState()
    var month by remember { mutableStateOf(app.view.habitsReview == "month") }
    var stamp by rememberSaveable { mutableIntStateOf(app.core.habits.reviewStart(month)) }
    val review = loaded(revision, stamp, month) { app.core.habits.review(stamp, month) }
    Scaffold(containerColor = MaterialTheme.colorScheme.background, topBar = { PageBar("Review", back) }) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Segments(listOf(Triple(false, "Week", null), Triple(true, "Month", null)), month) { m -> month = m; app.view.habitsReview = if (m) "month" else "week"; stamp = app.core.habits.reviewStart(m) }
            if (review == null) return@Column
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val unit = if (month) "month" else "week"
                IconButton(onClick = { stamp = app.core.habits.reviewStep(stamp, month, -1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous $unit", tint = Zen.secondary) }
                Text(range(review), style = HabitText.section, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                IconButton(onClick = { stamp = app.core.habits.reviewStep(stamp, month, 1) }, enabled = review.hasNext) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next $unit") }
            }
            if (review.rows.isEmpty()) { Text("Nothing here yet", style = HabitText.body, color = Zen.secondary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp)); return@Column }
            Hero(review)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("${review.perfect}", HabitWords.unit(review.perfect.toDouble(), "perfect days"), Zen.flameWash, Zen.flameInk) { Flame(40.dp) }
                val amber = artTone("amber")
                Stat("${review.bestRun}", "best run", amber.tile, amber.ink) { BadgeArt("row_7", 42.dp, tag = false) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val gold = artTone("gold"); val blue = artTone("blue")
                Stat("+${grouped(review.coins)}", "coins", gold.tile, gold.ink) { Coin(38.dp) }
                Stat("${review.clean}", HabitWords.unit(review.clean.toDouble(), "clean days"), blue.tile, blue.ink) { BadgeArt("clean_7", 36.dp, tag = false) }
            }
            if (month) HabitCard { MonthHeat(review) }
            HabitCard { Column(Modifier.padding(vertical = 4.dp)) { for (r in review.rows) if (month) MonthRow(r) else WeekRow(r) } }
            if (review.badges.isNotEmpty()) Column {
                IconCaption("New badges", Icons.Outlined.EmojiEvents)
                HabitCard {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        for (b in review.badges) Column(Modifier.width(80.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            BadgeArt(b.id, 62.dp)
                            Text(b.name, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                }
            }
        }
    }
}

/** "21 to 27 Dec", "28 Dec to 3 Jan", "December 2026". */
internal fun range(r: HabitReview): String {
    val a = date(r.firstStamp); val b = date(r.lastStamp)
    if (r.month) return a.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH))
    val day = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
    return (if (a.month == b.month) "${a.dayOfMonth}" else a.format(day)) + " to " + b.format(day)
}

@Composable
private fun Hero(r: HabitReview) = HabitCard {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 17.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProgressRing(r.percent / 100f, 110.dp, 12.dp, Zen.done) {
                val big = HabitText.number(MaterialTheme.typography.headlineLarge)
                Text(buildAnnotatedString { append("${r.percent}"); withStyle(SpanStyle(fontSize = MaterialTheme.typography.titleMedium.fontSize)) { append("%") } }, style = big)
            }
            Column(Modifier.padding(start = 20.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(r.headline, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                r.change?.takeIf { it != 0 }?.let { c ->
                    val before = if (r.month) date(r.firstStamp).minusDays(1).month.getDisplayName(TextStyle.FULL, Locale.ENGLISH) else "the week before"
                    val up = c > 0
                    val ink = if (up) Zen.good else Zen.secondary
                    Row(Modifier.height(28.dp).clip(CircleShape).background(if (up) Zen.goodSoft else Zen.track).padding(start = 10.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (up) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward, if (up) "Up" else "Down", Modifier.size(14.dp), tint = ink)
                        Text("${kotlin.math.abs(c)}% vs $before", style = HabitText.line, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1, modifier = Modifier.padding(start = 5.dp))
                    }
                }
            }
        }
        if (r.month) MonthBars(r.days) else WeekDays(r.days)
    }
}

private fun says(d: ReviewDay): String = "${date(d.stamp).dayOfMonth}: " + if (d.future) "to come" else if (d.full) "all done" else "${d.done} of ${d.due + d.open}"

@Composable
private fun WeekDays(days: List<ReviewDay>) {
    Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        for (d in days) Column(Modifier.semantics(mergeDescendants = true) { contentDescription = says(d) }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(date(d.stamp).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH), style = HabitText.line, fontWeight = FontWeight.Medium, color = Zen.secondary)
            when {
                d.future -> Box(Modifier.size(42.dp).border(1.5.dp, Zen.track, CircleShape))
                d.full -> Box(Modifier.size(42.dp).clip(CircleShape).background(Zen.flameWash).border(2.dp, Zen.flame, CircleShape), contentAlignment = Alignment.Center) { Flame(25.dp) }
                else -> ProgressRing(d.share.toFloat(), 42.dp, 3.5.dp, Zen.done) { Text("${d.done}", style = HabitText.label, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun MonthBars(days: List<ReviewDay>) {
    Row(Modifier.fillMaxWidth().padding(top = 18.dp).height(74.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
        for (d in days) Box(
            Modifier.weight(1f).fillMaxHeight(if (d.future || d.share == 0.0) 0.04f else d.share.toFloat().coerceIn(0.08f, 1f)).clip(RoundedCornerShape(3.dp))
                .background(if (d.future || d.share == 0.0) Zen.track else if (d.full) Zen.flame else Zen.done).semantics { contentDescription = says(d) },
        )
    }
    Row(Modifier.padding(top = 5.dp)) {
        Text("1", style = MaterialTheme.typography.labelMedium, color = Zen.secondary, modifier = Modifier.weight(1f))
        Text("${days.size}", style = MaterialTheme.typography.labelMedium, color = Zen.secondary)
    }
}

@Composable
private fun RowScope.Stat(value: String, label: String, wash: Color, ink: Color, art: @Composable () -> Unit) {
    Row(Modifier.weight(1f).heightIn(min = 78.dp).clip(RoundedCornerShape(16.dp)).background(wash).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(42.dp), contentAlignment = Alignment.Center) { art() }
        Column(Modifier.padding(start = 12.dp)) {
            Text(value, style = HabitText.number(MaterialTheme.typography.headlineSmall), color = ink, maxLines = 1)
            Text(label, style = HabitText.line, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
        }
    }
}

@Composable
private fun Best() {
    val gold = artTone("gold")
    Box(Modifier.padding(start = 6.dp).size(22.dp).clip(CircleShape).background(gold.tile), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.EmojiEvents, "Best", Modifier.size(14.dp), tint = gold.ink) }
}

@Composable
private fun RowScope.RowName(r: ReviewRow) {
    HabitIcon(r.iconId, r.tone, 32.dp, emoji = r.emoji)
    Row(Modifier.weight(1f).padding(start = 11.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(r.name, style = HabitText.label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        if (r.best) Best()
    }
}

@Composable
private fun WeekRow(r: ReviewRow) {
    Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        RowName(r)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { for (s in r.days) Box(Modifier.size(15.dp).then(dayMark(s, CircleShape, 2.dp, 1.5.dp))) }
        Text("${r.good}/${r.count}", style = HabitText.label, textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.width(44.dp))
    }
}

@Composable
private fun MonthRow(r: ReviewRow) {
    Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        RowName(r)
        Box(Modifier.width(96.dp).height(10.dp).clip(CircleShape).background(Zen.track)) { Box(Modifier.fillMaxHeight().fillMaxWidth(r.share.toFloat()).clip(CircleShape).background(Zen.done)) }
        Text("${HabitWords.percent(r.share)}%", style = HabitText.label, textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.width(48.dp))
    }
}

@Composable
private fun MonthHeat(r: HabitReview) {
    val month = YearMonth.from(date(r.firstStamp))
    val lead = month.atDay(1).dayOfWeek.value - 1
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row { for (d in DayOfWeek.entries) Text(d.getDisplayName(TextStyle.NARROW, Locale.ENGLISH), Modifier.weight(1f), textAlign = TextAlign.Center, style = HabitText.line, fontWeight = FontWeight.SemiBold, color = Zen.secondary) }
        for (week in 0 until (lead + r.days.size + 6) / 7) Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            for (col in 0 until 7) {
                val d = r.days.getOrNull(week * 7 + col - lead)
                if (d == null) { Spacer(Modifier.weight(1f)); continue }
                val fill = when {
                    d.future -> Color.Transparent
                    d.full -> Zen.flameWash
                    d.due + d.open == 0 -> Zen.track
                    d.share >= 0.8 -> Zen.heatHigh
                    d.share >= 0.6 -> Zen.heatMid
                    d.share >= 0.35 -> Zen.goodSoft
                    else -> Zen.goodPale
                }
                Box(Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(12.dp)).background(fill).semantics(mergeDescendants = true) { contentDescription = says(d) }, contentAlignment = Alignment.Center) {
                    val n = "${date(d.stamp).dayOfMonth}"
                    if (d.full && !d.future) Column(horizontalAlignment = Alignment.CenterHorizontally) { Flame(20.dp); Text(n, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Zen.flameInk) }
                    else Text(n, style = HabitText.label, color = if (d.future) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

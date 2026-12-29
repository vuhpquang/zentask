@file:OptIn(ExperimentalMaterial3Api::class)

package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.vuhpquang.zentask.habits.DayState
import com.vuhpquang.zentask.habits.HabitRow

// Pieces shared by the habit screens, the rule editor, Rewards and Review (boards "Phone: …", 2026-12-28).

/** The habit screens' text, on Material's scale: names, the line under them, and heavy numbers. */
object HabitText {
    val title: TextStyle @Composable get() = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
    val section: TextStyle @Composable get() = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
    val name: TextStyle @Composable get() = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.em)
    val body: TextStyle @Composable get() = MaterialTheme.typography.bodyLarge.copy(letterSpacing = 0.em)
    val line: TextStyle @Composable get() = MaterialTheme.typography.bodyMedium.copy(fontSize = CaptionSize, letterSpacing = 0.em)
    val label: TextStyle @Composable get() = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
    /** Big numbers: heavy and tight, digits as wide as each other so a countdown doesn't jump. */
    fun number(base: TextStyle): TextStyle = base.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.02).em, fontFeatureSettings = "tnum")
}

@Composable
fun mood(m: HabitLine.Mood): Color = when (m) {
    HabitLine.Mood.Plain -> Zen.secondary
    HabitLine.Mood.Good -> Zen.good
    HabitLine.Mood.Slip -> Zen.slipInk
}

/** A page's bar: Back, or Close for something being made, and its button on the right. */
@Composable
fun PageBar(title: String, close: () -> Unit, making: Boolean = false, actions: @Composable RowScope.() -> Unit = {}) = TopAppBar(
    title = { Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    navigationIcon = { IconButton(onClick = close) { if (making || LocalPagePlace.current != PagePlace.Full) Icon(Icons.Filled.Close, "Close") else Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
    actions = actions,
    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background, scrolledContainerColor = MaterialTheme.colorScheme.background),
)

/** The button that finishes a page, in its bar. */
@Composable
fun BarButton(text: String, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick = onClick, enabled = enabled, contentPadding = PaddingValues(horizontal = 20.dp), modifier = Modifier.padding(end = 12.dp)) { Text(text, style = HabitText.label) }

/** "Build", "Quests": a caption with its icon. */
@Composable
fun IconCaption(text: String, icon: ImageVector, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().heightIn(min = 32.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(17.dp), tint = Zen.secondary)
        Spacer(Modifier.width(8.dp))
        Text(text, style = HabitText.label, color = Zen.secondary, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** A choice of views in a track; the chosen one is a card on it. */
@Composable
fun <T> Segments(options: List<Triple<T, String, ImageVector?>>, selected: T, modifier: Modifier = Modifier, pick: (T) -> Unit) {
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Zen.track).padding(horizontal = 4.dp)) {
        for ((value, label, icon) in options) {
            val on = value == selected
            val color = if (on) MaterialTheme.colorScheme.onSurface else Zen.secondary
            Box(
                Modifier.weight(1f).height(48.dp).selectable(on, remember { MutableInteractionSource() }, null, role = Role.Tab) { pick(value) },
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(12.dp)).background(if (on) MaterialTheme.colorScheme.surfaceContainer else Color.Transparent),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
                ) {
                    if (icon != null) { Icon(icon, null, Modifier.size(18.dp), tint = color); Spacer(Modifier.width(7.dp)) }
                    Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, color = color)
                }
            }
        }
    }
}

/** A ring filled to [share], clockwise from the top. */
@Composable
fun ProgressRing(share: Float, size: Dp, stroke: Dp, color: Color, modifier: Modifier = Modifier, track: Color = Zen.track, content: @Composable () -> Unit = {}) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val w = stroke.toPx()
            val box = Size(this.size.width - w, this.size.height - w)
            drawArc(track, 0f, 360f, false, Offset(w / 2, w / 2), box, style = Stroke(w))
            if (share > 0f) drawArc(color, -90f, 360f * share.coerceIn(0f, 1f), false, Offset(w / 2, w / 2), box, style = Stroke(w, cap = StrokeCap.Round))
        }
        content()
    }
}

/** A habit's icon in its level ring, the level on a gold tag. */
@Composable
fun LevelRing(row: HabitRow, size: Dp, modifier: Modifier = Modifier) {
    val gold = artTone("gold")
    Box(modifier) {
        ProgressRing(row.level.progress.toFloat(), size, size * 0.06f, gold.main) { HabitIcon(row, size * 0.76f, round = true) }
        Box(
            Modifier.align(Alignment.BottomEnd).offset(5.dp, 4.dp).height(21.dp).widthIn(min = 21.dp).clip(CircleShape)
                .background(gold.tile).border(1.5.dp, gold.main, CircleShape).padding(horizontal = 5.dp)
                .semantics { contentDescription = "Level ${row.level.level}" },
            contentAlignment = Alignment.Center,
        ) { Text("${row.level.level}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = gold.ink) }
    }
}

/** Today's check: an open ring (orange after a miss), how far the amount is, or a green disc. 48 dp to touch. */
@Composable
fun HabitCheck(row: HabitRow, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val look = HabitWords.look(row)
    val done = look == CheckLook.Done
    Box(
        modifier.size(48.dp).clip(CircleShape)
            .clickable(onClickLabel = if (done) "Undo" else "Check in", role = Role.Checkbox, onClick = onClick)
            .semantics { contentDescription = "Check in ${row.habit.name}" + if (done) ", done" else "" },
        contentAlignment = Alignment.Center,
    ) { CheckMark(look, share = if (row.habit.goal > 0) (row.todayValue / row.habit.goal).toFloat() else 0f, plus = HabitWords.asksAmount(row.habit)) }
}

/** A habit's icon that also says how today went: a ring for part of the amount, a green check once done. */
@Composable
fun HabitDayIcon(row: HabitRow, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        if (HabitWords.look(row) == CheckLook.Partial) ProgressRing(if (row.habit.goal > 0) (row.todayValue / row.habit.goal).toFloat() else 0f, size, 2.5.dp, Zen.done) { HabitIcon(row, size - 9.dp, round = true) }
        else HabitIcon(row, size)
        if (row.doneToday) Box(Modifier.align(Alignment.BottomEnd).offset(4.dp, 4.dp).size(size * 0.5f).background(MaterialTheme.colorScheme.surfaceContainer, CircleShape).padding(2.dp)) { CheckMark(CheckLook.Done, 1f, size = size * 0.5f - 4.dp) }
    }
}

/** The 30 dp mark inside [HabitCheck]. [plus] = an amount is typed in, so the open ring says add. */
@Composable
fun CheckMark(look: CheckLook, share: Float, plus: Boolean = false, size: Dp = 30.dp) {
    when (look) {
        CheckLook.Done -> Box(Modifier.size(size).clip(CircleShape).background(Zen.done), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Check, null, Modifier.size(size * 0.6f), tint = Zen.onAccent)
        }
        CheckLook.Partial -> ProgressRing(share, size, 3.dp, Zen.done) { Icon(Icons.Filled.Add, null, Modifier.size(size * 0.55f), tint = Zen.good) }
        else -> {
            val color = if (look == CheckLook.Missed) Zen.slip else MaterialTheme.colorScheme.primary
            Box(Modifier.size(size).border(if (look == CheckLook.Missed) 2.5.dp else 2.dp, color, CircleShape), contentAlignment = Alignment.Center) {
                if (plus) Icon(Icons.Filled.Add, null, Modifier.size(size * 0.55f), tint = color)
            }
        }
    }
}

/** The last seven days as small dots, oldest first: done, missed, today still open; squares for quit and limit. */
@Composable
fun DayDots(row: HabitRow, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (state in row.lastDays(7)) Box(Modifier.size(9.dp).then(dayMark(state, CircleShape, 2.dp, 1.5.dp)))
    }
}

/** How one day looks on dots and in the week table of Review. */
@Composable
fun dayMark(state: Int, shape: androidx.compose.ui.graphics.Shape, strong: Dp, thin: Dp): Modifier = when (state) {
    DayState.DONE -> Modifier.clip(shape).background(Zen.done)
    DayState.PARTIAL -> Modifier.clip(shape).background(Zen.heatHigh)
    DayState.OPEN -> Modifier.border(strong, MaterialTheme.colorScheme.primary, shape)
    DayState.MISSED -> Modifier.border(thin, Zen.missedDot, shape)
    DayState.EXCUSED -> Modifier.border(thin, MaterialTheme.colorScheme.outline, shape)
    DayState.CLEAN -> Modifier.clip(shape).background(Zen.goodSoft)
    DayState.SLIPPED -> Modifier.clip(shape).background(Zen.slip)
    DayState.OFF -> Modifier.clip(shape).background(Zen.track)
    else -> Modifier
}

/** Coins, tapped for Rewards. */
@Composable
fun CoinPill(coins: Int, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val gold = artTone("gold")
    CountPill(modifier, gold, "$coins coins", onClick) {
        Coin(19.dp)
        Text(grouped(coins), style = HabitText.label.copy(fontWeight = FontWeight.Bold), color = gold.ink)
    }
}

@Composable
fun CountPill(modifier: Modifier, tone: ToneColors, says: String, onClick: (() -> Unit)? = null, content: @Composable RowScope.() -> Unit) {
    Box(modifier.height(48.dp).then(if (onClick != null) Modifier.clickable(remember { MutableInteractionSource() }, ripple(bounded = false), onClick = onClick) else Modifier).semantics(mergeDescendants = true) { contentDescription = says }, contentAlignment = Alignment.Center) {
        Row(Modifier.height(36.dp).clip(CircleShape).background(tone.tile).padding(start = 10.dp, end = 13.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}

/** "3,000". */
fun grouped(n: Int): String = String.format(java.util.Locale.US, "%,d", n)

/** "+20" and a coin: what coming back after a miss pays. */
@Composable
fun BonusChip(coins: Int) {
    val gold = artTone("gold")
    Row(Modifier.height(20.dp).clip(CircleShape).background(gold.tile).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Text("+$coins", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = gold.ink)
        Coin(13.dp)
    }
}

/** A 40 dp pill in a row (Wait 5 min, + 5 min), 48 dp to touch. */
@Composable
fun RowPill(text: String, icon: ImageVector? = null, accent: Boolean = false, says: String = text, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val ink = if (accent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    Box(modifier.height(48.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier.height(40.dp).clip(CircleShape).background(if (accent) MaterialTheme.colorScheme.primaryContainer else Zen.track)
                .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 15.dp).semantics(mergeDescendants = true) { contentDescription = says },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (icon != null) Icon(icon, null, Modifier.size(17.dp), tint = ink)
            Text(text, style = HabitText.label, color = ink, maxLines = 1)
        }
    }
}

/** A value that opens its choices: 36 dp on the accent's wash with a chevron. */
@Composable
fun ValuePill(text: String, modifier: Modifier = Modifier, leading: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onPrimaryContainer
    Box(modifier.height(48.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier.height(36.dp).clip(RoundedCornerShape(11.dp)).background(MaterialTheme.colorScheme.primaryContainer).clickable(role = Role.Button, onClick = onClick)
                .padding(start = if (leading != null) 6.dp else 11.dp, end = 7.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            leading?.invoke()
            Text(text, style = HabitText.label, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(16.dp), tint = ink.copy(alpha = 0.7f))
        }
    }
}

/** One of the big buttons at the bottom of a page. */
@Composable
fun RowScope.FootButton(text: String, icon: ImageVector? = null, quiet: Boolean = false, coins: Int = 0, colors: androidx.compose.material3.ButtonColors? = null, onClick: () -> Unit) {
    Button(
        onClick = onClick, modifier = Modifier.weight(1f).height(56.dp), contentPadding = PaddingValues(horizontal = 12.dp),
        colors = colors ?: if (quiet) ButtonDefaults.buttonColors(containerColor = Zen.track, contentColor = MaterialTheme.colorScheme.onSurface) else ButtonDefaults.buttonColors(),
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, style = HabitText.name, color = LocalContentColor.current, maxLines = 1)
        if (coins > 0) { Spacer(Modifier.width(8.dp)); Text("+$coins", style = HabitText.name, color = LocalContentColor.current); Spacer(Modifier.width(4.dp)); Coin(18.dp) }
    }
}

/** Types an amount ("72.4 kg"). [clear] takes the day's amount away. */
@Composable
fun AmountDialog(title: String, unit: String, start: Double?, close: () -> Unit, clear: (() -> Unit)? = null, save: (Double) -> Unit) {
    var text by remember { mutableStateOf(start?.let(::fmtNumber).orEmpty()) }
    val value = text.trim().replace(',', '.').toDoubleOrNull()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    AlertDialog(
        onDismissRequest = close, title = { Text(title) },
        text = {
            OutlinedTextField(text, { text = it }, singleLine = true, suffix = { if (unit.isNotEmpty()) Text(unit) }, modifier = Modifier.fillMaxWidth().focusRequester(focus),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        },
        confirmButton = { TextButton(enabled = value != null && value > 0, onClick = { save(value!!); close() }) { Text("Save") } },
        dismissButton = {
            Row {
                if (clear != null) TextButton(onClick = { clear(); close() }) { Text("Clear") }
                TextButton(onClick = close) { Text("Cancel") }
            }
        },
    )
}

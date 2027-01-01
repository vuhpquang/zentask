package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.subs.AmountText
import com.vuhpquang.zentask.subs.DueState
import com.vuhpquang.zentask.subs.SubRow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

// Pieces shared by the subscription screens (canvas "Hướng C, vòng 2", 2027-01-01).

/** Dates are yyyyMMdd here, as in the core. */
internal fun stampOf(d: LocalDate): Int = d.year * 10_000 + d.monthValue * 100 + d.dayOfMonth
internal fun dayOf(stamp: Int): LocalDate = LocalDate.of(stamp / 10_000, stamp / 100 % 100, stamp % 100)

/** The tile of a subscription: its drawn icon, or its letter. [round] for people. */
@Composable
internal fun SubIcon(iconId: String?, letter: String, tone: String, size: Dp, modifier: Modifier = Modifier, round: Boolean = false) {
    if (iconId != null && iconId in HabitArt.data.icons) { HabitIcon(iconId, tone, size, modifier, round = round); return }
    val t = artTone(tone)
    Box(modifier.size(size).clip(if (round) CircleShape else RoundedCornerShape(size * HabitArt.TILE_RADIUS)).background(t.tile), contentAlignment = Alignment.Center) {
        PictureText(letter, size * LETTER, t.ink)
    }
}

/** A letter or a number that is part of a picture, so it doesn't grow with the text. */
@Composable
internal fun PictureText(text: String, size: Dp, color: Color) {
    val sp = with(LocalDensity.current) { size.toSp() }
    Text(text, fontSize = sp, lineHeight = sp * 1.2f, letterSpacing = 0.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1, softWrap = false)
}

@Composable
internal fun SubIcon(row: SubRow, size: Dp, modifier: Modifier = Modifier) = SubIcon(row.iconId, row.letter, row.tone, size, modifier)

private const val LETTER = 0.48f

/** What became of a date: a ring to press, what pays itself, paid, failed, left out. */
@Composable
internal fun SubMark(look: SubMarkLook, size: Dp = 24.dp) {
    val overdue = Zen.overdue
    when (look) {
        SubMarkLook.Ring -> Box(Modifier.size(size).border(2.dp, MaterialTheme.colorScheme.primary, CircleShape))
        SubMarkLook.Late -> Box(Modifier.size(size).border(2.dp, overdue, CircleShape))
        SubMarkLook.Repeat -> Icon(Icons.Outlined.Repeat, null, Modifier.size(size * 0.9f), tint = Zen.secondary)
        SubMarkLook.Paid -> CheckMark(CheckLook.Done, 1f, size = size)
        SubMarkLook.Failed -> Box(Modifier.size(size).border(2.dp, overdue, CircleShape), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Close, null, Modifier.size(size * 0.6f), tint = overdue) }
        SubMarkLook.Skipped -> Box(Modifier.size(size).border(2.dp, MaterialTheme.colorScheme.outline, CircleShape), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Remove, null, Modifier.size(size * 0.6f), tint = Zen.secondary) }
    }
}

internal enum class SubMarkLook { Ring, Late, Repeat, Paid, Failed, Skipped;
    companion object {
        /** A date in a list of payments; one that is still ahead shows how it will be paid. */
        fun of(state: DueState, byHand: Boolean): SubMarkLook = when (state) {
            DueState.PAID -> Paid
            DueState.FAILED -> Failed
            DueState.SKIPPED -> Skipped
            DueState.LATE -> Late
            DueState.DUE, DueState.COMING -> if (byHand) Ring else Repeat
        }
    }
}

/** Keeps an amount and its sign on one line. */
private const val NBSP = '\u00a0'

/** A name and the line under it: what matters in the text's colour (or the overdue one), the money quiet after it. */
@Composable
internal fun SubWords(name: String, line: String, money: String?, modifier: Modifier = Modifier, warn: Boolean = false) {
    val ink = if (warn) Zen.overdue else MaterialTheme.colorScheme.onSurface
    val quiet = Zen.secondary
    Column(modifier.padding(vertical = 6.dp)) {
        Text(name, style = HabitText.body, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(ink)) { append(line) }
                if (money != null) withStyle(SpanStyle(quiet)) { if (line.isNotEmpty()) append(" · "); append(money.replace(' ', NBSP)) }
            },
            style = HabitText.line,
        )
    }
}

/** The caption over a card of the page. */
@Composable
internal fun SubCaption(text: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().heightIn(min = 30.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** One row's part of a card (as [SubCard]) whose rows are laid out one by one, so that a long list stays light. */
@Composable
internal fun Modifier.cardPart(first: Boolean, last: Boolean): Modifier {
    val r = 16.dp
    val full = LocalPagePlace.current == PagePlace.Full
    val line = if (full) Zen.border else Color.Transparent
    return clip(RoundedCornerShape(topStart = if (first) r else 0.dp, topEnd = if (first) r else 0.dp, bottomStart = if (last) r else 0.dp, bottomEnd = if (last) r else 0.dp))
        .background(if (full) MaterialTheme.colorScheme.surfaceContainer else Zen.window)
        .drawWithContent {
            drawContent()
            val w = 1.dp.toPx()
            val corner = r.toPx()
            // The sides that go on in the next row lie outside of this one.
            val top = if (first) w / 2 else -2 * corner
            val bottom = size.height + if (last) -w / 2 else 2 * corner
            drawRoundRect(line, Offset(w / 2, top), Size(size.width - w, bottom - top), CornerRadius(corner - w / 2), style = Stroke(w))
        }
}

/** A card of the details: white on the page, the window's colour where the page itself is white. */
@Composable
internal fun SubCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    if (LocalPagePlace.current == PagePlace.Full) HabitCard(modifier, content = content)
    else Column(modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Zen.window), content = content)

/** A 40 dp answer as wide as its place, 48 dp to touch. */
@Composable
internal fun WidePill(text: String, modifier: Modifier = Modifier, accent: Boolean = false, onClick: () -> Unit) {
    Box(modifier.heightIn(min = 48.dp).clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Box(
            Modifier.fillMaxWidth().heightIn(min = 40.dp).clip(CircleShape).background(if (accent) MaterialTheme.colorScheme.primaryContainer else Zen.track).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) { Text(text, style = HabitText.label, color = if (accent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center) }
    }
}

/** A row of the details: what it is, and a quiet value at the end. */
@Composable
internal fun SubFact(icon: ImageVector, text: String, value: String? = null, more: Boolean = false, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(start = 16.dp, end = if (more) 8.dp else 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = Zen.secondary)
        Spacer(Modifier.width(16.dp))
        Text(text, style = HabitText.body, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        if (value != null) Text(value, style = HabitText.line, color = Zen.secondary, modifier = Modifier.padding(start = 12.dp))
        if (more) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Zen.secondary)
    }
}

/** A value of a form with its name over it; washed once it says something of its own. */
@Composable
internal fun SubTile(icon: ImageVector, label: String, value: String, modifier: Modifier = Modifier, washed: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier.heightIn(min = 58.dp).clip(shape).background(if (washed) Zen.selected else MaterialTheme.colorScheme.surfaceContainer).border(1.dp, Zen.border, shape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = if (washed) MaterialTheme.colorScheme.onPrimaryContainer else Zen.secondary)
        Spacer(Modifier.width(10.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Normal, color = Zen.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** What a tile needs beside its words, and the words ("Wed 20 Jan") at the normal size. */
private val TILE_FRAME = 54.dp
private val TILE_WORDS = 78.dp

/** Tiles beside each other, as many as fit with their words whole. */
@Composable
internal fun SubTiles(tiles: List<@Composable (Modifier) -> Unit>, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = ((maxWidth + 8.dp) / (TILE_FRAME + TILE_WORDS * LocalDensity.current.fontScale + 8.dp)).toInt().coerceIn(1, 3)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (line in tiles.chunked(columns)) Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (t in line) t(Modifier.weight(1f).fillMaxHeight())
                repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** A question in the middle of the window. */
@Composable
internal fun SubDialog(close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(16.dp).widthIn(max = 420.dp).imePadding(), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        }
    }
}

/** Its two answers; the quiet one first. */
@Composable
internal fun SubAnswers(no: String, yes: String, enabled: Boolean = true, close: () -> Unit, act: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = close) { Text(no, style = HabitText.label) }
        Button(onClick = act, enabled = enabled, contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)) { Text(yes, style = HabitText.label) }
    }
}

/** Picks a day from [from] to [to] (yyyyMMdd, null = open). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SubDayDialog(start: Int, from: Int? = null, to: Int? = null, close: () -> Unit, pick: (Int) -> Unit) {
    fun at(millis: Long) = stampOf(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate())
    val days = remember(from, to) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean = at(utcTimeMillis).let { (from == null || it >= from) && (to == null || it <= to) }
        }
    }
    val state = rememberDatePickerState(initialSelectedDateMillis = dayOf(start).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), selectableDates = days)
    DatePickerDialog(
        onDismissRequest = close,
        confirmButton = { TextButton(enabled = state.selectedDateMillis != null, onClick = { state.selectedDateMillis?.let { pick(at(it)) }; close() }) { Text("OK") } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
    ) { DatePicker(state) }
}

/** An amount in the picked currency. Empty = none. */
@Composable
internal fun AmountField(app: ZenApp, text: String, modifier: Modifier = Modifier, label: String? = null, wrong: Boolean = false, none: String = "None", change: (String) -> Unit) {
    val sign = remember { app.core.subscriptions.run { currency()?.let { currencyOf(it).sign } }.orEmpty() }
    OutlinedTextField(
        text, { if (it.length <= AmountText.MAX_LENGTH) change(it) }, modifier.fillMaxWidth(), singleLine = true, isError = wrong,
        label = label?.let { { Text(it) } }, placeholder = { Text(none) }, suffix = { Text(sign) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

/** What [text] in an amount field says: [ok] false = not an amount; [value] null = none. [was] untouched stays as it is. */
internal class TypedAmount(val ok: Boolean, val value: Long?) {
    companion object {
        fun of(text: String, was: Long?, read: (String, Long?) -> Long?): TypedAmount =
            if (text.isBlank()) TypedAmount(true, null) else read(text, was).let { TypedAmount(it != null, it) }
    }
}

/** A choice in a menu, checked when it is the one. */
@Composable
internal fun ChoiceItem(text: String, on: Boolean = false, icon: ImageVector? = null, leading: (@Composable () -> Unit)? = null, pick: () -> Unit) = DropdownMenuItem(
    text = { Text(text, style = HabitText.body) }, onClick = pick,
    leadingIcon = leading ?: icon?.let { { Icon(it, null, Modifier.size(20.dp), tint = Zen.secondary) } },
    trailingIcon = if (on) ({ Icon(Icons.Filled.Check, "Chosen", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary) }) else null,
)

/** Says what was done, with Undo where it can be taken back. */
internal fun interface Say { fun say(text: String, undo: (() -> Unit)?) }

/** In a wide window the window's own message bar says it, so it outlives the page; on a phone [snackbar] does. */
@Composable
internal fun rememberSay(snackbar: SnackbarHostState): Say {
    val desk = LocalDesk.current
    val scope = rememberCoroutineScope()
    return remember(desk, snackbar) {
        Say { text, undo ->
            when {
                undo != null && desk != null -> desk.say(text, undo)
                undo != null -> scope.launch { if (snackbar.undo(text)) undo() }
                else -> scope.launch { (desk?.snackbar ?: snackbar).run { currentSnackbarData?.dismiss(); showSnackbar(text) } }
            }
        }
    }
}

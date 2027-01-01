package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.model.PayCard
import com.vuhpquang.zentask.model.SubTerm
import com.vuhpquang.zentask.subs.AmountText
import com.vuhpquang.zentask.subs.SubLook
import com.vuhpquang.zentask.subs.SubText

// The values of a subscription as tiles, for the add card, the editor and "Renew". Each one opens its own choices.

/** "260,000 ₫"; null without an amount. */
internal fun ZenApp.amountText(amount: Long?): String? = core.subscriptions.currency()?.let { c -> amount?.let { AmountText.show(it, c) } }

/** The same to be typed over: "260,000". */
internal fun ZenApp.amountTyped(amount: Long?): String = core.subscriptions.currency()?.let { c -> amount?.let { AmountText.number(it, c) } }.orEmpty()

internal fun ZenApp.typedAmount(text: String, was: Long? = null): TypedAmount = TypedAmount.of(text, was, core.subscriptions::amount)

/** "14 Jan". */
internal fun ZenApp.dayShort(stamp: Int): String = Stamp.date(core.subscriptions.today())?.let { SubText.day(stamp, it) }.orEmpty()

/** "Month", "3 months". */
internal fun everyText(every: Int, unit: String): String = SubText.every(every, unit).removePrefix("Every ").replaceFirstChar { it.uppercase() }

@Composable
internal fun DateTile(app: ZenApp, label: String, stamp: Int?, modifier: Modifier, washed: Boolean = false, icon: ImageVector = Icons.Outlined.CalendarMonth, from: Int? = null, to: Int? = null, none: String = "No date", pick: (Int) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    SubTile(icon, label, stamp?.let(app.core.subscriptions::dayText) ?: none, modifier, washed) { open = true }
    if (open) SubDayDialog(stamp ?: app.core.subscriptions.today(), from, to, { open = false }, pick)
}

private val EVERY = listOf(1 to SubTerm.WEEK, 1 to SubTerm.MONTH, 3 to SubTerm.MONTH, 6 to SubTerm.MONTH, 1 to SubTerm.YEAR)

@Composable
internal fun EveryTile(every: Int, unit: String, modifier: Modifier, washed: Boolean = false, pick: (Int, String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var typing by rememberSaveable { mutableStateOf(false) }
    Box(modifier) {
        SubTile(Icons.Outlined.Schedule, "Every", everyText(every, unit), Modifier.fillMaxSize(), washed) { open = true }
        DropdownMenu(open, { open = false }) {
            for ((n, u) in EVERY) ChoiceItem(everyText(n, u), n == every && u == unit) { open = false; pick(n, u) }
            ChoiceItem(if (every to unit in EVERY) "Another…" else everyText(every, unit), every to unit !in EVERY) { open = false; typing = true }
        }
    }
    if (typing) EveryDialog(every, unit, { typing = false }, pick)
}

/** Any number of days, weeks, months or years. */
@Composable
private fun EveryDialog(every: Int, unit: String, close: () -> Unit, pick: (Int, String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("$every") }
    var kind by rememberSaveable { mutableStateOf(unit) }
    val n = text.trim().toIntOrNull()?.takeIf { it in 1..MAX_EVERY }
    SubDialog(close) {
        Text("Every", style = HabitText.section)
        OutlinedTextField(text, { text = it.take(3) }, Modifier.fillMaxWidth(), singleLine = true, isError = n == null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        Segments(listOf(Triple(SubTerm.DAY, "Days", null), Triple(SubTerm.WEEK, "Weeks", null), Triple(SubTerm.MONTH, "Months", null), Triple(SubTerm.YEAR, "Years", null)), kind) { kind = it }
        SubAnswers("Cancel", "Set", n != null, close) { pick(n!!, kind); close() }
    }
}

private const val MAX_EVERY = 366

@Composable
internal fun PaysTile(pays: String, modifier: Modifier, washed: Boolean = false, pick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        SubTile(Icons.Outlined.Repeat, "Pays", if (pays == SubTerm.HAND) "By hand" else "Itself", Modifier.fillMaxSize(), washed) { open = true }
        DropdownMenu(open, { open = false }) {
            ChoiceItem("Itself", pays != SubTerm.HAND) { open = false; pick(SubTerm.AUTO) }
            ChoiceItem("By hand", pays == SubTerm.HAND) { open = false; pick(SubTerm.HAND) }
        }
    }
}

@Composable
internal fun CardTile(app: ZenApp, cardId: String?, modifier: Modifier, washed: Boolean = false, edit: (() -> Unit)? = null, pick: (String?) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val card = remember(cardId, open) { cardId?.let { id -> app.core.subscriptions.cards().firstOrNull { it.id == id } } }
    SubTile(Icons.Outlined.CreditCard, "Paid with", card?.name ?: "None", modifier, washed) { open = true }
    if (open) CardDialog(app, "Paid with", card?.id, { open = false }, edit) { pick(it); open = false }
}

/** [question] stands over an empty field where an amount in another currency was typed. */
@Composable
internal fun PriceTile(app: ZenApp, amount: Long?, modifier: Modifier, washed: Boolean = false, question: String? = null, label: String = "Price", pick: (Long?) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    SubTile(Icons.Outlined.Sell, label, app.amountText(amount) ?: "None", modifier, washed) { open = true }
    if (open) AmountQuestion(app, question ?: label, amount, { open = false }) { pick(it); open = false; null }
}

/** One amount. [save] says why not, or null when it was taken. */
@Composable
internal fun AmountQuestion(app: ZenApp, title: String, start: Long?, close: () -> Unit, save: (Long?) -> String?) {
    var text by rememberSaveable { mutableStateOf(app.amountTyped(start)) }
    var refused by remember { mutableStateOf<String?>(null) }
    val typed = app.typedAmount(text, start)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    SubDialog(close) {
        Text(title, style = HabitText.section)
        AmountField(app, text, Modifier.focusRequester(focus), wrong = !typed.ok) { text = it; refused = null }
        Refused(refused ?: if (typed.ok) null else app.amountHelp())
        SubAnswers("Cancel", "Save", typed.ok, close) { refused = save(typed.value) }
    }
}

/** "An amount like 260,000 ₫". */
internal fun ZenApp.amountHelp(): String = "An amount like ${amountText(SAMPLE)}"
private const val SAMPLE = 260_000L * AmountText.ONE

/** Why something wasn't taken. */
@Composable
internal fun Refused(text: String?) { if (text != null) Text(text, style = HabitText.line, color = Zen.overdue) }

// MARK: Cards

/** Which card, wallet or bank; a new one is a name. [without] can't be picked. */
@Composable
internal fun CardDialog(app: ZenApp, title: String, picked: String?, close: () -> Unit, edit: (() -> Unit)? = null, without: String? = null, none: Boolean = true, pick: (String?) -> Unit) {
    var cards by remember { mutableStateOf(app.core.subscriptions.cards().filter { it.id != without }) }
    var typing by rememberSaveable { mutableStateOf(cards.isEmpty()) }
    SubDialog(close) {
        Text(title, style = HabitText.section)
        Column {
            for (c in cards) PickRow(c.name, c.id == picked, { HabitIcon("card", SubLook.tone(c.tone, c.name), 32.dp) }) { pick(c.id) }
            if (none && cards.isNotEmpty()) PickRow("None", picked == null, { Spacer(Modifier.size(32.dp)) }) { pick(null) }
            if (!typing) PickRow("Add a card", false, { Icon(Icons.Filled.Add, null, Modifier.size(24.dp).padding(2.dp), tint = Zen.secondary) }) { typing = true }
        }
        if (typing) CardField(app) { c -> cards = app.core.subscriptions.cards().filter { it.id != without }; typing = false; pick(c.id) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = close) { Text("Cancel", style = HabitText.label) }
            if (edit != null && cards.isNotEmpty()) TextButton(onClick = { close(); edit() }) {
                Icon(Icons.Outlined.Edit, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Edit cards", style = HabitText.label)
            }
        }
    }
}

/** A new card by its name; a number is refused. */
@Composable
internal fun CardField(app: ZenApp, added: (PayCard) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var refused by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun add() {
        if (name.isBlank()) return
        refused = SubOps.refused { added(app.core.subscriptions.actions.addCard(name, null, null)) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            name, { name = it; refused = null }, Modifier.weight(1f).focusRequester(focus), singleLine = true, isError = refused != null, label = { Text("Card, wallet or bank") },
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { add() },
        )
        TextButton(onClick = ::add, enabled = name.isNotBlank(), modifier = Modifier.padding(start = 8.dp)) { Text("Add", style = HabitText.label) }
    }
    Refused(refused)
}

/** One choice in a dialog. */
@Composable
internal fun PickRow(text: String, on: Boolean, leading: (@Composable () -> Unit)? = null, pick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = pick).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (leading != null) { Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) { leading() }; Spacer(Modifier.width(12.dp)) }
        Text(text, style = HabitText.body, modifier = Modifier.weight(1f))
        if (on) Icon(Icons.Filled.Check, "Chosen", tint = MaterialTheme.colorScheme.primary)
    }
}

/** A few choices, one of them on. */
@Composable
internal fun <T> ChoiceDialog(title: String, options: List<Pair<T, String>>, on: T, close: () -> Unit, pick: (T) -> Unit) = SubDialog(close) {
    Text(title, style = HabitText.section)
    Column { for ((value, text) in options) PickRow(text, value == on) { pick(value); close() } }
    TextButton(onClick = close) { Text("Cancel", style = HabitText.label) }
}

/** "1 day before, 9:00" as its two parts; [off] adds "Off" (then [save] gets null). */
@Composable
internal fun LeadDialog(title: String, days: Int, minutes: Int, off: Boolean, close: () -> Unit, save: (Int?, Int) -> Unit) {
    var lead by rememberSaveable { mutableStateOf(days) }
    var at by rememberSaveable { mutableStateOf(minutes) }
    var clock by rememberSaveable { mutableStateOf(false) }
    if (clock) TimeDialog(title, at, { clock = false }) { at = it }
    SubDialog(close) {
        Text(title, style = HabitText.section)
        Column {
            if (off) PickRow("Off", lead < 0) { lead = -1 }
            for (d in (LEADS + days.coerceAtLeast(0)).distinct().sorted()) PickRow(SubText.lead(d), lead == d) { lead = d }
        }
        if (lead >= 0) SubTile(Icons.Outlined.Schedule, "Time", SubText.clock(at), Modifier.fillMaxWidth()) { clock = true }
        SubAnswers("Cancel", "Save", close = close) { save(lead.takeIf { it >= 0 }, at); close() }
    }
}

/** How many days before something the owner can be told. */
internal val LEADS = listOf(0, 1, 2, 3, 7)

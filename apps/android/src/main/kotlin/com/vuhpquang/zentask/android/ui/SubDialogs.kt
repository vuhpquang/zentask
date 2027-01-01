package com.vuhpquang.zentask.android.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.PersonRemove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.Telemetry
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.model.SubTerm
import com.vuhpquang.zentask.notify.NotificationPlanner
import com.vuhpquang.zentask.subs.DueState
import com.vuhpquang.zentask.subs.SubDetails
import com.vuhpquang.zentask.subs.SubLook
import com.vuhpquang.zentask.subs.SubText
import com.vuhpquang.zentask.subs.SubUsage

/** The question that is open on a page, as text, so that it is still open after the process was gone. */
internal object SubAsk {
    /** [amount] = the amount is what will be changed. */
    fun pay(id: String, due: Int, amount: Boolean = false) = "pay:$id:$due" + if (amount) ":amount" else ""
    fun move(cardId: String) = "move:$cardId"
    fun renew(id: String) = "renew:$id"
    fun usable(id: String) = "usable:$id"
    fun next(id: String) = "next:$id"
    fun remind(id: String) = "remind:$id"
    fun asked(id: String) = "asked:$id"
    fun payWith(id: String) = "payWith:$id"
    fun price(id: String) = "price:$id"
    fun addPerson(id: String) = "addPerson:$id"
    fun person(id: String, personId: String) = "person:$id:$personId"
    fun delete(id: String) = "delete:$id"
}

/** Shows the question [ask]. [next] gets the one after it, null = closed. [deleted]: what the page was about is gone. */
@Composable
internal fun SubAskHost(app: ZenApp, ops: SubOps, ask: String, openCards: () -> Unit, deleted: () -> Unit = {}, next: (String?) -> Unit) = key(ask) {
    val close = { next(null) }
    val parts = ask.split(':')
    val id = parts.getOrElse(1) { "" }
    val subs = app.core.subscriptions
    val today = subs.today()
    when (parts[0]) {
        "pay" -> PaymentDialog(app, ops, id, parts.getOrNull(2)?.toIntOrNull() ?: 0, parts.getOrNull(3) == "amount", close)
        "move" -> {
            val card = remember { subs.cards().firstOrNull { it.id == id } }
            val count = remember { subs.board().cards.firstOrNull { it.card.id == id }?.toMove?.size ?: 0 }
            if (card == null) Gone(close)
            else CardDialog(app, "Move $count to", null, close, openCards, without = id, none = false) { to -> subs.cards().firstOrNull { it.id == to }?.let { ops.moveCard(card, it) }; close() }
        }
        "renew" -> RenewDialog(app, ops, id, close)
        "usable" -> SubDayDialog(subs.sub(id)?.usableUntil ?: today, close = close) { ops.run { subs.actions.usableUntil(id, it) } }
        "next" -> {
            val s = remember { subs.schedule(id) }
            val plan = s?.plan
            if (s == null || plan == null) Gone(close)
            else SubDayDialog(s.next()?.due ?: today, from = today, close = close) { ops.run { if (s.trial) subs.actions.moveTrial(id, it) else subs.actions.moveNext(id, plan, it) } }
        }
        "remind" -> {
            val (days, minutes) = remember { (subs.sub(id)?.trialRemind ?: subs.prefs().trialRemind).let(NotificationPlanner::parseCountdownReminder) ?: (1 to 9 * 60) }
            LeadDialog("Remind me", days, minutes, off = false, close) { d, at -> ops.edit(id) { it.copy(trialRemind = NotificationPlanner.countdownReminder(d ?: 0, at)) } }
        }
        "asked" -> ChoiceDialog("Still using it?", listOf<Pair<Int?, String>>(null to "As in Settings") + ASK_MONTHS.map { it to SubText.asked(it) }, subs.sub(id)?.askEvery, close) { months -> ops.edit(id) { it.copy(askEvery = months) } }
        "payWith" -> CardDialog(app, "Paid with", subs.sub(id)?.cardId, close, openCards) { card -> ops.edit(id) { it.copy(cardId = card) }; close() }
        "price" -> AmountQuestion(app, "Price", subs.schedule(id)?.plan?.amount, close) { amount -> ops.setPrice(id, amount).also { if (it == null) close() } }
        "addPerson" -> PersonDialog(app, ops, id, null, close)
        "person" -> PersonDialog(app, ops, id, parts.getOrNull(2), close)
        "delete" -> {
            val d = remember { subs.details(id) }
            if (d == null) Gone(close)
            else Confirm("Delete ${d.row.sub.name}?", goesWith(d), "Delete", onConfirm = { close(); subs.actions.delete(id); deleted() }, onDismiss = close)
        }
        else -> Gone(close)
    }
}

/** What the question was about isn't there any more. */
@Composable
private fun Gone(close: () -> Unit) = LaunchedEffect(Unit) { close() }

/** How often "Still using it?" can come; 0 = never. */
internal val ASK_MONTHS = listOf(0, 1, 2, 3, 6, 12)

/** "Deleted on every device, with its 35 payments, 3 prices and 2 people." */
internal fun goesWith(d: SubDetails): String = goesWith(d.payments.size, d.prices.size, d.people.size)

internal fun goesWith(payments: Int, prices: Int, people: Int): String {
    fun count(n: Int, one: String, many: String) = if (n == 0) null else if (n == 1) "1 $one" else "$n $many"
    val parts = listOfNotNull(count(payments, "payment", "payments"), count(prices, "price", "prices"), count(people, "person", "people"))
    return "Deleted on every device" + when (parts.size) { 0 -> "."; 1 -> ", with its ${parts[0]}."; else -> ", with its ${parts.dropLast(1).joinToString(", ")} and ${parts.last()}." }
}

// MARK: A payment

/** One date put right (board C2PayFix): paid, failed or left out; when, with what, how much. */
@Composable
private fun PaymentDialog(app: ZenApp, ops: SubOps, id: String, due: Int, onAmount: Boolean, close: () -> Unit) {
    val subs = app.core.subscriptions
    val schedule = remember { subs.schedule(id) }
    val d = remember { schedule?.on(due) }
    if (schedule == null || d == null) { Gone(close); return }
    val today = subs.today()
    var state by rememberSaveable { mutableStateOf(when (d.state) { DueState.FAILED -> "failed"; DueState.SKIPPED -> "skip"; else -> "paid" }) }
    var paidOn by rememberSaveable { mutableStateOf(d.paidOn ?: if (d.plan.byHand) today else minOf(due, today)) }
    var cardId by rememberSaveable { mutableStateOf(d.cardId ?: schedule.sub.cardId) }
    var text by rememberSaveable { mutableStateOf(app.amountTyped(d.amount)) }
    var refused by remember { mutableStateOf<String?>(null) }
    val typed = app.typedAmount(text, d.amount)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (onAmount) runCatching { focus.requestFocus() } }
    SubDialog(close) {
        Text("${schedule.sub.name}, ${app.dayShort(due)}", style = HabitText.section)
        // A charge that is still ahead can't have failed yet.
        Segments(listOfNotNull(Triple("paid", "Paid", null), if (due <= today) Triple("failed", "Failed", null) else null, Triple("skip", "Skip", null)), state) { state = it }
        if (state == "paid") {
            SubTiles(listOf(
                { m -> DateTile(app, "Paid on", paidOn, m, washed = true, to = today) { paidOn = it } },
                { m -> CardTile(app, cardId, m, washed = cardId != null) { cardId = it } },
            ), least = 130.dp)
            AmountField(app, text, Modifier.focusRequester(focus), "Amount", !typed.ok) { text = it; refused = null }
            Refused(refused ?: if (typed.ok) null else app.amountHelp())
        }
        SubAnswers("Cancel", "Save", state != "paid" || typed.ok, close) {
            when (state) {
                "failed" -> { ops.failed(id, due); close() }
                "skip" -> { ops.skip(id, due); close() }
                // The usual card isn't written down, so that it stays "the usual one".
                else -> { refused = ops.correct(id, due, paidOn, typed.value, cardId.takeIf { it != schedule.sub.cardId || d.cardId != null }); if (refused == null) close() }
            }
        }
    }
}

// MARK: Renew

@Composable
private fun RenewDialog(app: ZenApp, ops: SubOps, id: String, close: () -> Unit) {
    val subs = app.core.subscriptions
    val fields = remember { subs.actions.fields(id) }
    if (fields == null) { Gone(close); return }
    val today = subs.today()
    var from by rememberSaveable { mutableStateOf(maxOf(today, fields.sub.usableUntil ?: today)) }
    var every by rememberSaveable { mutableStateOf(fields.plan.every) }
    var unit by rememberSaveable { mutableStateOf(fields.plan.unit) }
    var pays by rememberSaveable { mutableStateOf(fields.plan.pays) }
    var amount by rememberSaveable { mutableStateOf(fields.plan.amount) }
    var refused by remember { mutableStateOf<String?>(null) }
    SubDialog(close) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val sub = fields.sub
            SubIcon(SubLook.icon(sub.iconId, sub.name), SubLook.letter(sub.name), SubLook.tone(sub.tone, sub.name), 40.dp)
            Spacer(Modifier.width(12.dp))
            Text("Renew ${sub.name}", style = HabitText.section)
        }
        SubTiles(listOf(
            { m -> DateTile(app, "From", from, m, washed = true, from = today) { from = it } },
            { m -> EveryTile(every, unit, m) { n, u -> every = n; unit = u } },
            { m -> PaysTile(pays, m) { pays = it } },
            { m -> PriceTile(app, amount, m) { amount = it } },
        ), least = 130.dp)
        Refused(refused)
        SubAnswers("Cancel", "Renew", close = close) {
            // Another period counts its days from the new start.
            val same = every == fields.plan.every && unit == fields.plan.unit
            refused = ops.renew(id, from, fields.plan.copy(amount = amount, every = every, unit = unit, pays = pays, counts = if (pays == SubTerm.HAND) fields.plan.counts else SubTerm.DUE, day = if (same) fields.plan.day else 0))
            if (refused == null) close()
        }
    }
}

// MARK: People

/** A new person, or [personId]: their name, their part and until when they have paid. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PersonDialog(app: ZenApp, ops: SubOps, id: String, personId: String?, close: () -> Unit) {
    val subs = app.core.subscriptions
    val p = remember { personId?.let { pid -> subs.details(id)?.people?.firstOrNull { it.person.id == pid }?.person } }
    if (personId != null && p == null) { Gone(close); return }
    var name by rememberSaveable { mutableStateOf(p?.name.orEmpty()) }
    var text by rememberSaveable { mutableStateOf(app.amountTyped(p?.part)) }
    var paidTo by rememberSaveable { mutableStateOf(p?.paidUntil) }
    var removing by rememberSaveable { mutableStateOf(false) }
    var refused by remember { mutableStateOf<String?>(null) }
    val part = app.typedAmount(text, p?.part)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (p == null) runCatching { focus.requestFocus() } }
    if (removing && p != null) {
        Confirm("Remove ${p.name}?", "What they have paid goes with them.", "Remove", onConfirm = { close(); subs.actions.removePerson(p.id) }, onDismiss = { removing = false })
        return
    }
    fun save() {
        if (name.isBlank() || !part.ok) return
        refused = SubOps.refused { if (p == null) subs.actions.addPerson(id, name, part.value) else subs.actions.updatePerson(p, name, part.value, paidTo) }
        if (refused == null) close()
    }
    SubDialog(close) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (p == null) "Add a person" else p.name, style = HabitText.section, modifier = Modifier.weight(1f))
            if (p != null) IconButton(onClick = { removing = true }) { Icon(Icons.Outlined.PersonRemove, "Remove ${p.name}", tint = Zen.secondary) }
        }
        OutlinedTextField(
            name, { name = it; refused = null }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true, label = { Text("Name") },
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { save() },
        )
        AmountField(app, text, label = "Part", wrong = !part.ok, none = "Equal") { text = it; refused = null }
        if (p != null) {
            DateTile(app, "Paid to", paidTo, Modifier.fillMaxWidth(), washed = paidTo != null, none = "Nothing yet") { paidTo = it }
            SubCaption("Paid ahead")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (months in AHEAD) RowPill(if (months == 1) "1 month" else "$months months") { close(); ops.personPaid(p, months) }
            }
        }
        Refused(refused ?: if (part.ok) null else app.amountHelp())
        SubAnswers("Cancel", if (p == null) "Add" else "Save", name.isNotBlank() && part.ok, close, ::save)
    }
}

private val AHEAD = listOf(1, 3, 6, 12)

// MARK: Cancel

/**
 * "Cancel…" (board C2Cancel), over whatever page it was asked on, also from a notification: first on the service's own page, then until
 * when it can still be used. Leaving for the browser and coming back finds it where it was.
 */
@Composable
internal fun SubCancelHost(app: ZenApp) {
    val asked by app.subCancel.collectAsState()
    var id by rememberSaveable { mutableStateOf<String?>(null) }
    var opened by rememberSaveable { mutableStateOf(false) }
    var until by rememberSaveable { mutableStateOf<Int?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val say = rememberSay(snackbar)
    LaunchedEffect(asked) {
        if (asked == null) return@LaunchedEffect
        id = asked; opened = false; until = null
        app.subCancel.value = null
        Telemetry.feature(SubUsage.CANCEL)
    }
    id?.let { CancelDialog(app, it, opened, { opened = true }, until, { d -> until = d }, close = { id = null }) { day -> SubOps(app, say).cancel(it, day); id = null } }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) { SnackbarHost(snackbar, Modifier.navigationBarsPadding().padding(bottom = 80.dp)) }
}

@Composable
private fun CancelDialog(app: ZenApp, id: String, opened: Boolean, open: () -> Unit, until: Int?, setUntil: (Int) -> Unit, close: () -> Unit, done: (Int) -> Unit) {
    val context = LocalContext.current
    val d = loaded(id) { Found(app.core.subscriptions.details(id)) } ?: return
    val details = d.details
    if (details == null || details.row.sub.cancelledOn != null) { Gone(close); return }
    val today = app.core.subscriptions.today()
    val day = until ?: details.trial?.ends ?: details.next ?: today
    val url = details.cancelUrl
    SubDialog(close) {
        Row(Modifier.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            SubIcon(details.row, 40.dp)
            Spacer(Modifier.width(12.dp))
            Text("Cancel ${details.row.sub.name}", style = HabitText.section)
        }
        if (url != null) CancelStep(1, opened, "Cancel on ${details.cancelHost}") { m ->
            RowPill("Open", Icons.AutoMirrored.Filled.OpenInNew, says = "Open ${details.cancelHost}", modifier = m) { if (browse(context, url)) open() }
        }
        CancelStep(if (url != null) 2 else 1, false, "Usable until") { m ->
            var picking by rememberSaveable { mutableStateOf(false) }
            RowPill(app.core.subscriptions.dayText(day), Icons.Outlined.CalendarMonth, modifier = m) { picking = true }
            if (picking) SubDayDialog(day, close = { picking = false }, pick = setUntil)
        }
        SubAnswers("Not yet", "I cancelled it", close = close) { done(day) }
    }
}

private class Found(val details: SubDetails?)

/** Its number (or a check), what to do, and the button for it; under the words when the text is large. */
@Composable
private fun CancelStep(number: Int, done: Boolean, text: String, button: @Composable (Modifier) -> Unit) {
    val under = LocalDensity.current.fontScale > 1.3f
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (done) CheckMark(CheckLook.Done, 1f, size = 26.dp)
            else Box(Modifier.size(26.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                Text("$number", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Text(text, style = HabitText.body, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f).padding(start = 12.dp))
            if (!under) button(Modifier.padding(start = 8.dp))
        }
        if (under) button(Modifier.padding(start = 38.dp))
    }
}

/** Opens a service's page in the browser; false when there is none. */
private fun browse(context: Context, url: String): Boolean = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
} catch (_: ActivityNotFoundException) { false }

// MARK: Another currency

/** The one thing to know before another currency: nothing is converted. */
@Composable
internal fun CurrencyChangeDialog(title: String, text: String, close: () -> Unit, change: () -> Unit) = AlertDialog(
    onDismissRequest = close, title = { Text(title) }, text = { Text(text) },
    confirmButton = { Button(onClick = change) { Text("Change") } },
    dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
)

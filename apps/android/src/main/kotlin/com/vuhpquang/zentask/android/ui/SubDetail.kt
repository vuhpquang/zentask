package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.subs.DueState
import com.vuhpquang.zentask.subs.SubDetails
import com.vuhpquang.zentask.subs.SubNeed
import com.vuhpquang.zentask.subs.SubPaymentRow
import com.vuhpquang.zentask.subs.SubPrice
import java.time.LocalDate

/** How many payments the details show; the rest is behind "All 35". */
private const val PAYMENTS = 3

/** What was read, so that "gone" can be told from "not read yet". */
private class Read(val details: SubDetails?)

@Composable
private fun read(app: ZenApp, id: String): Read? {
    val revision by app.revision.collectAsState()
    return loaded(revision, id, LocalDate.now()) { Read(app.core.subscriptions.details(id)) }?.takeIf { it.details == null || it.details.row.sub.id == id }
}

/** One subscription: the next date, who shares it, how to cancel it, its prices and payments. [column] = always there, beside the list. */
@Composable
internal fun SubDetailScreen(app: ZenApp, id: String, go: (String) -> Unit, openSettings: () -> Unit, close: () -> Unit, column: Boolean = false) {
    val read = read(app, id)
    val snackbar = remember { SnackbarHostState() }
    val say = rememberSay(snackbar)
    val ops = remember(say) { SubOps(app, say) }
    var ask by rememberSaveable(id) { mutableStateOf<String?>(null) }
    ask?.let { SubAskHost(app, ops, it, openCards = { go(SubPage.CARDS) }, deleted = { if (!column) close() }, next = { n -> ask = n }) }
    // Deleted here or on another device: there is nothing left to show.
    if (read != null && read.details == null && !column) LaunchedEffect(Unit) { close() }
    val d = read?.details
    // Also by id: in the column another subscription comes with an [ask] of its own.
    val taps = remember(ops, id) { SubTaps(ops, {}, { ask = it }, { app.subCancel.value = it }) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            @Composable fun actions() {
                if (d == null) return
                IconButton(onClick = { go(SubPage.edit(id)) }) { Icon(Icons.Outlined.Edit, "Edit") }
                MoreMenu(d, taps)
            }
            if (column) Row(Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(end = 4.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) { actions() }
            else PageBar("", close) { actions() }
        },
    ) { padding ->
        if (d == null) return@Scaffold
        key(id) {
            Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Header(d)
                Answers(d, taps)
                if (d.row.sub.cancelledOn == null) Facts(d, taps, { go(SubPage.edit(id)) }, openSettings)
                if (d.people.isNotEmpty()) People(d, taps)
                // Not twice: a question that is open has its own.
                if (d.row.sub.cancelledOn == null && !d.offersCancel) SubCard { SubFact(Icons.Outlined.Block, "Cancel…", d.cancelHost) { taps.cancel(id) } }
                Prices(d) { taps.ask(SubAsk.price(id)) }
                if (d.payments.isNotEmpty()) Payments(d, taps) { go(SubPage.payments(id)) }
                if (d.row.sub.note.isNotBlank()) Column {
                    SubCaption("Note")
                    SelectionContainer { Text(d.row.sub.note, style = HabitText.body, modifier = Modifier.padding(horizontal = 4.dp)) }
                }
            }
        }
    }
}

@Composable
private fun Header(d: SubDetails) {
    Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        SubIcon(d.row, 60.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(d.row.sub.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
            // Until when it is usable has its own row.
            Text(if (d.row.sub.cancelledOn == null) d.subtitle else "Cancelled", style = HabitText.line, color = Zen.secondary)
        }
    }
}

/** Its trial ends, or "Still using it?": [Answers] has the button to cancel. */
private val SubDetails.offersCancel: Boolean get() = open == null && (trial?.asks ?: (row.need == SubNeed.ASK))

/** What needs the owner now, or the way back after it was cancelled. */
@Composable
private fun Answers(d: SubDetails, taps: SubTaps) {
    val id = d.row.sub.id
    val trial = d.trial
    val due = d.row.due
    when {
        d.row.sub.cancelledOn != null -> {
            SubCard { SubFact(Icons.Outlined.CalendarMonth, d.row.line) { taps.ask(SubAsk.usable(id)) } }
            WidePill("Renew", Modifier.fillMaxWidth(), accent = true) { taps.ask(SubAsk.renew(id)) }
        }
        d.open != null && due != null -> Question(d.open!!, null, warn = true) {
            WidePill("Paid", Modifier.weight(1f), accent = true) { taps.ops.paid(id, due) }
            WidePill("Skip", Modifier.weight(1f)) { taps.ops.skip(id, due) }
        }
        trial != null -> Question(trial.title, trial.left, trial.part.toFloat(), change = { taps.ask(SubAsk.next(id)) }) {
            if (trial.asks) {
                WidePill("Keep", Modifier.weight(1f), accent = true) { taps.ops.keep(id) }
                WidePill("Cancel…", Modifier.weight(1f)) { taps.cancel(id) }
            }
        }
        d.row.need == SubNeed.ASK -> Question("Still using it?", null) {
            WidePill("Keep", Modifier.weight(1f), accent = true) { taps.ops.keep(id) }
            WidePill("Cancel…", Modifier.weight(1f)) { taps.cancel(id) }
        }
    }
}

@Composable
private fun Question(title: String, value: String?, part: Float? = null, warn: Boolean = false, change: (() -> Unit)? = null, answers: @Composable RowScope.() -> Unit) {
    SubCard {
        Column(Modifier.then(if (change != null) Modifier.clickable(onClickLabel = "Another date", onClick = change) else Modifier).padding(horizontal = 14.dp).padding(top = 14.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = HabitText.name, color = if (warn) Zen.overdue else MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                if (value != null) Text(value, style = HabitText.line, color = Zen.secondary, modifier = Modifier.padding(start = 12.dp))
            }
            if (part != null) Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Zen.track)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(part.coerceIn(0.03f, 1f)).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
            }
        }
        Row(Modifier.padding(horizontal = 14.dp).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), content = answers)
    }
}

@Composable
private fun Facts(d: SubDetails, taps: SubTaps, edit: () -> Unit, openSettings: () -> Unit) {
    val id = d.row.sub.id
    SubCard {
        if (d.trial == null) d.nextText?.let { SubFact(Icons.Outlined.CalendarMonth, it, d.nextAway) { taps.ask(SubAsk.next(id)) } }
        // A trial reminds by itself; the others all do as Settings says.
        d.remind?.let { SubFact(Icons.Outlined.NotificationsNone, it) { if (d.trial != null) taps.ask(SubAsk.remind(id)) else openSettings() } }
        if (d.trial != null) d.nextText?.let { SubFact(Icons.Outlined.Repeat, it, onClick = edit) }
        SubFact(Icons.Outlined.CreditCard, d.card?.name ?: "Add a card") { taps.ask(SubAsk.payWith(id)) }
        if (d.people.isEmpty()) SubFact(Icons.Outlined.Group, "Only me") { taps.ask(SubAsk.addPerson(id)) }
        if (d.trial == null) SubFact(Icons.AutoMirrored.Outlined.HelpOutline, "Still using it?", d.asked.replaceFirstChar { it.lowercase() }) { taps.ask(SubAsk.asked(id)) }
    }
}

@Composable
private fun People(d: SubDetails, taps: SubTaps) = Column {
    SubCaption(d.shared, Modifier.padding(bottom = 4.dp))
    SubCard {
        for (p in d.people) Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { taps.ask(SubAsk.person(d.row.sub.id, p.person.id)) }.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            SubIcon(null, p.letter, p.tone, 36.dp, round = true)
            Spacer(Modifier.width(14.dp))
            SubWords(p.person.name, p.status, p.owed, Modifier.weight(1f), warn = p.owes)
            if (p.owes) RowPill("Paid", accent = true, says = "${p.person.name} paid", modifier = Modifier.padding(start = 8.dp)) { taps.ops.personPaid(p.person) }
        }
    }
}

// MARK: Price

@Composable
private fun Prices(d: SubDetails, change: () -> Unit) {
    if (d.prices.isEmpty()) {
        if (d.row.sub.cancelledOn == null) SubCard { SubFact(Icons.Outlined.Sell, "Add a price", onClick = change) }
        return
    }
    val can = d.row.sub.cancelledOn == null
    Column(Modifier.clip(RoundedCornerShape(12.dp)).then(if (can) Modifier.clickable(onClickLabel = "Another price", onClick = change) else Modifier).semantics(mergeDescendants = true) {}) {
        SubCaption("Price") {
            (d.row.partText?.let { "my part $it" } ?: d.monthText?.let { "$it a month" })?.let { Text(it, style = HabitText.line, color = Zen.secondary) }
        }
        val only = d.prices.singleOrNull()
        if (only != null) Text("${only.text} ${if (only.ahead) "" else "since "}${only.since}", style = HabitText.body, color = Zen.secondary, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
        else Steps(d.prices)
    }
}

/** The price as steps, newest at the right; the one that counts now in the accent, one still ahead dashed. */
@Composable
private fun Steps(prices: List<SubPrice>) {
    val levels = remember(prices) { priceLevels(prices.map { it.amount }) }
    val now = prices.indexOfLast { !it.ahead }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
        val width = maxOf(maxWidth / prices.size, 100.dp * LocalDensity.current.fontScale)
        val quiet = MaterialTheme.colorScheme.outline
        val accent = MaterialTheme.colorScheme.primary
        Column(Modifier.horizontalScroll(rememberScrollState(Int.MAX_VALUE))) {
            Canvas(Modifier.width(width * prices.size).height(24.dp)) {
                val stroke = 2.dp.toPx()
                val step = size.width / prices.size
                fun y(i: Int) = (size.height - stroke) * (1 - levels[i]) + stroke / 2
                for (i in prices.indices) {
                    val path = Path().apply {
                        if (i > 0) { moveTo(step * i, y(i - 1)); lineTo(step * i, y(i)) } else moveTo(0f, y(0))
                        lineTo(step * (i + 1), y(i))
                    }
                    drawPath(path, if (i == now) accent else quiet, style = Stroke(stroke, join = StrokeJoin.Round, pathEffect = if (prices[i].ahead) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())) else null))
                }
            }
            Row(Modifier.padding(top = 6.dp)) {
                prices.forEachIndexed { i, p ->
                    Column(Modifier.width(width).padding(end = 8.dp)) {
                        Text(p.text, style = HabitText.line, fontWeight = FontWeight.Bold, color = if (i == now) MaterialTheme.colorScheme.onSurface else Zen.secondary)
                        Text(p.since, style = HabitText.line, color = Zen.secondary)
                    }
                }
            }
        }
    }
}

/** How high each step is, 0 to 1. All the same, or one: in the middle. */
internal fun priceLevels(amounts: List<Long>): List<Float> {
    val low = amounts.minOrNull() ?: 0
    val span = (amounts.maxOrNull() ?: 0) - low
    return amounts.map { if (span <= 0) 0.5f else ((it - low).toDouble() / span).toFloat() }
}

// MARK: Payments

@Composable
private fun Payments(d: SubDetails, taps: SubTaps, all: () -> Unit) = Column {
    SubCaption("Payments", Modifier.padding(bottom = 4.dp)) {
        if (d.payments.size > PAYMENTS) Text(
            "All ${d.payments.size}", style = HabitText.label, color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = all).padding(horizontal = 4.dp, vertical = 8.dp),
        )
    }
    SubCard { for (p in d.payments.take(PAYMENTS)) PaymentRow(p, d.row.byHand) { taps.ask(SubAsk.pay(d.row.sub.id, p.due)) } }
}

@Composable
private fun PaymentRow(p: SubPaymentRow, byHand: Boolean, modifier: Modifier = Modifier, open: () -> Unit) {
    val warn = p.state == DueState.FAILED || p.state == DueState.LATE
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = open).padding(start = 14.dp, end = 8.dp).semantics(mergeDescendants = true) { contentDescription = p.line }, verticalAlignment = Alignment.CenterVertically) {
        SubMark(SubMarkLook.of(p.state, byHand), 20.dp)
        Spacer(Modifier.width(16.dp))
        Text(p.day, style = HabitText.body, color = if (warn) Zen.overdue else MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        // The mark says paid or failed; only a date that was left out has no amount to show.
        (if (p.state == DueState.SKIPPED) p.line else p.amountText)?.let { Text(it, style = HabitText.line, color = Zen.secondary, modifier = Modifier.padding(horizontal = 8.dp)) }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Zen.secondary)
    }
}

/** Every date so far, newest first. */
@Composable
internal fun SubPaymentsScreen(app: ZenApp, id: String, close: () -> Unit) {
    val read = read(app, id)
    val snackbar = remember { SnackbarHostState() }
    val say = rememberSay(snackbar)
    val ops = remember(say) { SubOps(app, say) }
    var ask by rememberSaveable(id) { mutableStateOf<String?>(null) }
    ask?.let { SubAskHost(app, ops, it, openCards = {}, next = { n -> ask = n }) }
    if (read != null && read.details == null) LaunchedEffect(Unit) { close() }
    Scaffold(containerColor = MaterialTheme.colorScheme.background, snackbarHost = { SnackbarHost(snackbar) }, topBar = { PageBar(read?.details?.row?.sub?.name ?: "", close) }) { padding ->
        val d = read?.details ?: return@Scaffold
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = 32.dp)) {
            itemsIndexed(d.payments, { _, p -> p.due }) { i, p -> PaymentRow(p, d.row.byHand, Modifier.cardPart(i == 0, i == d.payments.lastIndex)) { ask = SubAsk.pay(id, p.due) } }
        }
    }
}

@Composable
private fun MoreMenu(d: SubDetails, taps: SubTaps) {
    var open by remember { mutableStateOf(false) }
    val id = d.row.sub.id
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, "More") }
        DropdownMenu(open, { open = false }) {
            if (d.row.sub.cancelledOn == null) {
                if (d.row.need == SubNeed.LATE && taps.ops.late(id).size > 1) ChoiceItem("Paid, all of them", icon = Icons.Outlined.DoneAll) { open = false; taps.ops.paidAll(id) }
                val next = d.next
                if (next != null && d.open == null && d.trial == null) {
                    ChoiceItem("Paid now", icon = Icons.Outlined.CheckCircle) { open = false; taps.ops.paid(id, next) }
                    ChoiceItem("Skip the next one", icon = Icons.Outlined.SkipNext) { open = false; taps.ops.skip(id, next) }
                }
                if (d.people.isNotEmpty()) ChoiceItem("Add a person", icon = Icons.Outlined.PersonAdd) { open = false; taps.ask(SubAsk.addPerson(id)) }
            }
            ChoiceItem("Delete…", icon = Icons.Outlined.Delete) { open = false; taps.ask(SubAsk.delete(id)) }
        }
    }
}

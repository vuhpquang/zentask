package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.model.PayCard
import com.vuhpquang.zentask.model.SubTerm
import com.vuhpquang.zentask.subs.SubLook
import com.vuhpquang.zentask.subs.SubServices
import com.vuhpquang.zentask.subs.SubText

/** Everything about one subscription that isn't a payment. A new price, period or date counts from the next date on. */
@Composable
internal fun SubEditorScreen(app: ZenApp, id: String, close: () -> Unit) {
    val subs = app.core.subscriptions
    val original = remember(id) { subs.actions.fields(id) }
    if (original == null) { LaunchedEffect(Unit) { close() }; return }
    val sub = original.sub
    val running = sub.cancelledOn == null
    var name by rememberSaveable { mutableStateOf(sub.name) }
    var iconId by rememberSaveable { mutableStateOf(sub.iconId) }
    var tone by rememberSaveable { mutableStateOf(sub.tone) }
    var next by rememberSaveable { mutableStateOf(original.next) }
    var every by rememberSaveable { mutableStateOf(original.plan.every) }
    var unit by rememberSaveable { mutableStateOf(original.plan.unit) }
    var pays by rememberSaveable { mutableStateOf(original.plan.pays) }
    var counts by rememberSaveable { mutableStateOf(original.plan.counts) }
    var amount by rememberSaveable { mutableStateOf(original.plan.amount) }
    var cardId by rememberSaveable { mutableStateOf(sub.cardId) }
    var url by rememberSaveable { mutableStateOf(sub.cancelUrl.orEmpty()) }
    var note by rememberSaveable { mutableStateOf(sub.note) }
    var icons by rememberSaveable { mutableStateOf(false) }
    var refused by remember { mutableStateOf<String?>(null) }
    val icon = SubLook.icon(iconId, name)
    val shownTone = SubLook.tone(tone, name)
    if (icons) IconSheet(icon, shownTone, { icons = false }, { tone = it }, letter = SubLook.letter(name)) { iconId = it; icons = false }
    fun save() {
        val same = every == original.plan.every && unit == original.plan.unit
        refused = SubOps.refused {
            subs.actions.save(original, original.copy(
                sub = sub.copy(name = name, iconId = iconId, tone = tone, note = note, cancelUrl = url.trim().ifEmpty { null }, cardId = cardId),
                plan = original.plan.copy(amount = amount, every = every, unit = unit, pays = pays, counts = if (pays == SubTerm.HAND) counts else SubTerm.DUE, day = if (same) original.plan.day else 0),
                next = next,
            ))
        }
        if (refused == null) close()
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { PageBar("Edit", close, making = true) { BarButton("Save", name.isNotBlank(), ::save) } },
    ) { padding ->
        Column(Modifier.padding(padding).imePadding().fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            refused?.let { Refused(it) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = "Icon and colour", role = Role.Button) { icons = true }) { SubIcon(icon, SubLook.letter(name), shownTone, 56.dp) }
                Spacer(Modifier.width(12.dp))
                OutlinedTextField(name, { name = it; refused = null }, Modifier.weight(1f), label = { Text("Name") }, singleLine = true, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words))
            }
            val today = subs.today()
            SubTiles(buildList<@Composable (Modifier) -> Unit> {
                if (running) {
                    add { m -> DateTile(app, if (original.trial) "Free until" else "Next", next, m, icon = if (original.trial) Icons.Outlined.Flag else Icons.Outlined.CalendarMonth, from = today) { next = it; refused = null } }
                    add { m -> EveryTile(every, unit, m) { n, u -> every = n; unit = u } }
                    add { m -> PaysTile(pays, m) { pays = it } }
                    if (pays == SubTerm.HAND) add { m -> CountsTile(counts, m) { counts = it } }
                    add { m -> PriceTile(app, amount, m) { amount = it } }
                }
                add { m -> CardTile(app, cardId, m) { cardId = it } }
            })
            OutlinedTextField(
                url, { url = it; refused = null }, Modifier.fillMaxWidth(), label = { Text("Cancel page") }, placeholder = { Text(SubServices.of(name)?.cancelUrl ?: "https://") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
            )
            OutlinedTextField(note, { note = it; refused = null }, Modifier.fillMaxWidth(), label = { Text("Note") }, minLines = 3, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences))
        }
    }
}

/** By hand: the next date comes a period after the due day, or after the day it was paid. */
@Composable
private fun CountsTile(counts: String, modifier: Modifier, pick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        SubTile(Icons.Outlined.Event, "Counts from", if (counts == SubTerm.PAID) "The day it is paid" else "The due day", Modifier.fillMaxSize()) { open = true }
        DropdownMenu(open, { open = false }) {
            ChoiceItem("The due day", counts != SubTerm.PAID) { open = false; pick(SubTerm.DUE) }
            ChoiceItem("The day it is paid", counts == SubTerm.PAID) { open = false; pick(SubTerm.PAID) }
        }
    }
}

// MARK: Cards

/** Cards, wallets and banks, by name only. */
@Composable
internal fun SubCardsScreen(app: ZenApp, close: () -> Unit) {
    val revision by app.revision.collectAsState()
    val cards = loaded(revision) { app.core.subscriptions.cards() }
    /** The card being edited; "" = a new one. */
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    editing?.let { id -> CardEditor(app, cards?.firstOrNull { it.id == id }) { editing = null } }
    AddButton("Add a card", shown = false, here = true) { editing = "" }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { PageBar("Cards", close) },
        floatingActionButton = { AddFab("Add a card") { editing = "" } },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = 96.dp)) {
            if (cards?.isEmpty() == true) item { Text("No cards yet", style = HabitText.body, color = Zen.secondary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp)) }
            itemsIndexed(cards.orEmpty(), { _, c -> c.id }) { i, c ->
                Row(Modifier.animateItem().cardPart(i == 0, i == cards!!.lastIndex).fillMaxWidth().heightIn(min = 56.dp).clickable { editing = c.id }.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    HabitIcon("card", SubLook.tone(c.tone, c.name), 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(c.name, style = HabitText.body, modifier = Modifier.weight(1f))
                    c.expires?.let { Text(SubText.month(it), style = HabitText.line, color = Zen.secondary) }
                }
            }
        }
    }
}

@Composable
private fun CardEditor(app: ZenApp, card: PayCard?, close: () -> Unit) {
    val actions = app.core.subscriptions.actions
    var name by rememberSaveable { mutableStateOf(card?.name.orEmpty()) }
    var tone by rememberSaveable { mutableStateOf(card?.tone) }
    var expires by rememberSaveable { mutableStateOf(card?.expires) }
    var month by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var refused by remember { mutableStateOf<String?>(null) }
    if (deleting && card != null) {
        Confirm("Delete ${card.name}?", "What is paid with it stays, without a card.", "Delete", onConfirm = { close(); actions.deleteCard(card.id) }, onDismiss = { deleting = false })
        return
    }
    if (month) MonthDialog(expires ?: (app.core.subscriptions.today() / 100), { month = false }) { expires = it; month = false }
    SubDialog(close) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HabitIcon("card", SubLook.tone(tone, name), 40.dp)
            Spacer(Modifier.width(12.dp))
            Text(if (card == null) "Add a card" else "Card", style = HabitText.section, modifier = Modifier.weight(1f))
            if (card != null) IconButton(onClick = { deleting = true }) { Icon(Icons.Outlined.Delete, "Delete ${card.name}", tint = Zen.secondary) }
        }
        OutlinedTextField(name, { name = it; refused = null }, Modifier.fillMaxWidth(), singleLine = true, isError = refused != null, label = { Text("Card, wallet or bank") }, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words))
        ToneDots(SubLook.tone(tone, name)) { tone = it }
        SubTile(Icons.Outlined.CalendarMonth, "Expires", expires?.let(SubText::month) ?: "Never", Modifier.fillMaxWidth()) { month = true }
        Refused(refused)
        SubAnswers("Cancel", if (card == null) "Add" else "Save", name.isNotBlank(), close) {
            refused = SubOps.refused { if (card == null) actions.addCard(name, tone, expires) else actions.updateCard(card, name, tone, expires, card.archived) }
            if (refused == null) close()
        }
    }
}

/** A month as it is printed on a card (yyyyMM); null = it doesn't expire. */
@Composable
private fun MonthDialog(start: Int, close: () -> Unit, pick: (Int?) -> Unit) {
    var year by rememberSaveable { mutableStateOf(start / 100) }
    SubDialog(close) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { year-- }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous year") }
            Text("$year", style = HabitText.section, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            IconButton(onClick = { year++ }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next year") }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (line in (1..12).chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (m in line) WidePill(SubText.month(year * 100 + m).substringBefore(' '), Modifier.weight(1f), accent = year * 100 + m == start) { pick(year * 100 + m) }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = close) { Text("Cancel", style = HabitText.label) }
            TextButton(onClick = { pick(null) }) { Text("Never", style = HabitText.label) }
        }
    }
}

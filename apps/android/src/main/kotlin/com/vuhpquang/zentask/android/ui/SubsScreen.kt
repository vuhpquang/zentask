package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.HighlightOff
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.Area
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.subs.SubBoard
import com.vuhpquang.zentask.subs.SubCardRow
import com.vuhpquang.zentask.subs.SubNeed
import com.vuhpquang.zentask.subs.SubRow
import com.vuhpquang.zentask.subs.SubServices
import com.vuhpquang.zentask.subs.SubSign
import java.time.LocalDate

/** From this width on a row has its buttons at its end, like on the Mac. */
private val INLINE = 520.dp

/** What the rows of the page can ask for. */
internal class SubTaps(val ops: SubOps, val open: (String) -> Unit, val ask: (String) -> Unit, val cancel: (String) -> Unit)

/** The Subs tab (canvas "Hướng C, vòng 2"): what needs the owner, the next seven days, later, cancelled, and the totals last. */
@Composable
fun SubsScreen(app: ZenApp, openSearch: () -> Unit, openSettings: () -> Unit, closeBeside: () -> Unit = {}, openPage: (String) -> Unit) {
    val revision by app.revision.collectAsState()
    clock() // the day can change while it is open
    val s = loaded(revision, LocalDate.now()) { app.core.subscriptions.board() }
    val room = LocalRoom.current
    val snackbar = remember { SnackbarHostState() }
    val say = rememberSay(snackbar)
    val ops = remember(say) { SubOps(app, say) }
    /** The open question ([SubAsk]), and the text the add card was opened with. */
    var ask by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf<String?>(null) }
    val list = rememberLazyListState()
    val open: (String) -> Unit = { if (room.panes) { app.view.subPick = it; app.subPicked.value = it; closeBeside() } else openPage(SubPage.one(it)) }
    val taps = remember(ops, room.panes) { SubTaps(ops, open, { ask = it }, { app.subCancel.value = it }) }
    ask?.let { SubAskHost(app, ops, it, openCards = { openPage(SubPage.CARDS) }, next = { n -> ask = n }) }
    adding?.let { start -> SubAddDialog(app, start, say, close = { adding = null }, openCards = { openPage(SubPage.CARDS) }) { if (room.panes) open(it) } }

    if (s != null && s.currency == null) { FirstCurrency(app); return }
    if (s != null) AddButton("New subscription", shown = false) { adding = "" }

    if (room.rail) {
        WideSubs(app, s, list, taps, { adding = it }, openSettings, openPage)
        return
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = { if (s != null && !s.isEmpty) AddFab("New subscription") { adding = "" } },
    ) { padding ->
        Column(Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize()) {
            Title("Subscriptions", Modifier.padding(start = 16.dp, end = 4.dp)) { PageMenu(openSearch, { openPage(SubPage.CARDS) }, openSettings) }
            when {
                s == null -> {}
                s.isEmpty -> Start(wide = false) { adding = it }
                else -> SubList(app, s, false, null, list, taps, PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp))
            }
        }
    }
}

@Composable
private fun Title(text: String, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = HabitText.title, modifier = Modifier.weight(1f).semantics { heading() })
        trailing()
    }
}

@Composable
private fun PageMenu(search: () -> Unit, cards: () -> Unit, settings: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, "More") }
        DropdownMenu(open, { open = false }) {
            ChoiceItem("Search", icon = Icons.Outlined.Search) { open = false; search() }
            ChoiceItem("Cards", icon = Icons.Outlined.CreditCard) { open = false; cards() }
            ChoiceItem("Settings", icon = Icons.Outlined.Settings) { open = false; settings() }
        }
    }
}

// MARK: Beside each other

@Composable
private fun WideSubs(app: ZenApp, s: SubBoard?, list: LazyListState, taps: SubTaps, add: (String) -> Unit, openSettings: () -> Unit, openPage: (String) -> Unit) {
    val room = LocalRoom.current
    val asked by app.subPicked.collectAsState()
    val shown = if (room.panes && s != null) s.all.let { all -> all.firstOrNull { it.sub.id == asked } ?: all.firstOrNull() }?.sub?.id else null
    Row(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxHeight().statusBarsPadding()) {
            val inline = maxWidth >= INLINE * LocalDensity.current.fontScale
            Column {
                Title("Subscriptions", Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp))
                when {
                    s == null -> {}
                    s.isEmpty -> Start(wide = true, add)
                    else -> SubList(app, s, inline, shown, list, taps, PaddingValues(start = 24.dp, end = 24.dp, bottom = 32.dp))
                }
            }
        }
        if (room.panes && shown != null) {
            VerticalDivider(color = Zen.border)
            MaterialTheme(colorScheme = sheetColors(), typography = MaterialTheme.typography) {
                CompositionLocalProvider(LocalPagePlace provides PagePlace.Pane) {
                    Box(Modifier.width(room.pane(Area.Subscriptions)).fillMaxHeight().background(MaterialTheme.colorScheme.background)) {
                        SubDetailScreen(app, shown, openPage, openSettings, { app.view.subPick = ""; app.subPicked.value = "" }, column = true)
                    }
                }
            }
        }
    }
}

// MARK: The list

/** [inline] = a row has its buttons at its end. [picked] is shown beside the list. */
@Composable
private fun SubList(app: ZenApp, s: SubBoard, inline: Boolean, picked: String?, list: LazyListState, taps: SubTaps, padding: PaddingValues) {
    var cancelledOpen by remember { mutableStateOf(app.view.subsCancelled == "open") }
    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = padding) {
        val needs = s.needs.size + s.cards.size
        if (needs > 0) {
            caption("Needs you · $needs", top = 0.dp)
            itemsIndexed(s.needs, { _, r -> r.sub.id }, { _, _ -> "need" }) { i, r ->
                NeedRow(r, inline, r.sub.id == picked, taps, place(i == 0, i == needs - 1))
            }
            itemsIndexed(s.cards, { _, c -> "card:${c.card.id}" }, { _, _ -> "need" }) { i, c ->
                CardNeedRow(c, place(s.needs.isEmpty() && i == 0, i == s.cards.lastIndex)) { taps.ask(SubAsk.move(c.card.id)) }
            }
        }
        rows("Next 7 days", s.soon, if (needs > 0) 12.dp else 0.dp, picked, taps)
        rows("Later", s.later, if (needs + s.soon.size > 0) 12.dp else 0.dp, picked, taps)
        if (s.cancelled.isNotEmpty()) {
            item("cancelled", "caption") {
                Row(
                    Modifier.animateItem().fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                        .clickable(onClickLabel = if (cancelledOpen) "Fold" else "Show", role = Role.Button) { cancelledOpen = !cancelledOpen; app.view.subsCancelled = if (cancelledOpen) "open" else "folded" }.padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(20.dp).rotate(if (cancelledOpen) 0f else -90f))
                    Spacer(Modifier.width(4.dp))
                    Text("Cancelled · ${s.cancelled.size}", style = MaterialTheme.typography.titleSmall)
                }
            }
            if (cancelledOpen) itemsIndexed(s.cancelled, { _, r -> r.sub.id }, { _, _ -> "cancelled" }) { i, r -> CancelledRow(r, r.sub.id == picked, taps, place(i == 0, i == s.cancelled.lastIndex)) }
        }
        s.totals?.line?.let { line ->
            item("totals", "totals") { Text(line, style = HabitText.line, color = Zen.secondary, modifier = Modifier.animateItem().padding(start = 4.dp, end = 4.dp, top = 16.dp)) }
        }
    }
}

private fun LazyListScope.caption(text: String, top: Dp) = item(text.substringBefore(" ·"), "caption") { SubCaption(text, Modifier.animateItem().padding(top = top, bottom = 4.dp)) }

private fun LazyListScope.rows(title: String, rows: List<SubRow>, top: Dp, picked: String?, taps: SubTaps) {
    if (rows.isEmpty()) return
    caption(title, top)
    itemsIndexed(rows, { _, r -> r.sub.id }, { _, _ -> "row" }) { i, r -> DateRow(r, r.sub.id == picked, taps, place(i == 0, i == rows.lastIndex)) }
}

/** Where a row is in its card; rows slide when one of them leaves. */
@Composable
private fun LazyItemScope.place(first: Boolean, last: Boolean): Modifier = Modifier.animateItem().cardPart(first, last)

@Composable
private fun Modifier.rowOf(row: SubRow, picked: Boolean, taps: SubTaps): Modifier =
    fillMaxWidth().then(if (picked) Modifier.background(Zen.selected) else Modifier).clickable { taps.open(row.sub.id) }

internal val SubRow.warns: Boolean get() = need == SubNeed.LATE || need == SubNeed.FAILED

/** A date ahead, or paid today: its sign, which can be pressed, and its name. */
@Composable
private fun DateRow(row: SubRow, picked: Boolean, taps: SubTaps, modifier: Modifier) {
    Row(modifier.rowOf(row, picked, taps).heightIn(min = 56.dp).padding(start = 2.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        SignButton(row, taps)
        SubIcon(row, 40.dp)
        Spacer(Modifier.width(12.dp))
        SubWords(row.sub.name, row.line, row.amountText, Modifier.weight(1f))
    }
}

/** Late, failed, a trial about to end, still using it?: with the answers on it. */
@Composable
private fun NeedRow(row: SubRow, inline: Boolean, picked: Boolean, taps: SubTaps, modifier: Modifier) {
    val id = row.sub.id
    // On a phone a failed charge has one answer too, so that the line stays one; the other is in the details.
    val line = if (row.need == SubNeed.FAILED && !inline) "Charge failed" else row.line
    val answers: List<Triple<String, Boolean, () -> Unit>> = when (row.need) {
        SubNeed.LATE -> listOf(Triple("Paid", true) { row.due?.let { taps.ops.paid(id, it) } })
        SubNeed.FAILED -> listOfNotNull(Triple("Paid", true) { row.due?.let { taps.ops.paid(id, it) } }, if (inline) Triple("Skip", false) { row.due?.let { taps.ops.skip(id, it) } } else null)
        else -> listOf(Triple("Keep", true) { taps.ops.keep(id) }, Triple("Cancel…", false) { taps.cancel(id) })
    }
    // Under the words where they wouldn't leave room for them.
    val under = !inline && (answers.size > 1 || LocalDensity.current.fontScale > 1.3f)
    Column(modifier.rowOf(row, picked, taps)) {
        Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            SubIcon(row, 40.dp)
            Spacer(Modifier.width(12.dp))
            SubWords(row.sub.name, line, row.amountText, Modifier.weight(1f), warn = row.warns)
            if (!under) for ((text, accent, act) in answers) RowPill(text, accent = accent, says = "$text, ${row.sub.name}", modifier = Modifier.padding(start = 8.dp), onClick = act)
        }
        if (under) Row(Modifier.padding(start = 66.dp, end = 14.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((text, accent, act) in answers) WidePill(text, Modifier.weight(1f).semantics { contentDescription = "$text, ${row.sub.name}" }, accent, act)
        }
    }
}

@Composable
private fun CardNeedRow(c: SubCardRow, modifier: Modifier, move: () -> Unit) {
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        HabitIcon("card", c.tone, 40.dp)
        Spacer(Modifier.width(12.dp))
        SubWords(c.card.name, c.line, null, Modifier.weight(1f), warn = c.expired)
        RowPill("Move ${c.toMove.size}", accent = true, modifier = Modifier.padding(start = 8.dp), onClick = move)
    }
}

@Composable
private fun CancelledRow(row: SubRow, picked: Boolean, taps: SubTaps, modifier: Modifier) {
    Row(modifier.rowOf(row, picked, taps).heightIn(min = 56.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        SubIcon(row, 40.dp)
        Spacer(Modifier.width(12.dp))
        SubWords(row.sub.name, row.line, null, Modifier.weight(1f))
        RowPill("Renew", says = "Renew ${row.sub.name}", modifier = Modifier.padding(start = 8.dp)) { taps.ask(SubAsk.renew(row.sub.id)) }
    }
}

/** The sign at the left. A ring is paid with one press; what pays itself, or is paid, opens what can be said about it. */
@Composable
internal fun SignButton(row: SubRow, taps: SubTaps, late: Boolean = false) = SignButton(
    row.sub.id, row.sub.name, row.due, when (row.sign) { SubSign.RING -> if (late) SubMarkLook.Late else SubMarkLook.Ring; SubSign.REPEAT -> SubMarkLook.Repeat; SubSign.CHECK -> SubMarkLook.Paid }, taps,
)

@Composable
internal fun SignButton(id: String, name: String, due: Int?, look: SubMarkLook, taps: SubTaps) {
    var open by remember { mutableStateOf(false) }
    val ring = look == SubMarkLook.Ring || look == SubMarkLook.Late
    Box {
        Box(
            Modifier.size(48.dp).clip(CircleShape).clickable(enabled = due != null, onClickLabel = if (ring) "Paid" else "More", role = Role.Button) {
                if (ring && due != null) taps.ops.paid(id, due) else open = true
            }.semantics { contentDescription = name + if (ring) ", not paid" else if (look == SubMarkLook.Paid) ", paid" else ", pays itself" },
            contentAlignment = Alignment.Center,
        ) { SubMark(look) }
        if (due != null) DropdownMenu(open, { open = false }) { DueChoices(id, due, paid = look == SubMarkLook.Paid, ahead = look == SubMarkLook.Repeat, taps) { open = false } }
    }
}

/** What can be said about one date. */
@Composable
internal fun DueChoices(id: String, due: Int, paid: Boolean, ahead: Boolean, taps: SubTaps, close: () -> Unit) {
    if (paid) ChoiceItem("Not paid", icon = Icons.Outlined.RadioButtonUnchecked) { close(); taps.ops.notPaid(id, due) }
    else ChoiceItem(if (ahead) "Paid now" else "Paid", icon = Icons.Outlined.CheckCircle) { close(); taps.ops.paid(id, due) }
    ChoiceItem("Another amount…", icon = Icons.Outlined.Sell) { close(); taps.ask(SubAsk.pay(id, due, amount = true)) }
    if (!ahead) {
        ChoiceItem("Another day…", icon = Icons.Outlined.Event) { close(); taps.ask(SubAsk.pay(id, due)) }
        ChoiceItem("It failed", icon = Icons.Outlined.HighlightOff) { close(); taps.ops.failed(id, due) }
    } else ChoiceItem("Skip", icon = Icons.Outlined.SkipNext) { close(); taps.ops.skip(id, due) }
}

// MARK: Nothing yet

/** An empty page: the line to type in, and services to start from. */
@Composable
private fun Start(wide: Boolean, add: (String) -> Unit) {
    val side = if (wide) 24.dp else 16.dp
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Names stay whole words, whatever the text size.
        val columns = ((maxWidth - side * 2 + 12.dp) / (120.dp * LocalDensity.current.fontScale + 12.dp)).toInt().coerceIn(1, 4)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = side, end = side, top = 8.dp, bottom = 24.dp)) {
            val shape = RoundedCornerShape(18.dp)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceContainer).border(2.dp, MaterialTheme.colorScheme.primary, shape)
                    .clickable(onClickLabel = "New subscription", role = Role.Button) { add("") }.padding(horizontal = 18.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Add, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Text("Netflix on the 14th every month", style = HabitText.body, color = Zen.secondary)
            }
            SubCaption("Start with", Modifier.padding(top = 18.dp, bottom = 6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for (line in (if (columns > 2) SubServices.START else SubServices.START.take(10)).chunked(columns)) Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (service in line) HabitCard(Modifier.weight(1f).fillMaxHeight()) {
                        Row(Modifier.fillMaxWidth().weight(1f).heightIn(min = 64.dp).clickable { add(service.name + " ") }.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            SubIcon(service.iconId, service.letter, service.tone, 36.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(service.name, style = HabitText.body, fontWeight = FontWeight.Medium)
                        }
                    }
                    repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** The very first opening. Another device may have picked one already, so a signed-in one hears that before it asks. */
@Composable
private fun FirstCurrency(app: ZenApp) {
    var heard by remember { mutableStateOf(!app.signedIn.value || app.subsHeard) }
    LaunchedEffect(Unit) { if (!heard) { app.freshen(FIRST_SYNC_MS); app.subsHeard = true; heard = true } }
    if (heard) CurrencyFirst(app)
    else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

private const val FIRST_SYNC_MS = 10_000L

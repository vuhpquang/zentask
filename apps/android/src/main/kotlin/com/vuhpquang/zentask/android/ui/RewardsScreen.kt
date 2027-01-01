@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)

package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.habits.HabitBadge
import com.vuhpquang.zentask.habits.HabitBadges
import com.vuhpquang.zentask.habits.HabitQuest
import com.vuhpquang.zentask.habits.RewardsBoard
import com.vuhpquang.zentask.habits.StoreItem
import com.vuhpquang.zentask.model.CoinEntry
import com.vuhpquang.zentask.model.Reward
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Rewards: this week's quests, badges and the Habit Store. */
@Composable
fun RewardsScreen(app: ZenApp, back: () -> Unit, openPage: (String) -> Unit) {
    val revision by app.revision.collectAsState()
    // Coins count from the first time this is opened.
    LaunchedEffect(Unit) { withContext(Dispatchers.Default) { app.core.habits.startRewards() } }
    val board = loaded(revision, java.time.LocalDate.now()) { app.core.habits.rewards() }
    var editing by remember { mutableStateOf<Reward?>(null) }
    var adding by remember { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    fun buy(item: StoreItem) {
        val entry = app.core.habits.buy(item.id) ?: return
        scope.launch {
            snack.currentSnackbarData?.dismiss()
            if (snack.showSnackbar("${item.name} is yours", "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) app.core.habits.undoBuy(entry)
        }
    }
    val desk = LocalDesk.current
    if (desk != null) {
        AddButton("New reward", here = true) { adding = true }
        RewardsWide(board, back, claim = { app.core.habits.claim(it.id) }, buy = { item -> app.core.habits.buy(item.id)?.let { entry -> desk.say("${item.name} is yours") { app.core.habits.undoBuy(entry) } } },
            edit = { editing = app.core.habits.reward(it.id) }, add = { adding = true }) { openPage(HabitPage.BADGES) }
    }
    if (adding || editing != null) RewardSheet(app, editing, board?.let { b -> { b.daysFor(it) } } ?: { 1 }) { adding = false; editing = null }
    if (desk == null) Scaffold(
        containerColor = MaterialTheme.colorScheme.background, snackbarHost = { SnackbarHost(snack) },
        floatingActionButton = { AddButton("New reward") { adding = true } },
    ) { padding ->
        Column(Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize()) {
            Row(Modifier.fillMaxWidth().height(66.dp).padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                CloseButton(back)
                Text("Rewards", style = HabitText.title, modifier = Modifier.weight(1f))
                ShieldPill(board?.shields ?: 0)
                CoinPill(board?.coins ?: 0)
            }
            if (board != null) RewardsBody(board, padding.calculateBottomPadding(), claim = { app.core.habits.claim(it.id) }, buy = ::buy, edit = { editing = app.core.habits.reward(it.id) }) { openPage(HabitPage.BADGES) }
        }
    }
}

@Composable
private fun ShieldPill(count: Int) {
    val teal = artTone("teal")
    CountPill(Modifier.padding(end = 8.dp), teal, "$count streak shields") {
        ArtGlyph(HabitArt.data.shield, "teal", 21.dp)
        Text("$count", style = HabitText.label.copy(fontWeight = FontWeight.Bold), color = teal.ink)
    }
}

/** Rewards in a wide window, laid out as on the Mac: the quests beside each other, the store, a shelf of badges. */
@Composable
private fun RewardsWide(b: RewardsBoard?, back: () -> Unit, claim: (HabitQuest) -> Unit, buy: (StoreItem) -> Unit, edit: (StoreItem) -> Unit, add: () -> Unit, badges: () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
    val across = when { maxWidth >= 860.dp -> 3; maxWidth >= 600.dp -> 2; else -> 1 }
    val shelf = ((maxWidth - 40.dp) / 104.dp).toInt().coerceAtLeast(4)
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        @Composable fun title(text: String, trailing: @Composable () -> Unit = {}) = Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), style = HabitText.section)
            trailing()
        }
        item(key = "title", span = { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.offset(x = (-12).dp)) { CloseButton(back) }
                Text("Rewards", style = HabitText.title, modifier = Modifier.weight(1f))
                ShieldPill(b?.shields ?: 0)
                CoinPill(b?.coins ?: 0)
            }
        }
        if (b == null) return@LazyVerticalGrid
        if (b.quests.isNotEmpty()) item(key = "quests", span = { GridItemSpan(maxLineSpan) }) {
            Column {
                title("Quests")
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (line in b.quests.chunked(across)) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        for (q in line) HabitCard(Modifier.weight(1f)) { QuestRow(q) { claim(q) } }
                        repeat(across - line.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        item(key = "store", span = { GridItemSpan(maxLineSpan) }) { title("Habit Store") }
        items(b.store, key = { it.id }) { StoreCard(it, { buy(it) }, if (it.id == CoinEntry.SHIELD) null else ({ edit(it) })) }
        item(key = "add") {
            Hint("New reward") {
                Box(Modifier.fillMaxWidth().height(152.dp).clip(RoundedCornerShape(16.dp)).dashedBorder(Zen.border, 16.dp).clickable(role = Role.Button, onClick = add), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Add, "New reward", tint = Zen.secondary) }
            }
        }
        item(key = "badges", span = { GridItemSpan(maxLineSpan) }) {
            Column {
                title("Badges") { TextButton(onClick = badges) { Text("${b.earnedBadges} of ${b.badges.size}", style = HabitText.label) } }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { for (x in HabitWords.shelf(b, shelf)) BadgeCell(x, 72.dp) }
            }
        }
    }
}

@Composable
private fun RewardsBody(b: RewardsBoard, foot: Dp, claim: (HabitQuest) -> Unit, buy: (StoreItem) -> Unit, edit: (StoreItem) -> Unit, badges: () -> Unit) {
    LazyVerticalGrid(GridCells.Adaptive(108.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp + foot),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (b.quests.isNotEmpty()) item(key = "quests", span = { GridItemSpan(maxLineSpan) }) {
            Column {
                IconCaption("Quests", Icons.Outlined.Flag)
                HabitCard { for (q in b.quests) QuestRow(q) { claim(q) } }
            }
        }
        item(key = "badges", span = { GridItemSpan(maxLineSpan) }) {
            Column {
                IconCaption("Badges", Icons.Outlined.EmojiEvents)
                HabitCard {
                    Row(Modifier.fillMaxWidth().heightIn(min = 82.dp).clickable(onClickLabel = "All badges", onClick = badges).padding(start = 8.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceBetween) { for (x in HabitWords.shelf(b, 5)) BadgeArt(x.id, 54.dp, locked = !x.earned) }
                        Text("${b.earnedBadges}/${b.badges.size}", style = HabitText.label, color = Zen.secondary, modifier = Modifier.padding(start = 10.dp))
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp), tint = Zen.secondary)
                    }
                }
            }
        }
        item(key = "store", span = { GridItemSpan(maxLineSpan) }) { IconCaption("Habit Store", Icons.Outlined.CardGiftcard) }
        items(b.store, key = { it.id }) { StoreCard(it, { buy(it) }, if (it.id == CoinEntry.SHIELD) null else ({ edit(it) })) }
    }
}

@Composable
private fun QuestRow(q: HabitQuest, claim: () -> Unit) {
    val gold = artTone("gold")
    Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(start = 12.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        ProgressRing(if (q.goal == 0) 0f else q.done.toFloat() / q.goal, 46.dp, 3.dp, Zen.done) { HabitIcon(q.iconId, q.tone, 34.dp, emoji = q.emoji, round = true) }
        Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
            Text(q.title, style = HabitText.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${q.done} of ${q.goal}", style = HabitText.line, color = Zen.secondary)
        }
        if (q.claimed) Text("Got it", style = HabitText.label, color = Zen.good, modifier = Modifier.padding(horizontal = 10.dp))
        else Box(Modifier.height(48.dp), contentAlignment = Alignment.Center) {
            Row(
                Modifier.height(36.dp).clip(CircleShape).background(if (q.ready) gold.main else Zen.track).clickable(enabled = q.ready, role = Role.Button, onClick = claim).padding(horizontal = 12.dp)
                    .semantics(mergeDescendants = true) { contentDescription = if (q.ready) "Get ${q.coins} coins" else "${q.coins} coins" },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text("+${q.coins}", style = HabitText.label.copy(fontWeight = FontWeight.Bold), color = if (q.ready) (if (Zen.dark) gold.tile else gold.ink) else Zen.secondary)
                Coin(17.dp)
            }
        }
    }
}

@Composable
private fun StoreCard(item: StoreItem, buy: () -> Unit, edit: (() -> Unit)?) {
    val gold = artTone("gold")
    HabitCard {
        Column(Modifier.then(if (edit != null) Modifier.clickable(onClickLabel = "Edit", onClick = edit) else Modifier).padding(start = 4.dp, end = 4.dp, top = 14.dp, bottom = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            RewardIcon(item.icon, item.tone, 60.dp)
            Text(item.name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
            Box(Modifier.fillMaxWidth().padding(horizontal = 4.dp).height(48.dp).clickable(enabled = item.affordable && !item.owned, onClickLabel = "Buy", role = Role.Button, onClick = buy), contentAlignment = Alignment.Center) {
                if (item.owned) Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Check, null, Modifier.size(17.dp), tint = Zen.good); Spacer(Modifier.width(5.dp)); Text("Enjoy", style = HabitText.label, color = Zen.good)
                } else Box(Modifier.fillMaxWidth().height(32.dp).clip(CircleShape).background(if (item.affordable) gold.tile else Zen.track)) {
                    if (!item.affordable) Box(Modifier.fillMaxHeight().fillMaxWidth(item.progress.toFloat()).background(gold.main.copy(alpha = 0.45f)))
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                        Text(grouped(item.price), style = HabitText.label.copy(fontWeight = FontWeight.Bold), color = if (item.affordable) gold.ink else MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.width(5.dp))
                        Coin(16.dp)
                    }
                }
            }
        }
    }
}

// MARK: New reward

/** Below this the sheet scrolls instead of giving the icons what is left. */
private val SHORT = 700.dp
private val PRICES = listOf(80, 200, 800, 3000)
/** The ones offered first; the rest of the drawings are in the grid. */
private val FIRST = listOf("boba", "bowl", "movie", "game", "bed", "gift")

/** Makes or edits something to buy with coins. */
@Composable
private fun RewardSheet(app: ZenApp, editing: Reward?, days: (Int) -> Int, close: () -> Unit) {
    val art = HabitArt.data
    val first = art.rewards.first()
    var name by remember { mutableStateOf(editing?.name ?: first.name) }
    var icon by remember { mutableStateOf(editing?.icon ?: first.id) }
    var tone by remember { mutableStateOf(editing?.tone ?: first.tone) }
    var price by remember { mutableStateOf(editing?.price ?: first.price) }
    var again by remember { mutableStateOf(editing?.again ?: true) }
    var typing by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    if (typing) PriceDialog(price, { typing = false }) { price = it }
    if (deleting && editing != null) Confirm("Delete \"${editing.name}\"?", "It leaves the Habit Store on every device. Coins already spent on it stay spent.", "Delete",
        onConfirm = { app.core.habits.deleteReward(editing.id); close() }, onDismiss = { deleting = false })
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        val focus = LocalFocusManager.current // the sheet's own window, not the page's
        // Putting the keyboard away ends the search, so the price comes back.
        val typed = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        var hadKeyboard by remember { mutableStateOf(false) }
        LaunchedEffect(typed) { if (hadKeyboard && !typed) focus.clearFocus(); hadKeyboard = typed }
        BoxWithConstraints {
            // The icons take the room that is left; a short screen gives them a few rows and scrolls as a whole.
            val short = maxHeight < SHORT
            Column(Modifier.then(if (short && !searching) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(horizontal = 16.dp).padding(bottom = if (searching) 0.dp else 16.dp)) {
                Row(Modifier.padding(start = 4.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (editing == null) "New reward" else "Edit reward", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    if (editing != null) TextButton(onClick = { deleting = true }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                    Button(onClick = { app.core.habits.saveReward(editing?.id, name, icon, tone, price, again); close() }, enabled = name.isNotBlank()) { Text(if (editing == null) "Create" else "Save", style = HabitText.label) }
                }
                // While searching only what the search is about stays, so the keyboard leaves room for the icons.
                if (editing == null && !searching) Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (r in FIRST.mapNotNull(art::reward)) {
                        val shape = RoundedCornerShape(14.dp)
                        Row(Modifier.height(48.dp).clip(shape).border(BorderStroke(1.dp, Zen.border), shape).clickable { name = r.name; icon = r.id; tone = r.tone; price = r.price; again = r.price < 500 }.padding(start = 10.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            ArtGlyph(r, r.tone, 27.dp); Spacer(Modifier.width(9.dp)); Text(r.name, style = HabitText.label)
                        }
                    }
                }
                Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    RewardIcon(icon, tone, 68.dp)
                    Spacer(Modifier.width(14.dp))
                    OutlinedTextField(name, { name = it }, Modifier.weight(1f).semantics { contentDescription = "Name" }, singleLine = true, shape = RoundedCornerShape(14.dp), placeholder = { Text("Name") },
                        textStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                }
                ToneDots(tone, Modifier.padding(bottom = 8.dp)) { tone = it }
                IconSearch(query, Modifier.padding(bottom = 4.dp).onFocusChanged { searching = it.isFocused }) { query = it }
                val found = remember(query) { art.rewardChoices(query) }
                IconGrid(found, { it.id }, if (short && !searching) Modifier.height(220.dp) else Modifier.weight(1f), gap = 8.dp, side = 0.dp) { r, _ ->
                    Row { PickTile(r.id == icon, 48, { icon = r.id; focus.clearFocus() }, Arrangement.Center) { ArtGlyph(r, tone, 33.dp, Modifier.semantics { contentDescription = r.name }) } }
                }
                if (!searching) {
                    Row(Modifier.padding(top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Coin(20.dp)
                        Text("Price", style = HabitText.name, modifier = Modifier.padding(start = 12.dp).weight(1f))
                        val n = days(price)
                        Text("$n ${HabitWords.unit(n.toDouble(), "days")} of habits", style = MaterialTheme.typography.bodyMedium, color = Zen.secondary)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (p in PRICES) PickTile(p == price, 48, { price = p }, Arrangement.Center) { Text(grouped(p), style = HabitText.label) }
                        PickTile(price !in PRICES, 48, { typing = true }, Arrangement.Center) {
                            if (price in PRICES) Icon(Icons.Outlined.Edit, "Other price", Modifier.size(19.dp)) else Text(grouped(price), style = HabitText.label)
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Repeat, null, Modifier.size(20.dp), tint = Zen.secondary)
                        Text("Buy again", style = HabitText.name, modifier = Modifier.padding(start = 12.dp).weight(1f))
                        Switch(again, { again = it }, Modifier.semantics { contentDescription = "Buy again" })
                    }
                }
            }
        }
    }
}

@Composable
private fun PriceDialog(start: Int, close: () -> Unit, save: (Int) -> Unit) {
    var text by remember { mutableStateOf("$start") }
    val value = text.trim().toIntOrNull()?.takeIf { it in 1..1_000_000 }
    AlertDialog(
        onDismissRequest = close, title = { Text("Price") },
        text = { OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), singleLine = true, suffix = { Coin(18.dp) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) },
        confirmButton = { TextButton(enabled = value != null, onClick = { save(value!!); close() }) { Text("OK") } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
    )
}

// MARK: Badges

private fun familyTone(family: String) = when (family) { HabitBadges.STREAK -> "amber"; HabitBadges.DONE -> "green"; HabitBadges.CLEAN -> "blue"; else -> "violet" }

/** All twenty badges: the closest ones on top, then family by family. */
@Composable
fun BadgesScreen(app: ZenApp, back: () -> Unit) {
    val revision by app.revision.collectAsState()
    val b = loaded(revision) { app.core.habits.rewards() }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { PageBar("Badges", back) { if (b != null) Text("${b.earnedBadges} of ${b.badges.size}", style = HabitText.name, color = Zen.secondary, modifier = Modifier.padding(end = 18.dp)) } },
    ) { padding ->
        if (b == null) return@Scaffold
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val next = b.badges.filter { !it.earned && it.family != HabitBadges.SPECIAL }.sortedByDescending { it.progress.toFloat() / it.goal }.distinctBy { it.family }.take(3)
            if (next.isNotEmpty()) Column {
                IconCaption("Next", Icons.Outlined.TrackChanges)
                HabitCard { Column(Modifier.padding(vertical = 4.dp)) { for (x in next) NextRow(x) } }
            }
            BadgeFamily("In a row", Icons.Outlined.LocalFireDepartment, b.badges.filter { it.family == HabitBadges.STREAK })
            BadgeFamily("Times done", Icons.Outlined.CheckCircle, b.badges.filter { it.family == HabitBadges.DONE })
            BadgeFamily("Clean days", Icons.Outlined.Shield, b.badges.filter { it.family == HabitBadges.CLEAN })
            BadgeFamily("Special", Icons.Outlined.EmojiEvents, b.badges.filter { it.family == HabitBadges.SPECIAL })
        }
    }
}

@Composable
private fun NextRow(x: HabitBadge) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        BadgeArt(x.id, 46.dp, locked = true)
        Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row {
                Text(x.name, style = HabitText.name, modifier = Modifier.weight(1f))
                Text("${x.progress} of ${x.goal}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = Zen.secondary)
            }
            Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Zen.track)) { Box(Modifier.fillMaxHeight().fillMaxWidth(x.progress.toFloat() / x.goal).clip(CircleShape).background(artTone(familyTone(x.family)).main)) }
        }
    }
}

@Composable
private fun BadgeFamily(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, badges: List<HabitBadge>) {
    Column {
        IconCaption(title, icon)
        HabitCard {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (x in badges) BadgeCell(x, 64.dp)
            }
        }
    }
}

@Composable
private fun BadgeCell(x: HabitBadge, size: Dp) = Column(Modifier.width(size + 20.dp).semantics(mergeDescendants = true) { contentDescription = x.name + if (x.earned) ", earned" else ", ${x.progress} of ${x.goal}" }, horizontalAlignment = Alignment.CenterHorizontally) {
    BadgeArt(x.id, size, locked = !x.earned)
    Text(if (x.family == HabitBadges.CLEAN) x.name.removeSuffix(" days") else x.name, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = if (x.earned) MaterialTheme.colorScheme.onSurface else Zen.secondary,
        textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
}

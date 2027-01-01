package com.vuhpquang.zentask.android.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.vuhpquang.zentask.android.Telemetry
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.subs.CardName
import com.vuhpquang.zentask.subs.SubLook
import com.vuhpquang.zentask.subs.SubPlan
import com.vuhpquang.zentask.subs.SubUsage
import com.vuhpquang.zentask.subs.SubscriptionDraftText

/** A new subscription in one line (board C2AddPhone), the tiles showing what was understood. What is typed stays until it is added. */
@Composable
internal fun SubAddDialog(app: ZenApp, start: String, say: Say, close: () -> Unit, openCards: () -> Unit, added: (String) -> Unit) {
    LaunchedEffect(Unit) { Telemetry.feature(SubUsage.ADD) }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // It draws its own shade, which goes under the keyboard too.
        (LocalView.current.parent as? DialogWindowProvider)?.window?.setDimAmount(0f)
        val wide = LocalRoom.current.rail
        Box(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f)).clickable(remember { MutableInteractionSource() }, null, onClick = close),
            contentAlignment = if (wide) Alignment.Center else Alignment.BottomCenter,
        ) {
            val shape = if (wide) RoundedCornerShape(28.dp) else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            Surface(
                Modifier.statusBarsPadding().then(if (wide) Modifier.imePadding().padding(24.dp).widthIn(max = 560.dp) else Modifier).fillMaxWidth().clickable(remember { MutableInteractionSource() }, null) {},
                shape = shape, color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 6.dp,
            ) {
                Column(Modifier.then(if (wide) Modifier else Modifier.imePadding().navigationBarsPadding()).verticalScroll(rememberScrollState()).padding(16.dp)) {
                    SubAddForm(app, start, openCards = { close(); openCards() }) { id, name ->
                        close()
                        added(id)
                        say.say("$name added") { app.core.subscriptions.actions.delete(id) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubAddForm(app: ZenApp, start: String, openCards: () -> Unit, added: (String, String) -> Unit) {
    val subs = app.core.subscriptions
    val prefs = LocalContext.current.getSharedPreferences("zentask.subadd", Context.MODE_PRIVATE)
    val today = subs.today()
    // A service picked on the empty page starts over; else, and after a restart, what was left is still there.
    var begun by rememberSaveable { mutableStateOf(false) }
    var draft by remember { mutableStateOf(if (start.isNotEmpty() && !begun) SubAddDraft(start) else SubAddDraft.of(prefs, today)) }
    var field by remember { mutableStateOf(TextFieldValue(draft.text, TextRange(draft.text.length))) }
    val parsed = remember(draft.text, draft.ignored) { subs.read(draft.text, draft.ignored) }
    val v = draft.values(parsed)
    var refused by remember { mutableStateOf<String?>(null) }
    var icons by rememberSaveable { mutableStateOf(false) }
    /** The amount typed in another currency is asked for before it is added. */
    var asking by rememberSaveable { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { begun = true; runCatching { focus.requestFocus() } }
    LaunchedEffect(draft) { if (!sent) draft.save(prefs) }

    fun set(d: SubAddDraft) {
        // A tile took words out of the line, or a wash was taken away: the cursor stays where it makes sense.
        if (d.text != draft.text) field = TextFieldValue(d.text, TextRange(d.text.length))
        draft = d; refused = null
    }
    fun add(d: SubAddDraft) {
        val p = subs.read(d.text, d.ignored)
        val values = d.values(p) ?: return
        if (sent || !values.ready) return
        if (values.question != null) { asking = true; return }
        refused = SubOps.refused {
            val sub = subs.actions.create(d.draft(values, p?.plan ?: SubPlan()))
            sent = true
            prefs.edit().clear().apply()
            added(sub.id, sub.name)
        }
    }
    val name = v?.name.orEmpty()
    val icon = SubLook.icon(draft.iconId, name)
    val tone = SubLook.tone(draft.tone, name)
    val letter = if (name.isBlank()) "+" else SubLook.letter(name)
    if (icons) IconSheet(icon, tone, { icons = false }, { set(draft.copy(tone = it)) }, letter = letter) { set(draft.copy(iconId = it)); icons = false }
    if (asking && v?.question != null) AmountQuestion(app, v.question, null, { asking = false }) { amount -> asking = false; draft.pickAmount(parsed, amount).let { set(it); add(it) }; null }

    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).clickable(onClickLabel = "Icon and colour", role = Role.Button) { icons = true }, contentAlignment = Alignment.Center) { SubIcon(icon, letter, tone, 40.dp) }
        Box(Modifier.weight(1f).heightIn(min = 48.dp).padding(start = 8.dp, end = 12.dp), contentAlignment = Alignment.CenterStart) {
            val style = HabitText.section.copy(color = MaterialTheme.colorScheme.onSurface)
            val wash = MaterialTheme.colorScheme.primaryContainer
            val ink = MaterialTheme.colorScheme.onPrimaryContainer
            BasicTextField(
                field, { new ->
                    if ('\n' in new.text && new.text.length == draft.text.length + 1) { add(draft); return@BasicTextField }
                    val next = draft.typed(new.text, parsed)
                    // Backspace took the wash and not the letter: the line stays as it was.
                    field = if (next.text == draft.text && new.text != draft.text) field else new.copy(text = next.text)
                    draft = next; refused = null
                },
                Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Name, price and date" }, textStyle = style, cursorBrush = SolidColor(MaterialTheme.colorScheme.primary), maxLines = 4,
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { add(draft) },
                visualTransformation = remember(parsed, wash, ink) { Wash(parsed, wash, ink) },
                decorationBox = { inner -> Box { if (field.text.isEmpty()) Text("Netflix on the 14th every month", style = style, color = Zen.secondary); inner() } },
            )
        }
        val ready = v?.ready == true
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(if (ready) MaterialTheme.colorScheme.primary else Zen.chip).clickable(enabled = ready, role = Role.Button) { add(draft) },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.ArrowUpward, "Add", tint = if (ready) Zen.onAccent else Zen.secondary) }
    }
    (refused ?: if (v?.refused == true) CardName.REFUSED else null)?.let { Box(Modifier.padding(top = 8.dp)) { Refused(it) } }
    if (v != null) SubTiles(listOf(
        { m -> DayOrTrialTile(app, v, today, m) { day, free -> set(draft.pickDay(parsed, day, free)) } },
        { m -> EveryTile(v.every, v.unit, m, v.everySaid) { n, u -> set(draft.pickEvery(parsed, n, u)) } },
        { m -> PaysTile(v.pays, m, v.paysSaid) { set(draft.pickPays(parsed, it)) } },
        { m -> CardTile(app, draft.cardId, m, draft.cardId != null, openCards) { set(draft.copy(cardId = it)) } },
        { m -> SharedTile(draft.people, m) { set(draft.copy(people = it)) } },
        { m -> PriceTile(app, v.amount, m, v.amount != null, v.question) { set(draft.pickAmount(parsed, it)) } },
    ), Modifier.padding(top = 12.dp))
}

/** Washes the words that were understood. */
private class Wash(private val parsed: SubscriptionDraftText?, private val wash: Color, private val ink: Color) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val spans = parsed?.tokens.orEmpty().filter { it.end <= text.length }.map { AnnotatedString.Range(SpanStyle(color = ink, background = wash), it.start, it.end) }
        return TransformedText(AnnotatedString(text.text, spans), OffsetMapping.Identity)
    }
}

/** The next date, or the day it stops being free. */
@Composable
private fun DayOrTrialTile(app: ZenApp, v: SubAddValues, today: Int, modifier: Modifier, pick: (Int, Boolean) -> Unit) {
    var open by remember { mutableStateOf(false) }
    /** "next" or "free" while the calendar is up. */
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    Box(modifier) {
        SubTile(if (v.free) Icons.Outlined.Flag else Icons.Outlined.CalendarMonth, if (v.free) "Free until" else "Next", app.core.subscriptions.dayText(v.day), Modifier.fillMaxSize(), v.daySaid) { open = true }
        DropdownMenu(open, { open = false }) {
            ChoiceItem("Next date…", !v.free, Icons.Outlined.CalendarMonth) { open = false; picking = "next" }
            ChoiceItem("Free until…", v.free, Icons.Outlined.Flag) { open = false; picking = "free" }
        }
    }
    picking?.let { kind -> SubDayDialog(v.day, from = today, close = { picking = null }) { pick(it, kind == "free") } }
}

/** "Only me", or how many share it; their names one after the other. */
@Composable
internal fun SharedTile(people: List<String>, modifier: Modifier, change: (List<String>) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    SubTile(Icons.Outlined.Group, "Shared", if (people.isEmpty()) "Only me" else "By ${people.size + 1}", modifier, people.isNotEmpty()) { open = true }
    if (!open) return
    var name by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun add(): List<String> = (if (name.isBlank()) people else people + name.trim()).also { name = ""; if (it != people) change(it) }
    SubDialog({ open = false }) {
        Text("Shared with", style = HabitText.section)
        if (people.isNotEmpty()) Column {
            people.forEachIndexed { i, p ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    SubIcon(null, SubLook.letter(p), SubLook.tone(null, p), 32.dp, round = true)
                    Spacer(Modifier.width(12.dp))
                    Text(p, style = HabitText.body, modifier = Modifier.weight(1f))
                    IconButton(onClick = { change(people.filterIndexed { n, _ -> n != i }) }) { Icon(Icons.Filled.Close, "Remove $p", tint = Zen.secondary) }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                name, { name = it }, Modifier.weight(1f).focusRequester(focus), singleLine = true, label = { Text("Name") },
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, imeAction = ImeAction.Next), keyboardActions = KeyboardActions { add() },
            )
            TextButton(onClick = { add() }, enabled = name.isNotBlank(), modifier = Modifier.padding(start = 8.dp)) { Text("Add", style = HabitText.label) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { TextButton(onClick = { add(); open = false }) { Text("Done", style = HabitText.label) } }
    }
}

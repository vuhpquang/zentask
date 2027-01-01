package com.vuhpquang.zentask.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.subs.SubCurrency
import java.util.Currency
import java.util.Locale

/** The currency of the region this device is set to; offered first. */
private fun regionCurrency(): String? = runCatching { Currency.getInstance(Locale.getDefault())?.currencyCode }.getOrNull()

/** The first opening (boards C2CurPhone, C2CurSearch): one currency for everything, and nothing else until it is picked. */
@Composable
internal fun CurrencyFirst(app: ZenApp) {
    val first = remember { app.core.subscriptions.currencies("", regionCurrency()).firstOrNull()?.code }
    var picked by rememberSaveable { mutableStateOf(first) }
    var searching by rememberSaveable { mutableStateOf(false) }
    val side = if (LocalRoom.current.rail) 24.dp else 16.dp
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxSize().padding(horizontal = side)) {
            Column(Modifier.weight(1f).imePadding().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
                if (!searching) Box(Modifier.heightIn(min = 56.dp), contentAlignment = Alignment.CenterStart) { Text("Pick your currency", style = HabitText.title) }
                Spacer(Modifier.size(8.dp))
                CurrencyPick(app, picked, searching, { searching = it }) { picked = it; searching = false }
            }
            if (!searching) Button(
                onClick = { picked?.let { code -> SubOps.refused { app.core.subscriptions.setCurrency(code) } } }, enabled = picked != null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text("Start", style = HabitText.name, color = Zen.onAccent) }
            Spacer(Modifier.size(20.dp))
        }
    }
}

/** The usual ones, or what the search finds; [picked] has the check. Goes into a page that scrolls. */
@Composable
internal fun CurrencyPick(app: ZenApp, picked: String?, searching: Boolean, search: (Boolean) -> Unit, pick: (String) -> Unit) {
    val subs = app.core.subscriptions
    var query by rememberSaveable { mutableStateOf("") }
    val region = remember { regionCurrency() }
    val shown = remember(query, searching, picked) {
        val list = subs.currencies(if (searching) query else "", region)
        // One that was found by searching stays in sight.
        if (searching || picked == null || list.any { it.code == picked }) list else listOf(subs.currencyOf(picked)) + list
    }
    fun leave() { query = ""; search(false) }
    BackHandler(searching) { leave() }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (searching) CurrencySearch(query, { query = it }, ::leave)
        if (shown.isNotEmpty()) HabitCard { for (c in shown) CurrencyRow(c, c.code == picked) { query = ""; pick(c.code) } }
        if (!searching) HabitCard {
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { search(true) }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Search, null, tint = Zen.secondary)
                Spacer(Modifier.width(12.dp))
                Text("Search", style = HabitText.body, color = Zen.secondary)
            }
        }
    }
}

@Composable
private fun CurrencySearch(query: String, change: (String) -> Unit, close: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceContainer).border(2.dp, MaterialTheme.colorScheme.primary, shape).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Search, null, tint = Zen.secondary)
        BasicTextField(
            query, change, Modifier.weight(1f).padding(horizontal = 12.dp).focusRequester(focus).semantics { contentDescription = "Search" }, singleLine = true,
            textStyle = HabitText.body.copy(color = MaterialTheme.colorScheme.onSurface), cursorBrush = SolidColor(MaterialTheme.colorScheme.primary), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        )
        IconButton(onClick = close) { Icon(Icons.Filled.Close, "Close search") }
    }
}

@Composable
private fun CurrencyRow(c: SubCurrency, on: Boolean, pick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().then(if (on) Modifier.background(Zen.selected) else Modifier).selectable(on, role = Role.RadioButton, onClick = pick).heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SignTile(c, 40.dp)
        Text(c.name, style = HabitText.name, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
        Text(c.code, style = HabitText.line, color = Zen.secondary)
        // The place of the check is kept, so the codes stay in a column.
        Box(Modifier.padding(start = 12.dp).size(24.dp), contentAlignment = Alignment.Center) {
            if (on) Box(Modifier.size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = Zen.onAccent) }
        }
    }
}

/** A currency's sign on its tile; longer ones ("CHF") smaller. */
@Composable
private fun SignTile(c: SubCurrency, size: Dp) {
    val t = artTone(c.tone)
    val share = when (c.sign.length) { 1 -> 0.5f; 2 -> 0.38f; 3 -> 0.3f; else -> 0.24f }
    Box(Modifier.size(size).clip(RoundedCornerShape(size * HabitArt.TILE_RADIUS)).background(t.tile), contentAlignment = Alignment.Center) {
        Text(c.sign, fontSize = with(LocalDensity.current) { (size * share).toSp() }, fontWeight = FontWeight.Bold, color = t.ink, maxLines = 1, softWrap = false)
    }
}

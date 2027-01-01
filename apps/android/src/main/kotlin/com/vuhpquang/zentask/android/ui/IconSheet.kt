@file:OptIn(ExperimentalMaterial3Api::class)

package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.habits.HabitIcons
import com.vuhpquang.zentask.subs.SubLook

const val ICON_COLUMNS = 6

/** The seven tones as dots. */
@Composable
fun ToneDots(selected: String, modifier: Modifier = Modifier, pick: (String) -> Unit) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        for (t in HabitIcons.TONES) {
            val on = t == selected
            Box(Modifier.size(48.dp).clip(CircleShape).selectable(on, role = Role.RadioButton) { pick(t) }.semantics { contentDescription = t }, contentAlignment = Alignment.Center) {
                if (on) Box(Modifier.size(41.dp).border(2.5.dp, MaterialTheme.colorScheme.primary, CircleShape))
                Box(Modifier.size(30.dp).clip(CircleShape).background(artTone(t).main))
            }
        }
    }
}

/** The search field on top of a picker. */
@Composable
fun IconSearch(query: String, modifier: Modifier = Modifier, change: (String) -> Unit) = TextField(
    query, change, modifier.fillMaxWidth().semantics { contentDescription = "Search icons" }, singleLine = true, shape = CircleShape,
    placeholder = { Text("Search") }, leadingIcon = { Icon(Icons.Outlined.Search, null, tint = Zen.secondary) },
    trailingIcon = if (query.isEmpty()) null else ({ IconButton(onClick = { change("") }) { Icon(Icons.Filled.Close, "Clear", tint = Zen.secondary) } }),
    colors = TextFieldDefaults.colors(
        unfocusedContainerColor = MaterialTheme.colorScheme.background, focusedContainerColor = MaterialTheme.colorScheme.background,
        unfocusedIndicatorColor = Color.Transparent, focusedIndicatorColor = Color.Transparent,
    ),
)

/** Icons under their group's name, [ICON_COLUMNS] a row; [cell] also gets the icon's place in its group. [inset] = how far a cell reaches past its icon. */
@Composable
fun <T : Any> IconGrid(groups: List<Pair<String, List<T>>>, id: (T) -> String, modifier: Modifier, inset: Dp = 0.dp, gap: Dp = 0.dp, side: Dp = 16.dp, cell: @Composable (T, Int) -> Unit) {
    LazyVerticalGrid(
        GridCells.Fixed(ICON_COLUMNS), modifier, contentPadding = PaddingValues(start = side - inset, end = side - inset, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(if (gap > 0.dp) gap else 10.dp),
    ) {
        for ((group, icons) in groups) {
            item(key = "g:$group", span = { GridItemSpan(maxLineSpan) }) { Text(group, style = HabitText.label, color = Zen.secondary, modifier = Modifier.padding(start = inset, top = 6.dp)) }
            itemsIndexed(icons, key = { _, i -> id(i) }) { n, i -> cell(i, n) }
        }
        if (groups.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Text("No icon found", style = HabitText.body, color = Zen.secondary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp)) }
    }
}

/** What a subscription is most often about comes before water and pills. */
private val SUB_GROUPS = listOf("Digital", "Hobbies", "Home", "Work", "Money", "Learning", "Travel")

/** The hundred icons, by group, in the chosen colour; search by name or keyword. */
@Composable
fun IconSheet(iconId: String?, tone: String, close: () -> Unit, pickTone: (String) -> Unit, /** The letter that can stand for an icon; null = there is none. Picked, it is [SubLook.LETTER]. */ letter: String? = null, pick: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    val found = remember(query) {
        val by = (if (query.isBlank()) HabitIcons.ALL else HabitIcons.search(query)).groupBy { it.group }
        val order = if (letter == null) HabitIcons.GROUPS else HabitIcons.GROUPS.sortedBy { g -> SUB_GROUPS.indexOf(g).let { if (it < 0) SUB_GROUPS.size else it } }
        order.mapNotNull { g -> by[g]?.let { g to it } }
    }
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.height(620.dp)) {
            IconSearch(query, Modifier.padding(horizontal = 16.dp)) { query = it }
            ToneDots(tone, Modifier.padding(horizontal = 10.dp, vertical = 4.dp), pickTone)
            if (letter != null && query.isBlank()) Box(
                Modifier.padding(start = 13.dp).size(54.dp).then(if (iconId == null) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)) else Modifier)
                    .clip(RoundedCornerShape(16.dp)).selectable(iconId == null, role = Role.RadioButton) { pick(SubLook.LETTER) }.semantics { contentDescription = "Letter" },
                contentAlignment = Alignment.Center,
            ) { SubIcon(null, letter, tone, 48.dp) }
            IconGrid(found, { it.id }, Modifier.weight(1f), inset = 3.dp) { i, n ->
                val on = i.id == iconId
                // The ring around the picked one takes 3 dp; the first and last icon of a row still sit on the margins.
                Box(Modifier.fillMaxWidth().semantics { contentDescription = i.name }, contentAlignment = BiasAlignment(n % ICON_COLUMNS * 2f / (ICON_COLUMNS - 1) - 1, 0f)) {
                    Box(
                        Modifier.size(54.dp).then(if (on) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)) else Modifier)
                            .clip(RoundedCornerShape(16.dp)).selectable(on, role = Role.RadioButton) { pick(i.id) },
                        contentAlignment = Alignment.Center,
                    ) { HabitIcon(i.id, tone, 48.dp) }
                }
            }
        }
    }
}

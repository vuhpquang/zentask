package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.Area
import com.vuhpquang.zentask.android.Tool
import com.vuhpquang.zentask.android.ZenApp

/** The left edge of a wide window, like the Mac's: "+", the tabs with their names, then search, sync, the tools and Settings. */
@Composable
internal fun Rail(
    app: ZenApp, shown: List<Area>, tools: List<Tool>, area: Area?, page: String, add: AddActions.Action?,
    addNow: () -> Unit, pick: (Area) -> Unit, open: (String) -> Unit,
) {
    val line = Zen.border
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Zen.sidebar).drawBehind { drawLine(line, Offset(size.width - 0.5.dp.toPx(), 0f), Offset(size.width - 0.5.dp.toPx(), size.height), 1.dp.toPx()) }
            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Vertical)),
    ) {
        val tight = maxHeight < RAIL_ROOM
        val gap = if (tight) 2.dp else 4.dp
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            // A window too low even for the tight sizes scrolls the rest; Settings always stays in sight.
            BoxWithConstraints(Modifier.weight(1f)) {
                val room = maxHeight
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = room).padding(top = if (tight) 8.dp else 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(gap)) {
                        Box(
                            Modifier.size(if (tight) 48.dp else 52.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.primary).clickable(role = Role.Button, onClick = addNow),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Filled.Add, add?.label ?: "Add", tint = Zen.onAccent, modifier = Modifier.size(26.dp)) }
                        Spacer(Modifier.height(gap))
                        for (a in shown) RailTab(a.title, a.icon, a == area, if (tight) 48.dp else 54.dp) { pick(a) }
                    }
                    Column(Modifier.padding(top = if (tight) 6.dp else 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        RailTool("Search", Icons.Outlined.Search, page == "search", tight) { open("search") }
                        CompositionLocalProvider(LocalContentColor provides Zen.rail) { Box(Modifier.size(44.dp, if (tight) 40.dp else 44.dp), contentAlignment = Alignment.Center) { SyncButton(app) } }
                        for (t in tools) RailTool(t.title, t.icon, page == "tool:${t.name}", tight) { open("tool:${t.name}") }
                    }
                }
            }
            HorizontalDivider(Modifier.width(36.dp).padding(vertical = if (tight) 3.dp else 5.dp), color = line)
            RailTool("Settings", Icons.Outlined.Settings, page == "settings", tight) { open("settings") }
            Spacer(Modifier.height(if (tight) 6.dp else 10.dp))
        }
    }
}

/** A tab's name grows with the text up to [most]: larger, "Calendar" has no room. The icon says it too. */
@Composable
internal fun TabLabel(most: Float = 1.15f, text: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(most)), text)
}

/** What the rail takes at its normal sizes; with less, everything is a little tighter so nothing has to scroll away on a 1024 × 640 dp tablet. */
private val RAIL_ROOM = 704.dp

@Composable
private fun RailTab(title: String, icon: ImageVector, on: Boolean, height: Dp, pick: () -> Unit) {
    val ink = if (on) MaterialTheme.colorScheme.onPrimaryContainer else Zen.rail
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.size(68.dp, height).clip(shape).then(if (on) Modifier.background(MaterialTheme.colorScheme.primaryContainer) else Modifier).selectable(on, role = Role.Tab, onClick = pick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint = ink)
        TabLabel(1.3f) { Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, color = ink, maxLines = 1, softWrap = false) }
    }
}

@Composable
private fun RailTool(title: String, icon: ImageVector, on: Boolean, tight: Boolean, open: () -> Unit) {
    Hint(title) {
        Box(
            Modifier.size(44.dp, if (tight) 40.dp else 44.dp).clip(RoundedCornerShape(12.dp)).then(if (on) Modifier.background(MaterialTheme.colorScheme.primaryContainer) else Modifier).clickable(role = Role.Button, onClick = open),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, title, Modifier.size(22.dp), tint = if (on) MaterialTheme.colorScheme.onPrimaryContainer else Zen.rail) }
    }
}

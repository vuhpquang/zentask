package com.vuhpquang.zentask.desktop.ui

import androidx.compose.ui.draw.clip

import androidx.compose.foundation.background

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The areas of the app, as on the Mac rail. Calendar, Habits, Lists and the tools are not in the Windows and Linux app yet. */
enum class Area(val title: String, val icon: ImageVector) {
    Today("Today", Icons.Outlined.WbSunny),
    Calendar("Calendar", Icons.Outlined.CalendarMonth),
    Habits("Habits", Icons.Outlined.CheckCircle),
    Lists("Lists", Icons.AutoMirrored.Outlined.FormatListBulleted),
}

/** The tools at the rail's bottom, icon only (Mac: Countdown, Focus, Matrix). */
private val tools = listOf(
    Triple("Countdown", Icons.Outlined.HourglassEmpty, Unit),
    Triple("Focus", Icons.Outlined.Timer, Unit),
    Triple("Matrix", Icons.Outlined.GridView, Unit),
)

/**
 * The 78 dp rail on the window's left edge (Mac `AppRail`): the four areas as icon + label, the selected one on a
 * tinted pill; below, Sync, the tools as icons, a divider and Settings.
 */
@Composable
fun Rail(
    selected: Area,
    onSelect: (Area) -> Unit,
    signedIn: Boolean,
    syncWarning: Boolean,
    syncing: Boolean,
    onSync: () -> Unit,
    onSettings: () -> Unit,
) {
    Column(
        Modifier.width(Zen.Rail.width).fillMaxHeight().background(Zen.colors.sidebar).padding(top = 12.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Area.entries.forEach { area -> RailItem(area, area == selected) { onSelect(area) } }
        Spacer(Modifier.weight(1f))
        RailIcon(
            icon = if (syncWarning) Icons.Outlined.Warning else Icons.Outlined.Sync,
            help = if (signedIn) "Sync now" else "Not signed in. Open Settings",
            tint = if (syncWarning) Zen.colors.high else null,
            onClick = onSync,
        )
        tools.forEach { (title, icon, _) -> RailIcon(icon, title, tint = null, onClick = {}) }
        Box(Modifier.padding(vertical = 8.dp).size(width = 40.dp, height = 1.dp).background(Zen.colors.line))
        RailIcon(Icons.Outlined.Settings, "Settings", tint = null, onClick = onSettings)
    }
}

@Composable
private fun RailItem(area: Area, selected: Boolean, onClick: () -> Unit) {
    val ink = if (selected) Zen.colors.accentInk else Zen.colors.rail
    Column(
        Modifier
            .width(Zen.Rail.itemWidth)
            .clip(RoundedCornerShape(Zen.Rail.radius))
            .background(if (selected) Zen.colors.selected else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(area.icon, contentDescription = area.title, tint = ink, modifier = Modifier.size(Zen.Rail.icon))
        Text(area.title, color = ink, fontSize = 10.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
    }
}

@Composable
private fun RailIcon(icon: ImageVector, help: String, tint: androidx.compose.ui.graphics.Color?, onClick: () -> Unit) {
    Box(
        Modifier
            .size(Zen.Rail.toolHit)
            .clip(RoundedCornerShape(8.dp))
            .clickable(interactionSource = MutableInteractionSource(), indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = help, tint = tint ?: Zen.colors.rail, modifier = Modifier.size(Zen.Rail.toolIcon))
    }
}

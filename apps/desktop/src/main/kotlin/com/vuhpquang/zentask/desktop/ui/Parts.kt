package com.vuhpquang.zentask.desktop.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Caption above a card: uppercase, semibold, tracked, like the Mac's `CardCaption`. */
@Composable
fun CardCaption(text: String, color: Color = Zen.colors.secondary, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().height(22.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text.uppercase(),
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.6.sp,
            maxLines = 1,
        )
        Spacer(Modifier.weight(1f))
        trailing()
    }
}

/** A card: a window-coloured surface? No: the card colour with a 1 dp edge, radius 12. Rows inside have no hairlines. */
@Composable
fun CardBox(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Zen.Card.radius))
            .background(Zen.colors.card)
            .border(Zen.Card.border, Zen.colors.line, RoundedCornerShape(Zen.Card.radius))
            .padding(vertical = 4.dp),
        content = content,
    )
}

/** The accent "+" square in the header (new task). */
@Composable
fun AddButton(help: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(Zen.AddButton.size)
            .clip(RoundedCornerShape(Zen.AddButton.radius))
            .background(Zen.colors.accent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.Add, contentDescription = help, tint = Zen.colors.onAccent, modifier = Modifier.size(15.dp))
    }
}

/** A plain icon button with a hover wash (search, move overdue, toolbar icons). */
@Composable
fun IconButton(icon: ImageVector, help: String, tint: Color? = null, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    Box(
        Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(if (hovered) Zen.colors.line.copy(alpha = 0.7f) else Color.Transparent)
            .hoverable(source)
            .clickable(interactionSource = source, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = help, tint = tint ?: Zen.colors.secondary, modifier = Modifier.size(15.dp))
    }
}

/** Empty-state line inside a card. */
@Composable
fun EmptyLine(text: String) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = Zen.Card.rowHeight).padding(horizontal = Zen.Card.rowPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = Zen.colors.secondary, fontSize = 12.sp)
    }
}

/** A task's check ring in its priority colour; filled with a check when done (Mac `TaskRing`). */
@Composable
fun TaskRing(done: Boolean, priority: Int, onClick: () -> Unit) {
    val base = priorityColor(priority)
    Box(
        Modifier
            .size(Zen.Today.ringSize)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (done) {
            Box(Modifier.size(Zen.Today.ringSize).clip(CircleShape).background(base.copy(alpha = if (priority == 0) 0.5f else 1f)))
            Icon(Icons.Filled.Check, contentDescription = null, tint = Zen.colors.onAccent, modifier = Modifier.size(8.dp))
        } else {
            Box(
                Modifier
                    .size(Zen.Today.ringSize)
                    .border(1.6.dp, if (priority == 0) Zen.colors.secondary.copy(alpha = 0.5f) else base, CircleShape),
            )
        }
    }
}

/** A habit's check ring: an accent ring, or a green disc with a check when done (Mac `HabitRing`). */
@Composable
fun HabitRing(done: Boolean, size: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    Box(Modifier.size(size).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        if (done) {
            Box(Modifier.size(size).clip(CircleShape).background(Zen.colors.done))
            Icon(Icons.Filled.Check, contentDescription = null, tint = Zen.colors.onAccent, modifier = Modifier.size(size * 0.42f))
        } else {
            Box(Modifier.size(size).border(2.dp, Zen.colors.accent, CircleShape))
        }
    }
}

/** Shared priority colours of the look (Mac `Palette.priority`); no priority = the secondary ink. */
@Composable
fun priorityColor(priority: Int): Color = when (priority) {
    5 -> Zen.colors.high
    3 -> Zen.colors.medium
    1 -> Zen.colors.low
    else -> Zen.colors.secondary
}

/** A row's background when it is the selected one (Mac `Palette.selectedRow`). */
@Composable
fun Modifier.rowSelected(selected: Boolean): Modifier =
    if (selected) this.background(Zen.colors.selectedRow) else this

/** A dashed vertical or horizontal rule, used for the progress chart baseline. */
fun Modifier.dashedLine(color: Color): Modifier = this.drawBehind {
    val y = size.height / 2
    drawLine(color = color, start = Offset(0f, y), end = Offset(size.width, y), strokeWidth = 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 3f)))
}

/** Clamp a title for one-line rows; the Mac shows "Untitled" for an empty title. */
fun titleOrUntitled(title: String): String = title.ifBlank { "Untitled" }

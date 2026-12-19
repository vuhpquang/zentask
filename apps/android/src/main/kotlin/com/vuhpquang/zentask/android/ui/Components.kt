package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Shared pieces of the revamp (spec 2026-12-19): captions over cards, white cards with a 1 dp edge, check rings.

/** "Schedule", "Overdue · 2": a small semibold caption over a card, with optional trailing content. */
@Composable
fun Caption(text: String, color: Color = Zen.secondary, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = color, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** A white card, radius 16, 1 dp edge; rows inside are separated by spacing. */
@Composable
fun CardBox(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceContainer).border(1.dp, Zen.border, shape).padding(vertical = 4.dp),
        content = content,
    )
}

/** A habit's ring: accent ring, or a green disc with a check when done. */
@Composable
fun HabitRing(done: Boolean, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size).clip(CircleShape)
            .then(if (done) Modifier.background(ZenColors.done) else Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)),
        contentAlignment = Alignment.Center,
    ) { if (done) Icon(Icons.Filled.Check, "Done", tint = Color.White, modifier = Modifier.size(size * 0.5f)) }
}

/** One line in a card: [leading], text, [trailing]; at least 48 dp tall. */
@Composable
fun CardRow(onClick: (() -> Unit)? = null, selected: Boolean = false, content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .then(if (selected) Modifier.background(Zen.selected) else Modifier)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

/** A 3 dp colour bar (Today's schedule). */
@Composable
fun ColorBar(color: Color, height: Dp = 20.dp) {
    Box(Modifier.size(width = 3.dp, height = height).clip(RoundedCornerShape(2.dp)).background(color))
}

/** The icon-only "+" button of an area. */
@Composable
fun AddFab(label: String, onClick: () -> Unit) {
    FloatingActionButton(onClick = onClick, shape = RoundedCornerShape(16.dp), containerColor = MaterialTheme.colorScheme.primary) {
        Icon(Icons.Filled.Add, label, tint = Color.White)
    }
}

/** A list's colour as a small square. */
@Composable
fun Swatch(color: Color, size: Dp = 10.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(3.dp)).background(color))
}

@Composable
fun Gap(h: Dp) = Spacer(Modifier.size(h))

val CaptionSize = 13.sp

/** One row of the task detail: an icon (or [leading]) and its value; tap to edit. A placeholder reads secondary. */
@Composable
fun DetailRow(icon: ImageVector?, text: String, onClick: () -> Unit, placeholder: Boolean = false, tint: Color? = null, iconTint: Color? = null,
              bold: Boolean = false, leading: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.CenterStart) {
            if (leading != null) leading() else if (icon != null) Icon(icon, null, tint = iconTint ?: Zen.secondary, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.size(10.dp))
        Text(
            text, color = if (placeholder) Zen.secondary else tint ?: MaterialTheme.colorScheme.onSurface,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

package com.vuhpquang.zentask.android.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.Area
import com.vuhpquang.zentask.android.ZenApp

/** Settings → Tabs: which bottom-bar tabs this phone shows. Tasks is always on. */
@Composable
fun TabsSection(app: ZenApp) {
    val hidden by app.hiddenTabs.collectAsState()
    Text("Tabs", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
    Text("Tasks is always shown. With only Tasks on, the bottom bar is hidden.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Column {
        for (a in Area.entries.filter { it != Area.Tasks }) {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(a.icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(a.title, Modifier.weight(1f).padding(start = 16.dp))
                Switch(checked = a.name !in hidden, onCheckedChange = { app.setTabHidden(a.name, !it) })
            }
        }
    }
}

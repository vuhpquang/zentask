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
import com.vuhpquang.zentask.android.Tool
import com.vuhpquang.zentask.android.ZenApp

/** Settings → Bottom tabs: which tabs this phone shows (Today always), and which tools sit at the top of Lists. */
@Composable
fun TabsSection(app: ZenApp) {
    val hidden by app.hiddenTabs.collectAsState()
    Caption("Tabs at the bottom")
    CardBox {
        for (a in Area.entries) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(a.icon, null, tint = Zen.secondary)
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text(a.long)
                    if (a == Area.Today) Text("Always shown", style = MaterialTheme.typography.bodySmall, color = Zen.secondary)
                }
                if (a != Area.Today) Switch(checked = a.name !in hidden, onCheckedChange = { app.setTabHidden(a.name, !it) })
            }
        }
    }
    Text("With only Today on, the bottom bar is hidden. Rewards, Countdown, Focus and Matrix are in Lists.",
        style = MaterialTheme.typography.bodySmall, color = Zen.secondary, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
    Caption("Tools in Lists", modifier = Modifier.padding(top = 12.dp))
    CardBox {
        for (t in Tool.entries) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(t.icon, null, tint = Zen.secondary)
                Text(t.title, Modifier.weight(1f).padding(start = 16.dp))
                Switch(checked = t.name !in hidden, onCheckedChange = { app.setTabHidden(t.name, !it) })
            }
        }
    }
}

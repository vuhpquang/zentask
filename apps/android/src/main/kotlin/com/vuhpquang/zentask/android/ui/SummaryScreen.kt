package com.vuhpquang.zentask.android.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.tasks.TaskSection
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** Lists → Summary in a wide window, as on the Mac: what was done and what is open in a period, by list, to copy into a report. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SummaryScreen(app: ZenApp, open: (String) -> Unit, close: () -> Unit) {
    val index by app.index.collectAsState()
    var period by rememberSaveable { mutableStateOf("week") }
    val context = LocalContext.current
    val summary = loaded(index, period) {
        val today = LocalDate.now()
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val (from, to) = when (period) {
            "today" -> today to today
            "lastweek" -> monday.minusDays(7) to monday.minusDays(1)
            "month" -> today.withDayOfMonth(1) to today.with(TemporalAdjusters.lastDayOfMonth())
            else -> monday to monday.plusDays(6)
        }
        fun ms(d: LocalDate) = d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        index?.let { app.core.summary(it, ms(from), ms(to)) }
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text("Summary") }, navigationIcon = { CloseButton(close) }, actions = {
            Hint("Copy as text") {
                IconButton(enabled = summary != null, onClick = {
                    summary?.let { context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Summary", it.text())) }
                }) { Icon(Icons.Outlined.ContentCopy, "Copy as text") }
            }
        })
    }) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Segments(listOf(Triple("today", "Today", null), Triple("week", "This week", null), Triple("lastweek", "Last week", null), Triple("month", "This month", null)), period, Modifier.fillMaxWidth()) { period = it }
            val s = summary ?: return@Column
            if (s.done.isEmpty() && s.open.isEmpty()) Text("Nothing in this period", Modifier.padding(top = 24.dp), color = Zen.secondary)
            Part("Done", s.done, app, open)
            Part("Open", s.open, app, open)
        }
    }
}

@Composable
private fun Part(name: String, sections: List<TaskSection>, app: ZenApp, open: (String) -> Unit) {
    for (section in sections) {
        Caption("$name · ${section.title} · ${section.rows.size}")
        CardBox {
            for (row in section.rows) CardRow(onClick = { open(row.task.id) }) {
                CheckCircleButton(row.task) { toggleComplete(app, row.task) }
                Spacer(Modifier.width(14.dp))
                Text(row.task.title.ifEmpty { "Untitled" }, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

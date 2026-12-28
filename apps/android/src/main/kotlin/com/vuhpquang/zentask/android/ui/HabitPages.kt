package com.vuhpquang.zentask.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.Telemetry
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.android.habitFeature
import com.vuhpquang.zentask.habits.HabitCoins
import com.vuhpquang.zentask.habits.HabitKinds
import com.vuhpquang.zentask.habits.HabitRow
import com.vuhpquang.zentask.notify.ReminderRule
import kotlinx.coroutines.delay

/** Names of the pages behind the Habits and Rewards tabs. */
object HabitPage {
    const val NEW = "new"
    const val ARRANGE = "arrange"
    const val REVIEW = "review"
    const val BADGES = "badges"
    const val ARCHIVED = "archived"
    fun one(id: String) = "one:$id"
    fun wait(id: String) = "wait:$id"
    fun edit(id: String) = "edit:$id"
    fun rule(id: String) = "rule:$id"
}

/** Shows [start] and whatever is opened from it; Back goes one page back, then [close]s. */
@Composable
fun HabitPages(app: ZenApp, start: String, close: () -> Unit) {
    var stack by rememberSaveable(start) { mutableStateOf(listOf(start)) }
    val page = stack.last()
    val back = { if (stack.size > 1) stack = stack.dropLast(1) else close() }
    val go: (String) -> Unit = { stack = stack + it }
    BackHandler(onBack = back)
    LaunchedEffect(page) { habitFeature(page)?.let(Telemetry::feature) }
    val kept = rememberSaveableStateHolder()
    // Each page keeps where it was while another lies on top of it.
    kept.SaveableStateProvider("${stack.size}:$page") {
        val id = page.substringAfter(':', "")
        when (page.substringBefore(':')) {
            "one" -> HabitDetailScreen(app, id, go, back)
            "wait" -> WaitScreen(app, id, go, back)
            "edit" -> HabitEditorScreen(app, id, back)
            "rule" -> HabitRuleScreen(app, id, back)
            HabitPage.NEW -> HabitEditorScreen(app, null, back)
            HabitPage.ARRANGE -> ArrangeScreen(app, back)
            HabitPage.REVIEW -> ReviewScreen(app, back)
            HabitPage.BADGES -> BadgesScreen(app, back)
            HabitPage.ARCHIVED -> ArchivedScreen(app, go, back)
            else -> LaunchedEffect(Unit) { close() }
        }
    }
}

@Composable
private fun HabitRuleScreen(app: ZenApp, id: String, back: () -> Unit) {
    val row = loaded(id) { app.core.habits.rows().firstOrNull { it.habit.id == id } } ?: return
    RuleEditorScreen(app, RuleSubject.of(row), ReminderRule.of(row.habit), back) { app.core.habits.setHabitRule(id, it); back() }
}

/** Archived habits, to look at or restore. */
@Composable
private fun ArchivedScreen(app: ZenApp, go: (String) -> Unit, back: () -> Unit) {
    val revision by app.revision.collectAsState()
    val rows = loaded(revision) { app.core.habits.rows().filter { it.archived } } ?: return
    Scaffold(containerColor = MaterialTheme.colorScheme.background, topBar = { PageBar("Archived", back) }) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (rows.isEmpty()) item { Text("Nothing archived", style = HabitText.body, color = Zen.secondary) }
            items(rows, key = { it.habit.id }) { r ->
                HabitCard {
                    Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).clickable { go(HabitPage.one(r.habit.id)) }.padding(start = 12.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        HabitIcon(r, 40.dp)
                        Spacer(Modifier.width(12.dp))
                        HabitNames(r, HabitWords.line(r).copy(tone = HabitLine.Mood.Plain), Modifier.weight(1f))
                        TextButton(onClick = { app.core.habitActions.unarchive(r.habit.id) }) { Text("Restore") }
                    }
                }
            }
        }
    }
}

// MARK: Wait

/** Waiting out an urge: a ring that runs down, something to do instead, and how it ended. */
@Composable
private fun WaitScreen(app: ZenApp, id: String, go: (String) -> Unit, back: () -> Unit) {
    val revision by app.revision.collectAsState()
    val rows = loaded(revision, id) { app.core.habits.rows() } ?: return
    val row = rows.firstOrNull { it.habit.id == id } ?: return
    val instead: HabitRow? = rows.firstOrNull { it.habit.id == row.habit.insteadId && !it.archived }
    var minutes by rememberSaveable(id) { mutableIntStateOf(HabitWords.wait(row.habit)) }
    // The end is a time, so leaving the page or the app doesn't stop it.
    var endsAt by rememberSaveable(id) { mutableLongStateOf(System.currentTimeMillis() + minutes * 60_000L) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(endsAt) {
        val running = System.currentTimeMillis() < endsAt
        while (System.currentTimeMillis() < endsAt) { now = System.currentTimeMillis(); delay(250) }
        now = endsAt
        if (running) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    val left = ((endsAt - now + 999) / 1000).coerceIn(0, minutes * 60L)
    val context = LocalContext.current
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background, topBar = { PageBar(row.habit.name, back) },
        bottomBar = {
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FootButton("I slipped", quiet = true) { app.slip(row); back() }
                FootButton("I made it", coins = HabitCoins.URGE) {
                    val coins = app.core.habits.urgeWon(id)
                    if (coins > 0) android.widget.Toast.makeText(context, "+$coins coins", android.widget.Toast.LENGTH_SHORT).show()
                    back()
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            ProgressRing(left / (minutes * 60f), 296.dp, 16.dp, MaterialTheme.colorScheme.primary) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    HabitIcon(row, 60.dp, round = true)
                    Text("%d:%02d".format(left / 60, left % 60), style = HabitText.number(MaterialTheme.typography.displayLarge))
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 30.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (m in HabitKinds.WAITS) {
                    val on = m == minutes
                    Text(
                        "$m min", style = HabitText.label, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        color = if (on) MaterialTheme.colorScheme.onPrimaryContainer else Zen.secondary,
                        modifier = Modifier.weight(1f).height(48.dp).clip(CircleShape)
                            .background(if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                            .selectable(on, role = Role.RadioButton) { minutes = m; endsAt = System.currentTimeMillis() + m * 60_000L }
                            .padding(top = 14.dp),
                    )
                }
            }
            if (instead != null) Column(Modifier.padding(top = 22.dp)) {
                IconCaption("Do instead", Icons.Outlined.SwapHoriz)
                HabitCard {
                    Row(Modifier.fillMaxWidth().height(68.dp).clickable { go(HabitPage.one(instead.habit.id)) }.padding(start = 12.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        HabitIcon(instead, 44.dp)
                        Spacer(Modifier.width(14.dp))
                        Text(instead.habit.name, style = HabitText.name, modifier = Modifier.weight(1f))
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(22.dp), tint = Zen.secondary)
                    }
                }
            }
        }
    }
}

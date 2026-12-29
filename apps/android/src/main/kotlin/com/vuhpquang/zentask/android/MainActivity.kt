package com.vuhpquang.zentask.android

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.HourglassBottom
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.vuhpquang.zentask.android.ui.CalendarScreen
import com.vuhpquang.zentask.android.ui.CountdownScreen
import com.vuhpquang.zentask.android.ui.FocusScreen
import com.vuhpquang.zentask.android.ui.HabitPageScreen
import com.vuhpquang.zentask.android.ui.HabitsScreen
import com.vuhpquang.zentask.android.ui.PageHost
import com.vuhpquang.zentask.android.ui.PageMotion
import com.vuhpquang.zentask.android.ui.PlacesScreen
import com.vuhpquang.zentask.android.ui.ProgressScreen
import com.vuhpquang.zentask.android.ui.RewardsScreen
import com.vuhpquang.zentask.android.ui.SearchScreen
import com.vuhpquang.zentask.android.ui.SettingsScreen
import com.vuhpquang.zentask.android.ui.StatsScreen
import com.vuhpquang.zentask.android.ui.TaskDetailScreen
import com.vuhpquang.zentask.android.ui.TasksScreen
import com.vuhpquang.zentask.android.ui.TodayScreen
import com.vuhpquang.zentask.android.ui.ZenTaskTheme
import com.vuhpquang.zentask.android.ui.rememberPageStack

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val zen = (application as ZenTaskApplication).zen
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        // Not on a restore or a launch from Recents: those replay the original intent of an old notification.
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) handle(intent)
        setContent {
            val mode by zen.themeMode.collectAsState()
            val lightId by zen.themeLight.collectAsState()
            val darkId by zen.themeDark.collectAsState()
            ZenTaskTheme(mode, lightId, darkId) { ZenTaskRoot(zen) }
        }
    }

    override fun onResume() {
        super.onResume()
        val updater = (application as ZenTaskApplication).zen.updater
        lifecycleScope.launch {
            updater.resumeAfterPermission()
            updater.checkIfDue()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** A tapped reminder opens its task. */
    private fun handle(intent: Intent?) {
        if (intent?.getStringExtra(EXTRA_QUICK_ADD) != null) {
            intent.removeExtra(EXTRA_QUICK_ADD)
            (application as ZenTaskApplication).zen.quickAdd.value = true
            return
        }
        intent?.getStringExtra(EXTRA_OPEN_LIST)?.let { key ->
            intent.removeExtra(EXTRA_OPEN_LIST)
            (application as ZenTaskApplication).zen.openList.value = key
            return
        }
        intent?.getStringExtra(EXTRA_OPEN_AREA)?.let { area ->
            intent.removeExtra(EXTRA_OPEN_AREA)
            (application as ZenTaskApplication).zen.openArea.value = area
            return
        }
        val id = intent?.getStringExtra(EXTRA_OPEN_TASK) ?: return
        intent.removeExtra(EXTRA_OPEN_TASK)
        (application as ZenTaskApplication).zen.openTask.value = id
    }

    companion object {
        const val EXTRA_OPEN_TASK = "openTask"
        /** A ListPick key to show (launcher shortcut "Today" → the Today tab; a list → Lists). */
        const val EXTRA_OPEN_LIST = "openList"
        /** An [Area] name or a page to show (the titles of the Habits and Countdown widgets). */
        const val EXTRA_OPEN_AREA = "openArea"
        /** Set by the widgets' "+": open Today with the quick-add sheet. */
        const val EXTRA_QUICK_ADD = "quickAdd"
    }
}

/** The bottom tabs (spec 2026-12-19 §2). Names are stored in `tabs.hidden`: add, never rename. */
internal enum class Area(val title: String, val icon: ImageVector) {
    Today("Today", Icons.Outlined.WbSunny),
    Calendar("Calendar", Icons.Outlined.CalendarMonth),
    Habits("Habits", Icons.Outlined.CheckCircle),
    Rewards("Rewards", Icons.Outlined.CardGiftcard),
    Lists("Lists", Icons.AutoMirrored.Outlined.List),
}

/** Tools shown as tiles at the top of Lists; hidden ones are in `tabs.hidden` too (old tab names kept). */
enum class Tool(val title: String, val icon: ImageVector) {
    Countdown("Countdown", Icons.Outlined.HourglassBottom),
    Focus("Focus", Icons.Outlined.Timer),
    Matrix("Matrix", Icons.Outlined.GridView),
}

/** A page behind the Habits tab ("habit:one:<id>", …): what notifications and widgets open. */
internal const val HABIT_PAGE = "habit:"

@Composable
private fun ZenTaskRoot(zen: ZenApp) {
    val hiddenTabs by zen.hiddenTabs.collectAsState()
    val shown = Area.entries.filter { it == Area.Today || it.name !in hiddenTabs }
    // Opens on the tab used last, like the Mac app.
    var area by rememberSaveable { mutableStateOf(shown.firstOrNull { it.name == zen.view.area } ?: Area.Today) }
    LaunchedEffect(area) { zen.view.area = area.name }
    // The tabs, and the pages over them: "settings", "search", "task:<id>", "tool:<Tool>", "habit:<HabitPage>", …
    // A page opened from another one lies on top of it, and Back returns there.
    val pages = rememberPageStack(TABS)
    val openTask by zen.openTask.collectAsState()
    LaunchedEffect(openTask) {
        openTask?.let { pages.open("task:$it"); zen.openTask.value = null }
    }
    val showPlaces by zen.showPlaces.collectAsState()
    LaunchedEffect(showPlaces) { if (showPlaces) { pages.open("places"); zen.showPlaces.value = false } }
    val quickAdd by zen.quickAdd.collectAsState()
    LaunchedEffect(quickAdd) { if (quickAdd) { pages.home(); area = Area.Today } }
    val openList by zen.openList.collectAsState()
    LaunchedEffect(openList) {
        // The launcher's "Today" shortcut opens the Today tab; any other list opens in Lists.
        if (openList == "smart:TODAY") { pages.home(); area = Area.Today; zen.openList.value = null }
        else if (openList != null) { pages.home(); area = Area.Lists }
    }
    val openArea by zen.openArea.collectAsState()
    LaunchedEffect(openArea) {
        val asked = openArea ?: return@LaunchedEffect
        if (asked.startsWith("tool:") || asked.startsWith(HABIT_PAGE)) pages.open(asked)
        else { pages.home(); area = shown.firstOrNull { it.name == asked } ?: Area.Today }
        zen.openArea.value = null
    }
    val showFocus by zen.showFocus.collectAsState()
    LaunchedEffect(showFocus) {
        if (showFocus) { pages.open("tool:Focus"); zen.showFocus.value = false }
    }
    // Pulse `feature_opened`: each area and page once per visit (not again on a rotation, or coming back to a page).
    var trackedArea by rememberSaveable { mutableStateOf<String?>(null) }
    var trackedPage by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(area) {
        if (trackedArea != area.name) { trackedArea = area.name; Telemetry.feature(areaFeature(area.name)) }
    }
    val top = pages.top
    LaunchedEffect(top.id) {
        if (top.id <= trackedPage) return@LaunchedEffect
        trackedPage = top.id
        (if (top.key.startsWith(HABIT_PAGE)) habitFeature(top.key.removePrefix(HABIT_PAGE)) else pageFeature(top.key))?.let(Telemetry::feature)
    }
    // Turning off the tab being shown goes back to Today.
    LaunchedEffect(hiddenTabs) { if (area !in shown) area = Area.Today }
    // Habits and Rewards scroll back to where they were after another tab.
    val kept = rememberSaveableStateHolder()
    PageHost(pages) {
        when {
            key == TABS -> Tabs(zen, shown, hiddenTabs, area, pages.covered, kept, ::open) { area = it }
            key == "settings" -> SettingsScreen(zen, ::back)
            key == "places" -> PlacesScreen(zen, ::back)
            key == "stats" -> StatsScreen(zen, ::back)
            key == "search" -> SearchScreen(zen, open = { open("task:$it") }, openSettings = { open("settings") }, close = ::back)
            key.startsWith("task:") -> TaskDetailScreen(zen, key.removePrefix("task:"), ::back)
            key == "tool:Countdown" -> CountdownScreen(zen, ::back)
            key == "tool:Focus" -> FocusScreen(zen, ::back)
            key.startsWith(HABIT_PAGE) -> HabitPageScreen(zen, key.removePrefix(HABIT_PAGE), go = { open(HABIT_PAGE + it) }, back = ::back)
            key == "progress" -> ProgressScreen(zen, ::back)
            else -> LaunchedEffect(Unit) { back() }
        }
    }
}

/** The first page of the app: the bottom tabs. */
private const val TABS = "tabs"

@Composable
private fun Tabs(
    zen: ZenApp, shown: List<Area>, hiddenTabs: Set<String>, area: Area, covered: Boolean, kept: SaveableStateHolder,
    open: (String) -> Unit, pick: (Area) -> Unit,
) {
    Scaffold(bottomBar = {
        if (shown.size > 1) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
            for (a in shown) {
                NavigationBarItem(selected = area == a, onClick = {
                    // Lists again while in a list: back to all lists.
                    if (area == a && a == Area.Lists) zen.openList.value = ViewState.LISTS_HOME
                    pick(a)
                }, icon = { Icon(a.icon, null) }, label = { Text(a.title) })
            }
        }
    }) { padding ->
        Box(Modifier.padding(bottom = padding.calculateBottomPadding()).fillMaxSize()) {
            // Tabs cross-fade; one that changes under a page moving away is simply there.
            Crossfade(area, animationSpec = PageMotion.tabs(covered), label = "area") { shown ->
                when (shown) {
                    Area.Today -> TodayScreen(zen, openTask = { open("task:$it") }, openSearch = { open("search") }, openProgress = { open("progress") })
                    Area.Calendar -> CalendarScreen(zen, openSearch = { open("search") })
                    Area.Habits -> kept.SaveableStateProvider("habits") {
                        HabitsScreen(zen, openSearch = { open("search") }, openRewards = if (Area.Rewards.name in hiddenTabs) null else ({ pick(Area.Rewards) }), openPage = { open(HABIT_PAGE + it) })
                    }
                    Area.Rewards -> kept.SaveableStateProvider("rewards") { RewardsScreen(zen, openPage = { open(HABIT_PAGE + it) }) }
                    Area.Lists -> TasksScreen(zen, openTask = { open("task:$it") }, openSettings = { open("settings") }, openSearch = { open("search") },
                        openStats = { open("stats") }, openTool = { open("tool:${it.name}") })
                }
            }
        }
    }
}

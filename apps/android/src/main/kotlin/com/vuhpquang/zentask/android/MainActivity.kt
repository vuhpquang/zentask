package com.vuhpquang.zentask.android

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import android.view.MotionEvent
import android.view.Menu
import android.view.KeyboardShortcutInfo
import android.view.KeyboardShortcutGroup
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.HourglassBottom
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.ui.AddActions
import com.vuhpquang.zentask.android.ui.AddStart
import com.vuhpquang.zentask.android.ui.AddTaskDialog
import com.vuhpquang.zentask.android.ui.CalendarScreen
import com.vuhpquang.zentask.android.ui.LetInScreen
import com.vuhpquang.zentask.android.ui.LocalAddActions
import com.vuhpquang.zentask.android.ui.DayBar
import com.vuhpquang.zentask.android.ui.HeldTask
import com.vuhpquang.zentask.android.ui.LocalDesk
import com.vuhpquang.zentask.android.ui.LocalOpenTask
import com.vuhpquang.zentask.android.ui.TIMELINE_SETTINGS
import com.vuhpquang.zentask.android.ui.TabLabel
import com.vuhpquang.zentask.android.ui.TaskDesk
import com.vuhpquang.zentask.android.ui.LocalPagePlace
import com.vuhpquang.zentask.android.ui.LocalRoom
import com.vuhpquang.zentask.android.ui.MatrixScreen
import com.vuhpquang.zentask.android.ui.PagePlace
import com.vuhpquang.zentask.android.ui.PageRoom
import com.vuhpquang.zentask.android.ui.PageTrail
import com.vuhpquang.zentask.android.ui.Rail
import com.vuhpquang.zentask.android.ui.Reading
import com.vuhpquang.zentask.android.ui.Room
import com.vuhpquang.zentask.android.ui.pagePlace
import com.vuhpquang.zentask.android.ui.windowRoom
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
import com.vuhpquang.zentask.android.ui.SUB_SETTINGS
import com.vuhpquang.zentask.android.ui.SubCancelHost
import com.vuhpquang.zentask.android.ui.SubPage
import com.vuhpquang.zentask.android.ui.SubPageScreen
import com.vuhpquang.zentask.android.ui.SubsScreen
import com.vuhpquang.zentask.android.ui.SummaryScreen
import com.vuhpquang.zentask.android.ui.TaskDetailScreen
import com.vuhpquang.zentask.android.ui.TasksScreen
import com.vuhpquang.zentask.android.ui.TodayScreen
import com.vuhpquang.zentask.android.ui.ZenTaskTheme
import com.vuhpquang.zentask.android.ui.rememberPageStack

class MainActivity : ComponentActivity() {
    private val keys = DeskKeys()

    private fun version(): Long = packageManager.getPackageInfo(packageName, 0).longVersionCode

    override fun onCreate(savedInstanceState: Bundle?) {
        // What another version left isn't read back: a name in it may be gone by now, and reading that would crash.
        super.onCreate(savedInstanceState?.takeIf { it.getLong(SAVED_BY) == version() })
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
            ZenTaskTheme(mode, lightId, darkId) { ZenTaskRoot(zen, keys) }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(SAVED_BY, version())
    }

    override fun onResume() {
        super.onResume()
        val zen = (application as ZenTaskApplication).zen
        zen.hours.refresh()
        zen.tellArrivals()
        val updater = zen.updater
        lifecycleScope.launch {
            updater.resumeAfterPermission()
            updater.checkIfDue()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** Shortcuts work wherever the focus is; a dialog or menu has a window, and an Esc, of its own. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val shortcut = DeskKeys.of(event.keyCode, event.isCtrlPressed, event.isAltPressed || event.isShiftPressed || event.isMetaPressed)
        if (shortcut != null && keys.run != null) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) keys.run?.invoke(shortcut)
            return true
        }
        return super.dispatchKeyEvent(event) || escCloses(event)
    }

    /** Shown by the system's list of shortcuts (Meta + /). */
    override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>, menu: Menu?, deviceId: Int) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        data += KeyboardShortcutGroup(getString(R.string.app_name), listOf(
            KeyboardShortcutInfo("Add", KeyEvent.KEYCODE_N, KeyEvent.META_CTRL_ON), KeyboardShortcutInfo("Search", KeyEvent.KEYCODE_K, KeyEvent.META_CTRL_ON),
        ) + Area.entries.mapIndexed { i, a -> KeyboardShortcutInfo(a.long, KeyEvent.KEYCODE_1 + i, KeyEvent.META_CTRL_ON) })
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val plain = SamsungPen.plain(event) ?: return super.dispatchTouchEvent(event)
        return super.dispatchTouchEvent(plain).also { plain.recycle() }
    }

    /** A tapped reminder opens its task; a scanned sign-in code asks about its device. */
    private fun handle(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val zen = (application as ZenTaskApplication).zen
            val code = intent.dataString?.let(zen.core.account::code)
            if (code != null) zen.letIn.value = code else zen.openArea.value = ACCOUNT_PAGE
            return
        }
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
            // A button that opens the app doesn't take its notification away by itself.
            intent.getStringExtra(EXTRA_DISMISS)?.let { SubNotices.cancel(this, it) }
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
        /** The notification whose button opened this. */
        const val EXTRA_DISMISS = "dismiss"
        /** Set by the widgets' "+": open Today with the quick-add sheet. */
        const val EXTRA_QUICK_ADD = "quickAdd"
        /** In the saved state: the version code that wrote it. */
        private const val SAVED_BY = "savedBy"
    }
}

/** The bottom tabs (spec 2026-12-19 §2). Names are stored in `tabs.hidden`: add, never rename. */
internal enum class Area(val title: String, val icon: ImageVector, /** Its name where there is room for it. */ val long: String = title) {
    Today("Today", Icons.Outlined.WbSunny),
    Calendar("Calendar", Icons.Outlined.CalendarMonth),
    Habits("Habits", Icons.Outlined.CheckCircle),
    Subscriptions("Subs", Icons.Outlined.CreditCard, "Subscriptions"),
    Lists("Lists", Icons.AutoMirrored.Outlined.List),
}

/** Tools shown as tiles at the top of Lists; hidden ones are in `tabs.hidden` too (old tab names kept: Rewards was a tab until 2027-01). */
enum class Tool(val title: String, val icon: ImageVector) {
    Rewards("Rewards", Icons.Outlined.CardGiftcard),
    Countdown("Countdown", Icons.Outlined.HourglassBottom),
    Focus("Focus", Icons.Outlined.Timer),
    Matrix("Matrix", Icons.Outlined.GridView),
}

/** The tabs that are switched on; Today always is. */
internal fun shownAreas(hidden: Set<String>): List<Area> = Area.entries.filter { it == Area.Today || it.name !in hidden }

/** A tab, and the page over it if there is one. */
internal data class Opening(val area: Area, val page: String? = null)

/** What [name] opens: an [Area] kept in `view.area` or asked for by a widget, also one from before a tab became a tool. */
internal fun opening(name: String, hidden: Set<String>): Opening {
    val shown = shownAreas(hidden)
    if (name == Tool.Rewards.name) return Opening(if (Area.Habits in shown) Area.Habits else Area.Today, if (name in hidden) null else "tool:$name")
    return Opening(shown.firstOrNull { it.name == name } ?: Area.Today)
}

/** A page behind the Habits tab ("habit:one:<id>", …): what notifications and widgets open. */
internal const val HABIT_PAGE = "habit:"

/** A page behind the Subs tab ("sub:one:<id>", …), named by [SubPage]. */
internal const val SUB_PAGE = "sub:"

/** Settings → Account & sync on its own, and the page about a device that wants in (followed by its code). */
internal const val ACCOUNT_PAGE = "account"
internal const val LET_IN_PAGE = "letin:"

@Composable
private fun ZenTaskRoot(zen: ZenApp, keys: DeskKeys) {
    val room = windowRoom()
    val adds = remember { AddActions() }
    val desk = rememberCoroutineScope().let { scope -> remember { TaskDesk(zen, scope) } }
    val hiddenTabs by zen.hiddenTabs.collectAsState()
    val shown = remember(hiddenTabs) { shownAreas(hiddenTabs) }
    // Opens on the tab used last, like the Mac app.
    val start = remember { opening(zen.view.area, hiddenTabs) }
    var area by rememberSaveable { mutableStateOf(start.area) }
    LaunchedEffect(area) { zen.view.area = area.name }
    // The tabs, and the pages over them: "settings", "search", "task:<id>", "tool:<Tool>", "habit:<HabitPage>", "sub:<SubPage>", …
    // A page opened from another one lies on top of it, and Back returns there.
    val pages = rememberPageStack(*listOfNotNull(TABS, start.page).toTypedArray())
    val openTask by zen.openTask.collectAsState()
    LaunchedEffect(openTask) {
        openTask?.let { pages.open("task:$it"); zen.openTask.value = null }
    }
    val showPlaces by zen.showPlaces.collectAsState()
    LaunchedEffect(showPlaces) { if (showPlaces) { pages.open("places"); zen.showPlaces.value = false } }
    val letIn by zen.letIn.collectAsState()
    LaunchedEffect(letIn) {
        val key = LET_IN_PAGE + (letIn ?: return@LaunchedEffect)
        // The next code takes the place of one that is still shown.
        if (pages.top.key.startsWith(LET_IN_PAGE)) pages.swap(key) else pages.open(key)
        zen.letIn.value = null
    }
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
        when {
            // A notification's "Cancel…": the question over the details.
            asked.startsWith(SUB_PAGE + SubPage.CANCEL) -> asked.substringAfterLast(':').let { pages.open(SUB_PAGE + SubPage.one(it)); zen.subCancel.value = it }
            asked.startsWith("tool:") || asked.startsWith(HABIT_PAGE) || asked.startsWith(SUB_PAGE) || asked == ACCOUNT_PAGE || asked == SUB_SETTINGS -> pages.open(asked)
            else -> opening(asked, hiddenTabs).let { to -> pages.home(); area = to.area; to.page?.let { pages.open(it) } }
        }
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
        when {
            top.key.startsWith(HABIT_PAGE) -> habitFeature(top.key.removePrefix(HABIT_PAGE))
            top.key.startsWith(SUB_PAGE) -> subFeature(top.key.removePrefix(SUB_PAGE))
            else -> pageFeature(top.key)
        }?.let(Telemetry::feature)
    }
    // Turning off the tab being shown goes back to Today.
    LaunchedEffect(hiddenTabs) { if (area !in shown) area = Area.Today }
    // Habits and Subs scroll back to where they were after another tab.
    val kept = rememberSaveableStateHolder()

    // A wide window: the rail switches tabs from anywhere, and a task left open beside its list is there again on coming back.
    val leftOpen = rememberSaveable(saver = mapSaver({ it.toMap() }, { m -> mutableStateMapOf<String, String>().apply { m.forEach { (k, v) -> put(k, v as String) } } })) { mutableStateMapOf<String, String>() }
    fun place(key: String, host: String) = pagePlace(key, host, room, area)
    fun beside(): Boolean = pages.top.key.startsWith("task:") && pages.trail.depth == 2 && place(pages.top.key, TABS) == PagePlace.Pane
    fun go(to: Area) {
        val open = pages.top.key.takeIf { beside() }
        if (to == area && (open != null || !pages.covered)) return
        if (open != null) leftOpen[area.name] = open
        else if (to != area && !pages.covered) leftOpen.remove(area.name)
        pages.home()
        area = to
        leftOpen[to.name]?.let { if (place(it, TABS) == PagePlace.Pane) pages.open(it, moving = false) }
    }
    // With columns the habit or subscription picked is always beside its list, so it needs no page of its own there.
    LaunchedEffect(top.id, room.panes, area) {
        if (pages.trail.depth != 2 || place(top.key, TABS) != PagePlace.Pane) return@LaunchedEffect
        val id = top.key.substringAfterLast(':')
        when {
            top.key.startsWith("${HABIT_PAGE}one:") -> { zen.view.habitPick = id; zen.habitPicked.value = id }
            top.key.startsWith("${SUB_PAGE}one:") -> { zen.view.subPick = id; zen.subPicked.value = id }
            else -> return@LaunchedEffect
        }
        pages.home()
    }
    var adding by remember { mutableStateOf(false) }
    if (adding) AddTaskDialog(zen, AddStart(), desk.snackbar, rememberCoroutineScope(), { pages.open("task:$it") }) { adding = false }
    fun addNow() {
        // From a page over the tabs (Settings, Search…) back to the tab first, so the new thing shows.
        if (pages.trail.depth > 1 && !beside() && adds.now?.here != true) pages.home()
        adds.now?.run?.invoke() ?: run { adding = true }
    }
    // Set after every composition, so a shortcut acts on what is on screen now.
    SideEffect {
        keys.run = { k ->
            when (k) {
                DeskKeys.Shortcut.Add -> addNow()
                DeskKeys.Shortcut.Search -> if (pages.top.key != "search") pages.open("search")
                is DeskKeys.Shortcut.Tab -> Area.entries.getOrNull(k.index)?.takeIf { it in shown }?.let { if (room.rail) go(it) else { pages.home(); area = it } }
            }
        }
    }
    DisposableEffect(Unit) { onDispose { keys.run = null } }

    CompositionLocalProvider(LocalRoom provides room, LocalAddActions provides adds, LocalDesk provides desk.takeIf { room.rail }, LocalOpenTask provides pages.top.key.takeIf { room.rail && it.startsWith("task:") }?.removePrefix("task:")) {
        val full = pages.trail.pages.lastOrNull { it.fate == PageTrail.Fate.Here && (it.key == TABS || place(it.key, TABS) == PagePlace.Full) }?.key ?: TABS
        Box(Modifier.fillMaxSize()) {
        PageHost(
            pages, room = if (room.rail) PageRoom(Room.RAIL_WIDTH, room.side, room.pane(area)) else PageRoom(), place = ::place,
            rail = { Rail(zen, shown, Tool.entries.filter { it.name !in hiddenTabs }, area.takeIf { full == TABS }, full, adds.now, ::addNow, ::go) { if (it != full) { if (full != TABS) pages.home(); pages.open(it) } } },
        ) {
            when {
                key == TABS -> Tabs(zen, shown, hiddenTabs, area, pages.covered, kept, ::open, closeBeside = { pages.home() }) { if (room.rail) go(it) else area = it }
                key == "settings" -> Reading { SettingsScreen(zen, close = ::back) }
                key == TIMELINE_SETTINGS -> SettingsScreen(zen, "timeline", ::back)
                key == SUB_SETTINGS -> Reading(LocalPagePlace.current == PagePlace.Full) { SettingsScreen(zen, "subs", ::back) }
                key == ACCOUNT_PAGE -> Reading { SettingsScreen(zen, "account", ::back) }
                key.startsWith(LET_IN_PAGE) -> Reading { LetInScreen(zen, key.removePrefix(LET_IN_PAGE), ::back) }
                key == "places" -> Reading { PlacesScreen(zen, ::back) }
                key == "stats" -> Reading { StatsScreen(zen, ::back) }
                key == "summary" -> Reading { SummaryScreen(zen, { open("task:$it") }, ::back) }
                key == "search" -> Reading { SearchScreen(zen, open = { open("task:$it") }, openSettings = { open("settings") }, close = ::back) }
                key.startsWith("task:") -> TaskDetailScreen(zen, key.removePrefix("task:"), ::back)
                key == "tool:Rewards" -> RewardsScreen(zen, ::back) { open(HABIT_PAGE + it) }
                key == "tool:Countdown" -> CountdownScreen(zen, ::back)
                key == "tool:Focus" -> Reading { FocusScreen(zen, ::back) }
                key == "tool:Matrix" -> MatrixScreen(zen, { open("task:$it") }, ::back)
                key.startsWith(HABIT_PAGE) -> Reading(LocalPagePlace.current == PagePlace.Full) { HabitPageScreen(zen, key.removePrefix(HABIT_PAGE), go = { open(HABIT_PAGE + it) }, back = ::back) }
                key.startsWith(SUB_PAGE) -> Reading(LocalPagePlace.current == PagePlace.Full) { SubPageScreen(zen, key.removePrefix(SUB_PAGE), go = { open(SUB_PAGE + it) }, openSettings = { open(SUB_SETTINGS) }, back = ::back) }
                key == "progress" -> ProgressScreen(zen, ::back)
                else -> LaunchedEffect(Unit) { back() }
            }
        }
        SubCancelHost(zen)
        // Over every column: where a dragged task can go, the task itself, and what was just done to one.
        if (room.rail) {
            if (area == Area.Lists && full == TABS) DayBar(zen, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = Room.RAIL_WIDTH + 12.dp, end = 12.dp, bottom = 12.dp).widthIn(max = 860.dp))
            SnackbarHost(desk.snackbar, Modifier.align(Alignment.BottomCenter).imePadding().navigationBarsPadding().padding(start = Room.RAIL_WIDTH).widthIn(max = 560.dp))
            HeldTask(zen, desk)
        }
        }
    }
}

/** The first page of the app: the tabs. */
internal const val TABS = "tabs"

@Composable
private fun Tabs(
    zen: ZenApp, shown: List<Area>, hiddenTabs: Set<String>, area: Area, covered: Boolean, kept: SaveableStateHolder,
    open: (String) -> Unit, closeBeside: () -> Unit, pick: (Area) -> Unit,
) {
    val wide = LocalRoom.current.rail
    Scaffold(bottomBar = {
        if (shown.size > 1 && !wide) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
            for (a in shown) {
                NavigationBarItem(selected = area == a, onClick = {
                    // Lists again while in a list: back to all lists.
                    if (area == a && a == Area.Lists) zen.openList.value = ViewState.LISTS_HOME
                    pick(a)
                }, icon = { Icon(a.icon, null) }, label = { TabLabel { Text(a.title, maxLines = 1, softWrap = false) } })
            }
        }
    }) { padding ->
        // The keyboard covers the tabs: a page that makes room for it must not count them twice.
        val bar = PaddingValues(bottom = if (wide) 0.dp else padding.calculateBottomPadding())
        Box(Modifier.padding(bar).consumeWindowInsets(bar).fillMaxSize()) {
            // Tabs cross-fade; one that changes under a page moving away is simply there.
            Crossfade(area, animationSpec = PageMotion.tabs(covered), label = "area") { shown ->
                when (shown) {
                    Area.Today -> TodayScreen(zen, openTask = { open("task:$it") }, openSearch = { open("search") }, openProgress = { open("progress") }, openTimeline = { open(TIMELINE_SETTINGS) })
                    Area.Calendar -> CalendarScreen(zen, openSearch = { open("search") })
                    Area.Habits -> kept.SaveableStateProvider("habits") {
                        HabitsScreen(zen, openSearch = { open("search") }, openRewards = if (Tool.Rewards.name in hiddenTabs) null else ({ open("tool:${Tool.Rewards.name}") }), closeBeside = closeBeside, openPage = { open(HABIT_PAGE + it) })
                    }
                    Area.Subscriptions -> kept.SaveableStateProvider("subs") {
                        SubsScreen(zen, openSearch = { open("search") }, openSettings = { open(SUB_SETTINGS) }, closeBeside = closeBeside, openPage = { open(SUB_PAGE + it) })
                    }
                    Area.Lists -> TasksScreen(zen, openTask = { open("task:$it") }, openSettings = { open("settings") }, openSearch = { open("search") },
                        openStats = { open("stats") }, openTool = { open("tool:${it.name}") }, openPage = open, closeBeside = closeBeside)
                }
            }
        }
    }
}

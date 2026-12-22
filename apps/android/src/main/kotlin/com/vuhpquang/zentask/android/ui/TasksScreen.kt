@file:OptIn(ExperimentalMaterial3Api::class)

package com.vuhpquang.zentask.android.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.ViewState
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.model.Project
import com.vuhpquang.zentask.model.Task
import com.vuhpquang.zentask.model.TaskStatus
import com.vuhpquang.zentask.tasks.SmartList
import com.vuhpquang.zentask.tasks.TaskFilter
import com.vuhpquang.zentask.tasks.TaskIndex
import com.vuhpquang.zentask.tasks.TaskRow
import com.vuhpquang.zentask.tasks.TaskSection
import com.vuhpquang.zentask.tasks.isDone
import kotlinx.coroutines.launch
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Settings
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** What the task list shows (saved across rotation as a string). */
sealed interface ListPick {
    data class Smart(val list: SmartList) : ListPick
    data class InProject(val id: String) : ListPick
    data class WithTag(val name: String) : ListPick
    data class Custom(val id: String) : ListPick
    /** The Eisenhower Matrix (open tasks by priority). */
    data object Matrix : ListPick

    val filter: TaskFilter
        get() = when (this) {
            is Smart -> TaskFilter.Smart(list)
            is InProject -> TaskFilter.InProject(id)
            is WithTag -> TaskFilter.WithTag(name)
            is Custom -> TaskFilter.Custom(id)
            Matrix -> TaskFilter.Smart(SmartList.ALL)
        }

    val key: String
        get() = when (this) {
            is Smart -> "smart:${list.name}"
            is InProject -> "project:$id"
            is WithTag -> "tag:$name"
            is Custom -> "custom:$id"
            Matrix -> "matrix:"
        }

    companion object {
        fun parse(key: String): ListPick {
            val (kind, value) = key.split(":", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
            return when (kind) {
                "project" -> InProject(value)
                "tag" -> WithTag(value)
                "custom" -> Custom(value)
                "matrix" -> Matrix
                else -> Smart(SmartList.entries.firstOrNull { it.name == value } ?: SmartList.TODAY)
            }
        }
    }
}

fun smartTitle(list: SmartList) = when (list) {
    SmartList.ALL -> "All"
    SmartList.TODAY -> "Today"
    SmartList.TOMORROW -> "Tomorrow"
    SmartList.NEXT_7_DAYS -> "Next 7 days"
    SmartList.INBOX -> "Inbox"
    SmartList.COMPLETED -> "Completed"
    SmartList.WONT_DO -> "Won't do"
    SmartList.TRASH -> "Trash"
}

fun smartIcon(list: SmartList): ImageVector = when (list) {
    SmartList.ALL -> Icons.Filled.ViewAgenda
    SmartList.TODAY -> Icons.Filled.WbSunny
    SmartList.TOMORROW -> Icons.Filled.Today
    SmartList.NEXT_7_DAYS -> Icons.Filled.CalendarMonth
    SmartList.INBOX -> Icons.Filled.Inbox
    SmartList.COMPLETED -> Icons.Filled.CheckCircle
    SmartList.WONT_DO -> Icons.Outlined.Circle
    SmartList.TRASH -> Icons.Filled.Delete
}

/** "Today 10:30", "Tomorrow", "Mon, 30 Oct" — the day of a task, in the phone's zone. */
fun dateText(dayMillis: Long, task: Task): String {
    val zone = ZoneId.systemDefault()
    val day = Instant.ofEpochMilli(dayMillis).atZone(zone).toLocalDate()
    val today = LocalDate.now(zone)
    val label = when (day) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        today.minusDays(1) -> "Yesterday"
        else -> day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "EEE, d MMM" else "d MMM yyyy"))
    }
    val at = task.startDate ?: task.dueDate
    if (task.isAllDay || at == null) return label
    return label + " " + Instant.ofEpochMilli(at).atZone(zone).toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm"))
}

fun listName(index: TaskIndex?, id: String): String = index?.projects?.firstOrNull { it.id == id }?.name ?: "Inbox"

fun liveLists(index: TaskIndex?): List<Project> =
    index?.projects.orEmpty().filter { !it.isInbox && !it.closed && it.trashedAt == null && !it.deleted }.sortedBy { it.sortOrder }

@Composable
fun TasksScreen(app: ZenApp, openSettings: () -> Unit, openSearch: () -> Unit, openStats: () -> Unit = {}, openTool: (com.vuhpquang.zentask.android.Tool) -> Unit = {}) {
    val index by app.index.collectAsState()
    // "home" = the Lists tab itself (tools, smart lists, lists); any other key is the list being shown.
    var pickKey by rememberSaveable { mutableStateOf(app.view.listPick) }
    androidx.compose.runtime.LaunchedEffect(pickKey) { app.view.listPick = pickKey }
    var openTaskId by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    val listAsked by app.openList.collectAsState()
    // "Today" is the Today tab's (the root answers it): the list shown here stays the one to come back to.
    androidx.compose.runtime.LaunchedEffect(listAsked) { listAsked?.takeIf { it != "smart:TODAY" }?.let { pickKey = it; app.openList.value = null } }
    val scope = rememberCoroutineScope()
    val snackbar = remember { androidx.compose.material3.SnackbarHostState() }
    var sorting by remember { mutableStateOf(false) }
    var planning by remember { mutableStateOf(false) }

    // The list shown may have been deleted since, here or on another device. Keyed on the index only: a list just made
    // is picked before the index that knows it arrives.
    androidx.compose.runtime.LaunchedEffect(index) {
        index?.let { if (pickKey != LISTS_HOME && !ViewState.stillThere(pickKey, it)) pickKey = LISTS_HOME }
    }

    openTaskId?.let { id ->
        TaskDetailScreen(app, id) { openTaskId = null }
        return
    }
    if (pickKey == LISTS_HOME) {
        ListsHome(app, index, onPick = { pickKey = it.key }, openSettings = openSettings, openStats = openStats, openSearch = openSearch, openTool = openTool)
        return
    }
    val pick = ListPick.parse(pickKey)
    androidx.activity.compose.BackHandler { pickKey = LISTS_HOME }
    run {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(title(index, pick), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = { IconButton(onClick = { pickKey = LISTS_HOME }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Lists") } },
                    actions = {
                        IconButton(onClick = openSearch) { Icon(Icons.Filled.Search, "Search") }
                        if (pick == ListPick.Smart(SmartList.TODAY)) IconButton(onClick = { planning = true }) { Icon(Icons.Filled.WbTwilight, "Plan my day") }
                        if (pick != ListPick.Matrix) IconButton(onClick = { sorting = true }) { Icon(Icons.AutoMirrored.Filled.Sort, "Group and sort") }
                        val project = (pick as? ListPick.InProject)?.let { p -> index?.projects?.firstOrNull { it.id == p.id } }
                        if (project != null && project.id != Project.INBOX_ID) ListMenu(app, project) { pickKey = LISTS_HOME }
                        val filter = (pick as? ListPick.Custom)?.let { c -> index?.filters?.firstOrNull { it.id == c.id } }
                        if (filter != null) FilterMenu(app, index, filter) { pickKey = LISTS_HOME }
                    },
                )
            },
            snackbarHost = { androidx.compose.material3.SnackbarHost(snackbar) },
            floatingActionButton = {
                val kanban = (pick as? ListPick.InProject)?.let { p -> index?.projects?.firstOrNull { it.id == p.id }?.viewMode == "kanban" } == true
                if (pick != ListPick.Matrix && !kanban && (pick !is ListPick.Smart || pick.list !in setOf(SmartList.COMPLETED, SmartList.WONT_DO, SmartList.TRASH))) {
                    AddFab("Add task") { adding = true }
                }
            },
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                val project = (pick as? ListPick.InProject)?.let { p -> index?.projects?.firstOrNull { it.id == p.id } }
                when {
                    pick == ListPick.Matrix -> MatrixBoard(app, index) { openTaskId = it }
                    project != null && project.viewMode == "kanban" -> KanbanBoard(app, index, project) { openTaskId = it }
                    else -> TaskList(app, index, pick, snackbar) { openTaskId = it }
                }
            }
        }
    }
    if (adding) QuickAddSheet(app, index, pick) { adding = false }
    if (sorting) SortSheet(app, pick) { sorting = false }
    index?.let { idx -> if (planning) PlanDayDialog(app, idx) { planning = false } }
}

private val LIST_COLORS = listOf("#5B5FE9", "#8B5CF6", "#EC4899", "#EF4444", "#F59E0B", "#10B981", "#06B6D4", "#64748B")

/** "…" for a list: rename and recolour, or move it to Trash (its tasks go with it and come back with it). */
@Composable
private fun ListMenu(app: ZenApp, project: Project, left: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var trashing by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, "List options") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Edit list") }, onClick = { open = false; editing = true })
            val kanban = project.viewMode == "kanban"
            DropdownMenuItem(text = { Text(if (kanban) "View as list" else "View as kanban") }, onClick = {
                open = false
                app.core.listActions.setViewMode(project.id, if (kanban) "list" else "kanban")
            })
            val context = androidx.compose.ui.platform.LocalContext.current
            DropdownMenuItem(text = { Text("Add to home screen") }, onClick = {
                open = false
                if (!com.vuhpquang.zentask.android.Shortcuts.pinList(context, project)) {
                    android.widget.Toast.makeText(context, "This home screen can't add shortcuts", android.widget.Toast.LENGTH_SHORT).show()
                }
            })
            DropdownMenuItem(text = { Text("Move to Trash") }, onClick = { open = false; trashing = true })
        }
    }
    if (editing) {
        ListDialog("Edit list", project.name, project.color ?: LIST_COLORS.first(), confirm = "Save", close = { editing = false }) { name, color ->
            if (name != project.name) app.core.listActions.rename(project.id, name)
            if (color != project.color) app.core.listActions.setColor(project.id, color)
        }
    }
    if (trashing) {
        AlertDialog(
            onDismissRequest = { trashing = false },
            title = { Text("Move \"${project.name}\" to Trash?") },
            text = { Text("Its tasks move to Trash with it. Restore the list from Trash on the Mac to bring them back.") },
            confirmButton = { TextButton(onClick = { trashing = false; app.core.listActions.trash(project.id); left() }) { Text("Move to Trash") } },
            dismissButton = { TextButton(onClick = { trashing = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ListDialog(heading: String, initialName: String, initialColor: String, confirm: String, close: () -> Unit, save: (String, String) -> Unit) {
    var name by remember { mutableStateOf(initialName) }
    var color by remember { mutableStateOf(initialColor) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(heading) },
        text = {
            Column {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (c in LIST_COLORS) {
                        val selected = c.equals(color, ignoreCase = true)
                        Box(
                            Modifier.size(26.dp).background(ZenColors.hex(c) ?: Color.Gray, androidx.compose.foundation.shape.CircleShape)
                                .clickable { color = c },
                            contentAlignment = Alignment.Center,
                        ) { if (selected) Icon(Icons.Filled.Check, "Selected", tint = Color.White, modifier = Modifier.size(16.dp)) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { save(name.trim(), color); close() }, enabled = name.isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
    )
}

private fun title(index: TaskIndex?, pick: ListPick): String = when (pick) {
    is ListPick.Smart -> smartTitle(pick.list)
    is ListPick.InProject -> listName(index, pick.id)
    is ListPick.WithTag -> "#" + pick.name
    is ListPick.Custom -> index?.filters?.firstOrNull { it.id == pick.id }?.name ?: "Smart list"
    ListPick.Matrix -> "Eisenhower Matrix"
}

private const val LISTS_HOME = ViewState.LISTS_HOME

/**
 * The Lists tab (spec 2026-12-19 §3): Countdown, Focus and Matrix as tiles, then smart lists, lists, tags, and Completed /
 * Won't do / Trash. Tapping one opens it; back comes here.
 */
@Composable
private fun ListsHome(
    app: ZenApp, index: TaskIndex?, onPick: (ListPick) -> Unit, openSettings: () -> Unit, openStats: () -> Unit,
    openSearch: () -> Unit, openTool: (com.vuhpquang.zentask.android.Tool) -> Unit,
) {
    val counts = remember(index) { index?.let { app.core.sidebarCounts(it) }.orEmpty() }
    fun count(p: ListPick) = counts[app.core.filterKey(p.filter)] ?: 0
    val hidden by app.hiddenTabs.collectAsState()
    var creating by remember { mutableStateOf(false) }
    var newFilter by remember { mutableStateOf(false) }
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(
            Modifier.padding(top = padding.calculateTopPadding()).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Lists", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                IconButton(onClick = openSearch) { Icon(Icons.Filled.Search, "Search") }
                IconButton(onClick = openSettings) { Icon(Icons.Outlined.Settings, "Settings") }
            }
            val tools = com.vuhpquang.zentask.android.Tool.entries.filter { it.name !in hidden }
            if (tools.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (tool in tools) {
                        val shape = RoundedCornerShape(16.dp)
                        Column(
                            Modifier.weight(1f).clip(shape).background(MaterialTheme.colorScheme.surfaceContainer).border(1.dp, Zen.border, shape)
                                .clickable { if (tool == com.vuhpquang.zentask.android.Tool.Matrix) { com.vuhpquang.zentask.android.Telemetry.feature("matrix"); onPick(ListPick.Matrix) } else openTool(tool) }
                                .padding(vertical = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(tool.icon, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(6.dp))
                            Text(tool.title, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
            Caption("Smart lists", trailing = {
                IconButton(onClick = { newFilter = true }) { Icon(Icons.Filled.Add, "New smart list", tint = Zen.secondary) }
            })
            CardBox {
                for (list in listOf(SmartList.TOMORROW, SmartList.NEXT_7_DAYS, SmartList.INBOX, SmartList.ALL)) {
                    if (app.core.smartListMode(list) == "hide") continue
                    val p = ListPick.Smart(list)
                    if (app.core.smartListMode(list) == "nonempty" && count(p) == 0) continue
                    HomeRow(smartTitle(list), count(p), leading = { Icon(smartIcon(list), null, tint = Zen.secondary, modifier = Modifier.size(20.dp)) }) { onPick(p) }
                }
                for (f in index?.filters.orEmpty()) {
                    val p = ListPick.Custom(f.id)
                    HomeRow((f.icon?.let { "$it " } ?: "") + f.name, count(p), leading = { Icon(Icons.Outlined.FilterAlt, null, tint = Zen.secondary, modifier = Modifier.size(20.dp)) }) { onPick(p) }
                }
            }
            if (newFilter) FilterEditorDialog(app, index, null, close = { newFilter = false }) { onPick(ListPick.Custom(it.id)) }
            Spacer(Modifier.height(8.dp))
            Caption("Lists", trailing = {
                IconButton(onClick = { creating = true }) { Icon(Icons.Filled.Add, "New list", tint = Zen.secondary) }
            })
            if (creating) {
                ListDialog("New list", initialName = "", initialColor = LIST_COLORS.first(), confirm = "Create", close = { creating = false }) { name, color ->
                    val created = app.core.listActions.createList(name, color)
                    onPick(ListPick.InProject(created.id))
                }
            }
            CardBox {
                for (project in liveLists(index)) {
                    val p = ListPick.InProject(project.id)
                    HomeRow(project.name, count(p), leading = { Swatch(ZenColors.hex(project.color) ?: MaterialTheme.colorScheme.primary, 12.dp) }) { onPick(p) }
                }
                if (liveLists(index).isEmpty()) CardRow { Text("No lists yet. Tap + to make one.", color = Zen.secondary) }
            }
            val tags = index?.tags.orEmpty().filter { !it.deleted }
            if (tags.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Caption("Tags")
                CardBox {
                    for (t in tags) {
                        val p = ListPick.WithTag(t.name)
                        HomeRow("#" + t.label.ifEmpty { t.name }, count(p), leading = { Icon(Icons.Filled.Tag, null, tint = ZenColors.hex(t.color) ?: Zen.secondary, modifier = Modifier.size(20.dp)) }) { onPick(p) }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            CardBox {
                for (list in listOf(SmartList.COMPLETED, SmartList.WONT_DO, SmartList.TRASH)) {
                    HomeRow(smartTitle(list), 0, leading = { Icon(smartIcon(list), null, tint = Zen.secondary, modifier = Modifier.size(20.dp)) }) { onPick(ListPick.Smart(list)) }
                }
                HomeRow("Statistics", 0, leading = { Icon(Icons.Outlined.BarChart, null, tint = Zen.secondary, modifier = Modifier.size(20.dp)) }, onClick = openStats)
            }
            val update by app.updater.state.collectAsState()
            (update as? com.vuhpquang.zentask.android.AppUpdater.State.Available)?.let { u ->
                TextButton(onClick = openSettings) { Text("Update to ${u.update.version}") }
            }
        }
    }
}

@Composable
private fun HomeRow(label: String, count: Int, leading: @Composable () -> Unit, onClick: () -> Unit) {
    CardRow(onClick = onClick) {
        Box(Modifier.width(32.dp)) { leading() }
        Text(label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (count > 0) Text("$count", style = MaterialTheme.typography.bodyMedium, color = Zen.secondary)
    }
}

@Composable
private fun DrawerHeading(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 28.dp, top = 16.dp, bottom = 4.dp))
}

@Composable
private fun DrawerRow(label: String, icon: ImageVector, tint: Color?, count: Int, selected: Boolean, onClick: () -> Unit) {
    NavigationDrawerItem(
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        icon = { Icon(icon, null, tint = tint ?: MaterialTheme.colorScheme.onSurfaceVariant) },
        badge = { if (count > 0) Text("$count") },
        selected = selected,
        onClick = onClick,
        modifier = Modifier.padding(horizontal = 12.dp),
    )
}

@Composable
private fun TaskList(app: ZenApp, index: TaskIndex?, pick: ListPick, snackbar: androidx.compose.material3.SnackbarHostState, open: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val viewOptions = remember(index, pick) { app.core.viewOptions(pick.filter) }
    val sections = remember(index, pick) {
        index?.let { app.core.sections(it, pick.filter, viewOptions) }.orEmpty()
    }
    val folded = remember(pick) { mutableStateListOf<String>().apply { addAll(app.view.folded(pick.key)) } }
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("zentask.plan", android.content.Context.MODE_PRIVATE) }
    var planDismissed by remember { mutableStateOf(prefs.getInt("lastShown", 0) == app.core.todayStamp()) }
    var planning by remember { mutableStateOf(false) }
    val planCount = remember(index) { index?.let { app.core.dayPlan(it).sumOf { s -> s.rows.size } } ?: 0 }
    val showPlanCard = pick == ListPick.Smart(SmartList.TODAY) && !planDismissed && planCount > 0
    fun dismissPlan() { planDismissed = true; prefs.edit().putInt("lastShown", app.core.todayStamp()).apply() }
    if (planning && index != null) PlanDayDialog(app, index) { planning = false; dismissPlan() }
    if (index != null && sections.isEmpty() && !showPlanCard) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Filled.CheckCircle, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.outline)
                Spacer(Modifier.height(8.dp))
                Text(if (pick == ListPick.Smart(SmartList.TODAY)) "Nothing due today" else "No tasks", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize().animateContentSize()) {
        if (showPlanCard) item(key = "plan") {
            androidx.compose.material3.ElevatedCard(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).animateItem()) {
                Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.WbTwilight, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Plan your day", fontWeight = FontWeight.SemiBold)
                        Text("$planCount overdue or upcoming tasks to pick from", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { planning = true }) { Text("Plan") }
                    IconButton(onClick = { dismissPlan() }) { Icon(Icons.Filled.Close, "Not today") }
                }
            }
        }
        for (section in sections) {
            val isFolded = section.key in folded
            if (section.title.isNotEmpty()) {
                item(key = "h:" + section.key) {
                    Box(Modifier.animateItem()) {
                        SectionHeader(section, isFolded, trailing = if (section.key == "date:Overdue") ("Move to today" to { index?.let { app.core.moveOverdueToToday(it) }; Unit }) else null) {
                            if (isFolded) folded.remove(section.key) else folded.add(section.key)
                            app.view.setFolded(pick.key, folded.toSet())
                        }
                    }
                }
            }
            if (!isFolded || section.title.isEmpty()) {
                items(section.rows, key = { section.key + ":" + it.task.id }) { row ->
                    // Trash has its own Restore / Delete forever in the task's menu.
                    Column(Modifier.animateItem()) {
                        SwipeTaskRow(app, row.task, enabled = row.task.trashedAt == null, trashed = { offerUndoTrash(app, it, snackbar, scope) }) {
                            TaskRowItem(app, index, row, showList = pick !is ListPick.InProject, barColor = ZenColors.hex(section.color), showDetails = !viewOptions.hideDetails) { open(row.task.id) }
                        }
                        // Subtasks under their parent, indented like on the Mac; each has its own check and swipe.
                        for (sub in row.subtasks) {
                            SwipeTaskRow(app, sub, enabled = sub.trashedAt == null, trashed = { offerUndoTrash(app, it, snackbar, scope) }) {
                                SubtaskRow(app, sub) { open(sub.id) }
                            }
                        }
                    }
                }

            }
        }
        item { Spacer(Modifier.height(96.dp)) }
    }
}

@Composable
private fun SectionHeader(section: TaskSection, folded: Boolean, trailing: Pair<String, () -> Unit>? = null, toggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = toggle).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (folded) Icons.Filled.KeyboardArrowRight else Icons.Filled.KeyboardArrowDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(6.dp))
        Text(section.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(8.dp))
        Text("${section.rows.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (trailing != null) {
            Spacer(Modifier.weight(1f))
            TextButton(onClick = trailing.second) { Text(trailing.first) }
        }
    }
}

/** "Plan my day": tick overdue / upcoming / important undated tasks to put on today (times kept). */
@Composable
fun PlanDayDialog(app: ZenApp, index: TaskIndex, close: () -> Unit) {
    val sections = remember(index) { app.core.dayPlan(index) }
    val picked = remember { mutableStateListOf<String>() }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Plan my day") },
        text = {
            if (sections.isEmpty()) Text("Nothing to plan: no overdue, upcoming or important tasks.")
            else LazyColumn(Modifier.heightIn(max = 460.dp)) {
                for (s in sections) {
                    item(key = s.key) { Text(s.title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)) }
                    items(s.rows, key = { s.key + it.task.id }) { row ->
                        val id = row.task.id
                        Row(Modifier.fillMaxWidth().clickable { if (id in picked) picked.remove(id) else picked.add(id) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.Checkbox(checked = id in picked, onCheckedChange = { if (it) picked.add(id) else picked.remove(id) })
                            Column(Modifier.weight(1f)) {
                                Text(row.task.title.ifEmpty { "Untitled" }, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                val day = app.core.taskDayMillis(index, row.task)
                                if (day != null) Text(dateText(day, row.task), style = MaterialTheme.typography.labelSmall,
                                    color = if (row.overdue) Zen.high else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = picked.isNotEmpty(), onClick = { app.core.planToday(picked.toList()); close() }) {
                Text(if (picked.isEmpty()) "Add to today" else "Add ${picked.size} to today")
            }
        },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
    )
}

@Composable
fun CheckCircleButton(task: Task, onToggle: () -> Unit) {
    val wontDo = task.status == TaskStatus.WONT_DO
    val color = if (wontDo) MaterialTheme.colorScheme.outline else Zen.priority(task.priority, MaterialTheme.colorScheme.outline)
    // Ticking shows the check first, then completes (the row leaves the list a moment later).
    var ticked by remember(task.id, task.isDone) { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val done = task.isDone || wontDo || ticked
    val fill by androidx.compose.animation.animateColorAsState(if (done) color.copy(alpha = 0.85f) else Color.Transparent, label = "check fill")
    Box(
        Modifier.size(22.dp).clip(androidx.compose.foundation.shape.CircleShape)
            .background(fill)
            .border(1.8.dp, color, androidx.compose.foundation.shape.CircleShape)
            .clickable {
                if (task.isDone || wontDo) onToggle()
                else if (!ticked) {
                    ticked = true
                    scope.launch { kotlinx.coroutines.delay(350); onToggle() }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.animation.AnimatedVisibility(done, enter = androidx.compose.animation.scaleIn() + androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
            if (wontDo) Icon(Icons.Filled.Close, "Won't do", tint = Zen.onAccent, modifier = Modifier.size(16.dp))
            else Icon(Icons.Filled.Check, "Done", tint = Zen.onAccent, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun TaskRowItem(app: ZenApp, index: TaskIndex?, row: TaskRow, showList: Boolean, barColor: Color?, showDetails: Boolean = true, open: () -> Unit) {
    val task = row.task
    Row(
        Modifier.fillMaxWidth().clickable(onClick = open).padding(start = if (barColor != null) 0.dp else 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        if (barColor != null) {
            Box(Modifier.width(3.dp).height(36.dp).background(barColor))
            Spacer(Modifier.width(13.dp))
        }
        CheckCircleButton(task) { toggleComplete(app, task) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                task.title.ifEmpty { "Untitled" },
                style = MaterialTheme.typography.bodyLarge,
                textDecoration = if (task.isDone) TextDecoration.LineThrough else null,
                color = if (task.isDone) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (showDetails) preview(task)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            val day = index?.let { app.core.taskDayMillis(it, task) }
            val meta = buildList {
                if (day != null) add(dateText(day, task))
                if (row.checklistTotal > 0) add("${row.checklistDone}/${row.checklistTotal}")
                task.tags.forEach { add("#$it") }
                if (showList && row.projectName.isNotEmpty()) add(row.projectName)
            }
            if (meta.isNotEmpty()) {
                Text(
                    meta.joinToString("  ·  "),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (row.overdue) Zen.overdue else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

fun toggleComplete(app: ZenApp, task: Task) {
    if (task.isDone || task.status == TaskStatus.WONT_DO) app.core.actions.uncomplete(task.id) else app.core.actions.complete(task.id)
}

/** First non-empty line of the notes, without Markdown marks. */
fun preview(task: Task): String? {
    val text = if (task.kind == Task.KIND_CHECKLIST && task.desc.isNotEmpty()) task.desc else task.content
    return text.lineSequence().map { com.vuhpquang.zentask.tasks.MarkdownLite.plain(it.trim()).trimStart('#', '>', '*', '-', '•', ' ') }.firstOrNull { it.isNotEmpty() }?.take(200)
}

/** The quick-add bottom sheet: quick-add syntax (dates, #tag, !priority, ~list), chips for what it found. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun QuickAddSheet(app: ZenApp, index: TaskIndex?, pick: ListPick, close: () -> Unit) {
    androidx.compose.runtime.LaunchedEffect(Unit) { com.vuhpquang.zentask.android.Telemetry.feature("quick_add") }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var text by remember { mutableStateOf(app.quickAddText.value.also { app.quickAddText.value = "" }.ifEmpty { app.view.quickAddDraft }) }
    // Closing the sheet by accident keeps what was typed.
    androidx.compose.runtime.LaunchedEffect(text) { app.view.quickAddDraft = text }
    val focus = remember { FocusRequester() }
    val projects = remember(index) { index?.projects.orEmpty().filter { !it.closed } }
    val parsed = remember(text, projects) { app.core.parseQuickAdd(text, projects, emptySet()) }
    fun add() {
        if (parsed.title.isBlank()) return
        app.core.quickAdd(text, pick.filter, projects, emptySet())
        text = ""
    }
    ModalBottomSheet(onDismissRequest = close, sheetState = sheet) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp).imePadding()) {
            TextField(
                value = text, onValueChange = { text = it },
                placeholder = { Text("What would you like to do?") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent),
            )
            Text("Try: tomorrow 9am #work !high ~list", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp))
            Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (t in parsed.tokens) AssistChip(onClick = {}, label = { Text(t.label) })
            }
            val templates = remember(index) { app.core.templateActions.list() }
            if (templates.isNotEmpty()) {
                Text("From a template (long-press to delete)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp))
                var deleting by remember { mutableStateOf<com.vuhpquang.zentask.model.TaskTemplate?>(null) }
                Row(Modifier.padding(vertical = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (tpl in templates) {
                        Row(
                            Modifier.clip(RoundedCornerShape(8.dp))
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                .combinedClickable(onClick = {
                                    app.core.templateActions.use(tpl.id, pick.filter, (pick as? ListPick.InProject)?.id)
                                    close()
                                }, onLongClick = { deleting = tpl })
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.NoteAdd, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(6.dp))
                            Text(tpl.name.ifBlank { tpl.title }, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                deleting?.let { tpl ->
                    Confirm("Delete template \"${tpl.name}\"?", "Tasks already made from it stay.", "Delete",
                        onConfirm = { app.core.templateActions.delete(tpl.id); deleting = null; close() }, onDismiss = { deleting = null })
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = close) { Text("Close") }
                TextButton(onClick = { add() }, enabled = parsed.title.isNotBlank()) { Text("Add") }
            }
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}

/** A task's own page: title, notes, date, priority, list, checklist, subtasks; complete or trash. */
@Composable
fun TaskDetailScreen(app: ZenApp, taskId: String, close: () -> Unit) {
    val index by app.index.collectAsState()
    val task = index?.task(taskId)
    androidx.activity.compose.BackHandler(onBack = close)
    if (task == null) {
        LaunchedEffect(index) { if (index != null) close() }
        return
    }
    // Drafts of the two text fields, each with the value it was loaded from. Only a field the user changed
    // is written, so a newer title or note synced from another device is never reverted by an untouched field;
    // an untouched field follows the synced value. Saved while typing (debounced), on stop and on leaving.
    var title by rememberSaveable(taskId) { mutableStateOf(task.title) }
    var titleBase by rememberSaveable(taskId) { mutableStateOf(task.title) }
    var notes by rememberSaveable(taskId) { mutableStateOf(task.content) }
    var notesBase by rememberSaveable(taskId) { mutableStateOf(task.content) }
    var picking by remember { mutableStateOf<String?>(null) }
    var newItem by remember { mutableStateOf("") }
    var newSub by remember { mutableStateOf("") }
    if (title == titleBase && task.title != titleBase) { title = task.title; titleBase = task.title }
    if (notes == notesBase && task.content != notesBase) { notes = task.content; notesBase = task.content }
    fun commit() {
        val t = title.trim()
        if (title != titleBase && t.isNotEmpty()) { app.core.actions.rename(taskId, t); titleBase = title }
        if (notes != notesBase) { app.core.actions.setContent(taskId, notes); notesBase = notes }
    }
    LaunchedEffect(title, notes) {
        kotlinx.coroutines.delay(800)
        commit()
    }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(taskId, lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_STOP) commit() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); commit() }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(listName(index, task.projectId)) },
                navigationIcon = { IconButton(onClick = { commit(); close() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = { TaskMenu(app, task) { close() } },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CheckCircleButton(task) { toggleComplete(app, task) }
                Spacer(Modifier.width(12.dp))
                TextField(
                    value = title, onValueChange = { title = it },
                    textStyle = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                    colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                )
            }
            Column(Modifier.padding(vertical = 8.dp)) {
                val day = index?.let { app.core.taskDayMillis(it, task) }
                DetailRow(Icons.Outlined.CalendarMonth, day?.let { dateText(it, task) } ?: "Add a date", onClick = { picking = "date" },
                    placeholder = day == null, tint = if (day != null && !task.isDone && day < LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()) Zen.overdue else null)
                if (day != null) ReminderChip(app, task, expanded = picking == "reminder", open = { picking = "reminder" }, close = { picking = null })
                if (day != null) RepeatChip(app, task, day, expanded = picking == "repeat", open = { picking = "repeat" }, close = { picking = null })
                if (day != null) StartRemindingChip(app, task, expanded = picking == "remindFrom", open = { picking = "remindFrom" }, close = { picking = null })
                Box {
                    val listColor = ZenColors.hex(index?.projects?.firstOrNull { it.id == task.projectId }?.color) ?: MaterialTheme.colorScheme.primary
                    DetailRow(null, listName(index, task.projectId), onClick = { picking = "list" }, leading = { Swatch(listColor, 12.dp) })
                    DropdownMenu(expanded = picking == "list", onDismissRequest = { picking = null }) {
                        DropdownMenuItem(text = { Text("Inbox") }, onClick = { app.core.actions.move(task.id, Project.INBOX_ID); picking = null })
                        for (p in liveLists(index)) DropdownMenuItem(text = { Text(p.name) }, onClick = { app.core.actions.move(task.id, p.id); picking = null })
                    }
                }
                Box {
                    val pc = Zen.priority(task.priority, Zen.secondary)
                    DetailRow(if (task.priority > 0) Icons.Filled.Flag else Icons.Outlined.Flag, if (task.priority > 0) priorityTitle(task.priority) else "No priority",
                        onClick = { picking = "priority" }, placeholder = task.priority == 0, tint = pc.takeIf { task.priority > 0 }, iconTint = pc, bold = task.priority > 0)
                    DropdownMenu(expanded = picking == "priority", onDismissRequest = { picking = null }) {
                        for ((p, name) in listOf(5 to "High", 3 to "Medium", 1 to "Low", 0 to "None")) {
                            DropdownMenuItem(text = { Text(name) }, leadingIcon = { Icon(Icons.Filled.Flag, null, tint = Zen.priority(p, MaterialTheme.colorScheme.outline)) },
                                onClick = { app.core.actions.setPriority(task.id, p); picking = null })
                        }
                    }
                }
                TagChips(app, index, task)
                LocationChip(app, task, expanded = picking == "location", open = { picking = "location" }, close = { picking = null }, managePlaces = { app.showPlaces.value = true })
            }
            val items = index?.items(task.id).orEmpty()
            var addingStep by remember(taskId) { mutableStateOf(false) }
            run {
                val done = items.count { it.status != 0 }
                Caption(if (items.isEmpty()) "Steps" else "Steps · $done/${items.size}", modifier = Modifier.padding(top = 8.dp), trailing = {
                    IconButton(onClick = { addingStep = true }) { Icon(Icons.Filled.Add, "Add a step", tint = Zen.secondary) }
                })
                for (item in items) {
                    Row(Modifier.fillMaxWidth().clickable { app.core.actions.toggleItem(item.id) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (item.status != 0) Icons.Filled.CheckCircle else Icons.Outlined.Circle, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Text(item.title, textDecoration = if (item.status != 0) TextDecoration.LineThrough else null)
                    }
                }
                if (addingStep) AddLine("New step", newItem, { newItem = it }) { app.core.actions.addItem(task.id, newItem.trim()); newItem = "" }
            }
            var addingSub by remember(taskId) { mutableStateOf(false) }
            if (task.parentId == null) {
                Caption("Subtasks", modifier = Modifier.padding(top = 8.dp), trailing = {
                    IconButton(onClick = { addingSub = true }) { Icon(Icons.Filled.Add, "Add subtask", tint = Zen.secondary) }
                })
                for (sub in index?.subtasks(task.id).orEmpty()) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        CheckCircleButton(sub) { toggleComplete(app, sub) }
                        Spacer(Modifier.width(10.dp))
                        Text(sub.title, textDecoration = if (sub.isDone) TextDecoration.LineThrough else null)
                    }
                }
                if (addingSub) AddLine("New subtask", newSub, { newSub = it }) { runCatching { app.core.actions.addSubtask(task.id, newSub.trim()) }; newSub = "" }
            }
            Caption("Notes", modifier = Modifier.padding(top = 8.dp))
            var editingNotes by remember(taskId) { mutableStateOf(false) }
            if (!editingNotes && com.vuhpquang.zentask.tasks.MarkdownLite.hasMarkdown(notes)) {
                // Markdown shown formatted; tap to edit, tap a to-do box to tick it.
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(8.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                        .clickable { editingNotes = true }.padding(12.dp),
                ) {
                    MarkdownNotes(notes) { i -> notes = com.vuhpquang.zentask.tasks.MarkdownLite.toggleTodo(notes, i); commit() }
                }
            } else {
                val focusNotes = remember { FocusRequester() }
                var notesHadFocus by remember { mutableStateOf(false) }
                OutlinedTextField(
                    value = notes, onValueChange = { notes = it }, placeholder = { Text("Notes (Markdown works)") },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).focusRequester(focusNotes)
                        .onFocusChanged { f ->
                            // Edit mode from the first focus until focus really leaves (the first callback is "unfocused"),
                            // so typing Markdown never swaps the field out.
                            if (f.isFocused) { editingNotes = true; notesHadFocus = true } else if (notesHadFocus) { editingNotes = false; notesHadFocus = false }
                        },
                    minLines = 3,
                )
                LaunchedEffect(editingNotes) { if (editingNotes) runCatching { focusNotes.requestFocus() } }
            }
            val rev by app.revision.collectAsState()
            AttachmentsSection(app, task.id, rev)
            Spacer(Modifier.height(48.dp))
        }
    }
    if (picking == "date") DueDialog(app, task) { picking = null }
}

/**
 * "Start reminding" for a weekly / monthly repeating task: from a weekday, a day of the month or the month's first
 * weekday, the task reminds daily at its reminder time until done. Hidden for other repeats.
 */
@Composable
private fun StartRemindingChip(app: ZenApp, task: Task, expanded: Boolean, open: () -> Unit, close: () -> Unit) {
    val rule = task.repeatRule.orEmpty()
    val monthly = "FREQ=MONTHLY" in rule
    if (!monthly && "FREQ=WEEKLY" !in rule) return
    // A value meant for the other cycle (day 20 on a weekly task) means nothing: show it as unset.
    val value = task.remindFrom?.takeIf { it in remindFromChoices(monthly) }
    Box {
        DetailRow(Icons.Filled.EventRepeat, if (value == null) "Start reminding: only on the day" else "Remind " + remindFromLabel(monthly, value).replaceFirstChar { it.lowercase() },
            onClick = open, placeholder = value == null)
        DropdownMenu(expanded = expanded, onDismissRequest = close) {
            if (task.reminders.isEmpty()) DropdownMenuItem(text = { Text("Add a reminder time first") }, onClick = {}, enabled = false)
            for (d in remindFromChoices(monthly)) {
                DropdownMenuItem(text = { Text(remindFromLabel(monthly, d, none = "Only on the day")) }, onClick = { app.core.actions.setRemindFrom(task.id, d); close() })
            }
        }
    }
}

/** Repeat for a dated task: the same presets as the Mac app (based on the task's day), or none. */
@Composable
private fun RepeatChip(app: ZenApp, task: Task, dayMillis: Long, expanded: Boolean, open: () -> Unit, close: () -> Unit) {
    val date = Instant.ofEpochMilli(dayMillis).atZone(ZoneId.systemDefault()).toLocalDate()
    val code = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")[date.dayOfWeek.value - 1]
    val weekday = date.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())
    val presets = listOf(
        "RRULE:FREQ=DAILY;INTERVAL=1" to "Daily",
        "RRULE:FREQ=WEEKLY;INTERVAL=1;BYDAY=MO,TU,WE,TH,FR" to "Every weekday (Mon–Fri)",
        "RRULE:FREQ=WEEKLY;INTERVAL=1;BYDAY=$code" to "Weekly on $weekday",
        "RRULE:FREQ=MONTHLY;INTERVAL=1;BYMONTHDAY=${date.dayOfMonth}" to "Monthly on day ${date.dayOfMonth}",
        "RRULE:FREQ=YEARLY;INTERVAL=1" to "Yearly on ${date.format(DateTimeFormatter.ofPattern("d MMMM"))}",
    )
    val rule = task.repeatRule
    Box {
        DetailRow(Icons.Filled.Repeat, rule?.let { app.core.describeRepeat(it) } ?: "Does not repeat", onClick = open, placeholder = rule == null)
        DropdownMenu(expanded = expanded, onDismissRequest = close) {
            for ((r, title) in presets) {
                DropdownMenuItem(
                    text = { Text(title) },
                    leadingIcon = { Icon(if (r == rule) Icons.Filled.CheckCircle else Icons.Outlined.Circle, null, tint = MaterialTheme.colorScheme.primary) },
                    onClick = { app.core.actions.setRepeat(task.id, r, task.repeatFrom); close() },
                )
            }
            if (rule != null) {
                DropdownMenuItem(text = { Text("Don't repeat") }, onClick = { app.core.actions.setRepeat(task.id, null, null); close() })
            }
        }
    }
}

/** Reminders for a dated task: the shared presets for timed or all-day tasks, toggled on and off. */
@Composable
private fun ReminderChip(app: ZenApp, task: Task, expanded: Boolean, open: () -> Unit, close: () -> Unit) {
    val presets = if (task.isAllDay) com.vuhpquang.zentask.tasks.ReminderPresets.allDay else com.vuhpquang.zentask.tasks.ReminderPresets.timed
    val label = when (task.reminders.size) {
        0 -> "No reminder"
        1 -> com.vuhpquang.zentask.tasks.ReminderPresets.title(task.reminders[0]) ?: "1 reminder"
        else -> "${task.reminders.size} reminders"
    }
    Box {
        DetailRow(Icons.Outlined.NotificationsNone, label, onClick = open, placeholder = task.reminders.isEmpty())
        DropdownMenu(expanded = expanded, onDismissRequest = close) {
            for ((trigger, title) in presets) {
                val on = trigger in task.reminders
                DropdownMenuItem(
                    text = { Text(title) },
                    leadingIcon = { Icon(if (on) Icons.Filled.CheckCircle else Icons.Outlined.Circle, null, tint = MaterialTheme.colorScheme.primary) },
                    onClick = { app.core.actions.setReminders(task.id, if (on) task.reminders - trigger else task.reminders + trigger) },
                )
            }
            if (task.reminders.isNotEmpty()) {
                DropdownMenuItem(text = { Text("No reminder") }, onClick = { app.core.actions.setReminders(task.id, emptyList()); close() })
            }
        }
    }
}

fun priorityTitle(p: Int) = when (p) { 5 -> "High"; 3 -> "Medium"; 1 -> "Low"; else -> "Priority" }

@Composable
private fun AddLine(hint: String, value: String, onChange: (String) -> Unit, submit: () -> Unit) {
    TextField(
        value = value, onValueChange = onChange, placeholder = { Text(hint) },
        leadingIcon = { Icon(Icons.Filled.Add, null) },
        singleLine = true, modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { if (value.isNotBlank()) submit() }),
        colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent),
    )
}

/** Date (and optional time) for a task; Clear removes it. */
@Composable
private fun DueDialog(app: ZenApp, task: Task, close: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val current = (task.startDate ?: task.dueDate)?.let { Instant.ofEpochMilli(it).atZone(zone) }
    val dateState = rememberDatePickerState(initialSelectedDateMillis = (current?.toLocalDate() ?: LocalDate.now(zone)).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli())
    var withTime by remember { mutableStateOf(!task.isAllDay && current != null) }
    val timeState = rememberTimePickerState(initialHour = current?.hour ?: 9, initialMinute = current?.minute ?: 0, is24Hour = true)
    DatePickerDialog(
        onDismissRequest = close,
        confirmButton = {
            TextButton(onClick = {
                val picked = dateState.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).toLocalDate() } ?: LocalDate.now(zone)
                val at = if (withTime) picked.atTime(LocalTime.of(timeState.hour, timeState.minute)).atZone(zone) else picked.atStartOfDay(zone)
                app.core.actions.setDue(task.id, at.toInstant().toEpochMilli(), !withTime)
                close()
            }) { Text("OK") }
        },
        dismissButton = {
            TextButton(onClick = { app.core.actions.setDue(task.id, null, false); close() }) { Text("Clear") }
        },
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            // Quick picks, like the Mac's date popover.
            val today = LocalDate.now(zone)
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((label, d) in listOf("Today" to today, "Tomorrow" to today.plusDays(1), "Next week" to today.plusDays((8 - today.dayOfWeek.value).toLong()))) {
                    AssistChip(onClick = { dateState.selectedDateMillis = d.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli() }, label = { Text(label) })
                }
            }
            // No title/headline: the quick picks say it, and the time row needs the room.
            DatePicker(state = dateState, showModeToggle = false, title = null, headline = null)
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Time", Modifier.weight(1f))
                Switch(checked = withTime, onCheckedChange = { withTime = it })
            }
            AnimatedVisibility(withTime) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TimePicker(state = timeState) }
            }
        }
    }
}

/** A simple confirm dialog. */
@Composable
fun Confirm(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Suppress("unused")
private val circle = CircleShape

@Composable
private fun SubtaskRow(app: ZenApp, task: Task, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = open).padding(start = 48.dp, end = 16.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        CheckCircleButton(task) { toggleComplete(app, task) }
        Spacer(Modifier.width(12.dp))
        Text(
            task.title.ifEmpty { "Untitled" }, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textDecoration = if (task.isDone) TextDecoration.LineThrough else null,
            color = if (task.isDone) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
    }
}

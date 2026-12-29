package com.vuhpquang.zentask.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.outlined.WbTwilight
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vuhpquang.zentask.android.Area
import com.vuhpquang.zentask.android.ZenApp
import com.vuhpquang.zentask.model.Project
import com.vuhpquang.zentask.model.Task
import com.vuhpquang.zentask.tasks.SmartList
import com.vuhpquang.zentask.tasks.TaskIndex
import com.vuhpquang.zentask.tasks.TaskRow
import com.vuhpquang.zentask.tasks.TaskSection
import com.vuhpquang.zentask.tasks.isDone
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Lists nothing is added to. */
private val CLOSED = setOf(SmartList.COMPLETED, SmartList.WONT_DO, SmartList.TRASH)

/**
 * Lists in a wide window (approved canvas XBWk2WuujkLzvBKWHhGkGZ), like the Mac: all lists on the left (behind the title
 * where there is no room for them), one list, and the task picked in it on the right.
 */
@Composable
internal fun ListsWide(
    app: ZenApp, index: TaskIndex?, pickKey: String, pick: (ListPick) -> Unit, openTask: (String) -> Unit, openPage: (String) -> Unit,
) {
    val room = LocalRoom.current
    // The phone's page of all lists, and the Matrix (a page of its own on the rail), have no column here.
    val shown = remember(pickKey) { ListPick.parse(pickKey).takeIf { it.key == pickKey && it != ListPick.Matrix } ?: ListPick.Smart(SmartList.TODAY) }
    var drawer by remember { mutableStateOf(false) }
    if (room.sidebar && drawer) drawer = false
    val project = (shown as? ListPick.InProject)?.let { p -> index?.projects?.firstOrNull { it.id == p.id } }
    val kanban = project?.viewMode == "kanban"
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(Modifier.fillMaxSize()) {
            if (room.sidebar) {
                Sidebar(app, index, shown, pick, openPage, Modifier.width(232.dp))
                VerticalDivider(color = Zen.border)
            }
            Box(Modifier.weight(1f)) { ListColumn(app, index, shown, project, if (room.sidebar) null else ({ drawer = true }), openTask) { pick(ListPick.Smart(SmartList.TODAY)) } }
            // The open task is drawn over this column. A board takes the room when no task is open.
            if (room.panes && (!kanban || LocalOpenTask.current != null)) {
                VerticalDivider(color = Zen.border)
                Box(Modifier.width(room.pane(Area.Lists)).fillMaxHeight(), contentAlignment = Alignment.Center) { Text("No task selected", color = Zen.secondary) }
            }
        }
        BackHandler(drawer) { drawer = false }
        AnimatedVisibility(drawer, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = PageMotion.SCRIM)).clickable(remember { MutableInteractionSource() }, null) { drawer = false })
        }
        AnimatedVisibility(drawer, enter = slideInHorizontally { -it }, exit = slideOutHorizontally { -it }) {
            Sidebar(app, index, shown, { drawer = false; pick(it) }, { drawer = false; openPage(it) }, Modifier.width(280.dp))
        }
    }
}

@Composable
private fun Sidebar(app: ZenApp, index: TaskIndex?, shown: ListPick, pick: (ListPick) -> Unit, openPage: (String) -> Unit, modifier: Modifier) {
    val counts = remember(index) { index?.let { app.core.sidebarCounts(it) }.orEmpty() }
    fun count(p: ListPick) = counts[app.core.filterKey(p.filter)] ?: 0
    val desk = LocalDesk.current
    val today = LocalDate.now()
    var adding by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var newFilter by remember { mutableStateOf(false) }
    if (creating) ListDialog("New list", initialName = "", initialColor = LIST_COLORS.first(), confirm = "Create", close = { creating = false }) { name, color -> pick(ListPick.InProject(app.core.listActions.createList(name, color).id)) }
    if (newFilter) FilterEditorDialog(app, index, null, close = { newFilter = false }) { pick(ListPick.Custom(it.id)) }
    Column(
        modifier.fillMaxHeight().background(Zen.sidebar).statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).padding(top = 12.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        @Composable fun smart(list: SmartList, drop: ((Task) -> Unit)? = null) {
            val p = ListPick.Smart(list)
            SideRow(smartTitle(list), if (list in CLOSED) 0 else count(p), shown == p, drop, { pick(p) }) { SideIcon(outlined(list), it) }
        }
        for (list in listOf(SmartList.TODAY, SmartList.TOMORROW, SmartList.NEXT_7_DAYS, SmartList.INBOX, SmartList.ALL)) {
            val mode = app.core.smartListMode(list)
            if (mode == "hide" || (mode == "nonempty" && count(ListPick.Smart(list)) == 0)) continue
            smart(list, when (list) {
                SmartList.TODAY -> ({ desk?.toDay(it, today) })
                SmartList.TOMORROW -> ({ desk?.toDay(it, today.plusDays(1)) })
                SmartList.INBOX -> ({ desk?.toList(it, Project.INBOX_ID, "Inbox") })
                else -> null
            })
        }
        for (f in index?.filters.orEmpty()) {
            val p = ListPick.Custom(f.id)
            SideRow((f.icon?.let { "$it " } ?: "") + f.name, count(p), shown == p, null, { pick(p) }) { SideIcon(Icons.Outlined.FilterAlt, it) }
        }
        SideRow("Summary", 0, false, null, { openPage("summary") }) { SideIcon(Icons.Outlined.Description, it) }
        SideRow("Statistics", 0, false, null, { openPage("stats") }) { SideIcon(Icons.Outlined.BarChart, it) }
        Caption("Lists", modifier = Modifier.padding(start = 12.dp, top = 6.dp)) {
            Box {
                Hint("New list") { IconButton(onClick = { adding = true }) { Icon(Icons.Filled.Add, "New list", tint = MaterialTheme.colorScheme.primary) } }
                DropdownMenu(adding, { adding = false }) {
                    DropdownMenuItem(text = { Text("New list") }, leadingIcon = { Swatch(MaterialTheme.colorScheme.primary, 14.dp) }, onClick = { adding = false; creating = true })
                    DropdownMenuItem(text = { Text("New smart list") }, leadingIcon = { Icon(Icons.Outlined.FilterAlt, null, tint = Zen.secondary) }, onClick = { adding = false; newFilter = true })
                }
            }
        }
        for (project in liveLists(index)) {
            val p = ListPick.InProject(project.id)
            var menu by remember(project.id) { mutableStateOf(false) }
            Box {
                SideRow(project.name, count(p), shown == p, { desk?.toList(it, project.id, project.name) }, { pick(p) }, { menu = true }) { Swatch(ZenColors.hex(project.color) ?: MaterialTheme.colorScheme.primary, 14.dp) }
                ListMenuItems(app, project, menu, { menu = false }) { if (shown == p) pick(ListPick.Smart(SmartList.TODAY)) }
            }
        }
        val tags = index?.tags.orEmpty().filter { !it.deleted }
        if (tags.isNotEmpty()) Caption("Tags", modifier = Modifier.padding(start = 12.dp, top = 10.dp))
        for (t in tags) {
            val p = ListPick.WithTag(t.name)
            SideRow(t.name, count(p), shown == p, null, { pick(p) }) { Icon(Icons.Outlined.Tag, null, Modifier.size(20.dp), tint = ZenColors.hex(t.color) ?: Zen.secondary) }
        }
        Spacer(Modifier.size(12.dp))
        smart(SmartList.COMPLETED)
        smart(SmartList.WONT_DO)
        smart(SmartList.TRASH) { desk?.trash(it) }
        val update by app.updater.state.collectAsState()
        (update as? com.vuhpquang.zentask.android.AppUpdater.State.Available)?.let { u -> TextButton(onClick = { openPage("settings") }) { Text("Update to ${u.update.version}") } }
    }
}

/** Line icons, like the rail's. */
private fun outlined(list: SmartList): ImageVector = when (list) {
    SmartList.ALL -> Icons.Outlined.Layers
    SmartList.TODAY -> Icons.Outlined.WbSunny
    SmartList.TOMORROW -> Icons.Outlined.WbTwilight
    SmartList.NEXT_7_DAYS -> Icons.Outlined.DateRange
    SmartList.INBOX -> Icons.Outlined.Inbox
    SmartList.COMPLETED -> Icons.Outlined.CheckCircle
    SmartList.WONT_DO -> Icons.Outlined.Cancel
    SmartList.TRASH -> Icons.Outlined.Delete
}

@Composable
private fun SideIcon(icon: ImageVector, on: Boolean) = Icon(icon, null, Modifier.size(20.dp), tint = if (on) MaterialTheme.colorScheme.onPrimaryContainer else Zen.rail)

/** One line of the sidebar; a task can be dropped on it when [drop] says what that does. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SideRow(label: String, count: Int, on: Boolean, drop: ((Task) -> Unit)?, open: () -> Unit, menu: (() -> Unit)? = null, leading: @Composable (Boolean) -> Unit) {
    var over by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    val ink = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.fillMaxWidth().heightIn(min = 42.dp).clip(shape)
            .then(if (drop != null) Modifier.dropPlace({ over = it != null }) { t, _ -> over = false; drop(t) } else Modifier)
            .then(if (on || over) Modifier.background(MaterialTheme.colorScheme.primaryContainer) else Modifier)
            .then(if (over) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
            .combinedClickable(onLongClick = menu, onClick = open).secondaryClick(menu).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(32.dp)) { leading(on) }
        Text(label, Modifier.weight(1f), color = ink, fontWeight = if (on) FontWeight.Bold else null, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (count > 0) Text("$count", style = MaterialTheme.typography.bodyMedium, color = if (on) ink else Zen.secondary)
    }
}

/** One list: its name and options, "Add a task", and its tasks in a card per group. */
@Composable
private fun ListColumn(app: ZenApp, index: TaskIndex?, pick: ListPick, project: Project?, lists: (() -> Unit)?, openTask: (String) -> Unit, left: () -> Unit) {
    val desk = LocalDesk.current
    val scope = rememberCoroutineScope()
    val kanban = project?.viewMode == "kanban"
    val takes = pick !is ListPick.Smart || pick.list !in CLOSED
    var sorting by remember { mutableStateOf(false) }
    var planning by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var ask by remember { mutableIntStateOf(0) }
    val scroll = rememberSaveable(pick.key, saver = LazyListState.Saver) { LazyListState() }
    LaunchedEffect(ask) { if (ask > 0) scroll.scrollToItem(0) }
    if (takes) AddButton("Add task") { if (kanban) adding = true else ask++ }
    if (adding && desk != null) AddTaskDialog(app, AddStart.of(pick), desk.snackbar, scope, openTask) { adding = false }
    if (sorting) SortSheet(app, pick) { sorting = false }
    if (planning) index?.let { PlanDayDialog(app, it) { planning = false } }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 4.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).then(if (lists != null) Modifier.clickable(onClickLabel = "Lists", onClick = lists) else Modifier).heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (pick) {
                    is ListPick.InProject -> Swatch(ZenColors.hex(project?.color) ?: MaterialTheme.colorScheme.primary, 16.dp)
                    is ListPick.Smart -> Icon(outlined(pick.list), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                    is ListPick.WithTag -> Icon(Icons.Outlined.Tag, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                    else -> Icon(Icons.Outlined.FilterAlt, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                }
                Text(title(index, pick).removePrefix("#"), Modifier.weight(1f, fill = false).padding(start = 12.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val open = remember(index, pick) { index?.let { app.core.sidebarCounts(it)[app.core.filterKey(pick.filter)] } ?: 0 }
                if (open > 0 && takes) Text("$open", Modifier.padding(start = 10.dp), color = Zen.secondary)
                if (lists != null) Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.padding(start = 4.dp), tint = Zen.secondary)
            }
            if (pick == ListPick.Smart(SmartList.TODAY)) Hint("Plan my day") { IconButton(onClick = { planning = true }) { Icon(Icons.Filled.WbTwilight, "Plan my day") } }
            Hint("Group and sort") { IconButton(onClick = { sorting = true }) { Icon(Icons.AutoMirrored.Filled.Sort, "Group and sort") } }
            if (project != null && project.id != Project.INBOX_ID) ListMenu(app, project, left)
            (pick as? ListPick.Custom)?.let { c -> index?.filters?.firstOrNull { it.id == c.id } }?.let { FilterMenu(app, index, it, left) }
        }
        if (kanban && project != null) { KanbanBoard(app, index, project, openTask); return@Column }
        Tasks(app, index, pick, scroll, openTask) {
            if (takes) AddTaskCard(app, AddStart.of(pick), close = {}, added = { t -> desk?.say("Added “${t.title.take(40)}”") { app.core.actions.trash(t.id); app.core.actions.deleteForever(t.id) } }, open = openTask, look = AddLook.Row, ask = ask)
        }
    }
}

@Composable
private fun Tasks(app: ZenApp, index: TaskIndex?, pick: ListPick, scroll: LazyListState, openTask: (String) -> Unit, add: @Composable () -> Unit) {
    val desk = LocalDesk.current
    val options = remember(index, pick) { app.core.viewOptions(pick.filter) }
    val sections = remember(index, pick) { index?.let { app.core.sections(it, pick.filter, options) }.orEmpty() }
    val folded = remember(pick) { mutableStateListOf<String>().apply { addAll(app.view.folded(pick.key)) } }
    val scope = rememberCoroutineScope()
    val openNow = LocalOpenTask.current
    LazyColumn(Modifier.fillMaxSize(), scroll, PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 96.dp)) {
        // Keyed by the list: a half-typed task belongs to the draft, its list and day to where it is typed.
        item(key = "add:" + pick.key) { add() }
        if (index != null && sections.isEmpty()) item(key = "none") {
            Text(if (pick == ListPick.Smart(SmartList.TODAY)) "Nothing due today" else "No tasks", Modifier.padding(top = 24.dp), color = Zen.secondary)
        }
        for (section in sections) {
            val closed = section.key in folded && section.title.isNotEmpty()
            item(key = "h:" + section.key) {
                Box(Modifier.animateItem()) {
                    if (section.title.isEmpty()) Spacer(Modifier.size(12.dp))
                    else GroupCaption(section, closed, app, index) {
                        if (closed) folded.remove(section.key) else folded.add(section.key)
                        app.view.setFolded(pick.key, folded.toSet())
                    }
                }
            }
            if (!closed) itemsIndexed(section.rows, key = { _, r -> section.key + ":" + r.task.id }) { i, row ->
                Column(Modifier.animateItem().cardPiece(i == 0, i == section.rows.lastIndex)) {
                    @Composable fun line(task: Task, content: @Composable () -> Unit) =
                        SwipeTaskRow(app, task, enabled = task.trashedAt == null, trashed = { if (desk != null) offerUndoTrash(app, it, desk.snackbar, scope) }, face = MaterialTheme.colorScheme.surfaceContainer, content = content)
                    line(row.task) { WideTaskRow(app, index, row, section, pick !is ListPick.InProject, !options.hideDetails, row.task.id == openNow) { openTask(row.task.id) } }
                    for (sub in row.subtasks) line(sub) { WideSubtask(app, sub, sub.id == openNow) { openTask(sub.id) } }
                }
            }
        }
    }
}

@Composable
private fun GroupCaption(section: TaskSection, folded: Boolean, app: ZenApp, index: TaskIndex?, toggle: () -> Unit) {
    val late = section.key == "date:Overdue"
    val color = if (late) Zen.overdue else Zen.secondary
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = if (folded) "Show" else "Hide", onClick = toggle).heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (folded || section.isCompleted) Icon(if (folded) Icons.AutoMirrored.Filled.KeyboardArrowRight else Icons.Filled.KeyboardArrowDown, null, Modifier.padding(end = 4.dp).size(20.dp), tint = color)
        else ZenColors.hex(section.color)?.let { Swatch(it, 10.dp); Spacer(Modifier.width(8.dp)) }
        Text(section.title + if (folded || section.isCompleted || late) " · ${section.rows.size}" else "", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = color)
        if (late) Hint("Move all to today") { IconButton(onClick = { index?.let { app.core.moveOverdueToToday(it) } }) { Icon(Icons.Filled.EditCalendar, "Move all to today", tint = MaterialTheme.colorScheme.primary) } }
    }
}

@Composable
private fun WideTaskRow(app: ZenApp, index: TaskIndex?, row: TaskRow, section: TaskSection, showList: Boolean, showNotes: Boolean, selected: Boolean, open: () -> Unit) {
    val task = row.task
    TaskSpot(app, task, open = open) { hovered, more ->
        Row(
            Modifier.fillMaxWidth().then(if (selected) Modifier.background(Zen.selected) else Modifier).heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CheckCircleButton(task) { toggleComplete(app, task) }
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(
                    task.title.ifEmpty { "Untitled" }, style = MaterialTheme.typography.bodyLarge, fontWeight = if (selected) FontWeight.Bold else null, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    textDecoration = if (task.isDone) TextDecoration.LineThrough else null, color = if (task.isDone) Zen.secondary else MaterialTheme.colorScheme.onSurface,
                )
                if (showNotes) preview(task)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Zen.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                val day = index?.let { app.core.taskDayMillis(it, task) }
                val date = day?.let { shortDate(it, task, section.key) }
                val list = row.projectName.takeIf { showList && it.isNotEmpty() && !section.key.startsWith("list:") }
                if (date != null || row.checklistTotal > 0 || task.tags.isNotEmpty() || list != null) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (date != null) Meta(date, if (row.overdue) Zen.overdue else Zen.secondary) { Icon(Icons.Filled.CalendarToday, null, Modifier.size(12.dp), tint = it) }
                    if (row.checklistTotal > 0) Meta("${row.checklistDone}/${row.checklistTotal}") { Icon(Icons.Outlined.CheckCircle, null, Modifier.size(13.dp), tint = it) }
                    for (t in task.tags.take(3)) Meta("#$t")
                    if (list != null) Meta(list) { Swatch(ZenColors.hex(index?.projects?.firstOrNull { it.id == task.projectId }?.color) ?: MaterialTheme.colorScheme.primary, 8.dp) }
                }
            }
        }
        // Over the end of the row, not beside its text: the row keeps its height under a passing pen.
        if (hovered && !task.isDone && task.trashedAt == null) Box(
            Modifier.align(Alignment.CenterEnd).padding(end = 6.dp).background(Zen.selected),
        ) { RowActions(app, task, 340.dp, more) }
    }
}

@Composable
private fun Meta(text: String, color: Color = Zen.secondary, icon: (@Composable (Color) -> Unit)? = null) = Row(verticalAlignment = Alignment.CenterVertically) {
    if (icon != null) { icon(color); Spacer(Modifier.width(5.dp)) }
    Text(text, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun WideSubtask(app: ZenApp, task: Task, selected: Boolean, open: () -> Unit) = TaskSpot(app, task, open = open) { _, _ ->
    Row(Modifier.fillMaxWidth().then(if (selected) Modifier.background(Zen.selected) else Modifier).heightIn(min = 44.dp).padding(start = 52.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        CheckCircleButton(task) { toggleComplete(app, task) }
        Text(
            task.title.ifEmpty { "Untitled" }, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium, fontWeight = if (selected) FontWeight.Bold else null, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textDecoration = if (task.isDone) TextDecoration.LineThrough else null, color = if (task.isDone) Zen.secondary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** Only what the group above doesn't say: the time under "Today", "Wed 30" within a week, else the phone's words. */
private fun shortDate(dayMillis: Long, task: Task, group: String): String? {
    val day = Instant.ofEpochMilli(dayMillis).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    val full = dateText(dayMillis, task)
    return when {
        group == "date:Today" && day == today -> full.removePrefix("Today").trim().ifEmpty { null }
        day > today.plusDays(1) && day < today.plusDays(7) -> day.format(DateTimeFormatter.ofPattern("EEE d")) + full.substringAfterLast(' ', "").let { if (':' in it) " $it" else "" }
        else -> full
    }
}

/** One row of a card whose rows are drawn one by one: the card's fill, its edge, and its corners at both ends. */
@Composable
private fun Modifier.cardPiece(first: Boolean, last: Boolean): Modifier {
    val r = 16.dp
    val line = Zen.border
    return clip(RoundedCornerShape(if (first) r else 0.dp, if (first) r else 0.dp, if (last) r else 0.dp, if (last) r else 0.dp))
        .background(MaterialTheme.colorScheme.surfaceContainer)
        .drawWithContent {
            drawContent()
            val w = 1.dp.toPx()
            val over = r.toPx() * 2
            val top = if (first) 0f else -over
            val bottom = size.height + if (last) 0f else over
            drawRoundRect(line, Offset(w / 2, top + w / 2), Size(size.width - w, bottom - top - w), CornerRadius(r.toPx() - w / 2), style = Stroke(w))
        }
}

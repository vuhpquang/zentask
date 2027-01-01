package com.vuhpquang.zentask

import com.vuhpquang.zentask.notify.NotificationPlanner
import com.vuhpquang.zentask.notify.NotificationPrefs
import com.vuhpquang.zentask.notify.Snooze
import com.vuhpquang.zentask.model.EntityTypes
import com.vuhpquang.zentask.model.Task
import com.vuhpquang.zentask.model.TaskStatus
import com.vuhpquang.zentask.model.draft
import com.vuhpquang.zentask.store.ZenStore
import com.vuhpquang.zentask.store.createSqlDriver
import com.vuhpquang.zentask.account.Account
import com.vuhpquang.zentask.account.DeviceText
import com.vuhpquang.zentask.account.QrSignIn
import com.vuhpquang.zentask.account.SignedOut
import com.vuhpquang.zentask.sync.QrRequest
import com.vuhpquang.zentask.sync.SyncApi
import com.vuhpquang.zentask.sync.SyncEngine
import com.vuhpquang.zentask.sync.SyncErrorKind
import com.vuhpquang.zentask.sync.SyncException
import com.vuhpquang.zentask.sync.SyncScheduler
import com.vuhpquang.zentask.sync.SyncStatus
import com.vuhpquang.zentask.ticktick.SyncPlan
import com.vuhpquang.zentask.ticktick.TickTickApi
import com.vuhpquang.zentask.ticktick.TickTickCsv
import com.vuhpquang.zentask.ticktick.TickTickSnapshot
import com.vuhpquang.zentask.ticktick.TickTickSync
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import com.vuhpquang.zentask.calendar.CalendarDay
import com.vuhpquang.zentask.calendar.CalendarQueries
import com.vuhpquang.zentask.calendar.CalendarViewOptions
import com.vuhpquang.zentask.calendar.Lunar
import com.vuhpquang.zentask.focus.FocusActions
import com.vuhpquang.zentask.focus.FocusStats
import com.vuhpquang.zentask.habits.CountdownActions
import com.vuhpquang.zentask.habits.CountdownCard
import com.vuhpquang.zentask.habits.HabitActions
import com.vuhpquang.zentask.habits.HabitBoard
import com.vuhpquang.zentask.habits.HabitDay
import com.vuhpquang.zentask.model.HabitSection
import com.vuhpquang.zentask.tasks.isAndPlace
import com.vuhpquang.zentask.tasks.Quadrant
import com.vuhpquang.zentask.tasks.Summary
import com.vuhpquang.zentask.habits.HabitRow
import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.lists.FilterRule
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.datetime.DateTimeUnit
import com.vuhpquang.zentask.model.CalendarAccount
import com.vuhpquang.zentask.model.CalendarSource
import com.vuhpquang.zentask.model.ZenJson
import kotlinx.datetime.toLocalDateTime
import com.vuhpquang.zentask.tasks.SmartList
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import com.vuhpquang.zentask.lists.ListActions
import com.vuhpquang.zentask.lists.SortOrder
import com.vuhpquang.zentask.lists.ViewOptions
import com.vuhpquang.zentask.model.Filter
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.model.Preference
import com.vuhpquang.zentask.model.Project
import com.vuhpquang.zentask.tasks.PlannedReminder
import com.vuhpquang.zentask.tasks.QuickAdd
import com.vuhpquang.zentask.tasks.QuickAddParser
import com.vuhpquang.zentask.tasks.Recurrence
import com.vuhpquang.zentask.tasks.TagActions
import com.vuhpquang.zentask.tasks.TaskActions
import com.vuhpquang.zentask.tasks.TaskFilter
import com.vuhpquang.zentask.tasks.TaskIndex
import com.vuhpquang.zentask.tasks.TaskSection
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import com.vuhpquang.zentask.model.ProjectGroup
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.TimeZone
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.withContext

/** What the main window shows until the task UI (P3) exists. */
data class Counts(val lists: Int, val openTasks: Int, val completedTasks: Int, val trashedTasks: Int)

/**
 * Entry point for the native apps: the local database at [dbPath] (null = in-memory), sync with the
 * ZenTask server, and the TickTick import. Generic Kotlin APIs export poorly to Swift, so typed helpers
 * live here and grow phase by phase. Functions that can fail are `@Throws` so Swift gets an error
 * instead of a crash. In Swift, Kotlin's `Task` is `ZenTaskShared.Task` (Swift has its own `Task`).
 */
class ZenTaskCore(
    dbPath: String?,
    val serverUrl: String = DEFAULT_SERVER,
    private val http: HttpClient = defaultHttpClient(),
) {
    val store: ZenStore = ZenStore(createSqlDriver(dbPath))

    /** Device token for the ZenTask server; the app keeps it in the Keychain and sets it here. */
    var token: String? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val api = SyncApi(http, serverUrl, token = { token })

    /** The devices that are signed in, and letting another one in. */
    val account: Account = Account(api, serverUrl, store)

    private val engine = SyncEngine(store, api, deviceNews = account::heard)
    private val scheduler = SyncScheduler(scope, engine, store.changes)
    private val ticktick = TickTickSync(store)

    val syncStatus: StateFlow<SyncStatus> = engine.status

    /** Task operations (complete, trash, edit, checklist…); every edit is offline-first and synced. */
    val actions: TaskActions = TaskActions(store).also { a ->
        a.defaultReminders = { allDay -> notificationPrefs().let { if (allDay) it.defaultAllDay else it.defaultTimed }.let { if (it.isBlank()) emptyList() else listOf(it) } }
    }
    val tagActions: TagActions = TagActions(store)
    val listActions: ListActions = ListActions(store)
    val habitActions: HabitActions = HabitActions(store)
    /** Boards, stacks, rewards, the review and reminder rules. */
    val habits: com.vuhpquang.zentask.habits.HabitCenter = com.vuhpquang.zentask.habits.HabitCenter(store)
    /** The Subscriptions page, details, settings and everything that can be done to one. */
    val subscriptions: com.vuhpquang.zentask.subs.SubCenter = com.vuhpquang.zentask.subs.SubCenter(store)
    val attachmentActions: com.vuhpquang.zentask.tasks.AttachmentActions = com.vuhpquang.zentask.tasks.AttachmentActions(store)
    val placeActions: com.vuhpquang.zentask.tasks.PlaceActions = com.vuhpquang.zentask.tasks.PlaceActions(store)

    /** Places with open tasks or habits waiting on them (what the phone watches). */
    fun locationWatches(): List<com.vuhpquang.zentask.tasks.LocationPlanner.Watch> =
        com.vuhpquang.zentask.tasks.LocationPlanner.watches(store.list(EntityTypes.task), placeActions.list(), habits = store.list(EntityTypes.habit))

    /**
     * Open tasks to remind about on [trigger] at [placeId], and the notification text (naming those tasks and the
     * habits due today and not done that remind there); null when there is nothing.
     */
    fun locationReminder(placeId: String, trigger: String): Pair<List<com.vuhpquang.zentask.model.Task>, Pair<String, String>>? =
        placeReminder(placeId, trigger, onlyAnd = false)

    /**
     * An AND window opening at [placeId] while the device is already there ([windowOpenings] alarm): the AND + arrive
     * tasks and habits due now, as an arrival would name them, or null.
     */
    fun windowReminder(placeId: String): Pair<List<com.vuhpquang.zentask.model.Task>, Pair<String, String>>? =
        placeReminder(placeId, com.vuhpquang.zentask.model.Place.ARRIVE, onlyAnd = true)

    /** When AND + arrive windows open in the next two days (Android arms them; see [windowReminder]). */
    fun windowOpenings(): List<PlannedReminder> = com.vuhpquang.zentask.tasks.LocationPlanner.windowOpenings(
        store.list(EntityTypes.task), store.list(EntityTypes.habit), store.list(EntityTypes.habitCheckin),
        placeActions.list(), now(), zone(), notificationPrefs().allDayMinutes,
    )

    /**
     * Tasks and habits to remind about at [placeId] now, with the notification text; writes the day's marker
     * ([com.vuhpquang.zentask.model.Task.placeRemindedOn]) on the ones the place condition counts per day, so other
     * devices stay quiet after syncing.
     */
    private fun placeReminder(placeId: String, trigger: String, onlyAnd: Boolean): Pair<List<com.vuhpquang.zentask.model.Task>, Pair<String, String>>? {
        val place = placeActions.list().firstOrNull { it.id == placeId } ?: return null
        val at = now().toEpochMilliseconds()
        val z = zone()
        val planner = com.vuhpquang.zentask.tasks.LocationPlanner
        val due = planner.due(store.list(EntityTypes.task), placeId, trigger, at, z, notificationPrefs().allDayMinutes)
            .filter { !onlyAnd || it.isAndPlace() }
        val habits = planner.dueHabits(
            store.list(EntityTypes.habit), store.list(EntityTypes.habitCheckin),
            placeId, trigger, today(), z, at,
        ).filter { !onlyAnd || it.isAndPlace() }
        if (due.isEmpty() && habits.isEmpty()) return null
        val stamp = todayStamp()
        store.inTransaction {
            due.filter { it.remindWhen != null || it.isAndPlace() || planner.hasTimeReminders(it) }
                .forEach { t -> store.update(EntityTypes.task, t.id) { it.copy(placeRemindedOn = stamp) } }
            habits.forEach { h -> store.update(EntityTypes.habit, h.id) { it.copy(placeRemindedOn = stamp) } }
        }
        val names = due.map { it.title.ifBlank { "Untitled" } } + habits.map { it.name.ifBlank { "Habit" } }
        return due to planner.messageFor(place, trigger, names)
    }
    val templateActions: com.vuhpquang.zentask.tasks.TemplateActions = com.vuhpquang.zentask.tasks.TemplateActions(store, actions)
    val countdownActions: CountdownActions = CountdownActions(store)

    // ---- Habits & countdowns (Swift-friendly; days are yyyyMMdd stamps in the Mac's zone) ----

    private fun today(): LocalDate = now().toLocalDateTime(zone()).date

    fun todayStamp(): Int = Stamp.of(today())

    /** Every habit (archived ones flagged) with its stats and check-ins, in sidebar order. */
    fun habitRows(): List<HabitRow> = habits.rows()

    /** Habits as seen on another day (yyyyMMdd): `dueToday` / `doneToday` are about that day (Calendar's day list). */
    fun habitRowsOn(stamp: Int): List<HabitRow> {
        val day = Stamp.date(stamp) ?: return habitRows()
        return habits.rowsOn(day)
    }

    /** Yes/no habit: toggle the day. Number habit: add its step. */
    fun habitCheckIn(habitId: String, stamp: Int) {
        Stamp.date(stamp)?.let { habitActions.checkIn(habitId, it, null) }
    }

    fun habitAdd(habitId: String, stamp: Int, amount: Double) {
        Stamp.date(stamp)?.let { habitActions.checkIn(habitId, it, amount) }
    }

    fun habitClear(habitId: String, stamp: Int) {
        Stamp.date(stamp)?.let { habitActions.clear(habitId, it) }
    }

    fun habitWeek(): List<HabitDay> = HabitBoard.week(store.list(EntityTypes.habit), store.list(EntityTypes.habitCheckin), today(), zone())

    fun habitSections(): List<HabitSection> = store.list(EntityTypes.habitSection).filter { !it.deleted }.sortedBy { it.sortOrder }

    fun matrix(index: TaskIndex): List<Quadrant> = index.matrix(now(), zone())

    /** Productivity over the last 30 days (completed tasks, streaks, lists, focus). */
    fun productivity(index: TaskIndex): com.vuhpquang.zentask.tasks.ProductivityStats =
        com.vuhpquang.zentask.tasks.ProductivityStats.of(store.list(EntityTypes.task), index.projects, store.list(EntityTypes.focusRecord), now(), zone())

    /** Dated tasks for CalSlide's local feed file (lists + items, 90 days back to 365 ahead). */
    fun calendarFeed(index: TaskIndex): com.vuhpquang.zentask.calendar.CalendarFeed.Feed {
        val z = zone()
        return com.vuhpquang.zentask.calendar.CalendarFeed.build(index.allTasks, index.projects, now().toLocalDateTime(z).date, z)
    }

    /** Number of open tasks dated before today. */
    fun overdueCount(index: TaskIndex): Int = index.overdue(now(), zone()).size

    /** Moves every overdue task to today, keeping its time; returns how many moved. */
    fun moveOverdueToToday(index: TaskIndex): Int {
        val ids = index.overdue(now(), zone()).map { it.id }
        actions.moveAllToDay(ids, today().atStartOfDayIn(zone()).toEpochMilliseconds())
        return ids.size
    }

    /** Daily goal (tasks to finish each day), synced as the Preference `progress.dailyGoal`; 1 by default. */
    fun dailyGoal(): Int =
        store.get(EntityTypes.preference, com.vuhpquang.zentask.tasks.DailyProgress.KEY)?.takeIf { !it.deleted }?.value?.trim()?.toIntOrNull()?.coerceIn(1, 99) ?: 1

    fun setDailyGoal(goal: Int) {
        val id = com.vuhpquang.zentask.tasks.DailyProgress.KEY
        val value = goal.coerceIn(1, 99).toString()
        if (store.get(EntityTypes.preference, id) == null) {
            store.put(EntityTypes.preference, Preference(id = id, key = id, value = value))
        } else {
            store.update(EntityTypes.preference, id) { it.copy(value = value, deleted = false) }
        }
    }

    /** Streak, this week, today's goal and the month holding [monthOfMillis] (null = this month). */
    fun progress(index: TaskIndex, monthOfMillis: Long? = null): com.vuhpquang.zentask.tasks.DailyProgress {
        val z = zone()
        val month = monthOfMillis?.let { Instant.fromEpochMilliseconds(it).toLocalDateTime(z).date }
        return com.vuhpquang.zentask.tasks.DailyProgress.of(index.allTasks, dailyGoal(), now(), z, month)
    }

    /** The Today screen: today's habits, events and timed tasks, tasks without a time, and overdue tasks. */
    fun todayBoard(index: TaskIndex): com.vuhpquang.zentask.tasks.TodayBoard {
        val z = zone()
        val day = calendarDays(today().atStartOfDayIn(z).toEpochMilliseconds(), 1).firstOrNull()
        return com.vuhpquang.zentask.tasks.TodayBoard.build(index, day, habitRows(), now(), z, countdownCards(), timelinePrefs(), subscriptions.renewalsToday())
    }

    /** What is known of tomorrow, for places that show it once today is empty. No habits; its "overdue" is what is still open today. */
    fun tomorrowBoard(index: TaskIndex): com.vuhpquang.zentask.tasks.TodayBoard {
        val z = zone()
        val start = today().plus(1, DateTimeUnit.DAY).atStartOfDayIn(z)
        return com.vuhpquang.zentask.tasks.TodayBoard.build(index, calendarDays(start.toEpochMilliseconds(), 1).firstOrNull(), emptyList(), start, z)
    }

    /**
     * Today and the [days] days after it, one board each, for places that must stay right while the app is closed (the Mac's
     * widgets). Like [tomorrowBoard]: no habits, and "overdue" of a later day is what is still open before it.
     */
    fun boards(index: TaskIndex, days: Int): List<com.vuhpquang.zentask.tasks.TodayBoard> {
        val z = zone()
        val first = today()
        val content = calendarDays(first.atStartOfDayIn(z).toEpochMilliseconds(), days + 1)
        return (0..days).map { i ->
            val at = if (i == 0) now() else first.plus(i, DateTimeUnit.DAY).atStartOfDayIn(z)
            com.vuhpquang.zentask.tasks.TodayBoard.build(index, content.getOrNull(i), emptyList(), at, z)
        }
    }

    private val widgetRequests = com.vuhpquang.zentask.tasks.WidgetRequests(store)

    /** A press on a widget, or null when [text] isn't one. */
    fun widgetRequest(text: String): com.vuhpquang.zentask.tasks.WidgetRequest? = widgetRequests.parse(text)

    fun applyWidgetRequest(request: com.vuhpquang.zentask.tasks.WidgetRequest): com.vuhpquang.zentask.tasks.WidgetOutcome = widgetRequests.apply(request)

    /** Times for today's Any time tasks (nothing is saved; see [placeOnTimeline]). */
    fun suggestTimes(board: com.vuhpquang.zentask.tasks.TodayBoard): List<com.vuhpquang.zentask.tasks.SuggestedSlot> =
        com.vuhpquang.zentask.tasks.TimelineSuggest.plan(board, timelinePrefs(), now(), zone())

    /** One task for the hours [from] to [to] (epoch ms), or null; nothing is saved. */
    fun suggestInside(board: com.vuhpquang.zentask.tasks.TodayBoard, from: Long, to: Long): com.vuhpquang.zentask.tasks.SuggestedSlot? =
        com.vuhpquang.zentask.tasks.TimelineSuggest.inside(board, timelinePrefs(), from, to, now(), zone())

    /** Settings → Timeline (synced). */
    fun timelinePrefs(): com.vuhpquang.zentask.tasks.TimelinePrefs =
        store.get(EntityTypes.preference, com.vuhpquang.zentask.tasks.TimelinePrefs.KEY)?.takeIf { !it.deleted }
            ?.let { com.vuhpquang.zentask.tasks.TimelinePrefs.parse(it.value) } ?: com.vuhpquang.zentask.tasks.TimelinePrefs()

    fun setTimelinePrefs(prefs: com.vuhpquang.zentask.tasks.TimelinePrefs) {
        val id = com.vuhpquang.zentask.tasks.TimelinePrefs.KEY
        if (store.get(EntityTypes.preference, id) == null) {
            store.put(EntityTypes.preference, Preference(id = id, key = id, value = prefs.encode()))
        } else {
            store.update(EntityTypes.preference, id) { it.copy(value = prefs.encode(), deleted = false) }
        }
    }

    /** Minutes a task takes when put on the timeline by hand: its own length, or the one from the settings. */
    fun timelineMinutes(task: Task): Int {
        val s = task.startDate
        val e = task.dueDate
        return if (!task.isAllDay && s != null && e != null && e > s) ((e - s) / 60_000).toInt() else timelinePrefs().dropMinutes
    }

    /** Gives the task that time; returns it as it was, for `actions.restoreDates` (Undo). Null when it's gone. */
    fun placeOnTimeline(taskId: String, start: Long, end: Long): Task? {
        val before = store.get(EntityTypes.task, taskId)?.takeIf { !it.deleted && it.trashedAt == null } ?: return null
        actions.setSpan(taskId, start, end)
        return before
    }

    /** "Plan my day" suggestions (overdue, coming up, important without a date). */
    fun dayPlan(index: TaskIndex): List<TaskSection> = index.dayPlan(now(), zone())

    /** Puts the picked tasks on today (keeping their times). */
    fun planToday(ids: List<String>) = actions.moveAllToDay(ids, today().atStartOfDayIn(zone()).toEpochMilliseconds())

    /** Done and open tasks between two local days (epoch millis of their midnights), by list. */
    fun summary(index: TaskIndex, fromDay: Long, toDay: Long): Summary {
        val z = zone()
        return index.summary(Instant.fromEpochMilliseconds(fromDay).toLocalDateTime(z).date, Instant.fromEpochMilliseconds(toDay).toLocalDateTime(z).date, now(), z)
    }

    val focusActions: FocusActions = FocusActions(store)

    fun focusStats(): FocusStats = FocusStats.of(store.list(EntityTypes.focusRecord), today(), zone())

    fun countdownCards(): List<CountdownCard> = HabitBoard.countdowns(store.list(EntityTypes.countdown), today(), zone())

    /** Local midnight (epoch millis) of a yyyyMMdd stamp. */
    fun millisOf(stamp: Int): Long = (Stamp.date(stamp) ?: today()).atStartOfDayIn(zone()).toEpochMilliseconds()

    fun stampOf(millis: Long): Int = Stamp.of(Instant.fromEpochMilliseconds(millis).toLocalDateTime(zone()).date)

    /** Any record changed (locally or from sync): reload the index. */
    val recordChanges: Flow<Unit> = store.recordChanges()

    // ---- Tasks ----

    /** Reads the task data into a [TaskIndex] off the calling thread. */
    @Throws(Exception::class)
    suspend fun loadIndex(): TaskIndex = io { TaskIndex.load(store) }

    fun sections(index: TaskIndex, filter: TaskFilter, options: ViewOptions): List<TaskSection> = index.sections(filter, now(), zone(), options)

    /** The saved sort/group choice for a list (empty fields = the list's default). */
    fun viewOptions(filter: TaskFilter): ViewOptions =
        store.get(EntityTypes.preference, ViewOptions.key(filterKey(filter)))?.takeIf { !it.deleted }?.let { ViewOptions.parse(it.value) } ?: ViewOptions()

    fun setViewOptions(filter: TaskFilter, options: ViewOptions) {
        val id = ViewOptions.key(filterKey(filter))
        val existing = store.get(EntityTypes.preference, id)
        val value = options.encode()
        if (existing == null) {
            store.put(EntityTypes.preference, Preference(id = id, key = id, value = value))
        } else {
            store.update(EntityTypes.preference, id) { it.copy(value = value, deleted = false) }
        }
    }

    /** Creates (id null) or updates a custom smart list. */
    fun saveFilter(id: String?, name: String, rule: FilterRule, icon: String?): Filter {
        val clean = name.trim().ifEmpty { "Smart list" }
        return if (id == null) {
            val last = store.list(EntityTypes.filter).maxOfOrNull { it.sortOrder }
            Filter(id = kotlin.uuid.Uuid.random().toString(), name = clean, rule = rule.encode(), sortOrder = SortOrder.between(last, null)!!, icon = icon)
                .also { store.put(EntityTypes.filter, it) }
        } else {
            store.update(EntityTypes.filter, id) { it.copy(name = clean, rule = rule.encode(), icon = icon) }!!
        }
    }

    fun deleteFilter(id: String) = store.delete(EntityTypes.filter, id)

    /** How each built-in smart list shows in the sidebar: `show`, `nonempty` (show if not empty) or `hide`. */
    fun smartListMode(list: SmartList): String =
        smartListModes()[list.name] ?: if (list == SmartList.TOMORROW || list == SmartList.WONT_DO) "nonempty" else "show"

    fun setSmartListMode(list: SmartList, mode: String) {
        val next = smartListModes() + (list.name to mode)
        val value = ZenJson.encodeToString(MapSerializer(String.serializer(), String.serializer()), next)
        if (store.get(EntityTypes.preference, SMART_LISTS) == null) {
            store.put(EntityTypes.preference, Preference(id = SMART_LISTS, key = SMART_LISTS, value = value))
        } else {
            store.update(EntityTypes.preference, SMART_LISTS) { it.copy(value = value, deleted = false) }
        }
    }

    private fun smartListModes(): Map<String, String> =
        store.get(EntityTypes.preference, SMART_LISTS)?.takeIf { !it.deleted }?.value
            ?.let { runCatching { ZenJson.decodeFromString(MapSerializer(String.serializer(), String.serializer()), it) }.getOrNull() } ?: emptyMap()

    fun filterRule(filter: Filter): FilterRule = FilterRule.parse(filter.rule) ?: FilterRule()

    /** Sidebar badges keyed `smart:TODAY`, `project:<id>`, `tag:<name>` (Swift can't key a dictionary by the sealed interface). */
    fun sidebarCounts(index: TaskIndex): Map<String, Int> = index.counts(now(), zone()).mapKeys { (f, _) -> filterKey(f) }

    fun filterKey(filter: TaskFilter): String = when (filter) {
        is TaskFilter.Smart -> "smart:${filter.list.name}"
        is TaskFilter.InProject -> "project:${filter.id}"
        is TaskFilter.WithTag -> "tag:${filter.name.lowercase()}"
        is TaskFilter.Custom -> "filter:${filter.id}"
    }

    /** [ignored]: start offsets of tokens the user dismissed (kept as text). */
    fun parseQuickAdd(text: String, projects: List<Project>, ignored: Set<Int>): QuickAdd =
        QuickAddParser.parse(text, now(), zone(), projects, ignored)

    /** Creates a task from quick-add text in the list being viewed. */
    fun quickAdd(text: String, filter: TaskFilter, projects: List<Project>, ignored: Set<Int>): Task? {
        val q = parseQuickAdd(text, projects, ignored)
        if (q.title.isBlank()) return null
        return actions.create(q.title, filter, q.projectId, q.priority, q.tags, q.due, q.allDay)
    }

    /** When the add card's task is due, from the typed words and the When tile ([day] = local midnight, [minute] of it). */
    fun addTime(parsed: QuickAdd, day: Long?, minute: Int?): com.vuhpquang.zentask.tasks.QuickAddSuggest.Time =
        com.vuhpquang.zentask.tasks.QuickAddSuggest.time(parsed, day, minute, now(), zone())

    /** Creates the add card's task: typed words win over the tiles. A time gets a block of [minutes]. Null without a title. */
    fun addTask(parsed: QuickAdd, day: Long?, minute: Int?, minutes: Int, projectId: String?, priority: Int, tags: List<String>, notes: String): Task? {
        if (parsed.title.isBlank()) return null
        val time = addTime(parsed, day, minute)
        return store.inTransaction {
            val task = actions.create(parsed.title, null, parsed.projectId ?: projectId, parsed.priority ?: priority, (parsed.tags + tags).distinct(), time.at, time.allDay)
            val at = time.at
            if (at != null && !time.allDay && minutes > 0) actions.setSpan(task.id, at, at + minutes * 60_000L)
            if (notes.isNotBlank()) actions.setContent(task.id, notes.trim())
            store.get(EntityTypes.task, task.id) ?: task
        }
    }

    /** Start of the task's day in the current zone, as epoch millis (all-day dates read in the task's own zone). */
    fun taskDayMillis(index: TaskIndex, task: Task): Long? =
        index.day(task, zone())?.atStartOfDayIn(zone())?.toEpochMilliseconds()

    fun projectGroups(): List<ProjectGroup> = store.list(EntityTypes.projectGroup).sortedBy { it.sortOrder }

    fun describeRepeat(rule: String): String = Recurrence.describe(rule)

    // ---- Calendar ----

    /** [count] day columns starting at the local day of [firstDayMillis] (events of visible calendars + dated tasks). */
    fun calendarDays(firstDayMillis: Long, count: Int): List<CalendarDay> {
        val z = zone()
        val first = Instant.fromEpochMilliseconds(firstDayMillis).toLocalDateTime(z).date
        // Only events near the window are decoded (two days of margin for all-day events read in another zone).
        val margin = 2 * 86_400_000L
        val from = first.atStartOfDayIn(z).toEpochMilliseconds() - margin
        val until = first.plus(count, DateTimeUnit.DAY).atStartOfDayIn(z).toEpochMilliseconds() + margin
        val options = calendarView()
        return CalendarQueries.days(
            store.listOverlapping(EntityTypes.calendarEvent, from, until), store.list(EntityTypes.calendarSource), store.list(EntityTypes.calendarAccount),
            store.list(EntityTypes.task), first, count, z, hiddenCalendars(), store.list(EntityTypes.countdown),
            options, store.list(EntityTypes.habit), store.list(EntityTypes.habitCheckin), store.list(EntityTypes.project),
            checklist = if (options.showChecklist) store.list(EntityTypes.checklistItem) else emptyList(),
            focus = if (options.showFocus) store.list(EntityTypes.focusRecord) else emptyList(),
            subscriptions = subscriptions.calendar(first, count),
        )
    }

    fun calendarView(): CalendarViewOptions =
        store.get(EntityTypes.preference, CalendarViewOptions.KEY)?.takeIf { !it.deleted }?.let { CalendarViewOptions.parse(it.value) } ?: CalendarViewOptions()

    fun setCalendarView(options: CalendarViewOptions) {
        val id = CalendarViewOptions.KEY
        val existing = store.get(EntityTypes.preference, id)
        if (existing == null) {
            store.put(EntityTypes.preference, Preference(id = id, key = id, value = options.encode()))
        } else {
            store.update(EntityTypes.preference, id) { it.copy(value = options.encode(), deleted = false) }
        }
    }

    /** Vietnamese lunar date label for a local day ("30", or "1/10" on a month's first day). */
    fun lunarLabel(dayMillis: Long): String = Lunar.of(Instant.fromEpochMilliseconds(dayMillis).toLocalDateTime(zone()).date).label

    /** Checks in (or undoes) a habit from a calendar entry id `<habitId>@<yyyyMMdd>`. */
    fun toggleHabitEntry(entryId: String) {
        val habitId = entryId.substringBeforeLast("@")
        val stamp = entryId.substringAfterLast("@").toIntOrNull() ?: return
        habitCheckIn(habitId, stamp)
    }

    data class CalendarInfo(val source: CalendarSource, val account: CalendarAccount?, val hidden: Boolean)

    /** Calendars with their account (for Settings → Calendars). */
    fun calendars(): List<CalendarInfo> {
        val accounts = store.list(EntityTypes.calendarAccount).associateBy { it.id }
        val hidden = hiddenCalendars()
        return store.list(EntityTypes.calendarSource).filter { it.accountId in accounts }.sortedWith(compareBy({ accounts[it.accountId]?.email }, { it.name }))
            .map { CalendarInfo(it, accounts[it.accountId], it.id in hidden) }
    }

    fun calendarAccounts(): List<CalendarAccount> = store.list(EntityTypes.calendarAccount)

    fun hiddenCalendars(): Set<String> =
        store.get(EntityTypes.preference, HIDDEN_CALENDARS)?.takeIf { !it.deleted }?.value
            ?.let { runCatching { ZenJson.decodeFromString(ListSerializer(String.serializer()), it) }.getOrNull() }?.toSet() ?: emptySet()

    fun setCalendarHidden(sourceId: String, hidden: Boolean) {
        val next = (if (hidden) hiddenCalendars() + sourceId else hiddenCalendars() - sourceId).sorted()
        val value = ZenJson.encodeToString(ListSerializer(String.serializer()), next)
        if (store.get(EntityTypes.preference, HIDDEN_CALENDARS) == null) {
            store.put(EntityTypes.preference, Preference(id = HIDDEN_CALENDARS, key = HIDDEN_CALENDARS, value = value))
        } else {
            store.update(EntityTypes.preference, HIDDEN_CALENDARS) { it.copy(value = value, deleted = false) }
        }
    }

    @Throws(Exception::class)
    suspend fun googleConnectUrl(): String = api.calendarConnectUrl()

    @Throws(Exception::class)
    suspend fun addIcal(name: String, url: String) {
        api.addIcal(name, url)
        scheduler.requestNow()
    }

    @Throws(Exception::class)
    suspend fun removeCalendarAccount(id: String) {
        api.removeCalendarAccount(id)
        scheduler.requestNow()
    }

    @Throws(Exception::class)
    suspend fun refreshCalendars() {
        api.refreshCalendars()
        scheduler.requestNow()
    }

    // ---- Notifications (spec §15) ----

    fun notificationPrefs(): NotificationPrefs =
        store.get(EntityTypes.preference, NotificationPrefs.KEY)?.takeIf { !it.deleted }?.let { NotificationPrefs.parse(it.value) } ?: NotificationPrefs()

    fun setNotificationPrefs(prefs: NotificationPrefs) {
        val id = NotificationPrefs.KEY
        if (store.get(EntityTypes.preference, id) == null) {
            store.put(EntityTypes.preference, Preference(id = id, key = id, value = prefs.encode()))
        } else {
            store.update(EntityTypes.preference, id) { it.copy(value = prefs.encode(), deleted = false) }
        }
    }

    /**
     * Every local notification to schedule: task reminders, habit reminders, countdowns and the morning
     * summary (per the notification settings), soonest first, at most [limit]. [subscriptions]: whether this device notifies
     * about those, its own setting.
     */
    fun plannedReminders(index: TaskIndex, limit: Int = 60, subscriptions: Boolean = false): List<PlannedReminder> {
        val z = zone()
        return NotificationPlanner.plan(
            notificationPrefs(), index.allTasks, { index.day(it, z) }, store.list(EntityTypes.habit),
            store.list(EntityTypes.habitCheckin), store.list(EntityTypes.countdown), now(), z, limit,
            subscriptions = if (subscriptions) this.subscriptions.reminders() else emptyList(),
        )
    }

    /** "Check in" on a habit notification: marks the day done, never undoes it (unlike [habitCheckIn]). */
    fun habitMarkDone(habitId: String, stamp: Int) {
        val day = Stamp.date(stamp) ?: return
        if (habitActions.checkins(habitId, day).any { it.status == 2 }) return
        val h = store.get(EntityTypes.habit, habitId)?.takeIf { !it.deleted } ?: return
        // A number habit is done once it reaches its goal.
        val amount = if (h.type == Habit.TYPE_REAL) (h.goal - (habitActions.checkin(habitId, day)?.value ?: 0.0)).coerceAtLeast(h.step) else null
        habitActions.checkIn(habitId, day, amount)
    }

    /** When a notification snoozed with [option] ([Snooze]) fires again, epoch millis. */
    fun snoozeUntil(option: String): Long = Snooze.until(option, now(), zone(), notificationPrefs())

    private fun now(): Instant = Clock.System.now()
    private fun zone(): TimeZone = TimeZone.currentSystemDefault()

    // ---- ZenTask server ----

    /** Signs this device in; returns the device token (also set on [token]). [platform]: one of `DevicePlatform`. */
    @Throws(Exception::class)
    suspend fun login(password: String, deviceName: String, platform: String? = null): String =
        api.login(password, deviceName, platform).token.also(::use)

    /**
     * Signs this device in with a phone that already is: one per sign-in screen. [app]: "ZenTask for Mac". [signedIn] gets the device token (already set on
     * [token]) once, on a background thread.
     */
    fun qrSignIn(deviceName: String, app: String, platform: String, signedIn: (String) -> Unit): QrSignIn =
        QrSignIn(api, serverUrl, scope, QrRequest(deviceName, app, platform)) { token ->
            use(token)
            signedIn(token)
        }

    private fun use(token: String) {
        account.startOver()
        this.token = token
    }

    /**
     * Signs this device out: here at once, and on the server when it can be reached (otherwise the device stays in the list, to be signed out from another
     * one). Tasks and changes that aren't synced yet stay on the device.
     */
    fun signOut() {
        stopSync()
        val old = token ?: return
        token = null
        scope.launch {
            try {
                api.signOutDevice("current", letIn = false, bearer = old)
            } catch (_: SyncException) {
                // Offline, or signed out there already.
            }
        }
    }

    /**
     * Signs this device out together with the devices that came in through it. Only this session can do that from here, so it is kept until the server has
     * done it: when this throws, everything is still signed in. [SignedOut.ALREADY_OUT] is not a success: say [DeviceText.ALREADY_OUT].
     */
    @Throws(Exception::class)
    suspend fun signOutWithLetIn(): SignedOut {
        val result = try {
            api.signOutDevice("current", letIn = true)
            SignedOut.DONE
        } catch (e: SyncException) {
            if (e.kind != SyncErrorKind.UNAUTHORIZED) throw e
            SignedOut.ALREADY_OUT
        }
        stopSync()
        token = null
        return result
    }

    /** Starts background sync (debounced on changes, every 5 minutes) and syncs once now. */
    fun startSync() {
        scheduler.start()
        scheduler.requestNow()
    }

    fun stopSync() = scheduler.stop()

    fun requestSync() = scheduler.requestNow()

    /** The app came to the front: hears what other devices did, unless a sync runs or was there a moment ago ([SyncScheduler.requestOnReturn]). */
    fun syncOnReturn() = scheduler.requestOnReturn()

    // ---- TickTick ----

    /** Downloads everything from TickTick with the session [cookie] (throws TickTickException). */
    @Throws(Exception::class)
    suspend fun ticktickSnapshot(cookie: String): TickTickSnapshot = TickTickApi(http, cookie = { cookie }).snapshot()

    @Throws(Exception::class)
    suspend fun ticktickPreview(snapshot: TickTickSnapshot): SyncPlan = io { ticktick.preview(snapshot) }

    /** Applies a TickTick sync; throws MassTrashException unless [confirmMassTrash] when the guard trips. */
    @Throws(Exception::class)
    suspend fun ticktickApply(snapshot: TickTickSnapshot, confirmMassTrash: Boolean): SyncPlan =
        io { ticktick.apply(snapshot, confirmMassTrash) }.also { scheduler.requestNow() }

    /** Imports a TickTick CSV backup (only before any cookie sync). */
    @Throws(Exception::class)
    suspend fun importCsv(text: String): SyncPlan = io { ticktick.importCsv(TickTickCsv.parse(text)) }.also { scheduler.requestNow() }

    val ticktickLastSyncAt: Long? get() = ticktick.lastSyncAt
    val ticktickHasApiData: Boolean get() = ticktick.hasApiData

    // ---- Data ----

    fun counts(): Counts {
        val tasks = store.list(EntityTypes.task)
        val live = tasks.filter { it.trashedAt == null }
        return Counts(
            lists = store.list(EntityTypes.project).count { it.trashedAt == null },
            openTasks = live.count { it.status == TaskStatus.OPEN },
            completedTasks = live.count { it.status == TaskStatus.COMPLETED || it.status == 1 },
            trashedTasks = tasks.size - live.size,
        )
    }

    fun draftTask(title: String, now: Long): Task = Task.draft(title, now = now)

    fun putTask(task: Task) = store.put(EntityTypes.task, task)

    fun task(id: String): Task? = store.get(EntityTypes.task, id)

    fun tasks(): List<Task> = store.list(EntityTypes.task)

    fun close() {
        scope.cancel()
        store.close()
    }

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.Default) { block() }

    companion object {
        const val DEFAULT_SERVER = "https://zentask-api.vuhpquang.com"
        private const val HIDDEN_CALENDARS = "calendar.hidden"
        private const val SMART_LISTS = "sidebar.smartLists"

        /** Swift-friendly constructor: default server and the platform HTTP client. */
        fun open(dbPath: String?): ZenTaskCore = ZenTaskCore(dbPath)

        /** Another server, for debug builds against one on this machine. */
        fun open(dbPath: String?, serverUrl: String): ZenTaskCore = ZenTaskCore(dbPath, serverUrl)
    }
}

package com.vuhpquang.zentask.wear

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.util.Log
import androidx.wear.phone.interactions.notifications.BridgingConfig
import androidx.wear.phone.interactions.notifications.BridgingManager
import com.vuhpquang.zentask.ZenTaskCore
import com.vuhpquang.zentask.account.QrSignIn
import com.vuhpquang.zentask.model.Task
import com.vuhpquang.zentask.model.TaskStatus
import com.vuhpquang.zentask.store.AndroidPlatform
import com.vuhpquang.zentask.sync.DevicePlatform
import com.vuhpquang.zentask.sync.SyncErrorKind
import com.vuhpquang.zentask.sync.SyncException
import com.vuhpquang.zentask.sync.SyncStatus
import com.vuhpquang.zentask.tasks.PlannedReminder
import com.vuhpquang.zentask.tasks.SmartList
import com.vuhpquang.zentask.tasks.TaskFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

class WearApplication : Application() {
    lateinit var zen: WearZen
        private set

    override fun onCreate() {
        super.onCreate()
        AndroidPlatform.context = this
        WearReminders.createChannel(this)
        // The watch shows its own reminders (with Done / Snooze); don't also mirror the phone app's.
        runCatching { BridgingManager.fromContext(this).setConfig(BridgingConfig.Builder(this, false).build()) }
        zen = WearZen(this).also { it.start() }
    }
}

/** One task row: the task and its small second line (a time today, "2 days ago" when overdue). */
data class WearRow(val task: Task, val label: String?)

/** What the watch shows: overdue and today's open tasks, the lists Add task offers, tasks done today and the streak. */
data class WearToday(
    val overdue: List<WearRow>,
    val tasks: List<WearRow>,
    val lists: List<WearList>,
    val doneToday: Int,
    val streak: Int = 0,
) {
    val left: Int get() = overdue.size + tasks.size

    /** Overdue first, then today's (the tiles' order). */
    val ordered: List<WearRow> get() = overdue + tasks

    /** The next thing to do: the first timed task today, else the first overdue, else the first any-time one. */
    val next: WearRow? get() = tasks.firstOrNull { it.label != null } ?: overdue.firstOrNull() ?: tasks.firstOrNull()
}

/** A task just added from the watch, for the "Added" screen (and its Undo). */
data class WearAdded(val taskId: String, val title: String, val whenLabel: String)

/**
 * The watch app's state. It is a full ZenTask device of its own: the shared core with its own database,
 * signed in once (with the phone or the server password), syncing directly (so it works without the phone nearby).
 */
class WearZen(private val context: Context) {
    private val prefs = context.getSharedPreferences("zentask", Context.MODE_PRIVATE)
    /** A debug build can be pointed at a server on this Mac (`DebugSeedReceiver`), with tasks of its own. */
    private val testServer = if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) prefs.getString(DEBUG_SERVER, null) else null
    val core: ZenTaskCore = testServer?.let { ZenTaskCore.open("zentask-test.db", it) } ?: ZenTaskCore.open("zentask.db")
    val updater = WearUpdater(context)
    private val reminders = WearReminders(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + CoroutineExceptionHandler { _, e -> Log.e(TAG, "Unexpected error", e) })

    private val loaded = MutableStateFlow<WearToday?>(null)

    /** Ticked rows wait [UNDO_MS] before they are really completed, so Undo can bring them back. */
    private val pendingDone = MutableStateFlow<Map<String, Task>>(emptyMap())
    private val pendingJobs = mutableMapOf<String, Job>()

    val today: StateFlow<WearToday?> = combine(loaded, pendingDone) { t, hidden ->
        t?.let { w -> w.copy(overdue = w.overdue.filter { it.task.id !in hidden }, tasks = w.tasks.filter { it.task.id !in hidden }) }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    /** The last ticked task while its Undo is still offered. */
    private val _justDone = MutableStateFlow<Task?>(null)
    val justDone: StateFlow<Task?> = _justDone.asStateFlow()

    private val _signedIn = MutableStateFlow(false)
    val signedIn: StateFlow<Boolean> = _signedIn.asStateFlow()

    /** Why it has to sign in again, when it wasn't the owner's doing. */
    private val _ended = MutableStateFlow<String?>(null)
    val ended: StateFlow<String?> = _ended.asStateFlow()

    @OptIn(FlowPreview::class)
    fun start() {
        prefs.getString(TOKEN, null)?.let { token ->
            core.token = token
            _signedIn.value = true
            core.startSync()
        }
        scope.launch {
            core.syncStatus.collect { if (core.token != null && (it as? SyncStatus.Failed)?.kind == SyncErrorKind.UNAUTHORIZED) endedByServer() }
        }
        scope.launch {
            core.recordChanges.onStart { emit(Unit) }.debounce(80).collect {
                try {
                    val (t, planned) = withContext(Dispatchers.Default) { load() }
                    loaded.value = t
                    withContext(Dispatchers.Default) { reminders.sync(planned) }
                    WearSurfaces.refresh(context, t, scope)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Couldn't load today", e)
                }
            }
        }
    }

    /** Today's state now, loading it if the app process has just started (tile and complication requests). */
    suspend fun snapshot(): WearToday = today.value ?: withContext(Dispatchers.Default) { load().first }

    /** Today's state read from the database right now (after a tile tick, before the debounced reload). */
    suspend fun freshSnapshot(): WearToday = withContext(Dispatchers.Default) { load().first }.also { loaded.value = it }

    /** Completes a task at once (tile taps: the tile itself is the confirmation, there's no Undo there). */
    fun completeNow(taskId: String) {
        if (core.task(taskId)?.status == TaskStatus.OPEN) core.actions.complete(taskId)
    }

    private suspend fun load(): Pair<WearToday, List<PlannedReminder>> {
        val index = core.loadIndex()
        val zone = TimeZone.currentSystemDefault()
        val now = Clock.System.now()
        val todayDate = now.toLocalDateTime(zone).date
        val todayStart = todayDate.atStartOfDayIn(zone).toEpochMilliseconds()
        val filter = TaskFilter.Smart(SmartList.TODAY)
        val open = core.sections(index, filter, core.viewOptions(filter)).filter { !it.isCompleted }.flatMap { s -> s.rows.map { it.task } }
        val (overdue, current) = open.partition { (core.taskDayMillis(index, it) ?: todayStart) < todayStart }
        val overdueRows = overdue.sortedBy { core.taskDayMillis(index, it) }.map { t ->
            val day = core.taskDayMillis(index, t)?.let { Instant.fromEpochMilliseconds(it).toLocalDateTime(zone).date } ?: todayDate
            WearRow(t, WearLabels.overdue(day, todayDate))
        }
        val todayRows = current.map { t -> WearRow(t, t.dueDate?.takeIf { !t.isAllDay }?.let { WearLabels.time(it, zone) }) }
        val doneToday = index.allTasks.count { it.status == TaskStatus.COMPLETED && (it.completedAt ?: 0) >= todayStart && !it.deleted }
        val planned = core.plannedReminders(index).filter { it.kind == PlannedReminder.KIND_TASK }
        val streak = runCatching { core.progress(index).streak }.getOrDefault(0)
        return WearToday(overdueRows, todayRows, WearLists.pick(index.projects), doneToday, streak) to planned
    }

    /** Ticks [task]: it leaves the list now and is completed after [UNDO_MS] unless [undoDone] runs first. */
    fun complete(task: Task) {
        flushPending(except = null) // one Undo at a time: the previous tick is committed now
        pendingDone.value = pendingDone.value + (task.id to task)
        _justDone.value = task
        pendingJobs[task.id] = scope.launch {
            delay(UNDO_MS)
            commit(task.id)
        }
    }

    fun undoDone() {
        val task = _justDone.value ?: return
        pendingJobs.remove(task.id)?.cancel()
        pendingDone.value = pendingDone.value - task.id
        _justDone.value = null
    }

    /** Completes every ticked task now (the app is going to the background). */
    fun flushPending(except: String? = null) {
        for (id in pendingDone.value.keys.toList()) if (id != except) {
            pendingJobs.remove(id)?.cancel()
            commit(id)
        }
    }

    private fun commit(id: String) {
        pendingJobs.remove(id)
        if (core.task(id)?.status == TaskStatus.OPEN) core.actions.complete(id)
        pendingDone.value = pendingDone.value - id
        if (_justDone.value?.id == id) _justDone.value = null
    }

    fun moveOverdueToToday() {
        scope.launch { withContext(Dispatchers.Default) { core.moveOverdueToToday(core.loadIndex()) } }
    }

    /**
     * Adds the spoken [text] to [listId]. A date or time in it ("chiều mai 5 giờ", "tomorrow 9am") is used and
     * returned in [WearAdded]; with none, null is returned and the caller asks for the day ([addOnDay]).
     */
    fun addSpoken(text: String, listId: String): WearAdded? {
        val q = core.parseQuickAdd(text, emptyList(), emptySet())
        val due = q.due ?: return null
        val title = q.title.ifBlank { text }.trim()
        val task = core.actions.create(title, null, projectId = listId, due = due, allDay = q.allDay)
        return WearAdded(task.id, title, WearLabels.due(due, q.allDay, Clock.System.now(), TimeZone.currentSystemDefault()))
    }

    /** A new task in [listId], due [day] (all-day, with the default reminders), or undated. */
    fun addOnDay(title: String, listId: String, day: WearDay): WearAdded {
        val task = core.actions.create(title.trim(), day.filter, projectId = listId)
        val label = when (day) {
            WearDay.TODAY -> "Today"
            WearDay.TOMORROW -> "Tomorrow"
            WearDay.NONE -> "No date"
        }
        return WearAdded(task.id, task.title, label)
    }

    /** Undo on the "Added" screen: the task was only just made, so it goes for good. */
    fun undoAdd(added: WearAdded) {
        runCatching {
            core.actions.trash(added.taskId)
            core.actions.deleteForever(added.taskId)
        }.onFailure { Log.w(TAG, "Couldn't undo the add", it) }
    }

    /** The title as it would be saved: spoken words come back lower-case. */
    fun cleanTitle(text: String): String? = text.trim().takeIf { it.isNotEmpty() }?.replaceFirstChar { it.uppercase() }

    fun checkUpdatesIfDue() = scope.launch { updater.checkIfDue() }
    fun checkUpdates() = scope.launch { updater.check() }
    fun installUpdate() = scope.launch { updater.install() }
    fun resumeUpdateAfterPermission() = scope.launch { updater.resumeAfterPermission() }

    suspend fun rescheduleReminders(force: Boolean) {
        val planned = load().second
        reminders.sync(planned, force)
    }

    fun snoozeReminder(fire: android.content.Intent, option: String) = reminders.snooze(fire, core.snoozeUntil(option))

    suspend fun signIn(password: String): String? = try {
        keep(core.login(password, deviceName(), DevicePlatform.WATCH))
        enter()
        null
    } catch (e: SyncException) {
        when {
            e.kind == SyncErrorKind.UNAUTHORIZED -> "Wrong password"
            e.status == 429 -> "Too many wrong passwords. Try again in 15 minutes"
            else -> "Couldn't reach the server"
        }
    }

    /** The code the watch shows for the phone: one per sign-in screen, which keeps its tick for a moment. */
    fun phoneSignIn(): QrSignIn = core.qrSignIn(deviceName(), "ZenTask for Wear OS", DevicePlatform.WATCH) { token ->
        keep(token)
        scope.launch {
            delay(TICK_MS)
            enter()
        }
    }

    private fun keep(token: String) {
        prefs.edit().putString(TOKEN, token).apply()
        core.startSync()
    }

    private fun enter() {
        _ended.value = null
        _signedIn.value = core.token != null
    }

    /** At once. The session also ends on the server, when it can be reached. */
    fun signOut() {
        core.signOut()
        forget()
    }

    /** Signed out from another device. Tasks stay. */
    private fun endedByServer() {
        core.stopSync()
        core.token = null
        _ended.value = "Signed out by the server. Sign in again"
        forget()
    }

    private fun forget() {
        prefs.edit().remove(TOKEN).apply()
        _signedIn.value = false
    }

    /** Asked once for the notification permission (Wear OS 4+ asks like a phone). */
    var askedNotifications: Boolean
        get() = prefs.getBoolean("notifications.asked", false)
        set(value) = prefs.edit().putBoolean("notifications.asked", value).apply()

    private fun deviceName(): String = listOfNotNull(Build.MANUFACTURER.replaceFirstChar { it.uppercase() }, Build.MODEL).joinToString(" ")

    companion object {
        private const val TAG = "ZenTaskWear"
        const val UNDO_MS = 3_000L
        /** How long "Signed in" stays. */
        const val TICK_MS = 1_200L
        const val DEBUG_SERVER = "debug.server"
        private const val TOKEN = "server.token"
    }
}

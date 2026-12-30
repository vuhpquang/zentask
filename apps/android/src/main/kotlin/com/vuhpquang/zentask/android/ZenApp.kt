package com.vuhpquang.zentask.android

import android.content.Context
import android.os.Build
import android.util.Log
import com.vuhpquang.zentask.ZenTaskCore
import com.vuhpquang.zentask.android.ui.HabitArt
import com.vuhpquang.zentask.appearance.ThemePalettes
import com.vuhpquang.zentask.habits.HabitRow
import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.model.Habit
import com.vuhpquang.zentask.model.HabitCheckin
import com.vuhpquang.zentask.sync.SyncStatus
import com.vuhpquang.zentask.tasks.TaskIndex
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch

/**
 * The app's state, shared by every screen: the shared core (database `zentask.db`), sign-in, sync status,
 * and the task index reloaded (off the main thread) whenever any record changes.
 */
class ZenApp(private val context: Context) {
    val core: ZenTaskCore = ZenTaskCore.open("zentask.db")
    private val reminders = Reminders(context)
    val updater = AppUpdater(context)

    /** A task to open, set when a reminder notification is tapped. */
    val openTask = MutableStateFlow<String?>(null)
    /** Something asked for Settings → Places. */
    val showPlaces = MutableStateFlow(false)
    /** A widget's "+" asked for the quick-add sheet (TasksScreen opens it and clears this). */
    val quickAdd = MutableStateFlow(false)
    /** Times suggested for today's Any time tasks, until added or dismissed (nothing is saved before that). */
    val suggested = MutableStateFlow<List<com.vuhpquang.zentask.tasks.SuggestedSlot>>(emptyList())
    /** A list to show (ListPick key, e.g. "smart:TODAY"), from the "Today" launcher shortcut. */
    val openList = MutableStateFlow<String?>(null)
    /** An `Area` name or a page ("tool:Countdown") to show, from a widget's title. */
    val openArea = MutableStateFlow<String?>(null)
    /** The habit beside the list in a wide window (kept in [view]; "" = the first one). */
    val habitPicked = MutableStateFlow("")
    /** How the owner left each screen. */
    val view = ViewState(context)
    /** Set to show the Focus area (from a task's "Start focus"). */
    val showFocus = MutableStateFlow(false)
    private val prefs = context.getSharedPreferences("zentask", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + CoroutineExceptionHandler { _, e -> Log.e(TAG, "Unexpected error", e) })
    /** Best hours, weakest hours and bedtime, while the owner shares them from Nightgrain. */
    val hours = NightgrainHours(context, scope)
    /** Attachment bytes (cache, upload, download). */
    val files by lazy { AttachmentFiles(context, core, scope) }

    private val _index = MutableStateFlow<TaskIndex?>(null)
    val index: StateFlow<TaskIndex?> = _index.asStateFlow()

    /** Bumped on every data change, for screens that read other records (habits, countdowns, calendar, focus). */
    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    /** Bumped when only the clock moved on: the widgets that show "now" read the day again ([WidgetTicker]). */
    val widgetTick = MutableStateFlow(0)

    private val _signedIn = MutableStateFlow(false)
    val signedIn: StateFlow<Boolean> = _signedIn.asStateFlow()

    val syncStatus: StateFlow<SyncStatus> get() = core.syncStatus

    /** "system", "light" or "dark". */
    private val _themeMode = MutableStateFlow(prefs.getString("theme.mode", "system") ?: "system")
    val themeMode: StateFlow<String> = _themeMode.asStateFlow()

    /** Settings → Look: the light and the dark colours (shared `ThemePalettes` ids; Graphite and Dim by default). */
    private val _themeLight = MutableStateFlow(ThemePalettes.light(prefs.getString("theme.light", null)).id)
    val themeLight: StateFlow<String> = _themeLight.asStateFlow()
    private val _themeDark = MutableStateFlow(ThemePalettes.dark(prefs.getString("theme.dark", null)).id)
    val themeDark: StateFlow<String> = _themeDark.asStateFlow()

    // ---- Focus timer: kept here (and in preferences) so it survives leaving the tab and a restart ----

    /** Start of the running session (ms), 0 when stopped. */
    private val _focusStartedAt = MutableStateFlow(prefs.getLong("focus.startedAt", 0L))
    val focusStartedAt: StateFlow<Long> = _focusStartedAt.asStateFlow()
    private val _focusStopwatch = MutableStateFlow(prefs.getBoolean("focus.stopwatch", false))
    /** The task the session is for (saved with the record), or null. */
    private val _focusTaskId = MutableStateFlow(prefs.getString("focus.taskId", null))
    val focusTaskId: StateFlow<String?> = _focusTaskId.asStateFlow()

    fun setFocusTask(id: String?) {
        _focusTaskId.value = id
        prefs.edit().putString("focus.taskId", id).apply()
    }

    /** "Start focus" on a task: picks it, starts a session if none is running and shows the Focus area. */
    fun focusOn(taskId: String) {
        setFocusTask(taskId)
        if (_focusStartedAt.value == 0L) startFocus()
        showFocus.value = true
    }
    val focusStopwatch: StateFlow<Boolean> = _focusStopwatch.asStateFlow()
    val pomoMillis: Long = com.vuhpquang.zentask.focus.PomodoroPlan().focusMinutes * 60_000L

    fun setFocusStopwatch(on: Boolean) {
        if (_focusStartedAt.value > 0) return
        _focusStopwatch.value = on
        prefs.edit().putBoolean("focus.stopwatch", on).apply()
    }

    fun startFocus() {
        val now = System.currentTimeMillis()
        setFocusStarted(now)
        watchPomo()
    }

    /** Stops the session; a stopwatch session is saved, an unfinished pomo is not (like the Mac app). */
    fun stopFocus() {
        val start = _focusStartedAt.value
        if (start == 0L) return
        if (_focusStopwatch.value) {
            core.focusActions.recordOrNull(start, System.currentTimeMillis(), com.vuhpquang.zentask.model.FocusRecord.KIND_STOPWATCH, _focusTaskId.value, "")
        }
        reminders.cancelFocusEnd()
        setFocusStarted(0L)
    }

    /** Saves a pomo whose time is up (from the screen's timer, the end alarm, or at start). True if it did. */
    fun finishPomoIfDue(): Boolean {
        val start = _focusStartedAt.value
        if (start == 0L || _focusStopwatch.value || System.currentTimeMillis() < start + pomoMillis) return false
        core.focusActions.record(start, start + pomoMillis, com.vuhpquang.zentask.model.FocusRecord.KIND_POMO, _focusTaskId.value, "")
        setFocusStarted(0L)
        return true
    }

    private fun setFocusStarted(at: Long) {
        _focusStartedAt.value = at
        prefs.edit().putLong("focus.startedAt", at).apply()
    }

    private var pomoWatcher: kotlinx.coroutines.Job? = null

    private fun watchPomo() {
        pomoWatcher?.cancel()
        val start = _focusStartedAt.value
        if (start == 0L || _focusStopwatch.value) return
        reminders.armFocusEnd(start + pomoMillis) // again at start: a force-stop drops alarms
        pomoWatcher = scope.launch {
            kotlinx.coroutines.delay((start + pomoMillis - System.currentTimeMillis()).coerceAtLeast(0))
            finishPomoIfDue()
        }
    }

    // ---- Habits: every check-in on this phone goes through here, so finishing one always calls up the next ----

    /** A tap on the check: done or not, or one step more. */
    fun checkIn(habitId: String, stamp: Int = core.todayStamp()) = finishing(habitId, stamp) { core.habitCheckIn(habitId, stamp) }

    /** "Check in" on a notification: never undoes it. */
    fun markDone(habitId: String, stamp: Int) = finishing(habitId, stamp) { core.habitMarkDone(habitId, stamp) }

    /** Makes [stamp]'s amount [value]. */
    fun setAmount(row: HabitRow, stamp: Int, value: Double) = setAmount(row.habit, stamp, value)

    fun setAmount(h: Habit, stamp: Int, value: Double) = finishing(h.id, stamp) {
        val now = Stamp.date(stamp)?.let { core.habitActions.checkin(h.id, it)?.value } ?: 0.0
        // A tracked number replaces the day's; the others add to it.
        core.habitAdd(h.id, stamp, if (h.kind == Habit.KIND_TRACK) value else value - now)
    }

    /** Today in the tiny version. */
    fun tiny(habitId: String) = core.todayStamp().let { s -> finishing(habitId, s) { core.habits.tiny(habitId, s) } }

    /** "I slipped": a quit habit's day; a limit logs one more step. */
    fun slip(row: HabitRow) {
        val s = core.todayStamp()
        if (row.habit.kind == Habit.KIND_QUIT) core.habits.slip(row.habit.id, s) else core.habitCheckIn(row.habit.id, s)
    }

    private fun isDone(habitId: String, stamp: Int) = Stamp.date(stamp)?.let { d -> core.habitActions.checkins(habitId, d).any { it.status == HabitCheckin.DONE } } == true

    private fun finishing(habitId: String, stamp: Int, change: () -> Unit) {
        val before = isDone(habitId, stamp)
        HabitNotices.checkedHere(context, habitId, stamp)
        change()
        if (before || stamp != core.todayStamp() || !isDone(habitId, stamp)) return
        scope.launch(Dispatchers.Default) { HabitNotices.finished(context, this@ZenApp, habitId) }
    }

    @OptIn(FlowPreview::class)
    fun start() {
        habitPicked.value = view.habitPick
        HabitArt.start(context)
        scope.launch(Dispatchers.Default) { HabitArt.warmUp() }
        finishPomoIfDue()
        watchPomo()
        // The token lives in the app's private preferences (app-only storage on Android).
        prefs.getString("server.token", null)?.let { token ->
            core.token = token
            _signedIn.value = true
            core.startSync()
        }
        scope.launch {
            core.recordChanges.onStart { emit(Unit) }.debounce(80).collect {
                // One bad reload must never crash the app (this runs at every start, also from a reminder or boot).
                val index = try {
                    core.loadIndex()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Couldn't load tasks", e)
                    return@collect
                }
                _index.value = index
                _revision.value += 1
                launch(Dispatchers.Default) {
                    try {
                        // Shields spent on missed days, streak coins (a change here comes round again).
                        core.habits.settle()
                        reminders.sync(core.plannedReminders(index) + core.windowOpenings() + HabitNotices.liveTimes(core, index))
                        HabitNotices.scriptsDone(context, this@ZenApp)
                        TodayWidget.refresh(context)
                        Shortcuts.refresh(context, index.projects)
                        files.syncSoon()
                        LocationReminders.sync(context)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, "Couldn't update reminders or the widget", e)
                    }
                }
            }
        }
    }

    suspend fun signIn(password: String): String? = try {
        val token = core.login(password, deviceName())
        prefs.edit().putString("server.token", token).apply()
        _signedIn.value = true
        core.startSync()
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (e.message?.contains("401") == true) "Wrong password" else "Couldn't reach the ZenTask server (${e.message ?: e::class.simpleName})"
    }

    fun signOut() {
        core.stopSync()
        core.token = null
        prefs.edit().remove("server.token").apply()
        _signedIn.value = false
    }

    fun syncNow() = core.requestSync()

    /** Today for [DayWidget] and [NowWidget]; also sets when they have to be drawn again. */
    suspend fun dayGlance(): DayGlance {
        val index = core.loadIndex()
        val now = System.currentTimeMillis()
        val zone = java.time.ZoneId.systemDefault()
        return DayGlance.of(core.todayBoard(index), core.tomorrowBoard(index), now, zone) { task ->
            core.taskDayMillis(index, task)?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        }.also { WidgetTicker.arm(context, WidgetClock.next(now, it.timed, zone)) }
    }

    fun refreshWidgets() { scope.launch(Dispatchers.Default) { TodayWidget.refresh(context) } }

    /** Shows the notification fired by [fire] again at [at]. */
    fun snooze(fire: android.content.Intent, at: Long) = reminders.snooze(fire, at)

    /** Reschedules every reminder now (after a reboot, when the app may be stopped again soon). */
    suspend fun rescheduleReminders(force: Boolean) {
        val index = core.loadIndex()
        reminders.sync(core.plannedReminders(index) + core.windowOpenings() + HabitNotices.liveTimes(core, index), force)
    }

    /** Bottom-bar tabs turned off on this phone ([Area] names; Tasks is always on). Settings → Tabs. */
    private val _hiddenTabs = MutableStateFlow(prefs.getStringSet("tabs.hidden", emptySet()).orEmpty().toSet())
    val hiddenTabs: StateFlow<Set<String>> = _hiddenTabs.asStateFlow()

    fun setTabHidden(name: String, hidden: Boolean) {
        val next = if (hidden) _hiddenTabs.value + name else _hiddenTabs.value - name
        prefs.edit().putStringSet("tabs.hidden", next).apply()
        _hiddenTabs.value = next
    }

    fun setThemeMode(mode: String) {
        prefs.edit().putString("theme.mode", mode).apply()
        _themeMode.value = mode
    }

    fun setThemeLight(id: String) {
        prefs.edit().putString("theme.light", id).apply()
        _themeLight.value = id
    }

    fun setThemeDark(id: String) {
        prefs.edit().putString("theme.dark", id).apply()
        _themeDark.value = id
    }

    private companion object {
        const val TAG = "ZenTask"
    }

    private fun deviceName(): String = listOfNotNull(Build.MANUFACTURER.replaceFirstChar { it.uppercase() }, Build.MODEL).joinToString(" ")
}

# Android quick add, tabs and smart reminders — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Launcher shortcuts, "+ List" home icons and a floating quick-add card on Android; per-phone tab switches;
per-item AND/OR between time and location reminders (synced, per day); "Start reminding" for weekly/monthly
repeating tasks.

**Architecture:** All reminder rules live in shared Kotlin (`ReminderPlanner`, `NotificationPlanner`,
`LocationPlanner`, `ZenTaskCore`) so Android, the Mac and MCP agree; new synced fields on `Task`/`Habit`. Android
adds a translucent `QuickAddActivity`, `Shortcuts.kt`, a Tabs settings page, and editor controls.

**Tech Stack:** Kotlin Multiplatform, kotlinx-datetime, SQLDelight store, Jetpack Compose + Material 3,
`ShortcutManagerCompat`, AlarmManager, Ktor server (MCP).

**Spec:** `docs/superpowers/specs/2026-12-19-android-quick-add-and-smart-reminders-design.md`

## Global Constraints

- Entity property names are a wire format: add fields with defaults, never rename (`Task`, `Habit`).
- New fields: `placeMode: String?` (`"or"`/`"and"`, null = or), `placeFrom: String?`, `placeTo: String?` ("HH:mm"),
  `placeRemindedOn: Int?` (yyyyMMdd) on Task and Habit; `remindFrom: Int?` on Task (habit encoding 1–7, 1–31, 101–107).
- Default window: From = item's earliest reminder time of day (all-day → prefs' all-day minutes), else 00:00; To = 23:59. From < To.
- Every write goes through `store.update` (never a stale `put`).
- Shared code pure: clock + zone are parameters.
- Gradle via `source scripts/lib/env.sh` (Corretto 17). Tests: `./gradlew :shared:allTests :server:test`; Android `./gradlew :android:assembleDebug`.
- UI: ZenTask tokens (`ui/Theme.kt`, `DESIGN.md`), light + dark, no TickTick name/icons/copy. User-facing strings sentence case.
- Android-only edits under `apps/android`; don't touch `apps/wear` or Windows. Mac: only what the shared changes require to compile.
- Commit + push `main` after each task (owner allows); no release.

## Review Focus

1. A recurring task completed → its next cycle must start reminding again (the per-day marker from the last cycle must not silence it unless it's the same day). Test in Task 3.
2. Overdue task with a place (OR) must still remind at the place on a later day though its time reminder passed yesterday. Test in Task 4.
3. Monthly `remindFrom = 31` with due in February / a 30-day month → clamps to month end; due before the pick → previous month. Test in Task 2.
4. AND window edges: arrival exactly at From and at To are inside; 1 minute after To is outside. Test in Task 4.
5. Quick-add card dismissed by tapping outside → draft restored next open; added → draft cleared. Checked by hand on the emulator in Task 7.

---

### Task 1: Model fields and setters

**Files:**
- Modify: `shared/src/commonMain/kotlin/com/vuhpquang/zentask/model/Entities.kt` (Task, Habit, Place constants)
- Modify: `shared/src/commonMain/kotlin/com/vuhpquang/zentask/tasks/TaskActions.kt:257` (`setLocationReminder`), add `setRemindFrom`
- Modify: `shared/src/commonMain/kotlin/com/vuhpquang/zentask/habits/Habits.kt:229` (`setPlace`)
- Modify: `shared/src/commonMain/kotlin/com/vuhpquang/zentask/tasks/Places.kt` (`PlaceActions.delete` clears new fields)
- Test: `shared/src/commonTest/kotlin/com/vuhpquang/zentask/tasks/PlacesAttachmentsTest.kt`

**Interfaces — Produces:**
- `Place.MODE_OR = "or"`, `Place.MODE_AND = "and"`
- `TaskActions.setLocationReminder(id: String, placeId: String?, trigger: String?, mode: String? = null, from: String? = null, to: String? = null)` — clearing the place (null) also clears mode/from/to/placeRemindedOn; invalid "HH:mm" or from ≥ to → window fields null.
- `TaskActions.setRemindFrom(id: String, day: Int?)` — keeps `1..31` or `101..107`, else null.
- `HabitActions.setPlace(id: String, placeId: String?, trigger: String?, mode: String? = null, from: String? = null, to: String? = null)` — same clearing rules.
- `fun Task.isAndPlace(): Boolean` / `fun Habit.isAndPlace(): Boolean` (placeId != null && placeMode == MODE_AND) in `Places.kt`.

- [ ] **Step 1: Failing tests** in `PlacesAttachmentsTest`: `locationReminderStoresModeAndWindow` (set `and`, "18:00", "22:00" → fields stored); `clearingPlaceClearsModeWindowAndMarker`; `windowWithFromAfterToIsDropped` ("22:00","18:00" → from/to null, mode kept); `deletingPlaceClearsModeOnTasksAndHabits`; `remindFromKeepsValidValuesOnly` (5→5, 103→103, 40→null, 0→null).
- [ ] **Step 2:** `./gradlew :shared:jvmTest --tests '*PlacesAttachmentsTest*'` → FAIL (unresolved).
- [ ] **Step 3:** Add the fields (defaults null, KDoc), constants, setters, delete clearing.
- [ ] **Step 4:** Same command → PASS; then `./gradlew :shared:allTests` → PASS (old callers compile via defaults).
- [ ] **Step 5:** Commit `feat(reminders): place condition, window and start-reminding fields`.

### Task 2: Start-reminding days for repeating tasks

**Files:**
- Modify: `shared/src/commonMain/kotlin/com/vuhpquang/zentask/tasks/ReminderPlanner.kt`
- Test: `shared/src/commonTest/kotlin/com/vuhpquang/zentask/tasks/ReminderPlannerTest.kt`

**Interfaces — Produces:**
- `ReminderPlanner.startDay(remindFrom: Int?, repeatRule: String?, due: LocalDate): LocalDate?` — null unless rule `FREQ=WEEKLY` / `FREQ=MONTHLY` and remindFrom valid for it (weekly: 1–7; monthly: 1–31, 101–107). Rules per spec "Start reminding".
- `ReminderPlanner.fireTimes(t: Task, zone: TimeZone, allDayMinutes: Int, from: Long, until: Long, today: LocalDate): List<Pair<String, Long>>` — (reminder id, fire millis) of every time reminder of an open task in `[from, until]`, regular plus start-reminding daily ones (`zt.<id>.from<yyyyMMdd>`), ignoring place mode/marker. Daily time T = time of day of the earliest regular fire on the anchor day (all-day → `allDayMinutes`); days from S to D−1 and every day after D while open.
- `upcoming(...)` built on `fireTimes` (behaviour for tasks without remindFrom unchanged).

- [ ] **Step 1: Failing tests:** `startDayWeekly` (due Fri 2026-12-25, from=4 → Thu 12-24; from=5 → 12-25; from=6 → Sat 12-19); `startDayMonthlyDay` (due 2026-12-25, 20 → 12-20; 28 → 2026-11-28); `startDayMonthlyClampsToMonthEnd` (due 2027-03-05, 31 → 2027-02-28); `startDayFirstWeekday` (due 2026-12-25, 101 → Mon 12-07; due 2026-12-03, 101 → Mon 2026-11-02); `startDayNullForDailyOrNoRule`; `upcomingAddsDailyStartReminders` (monthly task due 12-25 09:00 all-day=false, reminder PT0S, remindFrom 20, now 12-19 10:00 → ids `from20261220`…`from20261224` at 09:00 + the regular 12-25 one); `upcomingKeepsRemindingAfterDueWhileOpen` (now 12-27 08:00, due 12-25 → 12-27 and 12-28 09:00 present).
- [ ] **Step 2:** `./gradlew :shared:jvmTest --tests '*ReminderPlannerTest*'` → FAIL.
- [ ] **Step 3:** Implement `startDay`, `fireTimes`, refactor `upcoming` (needs `today` from `now`/`zone`).
- [ ] **Step 4:** Same → PASS; `:shared:allTests` → PASS.
- [ ] **Step 5:** Commit `feat(reminders): start reminding for weekly and monthly tasks`.

### Task 3: Time reminders honour AND / OR markers

**Files:**
- Modify: `ReminderPlanner.upcoming`, `notify/NotificationPlanner.kt` (`habits`)
- Test: `ReminderPlannerTest.kt`, `notify/NotificationPlannerTest.kt`

**Interfaces — Consumes:** Task 1 fields, `isAndPlace()`; Task 2 `fireTimes`.

Rules: task/habit with `isAndPlace()` → no time reminders. OR with `placeRemindedOn == stamp(day)` → drop that day's
reminders only (task: by the fire's local day; habit: by the planned day).

- [ ] **Step 1: Failing tests:** `andTaskHasNoTimeReminders`; `orTaskMarkedTodayDropsOnlyToday` (daily start reminders: today's gone, tomorrow's kept); `nextCycleRemindsAfterCompletion` (marker 20261219, task advanced to next month → its reminders planned); `andHabitHasNoTimeReminders`; `orHabitMarkedTodaySkipsToday`.
- [ ] **Step 2:** run `ReminderPlannerTest`, `NotificationPlannerTest` → FAIL.
- [ ] **Step 3:** Implement filters.
- [ ] **Step 4:** PASS + `:shared:allTests`.
- [ ] **Step 5:** Commit `feat(reminders): time reminders follow the place condition`.

### Task 4: Location filtering, markers and window openings

**Files:**
- Modify: `shared/src/commonMain/kotlin/com/vuhpquang/zentask/tasks/Places.kt` (`LocationPlanner`)
- Modify: `shared/src/commonMain/kotlin/com/vuhpquang/zentask/ZenTaskCore.kt` (`locationReminder`, new `windowOpenings`, `windowReminder`)
- Modify: `ReminderPlanner.kt` (`PlannedReminder.placeId: String = ""`, `KIND_PLACE_WINDOW = "placeWindow"`)
- Test: `PlacesAttachmentsTest.kt`, `notify/NotificationCoreTest.kt`, `server/src/test/kotlin/com/vuhpquang/zentask/server/SyncEndToEndTest.kt`

**Interfaces — Produces:**
- `LocationPlanner.due(tasks: List<Task>, placeId: String, trigger: String, now: Long = Long.MAX_VALUE, zone: TimeZone = TimeZone.UTC, allDayMinutes: Int = 540): List<Task>` and `dueHabits(..., now: Long, ...)` adding the spec's OR/AND filters (defaults keep old callers compiling; core passes real values).
- `LocationPlanner.inWindow(from: String?, to: String?, defaultFrom: Int, minuteOfDay: Int): Boolean` (inclusive both ends).
- `LocationPlanner.windowOpenings(tasks, habits, checkins, places, now: Instant, zone, allDayMinutes, days: Int = 2): List<PlannedReminder>` — kind `KIND_PLACE_WINDOW`, id `zw.<placeId>.<yyyyMMdd>.<HHmm>`, `placeId` set, for AND+ARRIVE items due that day without today's marker, grouped per place+time.
- `ZenTaskCore.locationReminder(placeId, trigger)` writes `placeRemindedOn = todayStamp()` per spec.
- `ZenTaskCore.windowOpenings(): List<PlannedReminder>`; `ZenTaskCore.windowReminder(placeId: String): Pair<List<Task>, Pair<String, String>>?` — same as an ARRIVE `locationReminder` but only AND items whose window contains now.

- [ ] **Step 1: Failing tests:** `orTaskQuietAfterTimeReminderFiredToday`; `orTaskOverdueStillRemindsAtPlace` (reminder fired yesterday); `orTaskQuietWhenMarkedToday`; `locationOnlyTaskRemindsEveryArrival`; `andTaskOnlyInsideWindow` (17:59 no, 18:00 yes, 22:00 yes, 22:01 no); `andTaskOncePerDay`; `andHabitWindow`; `locationReminderWritesMarker` (core test); `windowOpeningsListsAndArriveItems` (one per place+time, skips marked); `markerSyncsAndSilencesOtherDevice` (SyncEndToEnd: device A `locationReminder` → sync → device B `plannedReminders` has no task reminder today).
- [ ] **Step 2:** run → FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** `./gradlew :shared:allTests :server:test` → PASS.
- [ ] **Step 5:** Commit `feat(reminders): AND/OR between time and place, synced per day`.

### Task 5: MCP parity

**Files:** Modify `server/src/main/kotlin/com/vuhpquang/zentask/server/mcp/McpTools.kt` (`set_location_reminder` +
`mode` enum or/and, `from`, `to`; `update_task` + `remind_from` int); Test: the existing MCP tools test file.

- [ ] **Step 1:** Failing test `setLocationReminderAcceptsModeAndWindow`, `updateTaskSetsRemindFrom`.
- [ ] **Step 2–4:** FAIL → implement → `./gradlew :server:test` PASS.
- [ ] **Step 5:** Commit `feat(mcp): place condition and start reminding`; `scripts/deploy.sh` (allowed once tests pass).

### Task 6: Android tabs on/off

**Files:** Create `apps/android/src/main/kotlin/com/vuhpquang/zentask/android/ui/TabsSettings.kt`; Modify `MainActivity.kt`
(`Area`, bottom bar), the Settings screen (`ui/OtherScreens.kt` `SettingsScreen`: add "Tabs" row).

**Produces:** `object TabPrefs { fun hidden(c: Context): Set<String>; fun setHidden(c: Context, area: String, hidden: Boolean) }`
(prefs `zentask.tabs`, key `hidden`, values = `Area.name`), observable via a `MutableStateFlow` in `ZenApp` (`hiddenTabs`).

- [ ] Steps: implement; bottom bar filters hidden areas; current hidden → Tasks; only Tasks → no `NavigationBar`;
  build `./gradlew :android:assembleDebug`; emulator: hide Habits + Focus, screenshot light/dark; commit
  `feat(android): turn bottom-bar tabs on or off`.

### Task 7: Floating quick-add card

**Files:** Create `QuickAddActivity.kt`, `ui/QuickAddCard.kt`, `res/values/themes.xml` style `Theme.ZenTask.QuickAdd`
(translucent, no title, no animation-heavy enter); Modify `AndroidManifest.xml`, `TodayWidget.kt` (+ → activity).

**Produces:** `QuickAddActivity.intent(c: Context, projectId: String? = null, today: Boolean = false): Intent`;
extras `projectId`, `today`. Draft prefs `zentask.quickadd` keys `text`, `projectId`, `priority`, `tags`, `date`.

- [ ] Steps: card per spec (field, chips Date / Priority / Tags / List / "…" templates, mic via
  `RecognizerIntent.ACTION_RECOGNIZE_SPEECH`, expand → `MainActivity` with `EXTRA_QUICK_ADD` + draft); add uses
  `core.quickAdd` then applies chosen priority/tags/date/list through `TaskActions` setters; manifest
  `excludeFromRecents`, `taskAffinity=".quickadd"`, `noHistory`, `windowSoftInputMode="adjustResize|stateVisible"`,
  exported=false; tap outside = finish keeping draft; build; emulator: open via `adb shell am start -n
  com.vuhpquang.zentask.dev/com.vuhpquang.zentask.android.QuickAddActivity`, screenshots light/dark over the home
  screen, add a task, verify it appears; commit `feat(android): floating quick-add card`.

### Task 8: Launcher shortcuts and "+ List" icons

**Files:** Create `Shortcuts.kt`; Modify `ZenApp.kt` (refresh on `revision`), `ui/TasksScreen.kt` (list "…" menu →
"Add to home screen"), `MainActivity.kt` (extra `openList` → select Today).

**Produces:** `object Shortcuts { fun refresh(c: Context, projects: List<Project>); fun pinList(c: Context, p: Project): Boolean }`.
Dynamic: `add` (→ QuickAddActivity), `today` (→ MainActivity `openList=today`), then pinned lists
(`list.<id>`, rank 2+). Icon: launcher icon bitmap + dot in list colour (`IconCompat.createWithAdaptiveBitmap`).
Renamed list → `updateShortcuts`; trashed → `disableShortcuts(ids, "List was deleted")`.

- [ ] Steps: implement; build; emulator: long-press icon screenshot, pin a list (accept the system dialog),
  tap it → card with that list; commit `feat(android): launcher shortcuts and list home icons`.

### Task 9: Android editors and window alarms

**Files:** Modify `ui/Places.kt` (`LocationChip`: Condition item → dialog with segmented "Time or place" /
"At the place, between" + From/To `TimePicker`s), `ui/HabitEditors.kt` (`HabitPlacePicker` same; move
`RemindFromPicker` to `ui/RemindFromPicker.kt` as `internal`), `ui/TasksScreen.kt` (`RepeatChip` area: Start
reminding when rule is weekly/monthly), `Reminders.kt` (`sync` input = planned + `core.windowOpenings()`; fire of
`KIND_PLACE_WINDOW` → if `LocationReminders.insidePlaces(c)` has `placeId`, `core.windowReminder` → notify),
`LocationReminders.kt` (`insidePlaces(c): Set<String>` public).

- [ ] Steps: implement; build; emulator: set AND window on a task + a habit, Start reminding on a monthly task,
  screenshots light/dark; `adb shell dumpsys alarm | grep zentask` shows a `zw.` alarm; commit
  `feat(android): edit place condition, window and start reminding`.

### Task 10: Docs, checks, preview

- [ ] Update `CLAUDE.md` (Notifications + Android parity sections: new fields, rules, files, prefs keys) and
  `DESIGN.md` known gaps if any; commit `docs: quick add, tabs and smart reminders`.
- [ ] `./gradlew :shared:allTests :server:test :android:assembleDebug` and the Mac build (`scripts/build-mac.sh Debug`) pass.
- [ ] `design-check` on the new Android views (card, tabs, condition dialog) light + dark.
- [ ] Push; bump hub pointer; preview: `DRY_RUN=1 INSTALL=1 scripts/release.sh 0.18.0` (Mac copy + APK built);
  install the debug/release APK on the emulator for the owner to see; report.

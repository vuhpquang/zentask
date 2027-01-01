# ZenTask — notes for Claude

ZenTask is the owner's personal task manager, a TickTick replacement with its own name and look
(blue→violet ensō logo, accent #5357D6 light / #8F92EE dark — never TickTick's branding). UI = direction A "Today first"
(revamp 2026-12-19, `docs/superpowers/specs/2026-12-19-ui-revamp-design.md`). Kotlin Multiplatform core + SwiftUI macOS app + Ktor
server. Repo `vuhpquang/zentask`, branch `main` (also the release branch — commit and push straight
to it, no need to ask). Bundle id `com.vuhpquang.zentask` (`.dev` for Debug, shown as "ZenTask Dev" so its widgets don't look like a second ZenTask; `pluginkit -r <Debug app>/Contents/PlugIns/ZenTaskWidget.appex` drops them), macOS 26+, arm64.
Server: `zentask-api.vuhpquang.com` on vps1 (Docker, Cloudflare Tunnel → `127.0.0.1:3100`).

Read first: `docs/superpowers/specs/2026-11-08-zentask-design.md` (the spec), the current phase plan
in `docs/superpowers/plans/`, and `docs/setup-guide.md` (steps only the owner can do).
Asked for but not started: `docs/backlog.md`.
Design system: `DESIGN.md` (look, tokens, components, render recipe, known gaps). Read it before UI work.
Platforms come in order macOS → Android → Windows → Galaxy Watch; Android started in P7.

## Commands

```bash
source scripts/lib/env.sh                       # JDK 17 arm64 + repo root (scripts do this themselves)
./gradlew :shared:allTests :server:test         # Kotlin tests (jvm + macosArm64)
scripts/build-shared.sh [debug|release]         # → shared/build/XCFrameworks/<c>/ZenTaskShared.xcframework
scripts/build-mac.sh [Debug|Release]            # xcodegen + xcodebuild → build/ZenTask.app (ad-hoc signed)
(cd apps/macos && xcodegen generate && xcodebuild test -scheme ZenTask \
    -destination 'platform=macOS,arch=arm64' -derivedDataPath ../../build/DerivedData)
INSTALL=1 scripts/release.sh X.Y.Z [notes.md]   # bump, test, build, sign, verify, tag, push, GitHub release (+ Android APK), install
scripts/release-wear.sh X.Y.Z notes.md          # the Wear OS app (own version, tag wear-vX.Y.Z, not Latest)
DRY_RUN=1 scripts/release.sh X.Y.Z              # build + verify only
# Once published, the release scripts delete their build/ZenTask-* files and the build caches (not with PUBLISH=0).
scripts/deploy.sh                               # server → vps1 (allowed without asking once tests pass); copy the data first (docs/setup-guide.md 2.4)
swift scripts/make-icon.swift apps/macos/ZenTask/Assets.xcassets/AppIcon.appiconset docs/brand/zentask-logo.png apps/macos/ZenTask/ZenTask.icon apps/desktop
```

## Layout

- `VERSION` — single source of the version. Gradle generates `ZenTaskBuild.VERSION` from it;
  `release.sh` writes it into `apps/macos/project.yml` (`MARKETING_VERSION`).
- `shared/` — KMP (`jvm`, `macosArm64`, `android`), package `com.vuhpquang.zentask`, exported to Swift as
  `ZenTaskShared` via SKIE. Platform-free; `expect/actual` only where a platform really differs
  (SQLite driver, lock).
  - `model/` — one `@Serializable` data class per entity (spec §6) + `EntityTypes` registry. Property and
    entity names are a file/wire format: add, never rename. Enum-like values are Int/String constants.
  - `sync/` — `Hlc`, `SyncRecord` + per-field LWW `merge`, protocol DTOs, `SyncApi` (Ktor client),
    `SyncEngine` (push outbox / pull pages), `SyncScheduler` (debounce 2 s, every 5 min, on request; `requestOnReturn` = the app came to the
    front: not while a sync runs, not within 15 s of the last one, and the 5-minute tick keeps that gap too).
  - `store/` — `ZenStore`: SQLDelight DB (`src/commonMain/sqldelight/`) with ONE generic `record` table
    (fields + clocks as JSON), the `pending_change` outbox and `sync_meta`. Every local write = record +
    outbox in one transaction. Typed models ↔ field maps via kotlinx.serialization (`toFields`/`fromFields`).
    Edits go through `update(type, id) { … }` (or `put(value, base = original)`) so a stale copy can't
    revert newer remote fields; plain `put` is for creating/importing. Changes the server refuses are
    *parked* in the outbox (kept, not resent until edited again; `bad_request` ones once more at each start, for a server that was older than the app); `clock_skew` ones are re-stamped.
    `putFirst` is for a value picked because none is known here (the currency of Subscriptions): it counts at once, but waits in the outbox
    (`parked = 'first'`) until a sync has pulled everything. One that comes from the server takes its place; with none there it goes out in the
    same sync, with the oldest clock there is.
  - `ticktick/` — one-way TickTick import (spec §10): `TickTickApi` (web API v2, cookie `t`, read-only,
    optional sources flagged) → `TickTickSnapshot` → `TickTickMapper` (deterministic ids `tt_<id>`, Inbox →
    `inbox`) → `TickTickSync` (per-record baseline in `ticktick_baseline`; gone → Trash/archive, never
    delete; mass-trash guard). `TickTickCsv` = one-off backup import, refused after any API sync.
  - `tasks/` — domain rules shared by the app and (P3b) MCP: `TaskIndex` (load once per data change,
    smart lists/sections/counts), `TaskActions` (create/complete incl. recurring copies/trash/edit/checklist —
    always via `store.update`), `Recurrence` (RRULE subset), `QuickAddParser` (EN/VI), `TagActions`,
    `ReminderPlanner`. Pure: clock and zone are parameters.
  - `lists/` — `ListActions` (lists/folders/sections, trash+restore by shared timestamp, Inbox protected,
    `SortOrder` gaps of 2^32 with renumber on exhaustion), `FilterRule` (custom smart lists, JSON in
    `Filter.rule`), `ViewOptions` (per-list sort/group, synced as Preference `view.<key>`).
  - `habits/` — `HabitSchedule` (TickTick rule formats: daily, BYDAY, `TT_TIMES=n` a week), `HabitStats`
    (day or week streaks), `HabitActions` (check-in id `chk_<habitId>_<yyyyMMdd>`, toggle or accumulate),
    `CountdownQueries`/`CountdownActions` (yearly repeats, 29 Feb → 28), `HabitBoard` (rows/cards for the UIs and MCP).
    Since the overhaul (spec `2026-12-28-habits-overhaul-design.md`): `core.habits` = `HabitCenter` is the one door for the UIs.
    `HabitKinds` (build/quit/limit/chore/goal/track; check-in status 0 none, 1 partial, 2 done, 3 skipped, 4 slipped; clean days,
    strength), `HabitStacks` (after a habit or `moment:<id>`, day parts, drag slots), `HabitRewards` (coins are **derived** from
    check-ins since the Preference `rewards.since`, only purchases, quests, shields and bonuses are `coinEntry` records; quests,
    store, badges), `HabitReview`, `HabitScript` (JSON), `HabitIcons` (ids and emoji mapping; `HabitIconData.kt` is generated).
    Call `settle()` after check-ins (safe any time). Older apps keep working: `icon` holds the nearest emoji, `color` the tone's hex.
  - `notify/ReminderRule` — "Remind me" for habits and tasks: cards (or) of lines (and), JSON in `remindWhen`; `RuleText` = its
    words. `setHabitRule`/`setTaskRule` also write the nearest old fields (`reminders`, `placeId`, …) for older apps. Event kinds
    (place, mac, power, after) fire live on a device, times are planned ahead.
  - `subs/` — Subscriptions (spec `2027-01-01-subscriptions-design.md`; Mac screens: `Subs/`, below): `core.subscriptions` = `SubCenter` is the one door for
    the UIs and MCP: `board()` (`SubBoard`: the page's groups, words and amounts), `details`, `summary` (`SubSummary`, the month summary), `read` (one
    line, `SubscriptionParser`), `amount` (an amount field), `actions` (`SubscriptionActions`; what it refuses is an `IllegalArgumentException` to show as it is),
    `renewalsToday`, `widget(days, rows)` (no amounts), `find` (search), `outdated(shown)` (notifications to take away). All words come from here, so both apps and MCP say the same.
    Notifications: `SubReminders`, in `core.plannedReminders(index, limit, subscriptions)`, kinds `sub`, `subAsk`, `subSummary` with their `buttons`; the last parameter is the
    device's own switch. Calendar entries have kind `subscription` and a `SubDay`. `SubServices` = the table of known services (icon, tone, cancel page), `SubUsage` = Pulse ids.
    **One currency for everything**, the Preference `subscriptions.currency`: null = not picked, then the board is empty and nothing can be created.
    `pickCurrency` = the first question, never replaces one that is there or still on its way (`ZenStore.putFirst`); `setCurrency` = a change in Settings.
    Undo of an action = what it returned, handed to its `restore…` (`renew` → `restoreRenewed`); those write back only what the action changed.
    Amounts are thousandths (`Long`) without a currency, so changing it changes no record; null = no amount, which every part must work with.
    What pays itself is never stored; dates come from `subTerm`s alone (`SubSchedule`), counted from a term's first day.
  - `calendar/` — `CalendarQueries` (Day/Week/Month content: visible events + dated tasks + countdowns + habits,
    all-day row, timed entries clipped per day with overlap columns; filtered by `CalendarViewOptions`, the
    synced Preference `calendar.view`: colours incl. one fixed habit/countdown colour, Classic/Modern item style,
    icons, year heatmap, checklist items, every repeat cycle (`kind = "repeat"`, read-only, `taskId` → the task),
    focus sessions, a second time zone), `Lunar` (Vietnamese lunar dates, UTC+7). Calendar records are server-owned; which
    calendars show is the Preference `calendar.hidden`.
  - `ZenTaskCore` — the Swift-facing entry point (typed helpers; Kotlin `Task` is `ZenTaskShared.Task` in Swift).
- `server/` — Ktor/JVM, depends on `shared` (same models, merge and protocol).
  `Application.module(config, now)`; `ServerConfig.fromEnv()` (`ZENTASK_PASSWORD` required, `HOST`
  defaults to 127.0.0.1). `ServerDb` = SQLite over JDBC (`records` with a global version, `devices`, `meta`
  with `serverId`, `mcp_audit`). Routes: `POST /v1/auth/login`, `/v1/auth/qr…` and `/v1/devices` ("Signing in and devices" below), `POST /v1/sync`,
  `POST /mcp`; everything except login, asking for a code, health and the public pages needs a device bearer token.
  `calendar/`: Google OAuth (start → browser → public `/v1/calendar/google/callback`, one-time state),
  refresh tokens sealed with AES-GCM (`ZENTASK_ENCRYPTION_KEY`) in the server-only `calendar_credentials`
  table, `CalendarService.syncAll` every 10 min writing calendar records via `ServerDb.writeServer`
  (field diffs, server HLC node), `IcalParser` for secret links. `module(config, now, http)` takes the
  HttpClient so tests fake Google.
  `mcp/`: MCP (JSON-RPC over Streamable HTTP, written by hand) — `McpReplica` is a `ZenStore` at
  `<dataDir>/mcp.db` synced in-process with `ServerDb` (pull → shared TaskActions → push), so AI edits
  follow the app's rules; `McpTools` = the tool set, `SubscriptionTools` the subscription ones (no tool can pick the currency; without one each says so); every write is audited.
- `apps/macos/` — xcodegen project (`project.yml`); never hand-edit or commit the `.xcodeproj`.
  Links the **release** XCFramework in both configs. `AppModel` (@Observable) owns `ZenTaskCore`; DB in
  `~/Library/Application Support/ZenTask[-dev]/zentask.db`; server token + TickTick cookie in `~/Library/Application Support/ZenTaskSecrets/<bundle id>.json` (0600; not the Keychain: a self-signed app gets a per-build keychain partition, so every update prompted twice; older Keychain items are moved on first read)
  (service = bundle id). Settings (⌘,) = `Settings/SettingsView.swift`: a sidebar of `SettingsPane`s (General, Reminders,
  Calendar, Habits, Lists & smart lists, Look, Keyboard shortcuts, Account & sync, Import from TickTick; raw values are the
  old ids — `notifications`, `calendars`, `smartLists`, `appearance`, `hotkeys`, `account`, `ticktick` — and `dateTime` folds
  into General; the last one shown is UserDefaults `settings.pane`). Tokens in `DesignSystem/Theme.swift` and colours in
  `DesignSystem/Palette.swift`; shared card pieces in `DesignSystem/Cards.swift`.
  Rail areas (`AppRail.swift`, `RailTab`): Today ⌘1 (`Today/TodayView.swift`, the shared `TodayBoard` via `TasksModel.today`,
  its own selection `todaySelection`, Settings → Habits "Show habits at the top of Today" = UserDefaults `today.showHabits`;
  right column = the selected task or `Today/ProgressPanel.swift` — streak/week/daily goal/completed per day from shared
  `tasks/DailyProgress.kt` via `TasksModel.progress`, goal = synced Preference `progress.dailyGoal`, "New record" once a day;
  below Any time / Overdue: Suggestions (`TodayBoard.suggestions`: every undated open task, list chips, "show others", sun = `core.planToday`), Done today, Countdowns (both apps);
  on wide windows `Today/TodayTimeline.swift` sits between them: today's hours, blocks, now line; Any time / Overdue / Suggestions rows
  dropped on it get that time, 15-min steps; "Suggest times" shows ghost blocks there, or as lines in Schedule without it),
  Calendar ⌘2, Habits ⌘3, Subs ⌘9, Lists ⌘4, tools Rewards ⌘8 / Countdown ⌘5 / Focus ⌘6 / Matrix ⌘7 (hidden via `features.<tab>`, Settings → Look),
  above the tools: Search (⌘K or ⌘P) and Sync (⌘S; turns while syncing, red when it failed or signed out → Settings); last area = UserDefaults `main.area`.
  Lists area = `Tasks/TasksView` (sidebar | list | detail) driven by `TasksModel`, which reloads the
  `TaskIndex` off the main thread on `core.recordChanges` (80 ms debounce). `Services/Reminders` schedules
  local notifications from `core.plannedReminders`. The window is `MainWindow` = `AppRail` (always-visible
  labelled rail) + the area. List management: `Tasks/ListSheets.swift` (sheets), sidebar context menus,
  drag and drop with task-id String payloads validated in `TasksModel.drop`. `Calendar/` (rail ⌘2):
  `CalendarModel` + `CalendarView` (Week/Day grid, Month, Unscheduled panel); Settings → Calendars (accounts and
  working hours: Day/Week open fitted to `calendar.workStart`–`workEnd`, 08–21 by default). Short blocks are one line
  (`TitleAndTime`: title truncates, time stays) with a gap between stacked blocks.
  `Habits/` (rail ⌘3): `HabitsModel` + `HabitsView` = List | Day | Gallery (UserDefaults `habits.view`) or `HabitReviewView`
  (`habits.review`), sheets through `HabitSheet` → `HabitEditor` (`HabitDraft`, `HabitPreset`), `RemindRuleEditor` (tasks too: the bell
  row in `TaskDetailView`), `ScriptEditor`. **Every check-in on the Mac goes through `CheckIns`**, which tells `ReminderRunner` when a
  habit is finished (next in the stack, bonuses). `Rewards/` (rail ⌘8). Drawn icons come from `art/habits/*.json` (bundle resources).
  `Subs/` (rail ⌘9, the tab says "Subs"; canvas https://claude.ai/artifact/A9RShk3NejwPFfCKFLSbkx, page "Hướng C, vòng 2"): `SubsModel` is the one way to read and to
  act (it turns a refusal into the note at the foot, and gives Undo), for the page, Today, the calendar and Settings → Subscriptions. It takes another `SubCenter` for tests and
  shots, which have a day of their own. `SubsView` = the currency first (waits for the first sync, `AppModel.heard`), then list | `SubDetailPane`; rows `SubRows`, pickers
  `SubPickers`, the add card `SubComposer` (the typed line survives a restart, UserDefaults `subs.draft`), the sheets `SubDialogs` behind the `SubSheets` modifier, once on `MainWindow`. Sheets fill their
  `@State` in `init`: a sheet is as high as its first draw. `SubDayViews` = "Renewals" on Today (`subs.todaySelection`, details in the right column) and the calendar's sign and card.
  Keys on the list: ↑↓, Space = Paid or Keep, Return = edit, Delete asks. Stored: `subs.selected`, `subs.cancelledOpen`, `subs.allPayments`, `subs.notify` (this device's switch, on).
  A new habit starts with UserDefaults `habits.defaultReminder` (Settings → Habits). `Countdowns/` (rail ⌘5): `CountdownsModel` + `CountdownsView` (card grid, editor).
  Countdowns with "show in calendar" appear as all-day entries. `Matrix/` (rail ⌘7): Eisenhower quadrants from `TaskIndex.matrix`,
  drag between quadrants sets priority. `Search/SearchOverlay` (⌘K / ⌘P, rail and header search icons): areas and Settings by name, tasks/notes, lists, smart lists,
  tags, subscriptions, accent-insensitive. Android `SearchScreen` finds the same; `SyncButton` + search sit in the Today, Habits and Lists headers, in the Calendar's "…". `Calendar/CalendarChrome.swift`: left column (mini month with lunar dates, the day's habits via `core.habitRowsOn`, "Not
  scheduled" = Today's any-time + overdue tasks as draggable cards; UserDefaults `calendar.showLeftColumn`), the filters popover
  (`CalendarSideBar(filtersOnly:)`), View options sheet, "+" new task. `Tasks/TaskComposer` = the new-task card (calendar "+", a range dragged on
  empty calendar space, global Quick Add): title, notes, When / Length / List / Priority tiles, `~` list, `!` priority, `#` tag pickers, quick-add dates, "…" = tags, templates, open full task. Calendar day
  columns use a `DropDelegate` (`ColumnDrop`) that shows a 15-minute-snapped placeholder while dragging.
  Timeline suggestions (spec `2026-12-26-timeline-suggestions-resize-quick-add-design.md`), both platforms: shared
  `tasks/TimelineSuggest.kt` (`plan` = free slots from now for Any time tasks inside the list's hours; nothing is saved until
  ✓ / Add all → `core.placeOnTimeline`, which returns the task as it was for Undo → `actions.restoreDates`) and the synced
  Preference `timeline` (`tasks/TimelinePrefs.kt`: lengths 30 / 15 min, hours per list, lunch, `noSuggestions` = lists kept out of
  the Suggestions card, also the sliders button on that card), edited in Settings → Timeline. A dragged Today row turns into a
  block of the timeline's width (`TimelineDraggable`).
  Changing a block's time goes through the shared `SpanDrag` (15-min steps, min 15): Mac `DesignSystem/SpanEdit.swift` (edge
  pills on hover; in the Calendar edges only, the middle stays a drag to any day; `SpanEditTests` sends real mouse events),
  Android `ui/SpanEditor.kt` (long-press a task in the time grid) and `ui/TimeSheet.kt` ("choose a time"). Only open tasks
  inside one day; events and repeats are read-only. Undo: Mac `UndoToast` (`TasksModel.note`, ⌘Z), Android snackbar.
  New-task card, same rules on both: `core.addTask` / `addTime` (typed words win over the tiles and complete them), what
  `~` `!` `#` offer = shared `QuickAddSuggest`. Mac `Tasks/TaskComposer`, Android `ui/QuickAddCard.kt`.
  `Focus/` (rail ⌘6): `FocusModel` (Pomodoro/stopwatch timer, state saved in UserDefaults `focus.state` so a
  relaunch resumes, finished sessions saved as synced `FocusRecord`s, end-of-phase notifications) + `FocusView`
  (dial, task picker, overview, record timeline); "Start focus" in the task "…" menu.
  List views (`Tasks/BoardViews.swift`): `KanbanBoard` (groups as columns; drops set section/priority/list via
  `TasksModel.drop(_:into:)`), `TimelineBoard` (dated tasks as bars, a week back to four weeks ahead),
  `SummaryView` (sidebar "Summary": done/open by list for a period, Copy as text). The view is picked in the list
  "…" menu (`TasksModel.viewMode`). The date popover has Date | Duration tabs (start–end, all day or timed); its month grid is `DesignSystem/MonthPicker.swift` (fills the width; the graphical `DatePicker` has a fixed small size).
  Appearance (`DesignSystem/Appearance.swift`, Settings → Look): System/Light/Dark (UserDefaults `appearance.mode`) plus a
  light look and a dark look picked separately (`appearance.lightTheme`, default `graphite`; `appearance.darkTheme`, default
  `dim`; the old `appearance.theme` is no longer read). ZenTask's own looks come from shared `appearance/ThemePalettes.kt`
  (light: Graphite, Slate, Warm paper, Sage, Plum; dark: Dim, Ocean, Mocha; Classic = round 4, Mac id `default`), then the
  open themes (Catppuccin, Dracula, Nord, Solarized, Rosé Pine). `Themed()` on each window sets the scheme, accent (`.tint`),
  background, card, text and `themeColors`, and re-identifies the tree when the looks change (Palette roles are dynamic
  NSColors read when drawn). `Palette` roles (priority, done, overdue, secondary text, borders, rail pill, on-accent…) come
  from the active palette (`ActivePalette`; Classic for the open themes). Text/icons on an accent or done fill use
  `Palette.onAccent` (dark on the dark looks' light accents), never `.white`. Lists use `themedListBackground`.
  `Hotkeys/HotKeys.swift`: global hotkeys via Carbon `RegisterEventHotKey` (Quick Add ⌃⌥N by default, show/hide
  window), stored in UserDefaults `hotkey.*`; Settings → Hotkeys records them and lists the app shortcuts.
  Task list chrome (`Tasks/ListChrome.swift`): `ListHeader` (☰ sidebar, list picker popover, `SortMenu` group/sort/
  order, "…" hide completed/details), `GroupHeaderRow` (collapsible groups, keyed by `TaskSection.key`, remembered in
  UserDefaults `tasks.collapsed`), `GroupBar` (list colour). `Calendar/CalendarPanels.swift`: `CalendarPanel` beside
  the task detail (own `PanelCalendar`/`CalendarModel`: Day, Agenda, Month), `AgendaTimeline` (also the main Agenda
  mode), `TaskPanel` beside the Calendar (off by default, UserDefaults `calendar.showTaskPanel`; own list/options in `calendar.panel.*`, drag onto the grid).
  In Swift, write `_Concurrency.Task { }` in files that import ZenTaskShared (Kotlin `Task` shadows it).
  UI snapshots: `ZENTASK_SNAPSHOT=/tmp/shots build/DerivedData/Build/Products/Debug/ZenTask.app/Contents/MacOS/ZenTask`.
- `apps/android/` — Jetpack Compose app (module `:android`, included only when `ANDROID_HOME` or `local.properties`
  exists). `applicationId com.vuhpquang.zentask` (`.dev` for debug), minSdk 34 (SQLite with `json_extract`),
  compileSdk 37, versionCode from `VERSION`. `ZenTaskApplication` sets `AndroidPlatform.context`; `ZenApp` owns
  `ZenTaskCore` (DB `zentask.db`), the server token (SharedPreferences), `index`/`revision` StateFlows and sync
  (also each time the app comes to the front, whichever activity that is: `FrontWatch` → `ZenApp.cameToFront`, which waits up to 10 s for a network and is silent without one).
  UI: `MainActivity` (bottom tabs `Area` Today/Calendar/Habits/Subs/Lists; `Tool` Rewards/Countdown/Focus/Matrix as tiles in Lists, opened as
  pages `tool:<name>`; `opening()` turns a stored "Rewards" tab into the tool, tested in `OpeningTest`), `ui/TodayScreen.kt` (shared `TodayBoard`; prefs `zentask` `today.showHabits`; `ProgressStrip` → `ui/ProgressScreen.kt`), `ui/TasksScreen.kt` (Lists
  home = `ListsHome`: tools, smart lists, lists, tags; a list with back; quick add; detail with icon rows), `ui/OtherScreens.kt`
  (Settings = rows with values → pages; habits: "Habits on Android" below), `ui/Components.kt` (captions, cards, rings), `ui/Theme.kt`
  (`ZenColors`, `Zen` = the chosen palette's colours via `LocalPalette`, `colorScheme(palette)`, `blockTone`; Settings → Look picks
  light/dark colours, prefs `zentask` `theme.light` / `theme.dark`, widgets follow via `widgetColors`). Debug builds have `DebugSeedReceiver` (sample data). Detail text fields keep drafts with the value they
  were loaded from and write only changed fields (debounced, on stop, on leave), so synced edits aren't reverted.
  `Reminders.kt`: exact alarms from `core.plannedReminders` (armed id=fireAt kept in prefs, only changes re-armed,
  a 12 h re-plan alarm, `BootReceiver` re-arms after reboot/update), notification with a Done action; also the
  pomo end alarm. The Focus timer lives in `ZenApp` (prefs `focus.*`), not in the screen. `TodayWidget.kt`: Glance
  home-screen widgets (Today and `UpcomingWidget` = Next 7 days, tick to complete, "+" opens quick add via
  `MainActivity.EXTRA_QUICK_ADD` → `ZenApp.quickAdd`); `MoreWidgets.kt`: `CountdownWidget`;
  `HabitWidgets.kt`: `HabitsWidget` (list, tick = check in), `HabitRingWidget`, `HabitQuitWidget` (wait timer). All reload on `ZenApp.revision`; `TodayWidget.refresh` redraws every kind. The two large ones: "Large widgets" below. Screens read data off the main
  thread with `loaded(keys) { … }`. Release APK is signed with the Mac's debug key (`~/.android/debug.keystore`:
  in-app updates only install over a copy signed with the same key, so keep that file).
  `AppUpdater.kt`: in-app update (GitHub latest release → `ZenTask-X.Y.Z-android.apk` → PackageInstaller,
  `UpdateInstallReceiver` shows the system confirm); checked on resume every 6 h; Settings → Updates.
  Usage analytics (hub rule `.claude/rules/pulse.md`): `Pulse.kt` (pure client, tested in `src/test/…/PulseClientTest.kt`:
  validation, queue file `files/pulse-queue.json` ≤ 1000, ≤ 500 a day, batches of 100, 2xx/4xx/backoff 1 min → 6 h) +
  `Telemetry.kt` (source `zentask-android`, prefs `zentask.pulse`: random `installId`, `lastVersion`, `enabled`; one
  background thread; `app_launched`/`app_updated` when a process's first activity opens; sends 10 s later, hourly and when
  the app goes to the background). `feature_opened` ids: areas `today`/`calendar`/`habits`/`subscriptions`/`lists`, pages `settings`,
  `search`, `stats`, `progress`, `places`, `task_detail`, `habit_wait`, `habit_review`, `reminder_rule`, `summary`, `task_menu` (right click, pen button), `pen_note` (the page to write on), tools `rewards`/`countdown`/`focus`/`matrix`, `SubUsage`'s for the subscription pages, `quick_add` (card in the app),
  `quick_add_card` (home-screen card) — ids are dashboard keys, add, never rename. `update_failed` reasons from `AppUpdater`:
  `check_failed`, `download_failed`, `signature_mismatch`, `no_storage`, `install_failed`. Switch: Settings → About & updates
  → Privacy. Debug builds log payloads (logcat `ZenTaskPulse`); `DebugPulseReceiver --es delivery send|log|off`.
  Build: `./gradlew :android:assembleDebug`; test on the emulator (`emulator -avd Medium_API37_1 -no-window`,
  drive with `adb shell input`, `adb exec-out screencap -p`). Install steps for the phone: setup-guide §7.
  `ViewState.kt` (`zen.view`, prefs `zentask.view`, per phone): what the app remembers across restarts: last tab,
  calendar mode (only what's picked in its menu, not the Day view a month tap opens), the list open in Lists (falls back
  to all lists when it's gone; tapping Lists again goes there too), folded groups per list, unsent quick-add text. The
  calendar's day is kept only while the app runs. New view state goes here, not in a bare `remember`; Archived toggles
  are left out on purpose. Widget titles open their own screen: `EXTRA_OPEN_LIST` (Today, Next 7 days),
  `EXTRA_OPEN_AREA` (Habits, Countdown).
  **Large widgets** (canvas https://claude.ai/artifact/PYMasEnQxBYt2E65WAsc8W; the owner picked A and C, 2026-12-30): `DayWidget` ("Today with
  hours": add bar, Overdue / Any time, habits | the day's hours) and `NowWidget` ("Now and next": Now card, what comes next, the day as a
  bar, habits; leaves out overdue tasks and tasks without an hour on purpose).
  - What they show = `DayWidgetModel.kt`, pure and tested (`DayWidgetTest`): `DayGlance` (lists, `card()`), `DayHours` (first hour, blocks with
    overlap columns), `DayRibbon`, `NowFit` (what fits), `HabitCells`, `WidgetClock` (when to redraw), `ClockWords` (12 / 24 h). How they look =
    `DayWidgets.kt` over `WidgetKit.kt` (`InkWidget`, `WidgetInks`, `Letters`, `Layers`), which the habit widgets use too.
  - They lay themselves out by the size they really get (`SizeMode.Exact`), never by a cell count. `Letters` measures text at the device's
    font size, so heights follow it. Default size: `values/widgets.xml` (4 × 4 cells), `values-sw600dp` (6 × 5).
  - Glance 1.1.1: ten children per Row / Column / Box, the rest is dropped without a word (`Layers`); no scroll position (the hours start
    one hour before now); no absolute position: a box that fills its parent with a padding around the thing itself. What is placed so must fill
    the parent, or TalkBack reads it from the bottom up. Glyphs are tinted vectors.
  - `WidgetTicker`: one inexact alarm that doesn't wake the device (`setWindow`, `RTC`), only while one of the two is on a home screen: quarters
    of an hour 06:00–23:00, starts and ends, midnight. It can be ten minutes late. Their `updatePeriodMillis` is 0 (that one would wake).
  - A tap goes through `TodayWidget.answer`, which redraws these two first: data → `widgetTick` → `refreshNow`. An empty hour opens
    `QuickAddActivity` with `EXTRA_MINUTE` (only together with `today`).
  - Debug: `DebugSeedReceiver --es day board|empty|edge|many|none` **replaces everything in the .dev app** with a made-up day (`DebugDays`; refused while signed in);
    `DebugWidgetActivity --es show day:788x424` (or `now`, `habits`, `ring`, `quit`, `today`) shows one widget at an exact size, `--es pin day|now` asks the launcher to place it.
    Once per install: `adb shell appwidget grantbind --package com.vuhpquang.zentask.dev`. The picker's pictures (`drawable*/widget_preview_*`)
    are such renders of `board` at 10:20: 372x432 for phones, 788x424 for `sw600dp`, each light and `night`.
  **Wide window** (0.26.0, 2026-12-30; layouts and widths: `DESIGN.md` §5 and §6; canvas https://claude.ai/artifact/XBWk2WuujkLzvBKWHhGkGZ):
  `ui/Wide.kt` `Room` / `LocalRoom` = what fits (`rail` ≥ 600 dp and 480 dp high, `panes` ≥ 840, `sidebar` ≥ 1000, `three` ≥ 1280). Below `rail`
  nothing may differ from before: wide code sits behind `room.rail` or `LocalDesk.current != null`. `ui/Rail.kt`; `ui/TodayWide.kt`,
  `ListsWide.kt`, `CalendarWide.kt`, `HabitsWide.kt`, `RewardsWide` (`RewardsScreen.kt`) next to the phone's screens, which hold the state.
  `pagePlace()` decides where `PageHost` puts a page: `Full`, `Side` (sheet from the right) or `Pane` (column). `PerLayout` keeps each
  layout's own scroll while the window has the other size. `MainActivity` handles size, density, keyboard and pen changes itself
  (`configChanges`), so nothing is rebuilt.
  - `ui/Desk.kt`: `TaskDesk` (the task being dragged, `DropPlace`s, Undo), `TaskSpot` (tap, drag, hover, menu), `RowActions`, `DayBar`. The menu's
    press is taken in the Initial pass: quick buttons come up under a hovering pen and would take it.
  - `AddButton(label)`: the phone's FAB, or the rail's "+" and Ctrl+N (`AddActions`); `here = true` for a page over the tabs.
  - Keyboard: `DeskKeys` (Ctrl+N, Ctrl+K, Ctrl+1…5; tested) in `MainActivity.dispatchKeyEvent`, `escCloses` for Esc in all three activities.
  - Pen: `ui/Pen.kt` (`penWrites`, `penWritesTo`, `NotesRole`). Writing = Android's own handwriting, so it depends on the keyboard; a field
    that takes over a stroke needs `Modifier.handwritingHandler()`. Samsung's own pen button actions (211–214) are mapped by `SamsungPen`.
  - `NoteActivity` = `android.intent.action.CREATE_NOTE`, exported, reads nothing from the intent, shows over the lock screen. **While
    locked it must not show or give away existing data**: `AddTaskCard(private = true)` has no list, tag, suggestion or "…", its draft is
    apart (`zentask.quicknote`), and the message after saving never says whether a `~List` exists. Opened unlocked, it goes away when the
    screen locks. Nothing in it opens the app. Check with `locksettings set-pin` and `am start -a android.intent.action.CREATE_NOTE`.
    The role (`android.app.role.NOTES`) can't be asked for by an app: the Settings row opens the system's Default apps page.
  - `ui/FieldDraft.kt`: a title or note field that saves itself; never put the stored text back into a field being typed in.
- `apps/wear/` — Wear OS app (module `:wear`, same inclusion rule as `:android`; same applicationId). **Own version line**
  (owner, 2026-12-19): `apps/wear/VERSION`, released with `scripts/release-wear.sh X.Y.Z notes.md` (tests, release APK
  signed with `~/.android/debug.keystore`, signer + version checked, tag `wear-vX.Y.Z`, GitHub release **not** Latest with
  `ZenTask-Wear-X.Y.Z.apk`; DRY_RUN / PUBLISH=0 like release.sh). versionCode = 1_000_000 + version (above the codes it had
  while it shared ZenTask's version). The main `release.sh` no longer builds or attaches a watch APK. Not in the App Depot
  catalog (App Depot doesn't run on watches). Install steps: `docs/wear-install-guide.md`.
  Standalone: its own `ZenTaskCore` + DB, signs in once (with the phone, `WearSignIn.kt`, or the server password) and syncs itself (no phone Data Layer).
  Deliberately small (owner): **Today** and **Add task**, big buttons for a 40 mm Galaxy Watch7 (≈192 dp round).
  Approved design (v3, 2026-12-19): https://claude.ai/artifact/6Hm2A9wF7FaU57t5PCix3u — prototype + tile/complication/reminder board.
  - `WearZen` (state + actions): `today` = overdue rows ("2 days ago") + today rows (time if timed) + `WearLists.pick`
    + done today; ticks wait `UNDO_MS` (3 s) in `pendingDone` before `actions.complete` (Undo pill; `flushPending` on
    `onStop`); `addSpoken` runs the shared `QuickAddParser` (VI/EN dates: "chiều mai 5 giờ") and adds straight away when
    it found a date, else `addOnDay` (Today / Tomorrow / No date); `undoAdd` trashes + deletes the new task.
  - `WearAdd.kt` (pure, tested in `src/test`): `WearLists.pick` (Personal + Work pinned by name ignoring emoji, then the
    other open task lists by sortOrder, Inbox last), `WearDay`, `WearLabels` (due / time / overdue words).
  - `WearActivity` (Wear Material 3 + `SwipeDismissableNavHost`: today → list → day → added, and phone = the sign-in code). Voice = `RecognizerIntent`
    vi-VN (Gboard on Wear answers it), fallback Wear RemoteInput. List screen centres Personal under an empty first row;
    day screen is a fixed Column. Haptic `Confirm` on add and tick. Asks POST_NOTIFICATIONS once. `EXTRA_ADD` opens the
    list picker (tile, complication).
  - `WearUpdater` (port of the phone `AppUpdater`, no App Depot): `/releases` list → `AppUpdates.parseTagged(…, "wear-v",
    WEAR)` → download → PackageInstaller (`WearUpdateInstallReceiver`); green Update button under Today's header, version
    + Check for updates in the footer; checked on resume every 6 h. Debug: seed `--es pretend 0.0.1` makes `.dev` pretend
    to be that version (`--es pretend ''` clears it). `UPDATE_PACKAGES_WITHOUT_USER_ACTION` makes the self-update silent
    (checked on the API 36 emulator, even over an adb install). If the watch still asks, opening the system's screen is
    refused while it sleeps (`BAL_BLOCK`), so the state stays `NeedsConfirm` and a tap reopens it: never leave that
    wait on a disabled button. Button texts: `WearUpdateLook.kt` (tested, one short line each for 192 dp). A tap while
    downloading toggles keep-screen-on (`keepOn`, remembered). Only the release build installs updates: to test, build
    `:wear:assembleRelease` with an older `apps/wear/VERSION` and `adb install` it on an emulator. Sign out asks first.
  - `WearReminders` (trimmed `Reminders`): task reminders only (`plannedReminders` kind task), exact alarms, Done /
    Snooze 15 min / 1 hour, `WearBootReceiver` re-arms; phone notification bridging off (`BridgingManager`).
  - Opening the app from a tile or card (owner, 2026-12-22): the Today tile's title is a button ("Today · 8 ›", laid out
    by hand in `TodayTileService`, not `primaryLayout`, to fit 192 dp), the Today card's whole header line too, and empty
    space on the full tiles opens it. They pass `EXTRA_HOME`, so the app shows Today wherever it was left. Don't make the
    whole card clickable: a clickable parent takes the rows' tick taps. `am force-stop` cancels a card's pending intents:
    add the card again before testing taps.
  - Tiles (`WearSurfaces.kt`, ProtoLayout material3, full round: what One UI Watch 8 shows for third-party apps):
    `TodayTileService` (two 44 dp rows, overdue first; a row tap is a `LoadAction` whose id `TileClicks.done(task, drawnAt)`
    completes the task in the next `onTileRequest`, `handled` stops a repeat), `QuickAddTileService` (2×2 circles: first
    three `WearLists.pick` lists + More; a list opens `WearActivity` with `EXTRA_ADD` + `EXTRA_LIST` = voice input at
    once), `ProgressTileService` (`circularProgressIndicator` ring of done/total, streak from `core.progress`, next task).
    Each primaryLayout is wrapped in a box (`TileKit.bare`) so the system doesn't add the app icon above the title (no
    room on 40 mm). Icons are tinted vector resources (`ic_tile_*`, resources version `TileKit.RES_VERSION`). Pure model:
    `WearTileModel.kt` (`WearGlance`, `TileClicks`, tested). `TodayComplicationService` (RANGED_VALUE done/total with the
    count as text, SHORT_TEXT). All redrawn from `WearSurfaces.refresh` when `WearGlance` changes.
  - Cards for One UI 9 Watch / Wear OS 7 (`WearWidgets.kt`, Wear Widgets = `androidx.glance.wear` + Remote Compose,
    **alpha**): `AddTaskWidget` (SMALL: mic opens the app, Speak chip → list picker), `TodayWidget` (LARGE: three rows,
    a row tap broadcasts to `WidgetTickReceiver` → `completeNow`), `NextTaskWidget` (SMALL: next task + check). Services
    declare only `BIND_WIDGET_PROVIDER` (`res/xml/widget_*.xml`, previews in `drawable-nodpi` cropped from emulator
    renders), so Wear OS 6 / One UI 8 doesn't list them and keeps the full tiles. Pushed with `triggerUpdateAll` from
    `WearWidgets.refresh` (one at a time, errors logged). Kotlin opt-in `ExperimentalRemoteCreationComposeApi` in
    `build.gradle.kts`. Emulator `Wear7_Small` (API 37, `-port 5560`): `add-tile --ecn component <pkg>/…WidgetService
    --ei type 1` (LARGE) / `2` (SMALL). The AOSP emulator shows each card on its own page; Samsung stacks them.
  - Debug seed (`.dev`): `adb shell am broadcast -n com.vuhpquang.zentask.dev/com.vuhpquang.zentask.wear.DebugSeedReceiver`
    (lists + tasks incl. overdue/timed; `--es remind "Title"` = task due in 70 s with an on-time reminder).
    Tile/complication on the emulator: `am broadcast -a com.google.android.wearable.app.DEBUG_SURFACE --es operation add-tile
    --ecn component <pkg>/com.vuhpquang.zentask.wear.TodayTileService` (then `DEBUG_SYSUI … show-tile --ei index 0`);
    `set-watchface` to `…rwf/…analogarc.AnalogArcWatchFaceService` then `set-complication … --ei slot 0 --ei type 5`.
  - Emulators: `Wear_API36` (large round, `-port 5556`), `Wear_Small_API36` (small round 384 px @320 = 192 dp, like the
    40 mm watch; `hw.lcd.circular=true`, `-port 5558`), `Wear7_Small` (same size, Wear OS 7 / API 37, `-port 5560`).
- In-app updates (every platform must have one, owner's rule 2026-11-09; the watch has one since Wear 0.1.0): shared
  `update/AppUpdates.kt` parses the latest GitHub release and names each platform's asset. Mac:
  the shared **app-shell** kit (`Vendor/app-shell`, a git submodule pinned by commit, xcodegen `packages: AppShell`;
  fresh clone: `git submodule update --init`, build-mac.sh / release.sh do it). ZenTask's values for it are in
  `Services/AppShell+ZenTask.swift`: `Updater.shared` (zip `ZenTask-X.Y.Z.zip`, key `updates.autoCheck`, no
  auto-install), `WhatsNewTracker` (What's New opens by itself after an update), `AppIdentity.zenTask`.
  Settings = app-shell's `SettingsShell` styled with the theme (`SettingsShellStyle`): ZenTask's panes, then the
  shared Updates and About panes. App menu: About ZenTask, Check for Updates…, What's New. Debug:
  `ZENTASK_UPDATE_DRYRUN=1 APPSHELL_PRETEND_VERSION=0.8.0` runs check → download → unpack → verify and prints the
  result. Usage analytics (hub rule `.claude/rules/pulse.md`): app-shell's `TelemetryKit`, `Telemetry.startZenTask()`
  (source `zentask-macos`) first thing in `ZenTaskApp.init` (not under XCTest), so Settings → Updates shows the Privacy
  switch; `Usage.opened(id)` = `feature_opened`, called on navigation (model `didSet`s, window/sheet/popover shown),
  never in a view body. Ids (shared with Android where the screens match; add, never rename): areas `today`/`calendar`/
  `habits`/`subscriptions`/`rewards`/`lists`/`countdown`/`focus`/`matrix` (`RailTab.feature`, on tab change and when the main window opens),
  `search` (⌘K), `settings` (window opened), `stats`, `places`, `task_detail` (detail pane none → a task; not for a task
  just created), `quick_add` (global Quick Add window); Mac-only `menu_bar` (popover), `summary`, `plan_day` (menu
  item, not the daily auto-offer), `templates`; habits: `habit_review`, `habit_script_run`, `reminder_rule`, `habit_wait`; subscriptions (`SubUsage`): `subscription_detail`,
  `subscription_editor`, `subscription_add`, `subscription_cancel`. DEBUG sends nothing; `APPSHELL_TELEMETRY_LOG=1` prints the payloads. Shared code changes go to `vuhpquang/app-shell` first (hub rule `.claude/rules/app-shell.md`). Windows (P8) must ship with one.
- `scripts/` — `lib/env.sh` (sourced by all), build, release, deploy, signing, icon.
- `docs/brand/zentask-logo.png` and `apps/macos/ZenTask/ZenTask.icon` (the app icon: Icon Composer bundle with a
  light and a dark gradient fill, so the Dock's dark/tinted icon styles keep ZenTask's colours) — generated by
  `make-icon.swift`; change the script, not the files. `AppIcon.appiconset` is the classic fallback.

## Signing in and devices

One owner, one server password; every device has a bearer token that never expires (owner, 2026-12-31). A phone that is signed in can let another
device in: it scans the QR code the new device shows and picks the number shown there. Spec: hub `docs/superpowers/specs/2026-12-31-qr-sign-in-design.md`;
boards: https://claude.ai/artifact/KNzRkBtBFZHsg1E44F8xu8 (direction A).

- Server `auth/`: `QrRequests` (waiting codes in memory only, 2 min, one use, limits per source), `AuthRoutes`, `ClientAddress`, `Places`, `LinkPages`.
  - New device: `POST /v1/auth/qr` (404 = switched off, 429) → polls `GET /v1/auth/qr/{id}` with its secret → the token, once. `DELETE` gives up.
  - Phone: `POST /v1/auth/qr/open` {code} → what wants in + three numbers; `POST /v1/auth/qr/{id}/answer`. A wrong number refuses. A second phone gets
    409 `code_used`.
  - A session made by QR can't let others in, make an MCP token or switch the feature on (403 `password_needed`) until the password was typed on it once
    (`POST /v1/auth/confirm`). Switching it off works from any session (`PUT /v1/account/phone-sign-in`).
  - The new session's id = the request's id, so "Sign it out" also works before the device collected its token, and the phone must still be signed in then.
  - `DELETE /v1/devices/{id}?letIn=true` follows the chain (who let in whom). A signed-out device keeps its row (`revoked_at`), so the list
    still says who let a device in after that phone is gone.
  - `CF-Connecting-IP` is believed only because the container is published on 127.0.0.1 and the tunnel is the only way in (`ComposeFileTest`).
  - City: Pulse's DB-IP file, its folder mounted read-only (`GEO_CITY_DB`); no file = no such row. The IP itself is never stored or logged.
  - `/link` (what a browser shows for a scanned code; the code is in the fragment, so no log has it) and `/.well-known/assetlinks.json` (only the release
    app; on an emulator: `pm set-app-links --package com.vuhpquang.zentask.dev 2 all`).
- Shared `account/`: `QrSignIn` (the new device's steps; asks only while `show()`n, never on its own after 2 min), `Account` (devices, `arrivals` = devices to
  tell the owner about, kept until `acknowledge`), `QrLink`, `QrModules` (drawing), `DeviceText` (every shared wording).
- Signing out: `core.signOut()` = this device, at once, the server hears it when it can. `core.signOutWithLetIn()` asks the server **first**: no answer = still
  signed in with the error shown; a 401 = `SignedOut.ALREADY_OUT`, the page says `DeviceText.ALREADY_OUT`, because the others may still be in.
- Mac: `Services/AccountModel`, `Settings/AccountSettings` (snapshots `account-*`). Windows, Linux: `ui/Account.kt`. Android: `ui/AccountPage`, `ui/SignInCard`
  (the code only with a rail: a phone shows the password alone), `ui/LetIn`, `PhoneCheck` (Google's scanner; `OwnerCheck` = fingerprint or screen lock, on by
  default, switch in Account & sync), `DeviceNotices`. Watch: `WearSignIn`.
- Try it with a local server and made-up data: `ZENTASK_PASSWORD=x PORT=8099 DATA_DIR=<tmp> ZENTASK_PUBLIC_URL=http://10.0.2.2:8099 server/build/install/server/bin/server`, then on
  the emulators `… DebugSeedReceiver --es server http://10.0.2.2:8099` (phone, tablet and watch `.dev`; an own database, `--es server ''` goes back). Open a code with
  `am start -a android.intent.action.VIEW -d zentask://link/CODE com.vuhpquang.zentask.dev`. Google's scanner can read a picture: `adb emu automation play
  <sdk>/emulator/resources/macros/Walk_to_image_room`, then `adb emu virtualscene-image wall <absolute path of a 1024 px RGB png>` (it reads the wall as it was
  when the camera opened: open the scanner a second time).

## Notifications (P8)

- Planned in shared `notify/NotificationPlanner` (tasks, habits, countdowns, daily summary; spec §15), settings in
  the synced `NotificationPrefs` preference (`core.notificationPrefs()` / `setNotificationPrefs`).
  `core.plannedReminders(index, limit)` returns every kind; `PlannedReminder.kind` says which.
- Mac: `Services/Reminders.swift` (categories task/habit/plain, Snooze 5m/15m/1h/Tomorrow, Check in; subscriptions `zentask.sub.*` in `Subs/SubNotices.swift`: Paid, Tomorrow,
  Keep, Cancel…; what was answered elsewhere is taken away after each plan, and the Mac syncs 20 s before the next one),
  Settings → Notifications (`Settings/NotificationSettings.swift`). Clicking a task notification opens
  `zentask://task/<id>`.
- Mac, live rules: `Services/ReminderRunner.swift` (minute tick, screens waking = "I open the Mac", places from `WifiPlaces`; once a
  day per id, UserDefaults `reminders.shown`). `Services/ScriptRunner.swift` runs a chore's command in the login shell: only
  commands typed on this Mac or approved in its alert, per habit + command, with "automatic" approved separately
  (`script.approved`, SHA-256 of `ScriptRunner.approvalKey`; habits sync, so treat the command, name and id as untrusted), one log per habit in Application Support
  `scripts/<id>.log`, stops exactly the process and its children (`ProcessTree`). MCP can't set scripts. "Loudly" = `.timeSensitive`
  level + `Resources/alarm.caf` (`scripts/make-alarm.py`); **don't add the time-sensitive entitlement**: it is restricted and a
  self-signed app with it doesn't launch.
- Android: `Reminders.kt` (one channel "reminders"; Done / Check in + snooze 15 min / 1 hour; snoozes are
  alarms with `zs.` ids that `sync` leaves alone), Settings → Notifications (`ui/NotificationSettings.kt`).
- New dated tasks get the default reminder via `TaskActions.defaultReminders` (set by the core from the prefs).
- Habits: `FREQ=WEEKLY;TT_TIMES=n` (n a week) and ZenTask's own `FREQ=MONTHLY;TT_TIMES=n` (n a month, streaks in
  months). `Habit.remindFrom` (ISO weekday 1–7, day of month 1–31 — past the month's end = its last day — or for monthly
  habits 101–107 = the month's first Monday … Sunday, `Habit.REMIND_FIRST_WEEKDAY + ISO weekday`): reminders
  start that day and repeat daily until the period's target is met (`HabitSchedule.remindsOn`).
- Countdowns: `Countdown.reminders` = "<days before>@HH:mm" ("7@09:00"); null = the prefs defaults, empty = none
  (`CountdownActions.setReminders`, `NotificationPlanner.countdownReminders`). Countdown notifications have Snooze.
- All-day triggers at 09:00 (every preset, TickTick's default) and "on time" fire at the prefs' all-day time;
  other explicit times stay. Habit reminder times: `HabitActions.setReminders`; the Mac writes rules (`setHabitRule`).
- Start reminding for tasks (spec `2026-12-19-android-quick-add-and-smart-reminders-design.md`): `Task.remindFrom` (habit
  encoding) on `FREQ=WEEKLY` / `FREQ=MONTHLY` tasks. `ReminderPlanner.startDay` = the latest matching day on or before the
  task's day (one cycle back at most); `fireTimes` adds one reminder a day (`zt.<id>.from<yyyyMMdd>`) from that day on while
  the task is open (also after its day), at the time of its earliest trigger on its day. Needs at least one reminder.
  A reminder written as a rule (`remindWhen`, what both editors save) starts on that day too (`RulePlanner.taskFires`,
  `ReminderPlanner.firstDay`). Editors: Android `StartRemindingChip`, Mac `StartRemindingRow` (`Tasks/TaskDetailView.swift`).
- Time + place condition (tasks and habits, synced): `placeMode` `or` (null) / `and`, `placeFrom` / `placeTo` ("HH:mm",
  null = earliest reminder time / 23:59; `PlaceWindow.clean`), `placeRemindedOn` (yyyyMMdd). OR = whichever comes first
  reminds that day: `core.locationReminder` writes `placeRemindedOn = today` (tasks with time reminders, every habit) and the
  planners drop that day's time reminders; `LocationPlanner.due` / `dueHabits` (with `now`) skip a place reminder once a time
  reminder fired earlier today. Location-only tasks still remind on every arrival. AND = no time reminders; the place
  reminds only inside the window, once a day, from the task's day (or its start-reminding day) on. `core.windowOpenings()`
  plans `zw.<place>.<day>.<HHmm>` alarms (kind `placeWindow`, Android only) for AND + arrive items; when one fires and the
  phone is already at the place, `core.windowReminder` reminds. MCP: `set_location_reminder` `mode`/`from`/`to`,
  `update_task` `remind_from`. Mac honours all of it (shared planners) but has no editor for it yet.

## Android parity (P9)

- Tasks (P9a): swipe right = complete / reopen, left = Trash with an Undo snackbar (`ui/TaskExtras.kt`
  `SwipeTaskRow`; the snackbar runs in the list's scope because the row leaves the list); tag chips + tag dialog
  and the "…" menu (pin, duplicate, Won't do / Reopen, Trash; Restore / Delete forever in Trash) on task detail.
- Countdowns (P9b, `ui/CountdownEditors.kt`): countdown editor + Edit / Archive / Delete, "Archived" toggle.
- Habits on Android (overhaul 2026-12-28, boards on canvas PUM73HW5HKG7qLRLxRyRLZ; rules, coins, quests and sentences all come
  from `core.habits` and `RuleText`): `ui/HabitsScreen.kt` (List / Day / Gallery, `zen.view.habitsView`), `ui/HabitPages.kt`
  (`HabitPage`: page ids `habit:<…>` on the root page stack, also what notifications and widgets open; Wait), `ui/HabitDetail.kt`, `ui/HabitEditor.kt`
  over the pure `HabitDraft`, `ui/ArrangeScreen.kt` over the pure `ArrangeBoard` (the drag lives on the page, not on a card: a
  card that changes part of the day is rebuilt and would drop its own drag), `ui/RuleEditor.kt` + `RuleEdit` (habits **and** tasks;
  saves with `setHabitRule` / `setTaskRule`), `ui/ReviewScreen.kt`, `ui/RewardsScreen.kt`, `ui/IconSheet.kt`. Every short text about
  a habit is in `HabitWords` (tested). Art: Gradle copies `art/habits/*.json` into the assets, `HabitArt` draws them.
  `HabitNotices.kt`: check in, "Clean today?" (Clean / I slipped), limit amounts, next in the stack, loud. A phone never runs
  a script: it shows the Mac icon, and "Done" for any check-in, since runs don't sync.
  Debug: the seed has one habit of every kind (`DebugHabits.kt`); `… DebugSeedReceiver --es notify all` posts one of each notification.
- Subscriptions on Android (canvas A9RShk3NejwPFfCKFLSbkx, page "Hướng C, vòng 2"; every rule, date and amount comes from `core.subscriptions`): `ui/SubsScreen.kt` (the tab; a pane
  beside it from 840 dp), `ui/SubPages.kt` (`SubPage`: page ids `sub:<…>`, also what notifications, the widget, Search and Calendar open),
  `ui/SubDetail.kt`, `ui/SubAdd.kt` over the pure `SubAddDraft` (the line and the tiles; prefs `zentask.subadd`), `ui/SubEditor.kt` (also the
  cards), `ui/SubDialogs.kt` (`SubAsk`: one id per question, kept over a restart; `SubCancelHost` = cancelling, over any page),
  `ui/SubOps.kt` (what a press does, with its Undo), `ui/SubCurrencyScreen.kt`, `ui/SubSettings.kt`, `ui/SubDays.kt` (Today's card, the
  Calendar list's rows). `SubNotices.kt`: notifications and their buttons, this phone's switch `ZenApp.subNotify` (prefs `zentask` `subs.notify`, on by default),
  `outdated` after each sync. `SubWidgets.kt`: `SubscriptionsWidget`, no amounts.
  Debug (.dev, refused while signed in): `… DebugSeedReceiver --es subs seed` (one of every kind, `DebugSubs.kt`), `--es subs 200` (a long list),
  `--es notify subs` (one of each notification), `--es notify month` (only the summary); `DebugWidgetActivity --es show subs:<w>x<h>`.
- Calendar (P9c, `ui/CalendarScreens.kt`): Day / 3 days / Week time grid (all-day row, now line, opens at the hour in
  Settings → Calendar, tap an empty slot = the add card at that time), Month grid (tap a day = Day view), List (2 weeks),
  long-press a task = handles to change its time, swipe left/right to page, pinch to zoom the hours (prefs `zentask.calendar` / `hourHeight`, 28–160 dp; two-finger
  events are consumed in the Initial pass so one finger still scrolls), View options sheet writing the synced `CalendarViewOptions`. Tapping a task opens it via
  `ZenApp.openTask`.
- Boards (P9d, `ui/Boards.kt`): "Matrix" tile in Lists (`ListPick.Matrix`; long-press a task to move it to
  another quadrant = set priority); a list's "…" → "View as kanban" (`listActions.setViewMode`, synced with the Mac):
  columns per section, add a task at the bottom of a column, long-press to move it to another section, add /
  rename / delete sections. An empty list still shows one column.
- Focus (P9e): pick the task a session is for (`ZenApp.focusTaskId`, saved with the record), "Start focus" in a task's
  "…" menu (`ZenApp.focusOn` → `showFocus` switches the area), history by day with task names; long-press deletes.
- Lists (P9f): group / sort sheet per list (synced `ViewOptions`), subtasks under their parent, custom smart lists
  (`ui/FilterEditor.kt`: "+" next to Smart lists in Lists, "…" on a smart list to edit / delete), quick date
  picks (Today / Tomorrow / Next week) in the date dialog.
- Task templates: synced entity `taskTemplate` (`TaskTemplate`: title, notes, priority, tags, checklist and subtask
  titles); `tasks/Templates.kt` `TemplateActions` (`saveFrom(taskId, name)`, `use(id, filter, projectId)`). Mac: task
  context menu "Save as template…", list "…" → New from template / Manage templates (`Tasks/TemplatesSheet.swift`).
  Android: task "…" → Save as template; the add card's "…" → Templates (long-press deletes).
- Attachments: synced `attachment` records (`AttachmentActions`; bytes by SHA-256 `fileId`). Server `/v1/files`
  (`server/files/`: PUT id = sha256, GET, POST missing; 10 MB each, 4 GB total, keeps 1 GB free; daily sweep of files no
  live attachment uses, 7-day grace) on vps1's disk (`DiskFileStore`; an R2 store can implement `FileStore`). Each
  device caches every attachment (offline): Mac `Services/AttachmentFiles.swift` (`Application Support/…/files`,
  kept as is up to 10 MB; only bigger images are re-encoded as JPEG in steps until they fit) + `Tasks/AttachmentsSection.swift` (Add…, drop, open, Save As…); Android `AttachmentFiles.kt`
  (`files/attachments`, FileProvider `${applicationId}.files` to open) + `ui/AttachmentsSection.kt`.
- Location reminders: synced `place` records (`PlaceActions`: home/work/custom, point, radius 50–5000 m, Wi‑Fi names) and
  `Task.placeId` + `placeTrigger` (arrive/leave). `LocationPlanner` (shared): which places to watch, what to say,
  `changes(before, after)` of the "inside" set. Android `LocationReminders.kt`: geofences (Play Services, initial trigger
  off) + Wi‑Fi (PendingIntent network watch + an in-process callback reading the SSID from `NetworkCapabilities` with
  `FLAG_INCLUDE_LOCATION_INFO`); both update one inside-set in prefs `zentask.location`, only changes notify; a geofence
  exit also clears that place from the Wi‑Fi set. Needs location "Allow all the time". UI: Settings → Places
  (`ui/Places.kt`, osmdroid map: tap to pin, radius, current Wi‑Fi), a line in Remind me. Emulator: geofences fire only
  while something requests location (open a place editor and use "Use where I am"); toggled emulator Wi‑Fi often stays
  "connecting" (no IP), so Wi‑Fi arrivals can't be tested there.
- Habits remind at places too: `Habit.placeId` + `placeTrigger` (`HabitActions.setPlace`). Their places are watched
  while the habit is live (not archived); on arrive/leave `LocationPlanner.dueHabits` keeps those due today, not done
  and past `remindFrom`, and `core.locationReminder` names them with the tasks in one notification. Deleting a place
  clears it from habits too. Editors: Mac `RemindRuleEditor` (places are added in the task's place chip → Manage places…), Android
  `ui/RuleEditor.kt` (a place menu → Places…).
- Mac location reminders are Wi‑Fi only (owner's choice): `Services/WifiPlaces.swift` (CoreWLAN `ssidDidChange`; reading
  the SSID needs Location Services, `NSLocationUsageDescription` in project.yml, and under the hardened runtime the
  entitlement `com.apple.security.personal-information.location` (`ZenTask/ZenTask.entitlements`, re-applied and checked by
  `release.sh`; without it locationd silently drops the prompt); "Allow…" opens System Settings once access was denied; inside-set in UserDefaults
  `location.insideWifi`, first check silent), `Tasks/PlacesSheet.swift` (places list + MapKit editor, click to pin) and
  `LocationChip` in task detail. Started from `TasksModel.start` outside tests/snapshots.
- Markdown notes: notes stay plain text; shared `tasks/MarkdownLite.kt` splits them into blocks (headings, bullets,
  numbered, `- [ ]` to-dos, quotes, code, rules) + `toggleTodo` + `plain` (list previews). Shown formatted when not
  being edited and the text has Markdown: Mac `Tasks/MarkdownNotes.swift` (click edits, inline marks via
  `AttributedString`), Android `ui/MarkdownNotes.kt` (tap edits; edit mode starts on the field's first focus and ends
  only when focus really leaves, since `onFocusChanged` first reports "unfocused").
- Statistics: shared `tasks/Stats.kt` `ProductivityStats` (30 days per day, this vs last week, streak / best streak,
  best day, top lists, focus minutes this week; `core.productivity(index)`). Mac: sidebar "Statistics" under Summary
  (`Tasks/StatsView.swift`, Swift Charts, `TasksModel.showingStats`). Android: Lists → Statistics (`ui/StatsScreen.kt`).
- Plan my day / overdue (both platforms): `TaskIndex.dayPlan` (Overdue, Coming up = next 7 days, Important = high
  priority undated) and `TaskIndex.overdue`; `core.planToday(ids)` / `core.moveOverdueToToday` move tasks with
  `moveToDay` (times kept). Mac: `Tasks/PlanDayView.swift` (sheet `.planDay`, Today's "…" menu, offered once a day on
  Today: UserDefaults `planDay.auto` / `planDay.lastShown`), "Move to today" on the Overdue group header. Android: a
  "Plan your day" card on Today (prefs `zentask.plan`/`lastShown`), sun icon in Today's top bar, Overdue header button.
- Add card (2026-12-26): `AddTaskCard` in `ui/QuickAddCard.kt` is the one way to add a task, just above the keyboard: field with
  washed recognised words, "…" (Tags, Templates, Open full task), send, When / Length / List / Priority tiles; suggestions and
  a tile's options open in a list above it. In the app `AddTaskDialog` shows it (snackbar with Undo), started with `AddStart`
  (day, time, list, tag); over the home screen `QuickAddActivity` (translucent, own task affinity, out of Recents). No mic
  button: the keyboard has one (owner). Draft saved on every change
  in prefs `zentask.quickadd`, cleared on add. Opened by the widgets' "+" (Today widget passes `today`), the launcher
  shortcut "Add task" and "+ List" home icons (`projectId`). `src/debug/AndroidManifest.xml` exports it in `.dev` builds only,
  so `adb shell am start -n com.vuhpquang.zentask.dev/com.vuhpquang.zentask.android.QuickAddActivity` opens it.
- Launcher shortcuts: `Shortcuts.kt` (pure `plan` / `stale`, tested in `src/test`): long-press = Add task, Today
  (`MainActivity.EXTRA_OPEN_LIST` → `ZenApp.openList`), then pinned lists (max 4). List "…" → Add to home screen pins
  `list.<id>` ("+ name"). All shortcut icons share one look (owner's pick, 2026-12-19): a white glyph on ZenTask's
  blue → violet tile (`res/drawable/shortcut_tile.xml`); Add task = ensō + "+", Today = calendar, a list = Add task's glyph
  drawn as a bitmap with a dot in the list colour at the top left (the launcher's ZenTask badge takes the bottom right); refreshed with the index (renames, colour), deleted lists
  are disabled. Check with `adb shell dumpsys shortcut`.
- Nightgrain's hours (Android, 2026-12-31): the owner's sleep app shares best hours, weakest hours and bedtime of today through its
  ContentProvider `com.vuhpquang.nightgrain.hours`, only while its own switch is on (off by default). `NightgrainHours.kt` reads it when the app
  comes to the front and on change; nothing is stored or synced, and release builds check the provider's certificate. `ui/BestHours.kt`: lines in
  Today's Schedule, bands in `TimeGrid`, and one task suggested for the best hours (`TimelineSuggest.inside`, once a day, prefs `zentask.plan` /
  `bestHours`; kept out of `app.suggested`, which hides the "+"). Debug: `DebugSeedReceiver --es hours 17:15-19:15,12:30-14:30,22:45`.
- Tabs: Settings → Bottom tabs ("Tabs" where there is a rail; `ui/TabsSettings.kt`), prefs `zentask` key `tabs.hidden` (Area and Tool names; old "Countdown" /
  "Focus" entries now hide those tiles); Today always on; only Today left = no bottom bar. The launcher "Today" shortcut and the
  widgets' "+" open the Today tab.
- Editors: a task's times, place and conditions are one row, the bell → Remind me (`ui/RuleEditor.kt`); task "Start
  reminding" chip next to Repeat for weekly/monthly rules (`remindFromChoices` / `remindFromLabel`).
- Compose gotcha: `Modifier.border(0.dp, …)` still draws a hairline; add the border conditionally.

## Gotchas

- JDK: the default Oracle JDK 18 on this Mac is x86_64 ("Bad CPU type"). `scripts/lib/env.sh`
  forces Corretto 17 arm64 via `/usr/libexec/java_home -v 17`. Run Gradle through it.
- Versions: Kotlin 2.4.20 is pinned to what SKIE 0.10.15 supports; bump both together.
  Xcode 27 is newer than K/N tests against (`kotlin.apple.xcodeCompatibility.nowarn=true`).
- Kotlin/Native targets only configure on macOS hosts (`HostManager.hostIsMac`).
- vps1 has ~2 GB RAM: never build with Gradle there. `deploy.sh` builds `:server:installDist` on the
  Mac and ships it into a runtime-only `eclipse-temurin:17-jre` image.
- Signing: self-signed "ZenTask Self-Signed" (SHA-1 `8ad13567…523c`), backup + p12 password in
  `~/.config/zentask-signing/` (never commit, never print the password). `release.sh` refuses any
  other signer. Recreate only with `scripts/make-signing-identity.sh` on a new Mac (import the p12 instead).
- The ECC Bash hook blocks commands that contain both `git commit` and some `-n`-style flags
  (false "--no-verify" match): write files first, commit in a separate command.
- Don't run `npx gitnexus analyze` inside this repo.
- Dock / ⌘-Tab showing an old icon after an icon change: the Dock has its own icon cache
  (`$(getconf DARWIN_USER_CACHE_DIR)com.apple.dock.iconcache`). Run `scripts/refresh-icon-cache.sh` (moves the cache
  aside, restarts the Dock). `release.sh` also touches the installed bundle, since `ditto` keeps its old date.
- macOS `List` keeps the estimated row height (`defaultMinListRowHeight`, 40 pt) for rows filled while it
  isn't on screen, so a row's date line is drawn under the next row until the list is rebuilt.
  `.remeasuresRows(data:hasRows:)` (`Tasks/RowRemeasure.swift`) rebuilds the rows once after the first data and
  when the window comes back visible after the data changed behind it. Use it on any new task `List`.
- The main window has no title bar (`.windowStyle(.hiddenTitleBar)`): the traffic lights sit over the rail in every
  area. The rail (`Theme.Rail.width`, 78, like TickTick's) must stay wider than the traffic lights: on
  macOS 26 they are 16 pt buttons 23 pt apart ending ~70 pt in, in every app (measured Firefox, Wisp). Don't add window toolbar items (they float over the content); put actions in the area's own header.
  Debug: `open -n build/ZenTask.app --env ZENTASK_OPEN_AREA=calendar` opens straight on Calendar.
- Menus recolour every icon with the tint, and themes set the tint to their accent, so a coloured icon in a menu
  (priority flags, list colours) needs both `Symbols.tinted(…)` and `.tint(sameColour)` on its item, or every flag
  turns the theme's colour. Use `Symbols.priorityPicker` for a priority menu.
- A context menu's "Pick a date…" opens `Tasks/DateMenuPopover.swift` (an NSPopover at the last right-click), never the detail
  pane. In a `ForEach` inside a lazy stack don't add `.id(index)`: rows keep showing the old item (search showed a stale list).
- A `.controlGroupStyle(.palette)` row in a menu shows icons only: give each button `.help(title)` (it becomes the
  item's tooltip). Quick dates (Today / Tomorrow / Next week, sidebar drops) use `TaskActions.moveToDay`, which keeps
  the task's time and length; only an undated task becomes all-day. `setDue(…, allDay: true)` would drop the time.
- A `.listStyle(.sidebar)` List (task sidebar, Settings) tints icons with the AccentColor asset, not `.tint`: give
  icons `themeColors.accent` explicitly. Its selection is drawn in that asset too, so the task sidebar and Settings have no List
  selection: rows use `SidebarSelect` (tap, themed highlight drawn inside the row, own count; `listRowBackground` is
  ignored there). The task list keeps its selection but `.themedSelection()` turns off AppKit's highlight and rows draw
  `RowBackground`. Never use `Color.accentColor` (the asset): use `.tint`, `themeColors.accent` or `Color.themeAccent`.
  There is no public API to change an app's accent at runtime. Cards fill with the `.background` shape style, which `Themed()` sets to
  `ThemeColors.card` (mixed from the theme background) via `.backgroundStyle`, so use `.background` for cards.
- Menu bar (redesigned 2026-12-31; canvas https://claude.ai/artifact/DdyQ7dRNXHXNsNh1E8258n page ZenTask, the owner picked A and B): `MenuBar/MenuBarController.swift`
  = `NSStatusItem` + popover, started in `ZenTaskApp.init` outside tests (a `MenuBarExtra` scene made the XCTest runner hang before connecting).
  - `MenuBarPanel.swift` = the panel and its List layout, `MenuBarTimeline.swift` = the Timeline layout. What they show = `MenuBarDay.swift` (groups, folded overdue tasks,
    the day's line with free hours, words), pure, tested in `MenuBarTests`. `MenuBarClock` ticks only while the panel is open.
  - The panel is as high as what is in it (`AtMost`, `MenuBarScroll`; `sizingOptions = .preferredContentSize`): a `frame(maxHeight:)` on a ScrollView takes all of it,
    which is how the old one ended up half empty.
  - The icon is drawn in code (`MenuBarIcon.swift`): Colour is no template image, so it keeps its colours on every menu bar; Black and white (raw value `filled`) and Outline follow the bar.
  - Settings → General → Menu bar, UserDefaults, never rename: `menubar.show`, `menubar.layout` (`list` / `timeline`), `menubar.icon` (`colour` / `filled` / `outline`),
    `menubar.count`, `menubar.habits` (List only).
  - macOS remembers a removed item as hidden (`NSStatusItem VisibleCC Item-0`), so a new item sets `isVisible = true`, or switching it back on shows nothing.
  - It isn't in a SwiftUI scene, so `openSettings` does nothing there: `MenuBarActions.openSettings` runs the app menu's own ⌘, item.
  - Debug: `open -n -g build/…/ZenTask.app --env ZENTASK_OPEN_MENUBAR=sample --args -menubar.show YES` opens the real panel with a made-up day (`=1`: with the dev data).
- Desktop widgets: target `ZenTaskWidget` (WidgetKit extension; spec `docs/superpowers/specs/2026-12-30-mac-widgets.md`, canvas
  https://claude.ai/artifact/PYMasEnQxBYt2E65WAsc8W row "macOS"). Kinds, never rename one (the owner's widgets hold them): `zentask.today` S/M/L/XL,
  `zentask.now` S/M/L/XL, `zentask.week` L, `zentask.habits` M/L, `zentask.habitring` S, `zentask.quit` S, `zentask.countdown` S/M, `zentask.subs` S/M (no amounts). Edit panel:
  Today its list, Quit its habit, Countdown its event, chosen by name (`WidgetChoice`): with an `AppEntity` macOS 27.3 hands the widget nil.
  - **Data**: sandboxed, so it reads `~/Library/Application Support/ZenTask[-dev]/widget.json` through a read-only exception. `Services/WidgetFeed.swift`
    writes it off the main thread after each reload or a new look, only on change, and reloads the timelines. `Shared/WidgetSnapshot.swift` = the
    format: today + 7 days (`ZenTaskCore.boards`), overdue, habits, lists, countdowns, subscriptions for each of those days, both looks' colours. A new part = an
    optional field. Another meaning of a field = raise
    `version` (the widget then says "Open ZenTask" until the app has written). `Shared/WidgetDay.swift` turns it into a moment (`WidgetDay`,
    `WidgetFit` = what fits, `WidgetHours`, `WidgetRibbon`, `WidgetClock` = when to redraw); pure, tested, the same rules as Android's `DayWidgetModel.kt`.
  - **A press**: the app is the only writer of the database. `Shared/WidgetIntents.swift` leaves one file per press in `widget-inbox/`
    (`WidgetPress`; the one folder the extension may write), the widget draws it on top of the snapshot, a ticked task stays 3 s so it can be
    unticked. `Services/WidgetRequestRunner.swift` watches the folder, applies the last press per item through the shared
    `tasks/WidgetRequests.kt` and deletes the files only after the new snapshot is written. At launch it waits for the first sync (8 s at most), so newer
    changes from the phone win. The state wanted is stored, never "flip"; a task that was moved, changed later or is gone is left alone.
  - **Links**: `Shared/WidgetLinks.swift` makes and reads every `zentask://` link (`task/<id>` is also "Copy link"); `Services/LinkRouter.swift` takes the
    Apple event itself, because `onOpenURL` shows the main window also when only the new-task card is wanted. Opened from a widget = Pulse `widget`.
  - **Looks**: `Shared/WidgetLooks.swift` (`WidgetInks`: the look's colours, or white with opacities when `widgetRenderingMode` isn't `.fullColor`) and
    `Widget{Today,Now,Habit,Sub}Views.swift`. The app compiles them too, for the tests and the shots (DESIGN.md §11).
  - `release.sh` signs the .appex with its entitlements first, then the app WITHOUT `--deep` (`--deep` drops the extension's sandbox and WidgetKit
    won't load it); `scripts/lib/check-widget-sandbox.sh` refuses a build that can write anywhere but `widget-inbox/`.
  - After an install the old widget process can live on and answer for the new version: the gallery then offers the old widgets (0.29.0, a process
    twelve days old). `release.sh` prints its PID; look at it, end that one, then `touch` and `lsregister -f` the installed app. Check: `ps -Axo pid=,lstart=,comm=`.
  - The app loads its data at launch (`MenuBarController.start`) so widgets and the menu bar are fresh with no window open.
  - **Check a change on the real desktop**, renders and tests don't show these: a timeline that is too big leaves the widget on grey bars for good
    (`WidgetClock.most`; `/usr/bin/log show --predicate 'process == "chronod"'` says "too large timeline archive"). The system uses one copy per bundle id,
    the highest build number, and finds the Edit options only of an app outside `/private/tmp`.
- CalSlide feed: the Mac app also writes `~/Library/Application Support/ZenTask[-dev]/calendar-feed.json` (`Services/CalSlideFeed.swift`,
  after each reload, only on change, atomic) for CalSlide, the owner's read-only calendar viewer (never advertised). Content from the
  shared `calendar/CalendarFeed.build` (dated tasks + repeat occurrences, 90 days back to 365 ahead, lists with colours). Settings →
  General "Share tasks with CalSlide on this Mac" = UserDefaults `calslide.feed` (default on; off deletes the file). The format
  (`version: 1`, `lists`, `items`) is a file format: add fields, never rename (spec in the CalSlide repo, 0.2.0 design).
- Motion: curves in `Theme.Anim`, always through `Motion.rows` / `.fade` / `.pop` (nil with Reduce Motion). A ticked
  task shows its check for `completeDelay` before `complete` runs (`TasksModel.completing`; tests await
  `finishCompleting()`). Rows animate only within one list and up to 300 rows; another list fades in (`listShown`).
  Don't put a bare `.id(…)` on the rail area or calendar-view switch: it re-runs their onAppear/reload and hung the snapshots.
  Mac: content swapped in place goes through `CrossFade(value, id:)` (`DesignSystem/Motion.swift`; another `id` fades, the same `id`
  only updates). `.animation(Motion.fade, value: …)` on a container silently does nothing in most places (split view columns, areas,
  calendar views, habit details), so don't rely on it. For 180 ms both contents are alive: a model that tracks whether its view is on
  screen counts views (`setVisible`, `showToday`), since the new one appears before the old one is gone. `cacheDisplay` only draws the
  end state of a fade: to check one in a test, read `layer.presentation()?.opacity` in an off-screen window (`CrossFadeTests`).
  A sheet that opens by itself needs `.quitsWhileOpen()`: macOS doesn't quit an app with a sheet open, so "Plan my day" after midnight
  blocked updates and `release.sh`'s install (2026-12-30).
  Android: `animateItem()` on list rows, the check fills before completing, pages through `PageHost` (next point).
- Android pages (2026-12-29): every page that replaces another goes through `ui/PageHost.kt`, never a bare `if`/`when` or
  its own Back handler. All numbers (times, easing, distances, the back gesture's look) are in `PageMotion`; "Remove
  animations" = `PageMotion.on` false = everything at once. `rememberPageStack(…)` + `PageHost(stack) { when (key) … }`, in a page `open(key)` /
  `back()`: bound to that page, so a second tap or Back does nothing. The logic is the pure `PageTrail` (`PageTrailTest`).
  Pages under the top one stay composed but aren't placed: scroll, typed text and loaded data survive. So a page must not
  assume it is seen: `LocalPageActive` is false under another page (gate nested Back handlers, re-read prefs when it turns true).
  Root stack = tabs + pages over the bottom bar (`MainActivity`: `task:…`, `habit:<…>`, `tool:<name>`, settings, search…);
  inner stacks: Lists ↔ a list, Settings, Places, a task's / habit's Remind me. Back from a page opened by a notification or
  from Search returns to the page before it. The manifest's `enableOnBackInvokedCallback` turns the gesture preview on for Android 14/15.
  Testing: `am broadcast … DebugSeedReceiver --ei many 400` seeds a long list; an animator scale of 10 didn't slow the pages down
  on the emulator, so for slow motion build with `PageMotion`'s times × 10 (don't commit); `settings delete global animator_duration_scale` keeps the last value: put 1 first.
- The macOS app links `-lsqlite3` (SQLDelight's native driver); keep it in `project.yml` `OTHER_LDFLAGS`.
- This office network inspects TLS (Fortinet): the Android emulator doesn't trust it, so anything hitting
  GitHub/the server from the emulator fails with "Trust anchor not found". To test, build a throwaway APK with a
  network security config that trusts the proxy CA (never commit it).
- Sync safety tests live in `shared/src/commonTest/.../sync` and `server/src/test/.../SyncEndToEndTest.kt`
  (two client stores through an in-process server). Any change to merge/outbox/sync must keep them green
  and add a case for the new path.

## Releasing

`INSTALL=1 scripts/release.sh X.Y.Z notes.md` from a clean `main` (notes written ahead: `docs/release-notes/`). Then bump the hub pointer:
`cd ../.. && git add -f projects/zentask && git commit -m "chore: bump zentask submodule (ZenTask X.Y.Z)"`.

### Windows and Linux app (apps/desktop, its own version line)

- `scripts/release-desktop.sh X.Y.Z notes.md`: tests, commit + tag `desktop-vX.Y.Z`, GitHub release (never Latest), then
  the "Desktop build (Windows, Linux)" workflow builds `ZenTask-X.Y.Z-windows.msi` and `-linux.deb`, tries both (next point) and attaches
  them with `SHA256SUMS`. The script then waits for the run and calls `scripts/sign-desktop-release.sh <tag> <run-id>`.
- **The installers are tried on every run** (`scripts/desktop/try-windows.ps1` on Windows, `try-linux.sh` in clean Ubuntu 24.04 and 22.04 containers),
  and a release only gets its files when they pass: the release before with data of its own, the update as the app does it, name, version, publisher,
  copyright, icon, menu entry, the windows really drawn, the program gone after closing, the tasks still there, removing it. The server's name leads to the runner itself, nobody signs in.
  The older installers run there only after their signature was checked, and `attach` takes only files with the checksums noted right after the build.
  Pictures: the run's `pictures-*` artifacts. Try a change from a branch: raise `apps/desktop/VERSION` there, then
  `gh workflow run desktop-build.yml --ref <branch>`.
- The installed app runs on a Java cut down to `modules(…)` in `build.gradle.kts`; `./gradlew :desktop:run` has a whole one, so only an installed copy
  shows that one is missing (0.1.0 to 1.0.0 never started: no `java.sql`). After a new dependency: `:desktop:suggestRuntimeModules`.
- The .deb is built on the oldest Ubuntu still in use, because it asks for the library names it finds there. Its menu entry and licence file:
  `apps/desktop/packaging/linux`; the window's class in the entry is the main class with dashes.
- `main` ends through `endProcess()` (`Main.kt`), never with Compose's own exit: on Linux that one, right after the window is gone, left every sixth
  ZenTask behind without a window (libGLX waits for the X display's lock). To try it: open and close the installed app 40 times in an Ubuntu 24.04 container.
- The checksums are signed on the Mac with the Ed25519 release key (`~/.config/zentask-desktop-signing/release.pem`,
  never committed, never printed, never in CI). The app checks that signature against `DESKTOP_PUBLIC_KEY_B64`
  (`Updater.kt`) before it trusts any checksum. Losing the key means shipping a new public key in a release.
- Installers are not code-signed yet (Windows SmartScreen warns; what it takes: `docs/backlog.md`). Linux installs run `pkexec` on a copy the root step
  checks (`resources/install-update.sh`).
- About, What's New (`ui/About.kt`; once by itself after an update, `whatsNew.lastSeen`) and the author's texts (`ZenTaskApp.kt`) follow app-shell by hand.
- Dev runs: `ZENTASK_DESKTOP_PREVIEW=1` (throwaway data, no sign-in) and `ZENTASK_DESKTOP_SNAPSHOT=<dir>` (offscreen PNGs,
  light and dark). `ZENTASK_DESKTOP_DATA_DIR` moves the database, `ZENTASK_DESKTOP_OPEN=about` (preview only) starts with About open. Never run the desktop app against the owner's real data.

# ZenTask UI revamp — direction A "Today first" (Mac + Android)

Date: 2026-12-19 · Status: approved by the owner ("duyệt, chốt") after four mock rounds.
Mock (source of truth for the look): Claude artifact https://claude.ai/artifact/REpizi2wAZP8J5NBfRiwDB
(pages: 1 · Mac, 2 · Android, 3 · Settings, 4 · Key flows; page 5 holds the rejected directions B and C).

## 1. Why

The owner uses four things every day: **Calendar, adding/editing a task, reminders and habits**. Today the
app opens on a three-pane task manager with six rail areas, and those four things are spread over Tasks,
Calendar and Habits. The revamp puts them up front, makes the wording plain, and organises Settings.

Owner's notes that shaped it:

- Wording easy to understand; English UI copy.
- Icons instead of text where an icon is clear ("keep it simple"): add, add a step, move overdue to today,
  no "More · Countdown, Focus, Matrix" row.
- Calendar = direction B's week view (mini month + the day's habits + a "Not scheduled" tray beside the grid).
- Colours: round 2 was too glaring, round 3 too washed out; round 4 (moderate contrast) is the target.
- Settings: organised, plain names, each pane says what it is for.

Out of scope: data model, sync, server, MCP, Wear, widgets' logic. Every existing feature stays reachable;
nothing is removed except duplicate entry points.

## 2. Structure

### Mac

```
rail (78) | area
  Today        ⌘1   Today area: habits strip, Schedule, Any time, Overdue | task detail
  Calendar     ⌘2   left column (mini month, habits of the day, Not scheduled) | Day/Week/Month grid
  Habits       ⌘3   habits grouped by how often | habit detail (stats, month map)
  Lists        ⌘4   the old Tasks area: sidebar (smart lists, lists, tags…) | list | detail
  ─ bottom: Countdown ⌘5, Focus ⌘6, Matrix ⌘7 (icon only, each can be hidden in Settings → Look)
  ─ divider, Settings
```

- Top items are icon + small label (selected = accent-tinted pill, label semibold). Bottom tools are icon
  only with a tooltip. Search leaves the rail: ⌘K everywhere and a search icon in the Today and Lists headers.
- Sync leaves the rail; its state lives in Settings → Account & sync. The rail shows one warning icon only
  while sync is failing or not signed in (click = Settings → Account & sync).
- `RailTab` gains `.today` and `.lists` (old `.tasks` becomes `.lists`); `features.<tab>` keys for
  countdown/matrix/focus keep their names, so the owner's "hide area" choices carry over. The window opens
  on Today; the last area is remembered (`main.area`).

### Android

- Bottom bar: **Today, Calendar, Habits, Lists** (Today always shown; Calendar/Habits/Lists can be hidden in
  Settings → Bottom tabs; with only Today the bar hides).
- Countdown, Focus, Matrix become **tiles at the top of Lists** (each can be hidden there too). Stored
  `hiddenTabs` names are reused: a hidden "Countdown"/"Focus" tab becomes a hidden tile.
- One FAB "+" (icon only) on Today, Lists and Calendar opens the existing quick-add sheet.

## 3. Screens

### Today (new, both platforms)

Header: "Today", the date and "N events, M tasks"; search icon; "+" (icon button, accent fill).

1. **Habits** (setting "Show habits at the top of Today", on by default): today's habits as cards — a check
   ring (tap = check in/undo), name, one line "Every day · best 12 days" / "Done this week · 31 weeks".
   Mac: up to 3 per row, wraps. Android: horizontal row of square cards, "Habits · N left".
2. **Schedule**: everything with a time today in time order — calendar events, timed tasks, timed habits
   (when shown on the calendar). Row = time · 3 pt colour bar · (task: priority ring) title · right meta
   (location, "until 12:00", "Daily", bell + reminder time). Tasks can be ticked here; clicking a task selects it.
3. **Any time**: today's tasks without a time.
4. **Overdue · N** (red label): overdue open tasks with their date in red; an icon button
   (calendar + arrow, tooltip "Move all to today") moves them to today (existing move-overdue action).
   Mac: Any time and Overdue side by side when wide enough; Android: one card "Any time · Overdue 2".

Mac: selecting a task opens the detail on the right (same detail as Lists). Android: opens the task screen.
Empty states: one line per section ("Nothing scheduled", "No tasks for today"), no big illustration.

### Task detail (Mac panel, Android screen)

- Top toolbar: icons only — Focus (timer), Move to list (folder arrow), Delete (trash, red). Existing "…"
  menu keeps the rest (copy link, template, won't do…).
- Title with the priority ring.
- **Icon rows** (icon · value, click to edit with the existing editors): date/time ("Today, 14:00 – 15:00"),
  reminder ("15 minutes before"), repeat ("Does not repeat"), list (colour square + name), priority
  (flag, value in its colour), tags (tag icon + chips + "+").
- **Steps · 1/2** with a "+" icon (no "+ Add a step" text row), then **Notes** (existing Markdown notes),
  attachments, place condition as today.

### Calendar

- Mac left column (280): mini month (lunar dates as today, selected day = accent circle, this week tinted),
  **Habits · Mon 21** (ring + name + frequency, tap = check in), **Not scheduled · N** with "+" and
  draggable task cards (grip, list colour square, title, date) — the existing `TaskPanel` content, restyled.
  The "Show" checkboxes move into the View options sheet (they are already there in part) and Settings.
- Header: "21 – 27 December", ‹ Today ›, segmented Day | Week | Month, "+" icon button. Agenda and Year stay
  in the View options menu.
- Blocks (Classic style, the default): **pale tinted fill + 3 pt left bar** in a stronger shade + deep ink
  text; tasks show a small ring before the title; the selected/being-edited block gets a 2 pt accent ring.
  No bright outlines. The "Modern" item style stays as an option.
- Android: month title, Today button, Day/3 days/Week menu, "+"; a week strip with dots; a habits chip row
  ("Habits ○ Watch ○ Check-in ✓ PMP"); the grid; **Not scheduled** as a bottom sheet with drag handles.

### Habits

- Mac: "Habits" + date + "1 of 3 done today", "+". Habits grouped by how often (Every day, Some days a week,
  Once a week, Monthly — existing `HabitSection`), each group one card of rows: ring, name, line
  ("Every day · 22:00", "Done this week · 31 weeks in a row"), and for daily habits the last 7 days as dots
  (done = green fill, missed = red outline, today = accent ring) with day initials above; weekly habits show
  "1 of 1 this week". Detail: name + rule, three stat tiles (days in a row, best streak, days done), month
  map (done green, missed red tint, today accent outline), "Remind me at 22:00", "Show on calendar",
  pencil (edit) and archive icons at the top. The existing card layout stays as the "Cards" option.
- Android: same list as rows; tap opens the habit screen (stats, month map, reminder).

### Lists

- Mac: the old Tasks area. Sidebar: smart lists (as chosen in Settings → Lists & smart lists), then
  **Lists** with "+", folders, tags, filters, Summary/Stats as today. List header: colour square + name +
  count, sort/filter icon, "+". Groups as captioned cards (Overdue in red).
- Android: tiles row (Countdown, Focus, Matrix), then smart lists, then lists with counts; tap opens the list.

### Countdown, Focus, Matrix

Same features; restyled with the new tokens (calmer cards, plain labels). Opened from the rail tools (Mac)
or the Lists tiles (Android).

### Settings

Mac (app-shell `SettingsShell`, own panes first, General first, then Updates, About):

| Pane (title) | Says | Contents (existing unless marked new) |
|---|---|---|
| General | The app itself: starting up, sounds, dates. | Open at login, Today in the menu bar, completion sound, week start, week numbers, lunar dates, "Plan my day" each morning, share with CalSlide, date & time options (old Date & Time pane) |
| Reminders | When ZenTask notifies you, and what a new task gets by default. | default reminders (timed / all-day), notify about tasks / habits / countdowns, daily summary, sound, macOS permission, test notification (old Notifications) |
| Calendar | Calendars shown next to your tasks, and how the calendar opens. | accounts (Google, iCal), which calendars show, work hours (old Calendars) |
| Habits | How habits show up and remind you. | **new**: Show habits at the top of Today, Show habits on the calendar (= `CalendarViewOptions.showHabits`), Reminder time for new habits; archived habits |
| Lists & smart lists | What the Lists tab shows, and where new tasks go. | smart list visibility Show / If not empty / Hide (old Smart lists), default list for new tasks |
| Look | Light or dark, colours, and which tools sit in the rail. | appearance, themes, **Show in the rail**: Countdown, Focus, Matrix (old General "areas") |
| Keyboard shortcuts | | global Quick add, show/hide window, app shortcuts (old Hotkeys) |
| Account & sync | Your ZenTask server keeps the Mac and the phone in step. | server, status, last sync, Sync now, Sign in/out (old Account) |
| Import from TickTick | | (old TickTick) |
| Updates, About | app-shell | unchanged |

Stored pane ids (`settings.pane`) are never renamed: titles change, raw values stay; `dateTime` folds into
General (its id maps to General when stored).

Android: one Settings screen of grouped rows, each showing its current value ("Reminders — Tasks 15 min
before · all-day at 09:00"), opening a sub-screen: Reminders, Calendar, Habits, Adding tasks (quick-add card,
home-screen list icons, default list), Bottom tabs (+ tools in Lists), Look, Account & sync, Import from
TickTick, About & updates (app-shell content; "Updates are managed by App Depot" when it is installed).

A row in the mock with no behaviour behind it in the app is left out, not faked.

## 4. Look (tokens)

Round-4 palette, light (dark derived to the same contrast):

| Role | Light | Dark |
|---|---|---|
| Accent (Default theme) | `#5357D6` | `#8F92EE` |
| Accent ink / selected pill | `#33378F` on `#E3E4F8` | `#C9CAF7` on `#2B2D52` |
| Background / surface / border | `#F3F3F8` / `#FFFFFF` / `#DEDEE8` | system dark + theme |
| Secondary text | `#4F5163` | secondary label |
| Priority high / medium / low | `#D9534F` / `#CC8530` / `#4F86D6` | same hues, lighter |
| Done | `#3E9D73` | `#4FB386` |
| Overdue text | `#A93D40` | `#E07A7C` |
| Calendar fixed colours | `#E39A52 #9DBA4C #6CBF7A #4FB3A6 #5F8FE0 #9479E0 #DD78A8 #D98D8F` | |

Calendar block tone (from any content colour, hue kept): light fill S×0.15≤0.14 B0.97, bar S×0.75≤0.5
B0.85, ink S≤0.7 B0.43; dark fill S×0.4≤0.35 B0.30, bar S×0.6≤0.5 B0.75, ink S×0.25 B0.95.

- Icons: SF Symbols (Mac), Material Symbols (Android), one weight per row. No emoji as UI icons (habit and
  countdown emoji stay — user content).
- Captions in small caps style: "HABITS", "SCHEDULE", "ANY TIME", "OVERDUE · 2" (`.caption` semibold,
  tracking), on the background, not in cards.
- Cards: white surface, 1 pt border, radius 12; rows inside a card are separated by spacing, not hairlines
  between every row (one inset divider at most).
- Primary "+" = 32 pt accent square (radius 8) with a white plus; Android FAB 56 dp radius 16.

## 5. Behaviour kept and moved

| Was | Now |
|---|---|
| Rail Tasks / Search / sync | Lists; ⌘K + header search icons; Settings → Account & sync (+ warning icon) |
| Today smart list in Tasks | Today area (the smart list still exists in Lists if shown) |
| Calendar "Show" checkboxes in the left bar | View options + Settings → Calendar |
| Settings → General "areas" | Settings → Look → Show in the rail |
| Settings → Date & Time | Settings → General |
| Android Tasks tab + drawer | Lists tab (tiles, smart lists, lists) |
| Android Countdown / Focus tabs | tiles in Lists |

Shortcuts: ⌘1–4 areas, ⌘5–7 tools, ⌘K search, ⌘N new task, ⌘, Settings.

## 6. Verification

- Mac: `xcodebuild test`, the snapshot set (`ZENTASK_SNAPSHOT`) gains `today`, `habits-list`, `calendar-week`
  (new style) and every Settings pane, light + dark; compare with the artifact boards.
- Android: `./gradlew :android:assembleDebug :android:testDebugUnitTest`, emulator screenshots of Today,
  Calendar, Habits, Lists, task detail and Settings, light + dark.
- `./gradlew :shared:allTests` for any shared helper added (Today sections, rail/tab mapping).
- `DESIGN.md` updated in the same change (rail, Today, tokens, icon-first rule).

## 7. Progress (daily motivation) — added 2026-12-19

Owner asked for a daily motivation feature (streak, this week, daily goal, completed per day), shown with a reference
from another app; three directions were mocked on the artifact's page "6 · Progress" and the owner picked **A: Progress
lives on Today**. It also fills Today's empty right side on wide Mac windows (owner: "Today trống trống").

- Shared `tasks/DailyProgress.kt`: a day is *active* when at least the daily goal (1, 2, 3, 5 or 8 tasks; synced
  Preference `progress.dailyGoal`, default 1) were completed that day. Streak = active days in a row up to today (today
  not done yet doesn't break it); best = longest run; `isRecord` = today is active and the run (≥ 2) beats every earlier
  one. No rest days. Week = Monday–Sunday; month = any month (`core.progress(index, monthOfMillis)`).
- Mac: Today's right column is the selected task, or `ProgressPanel` (streak, this week, daily goal picker, completed per
  day, coming up, "See the month" → `ProgressSheet` with the month calendar and chart). "New record" card once a day
  (UserDefaults `progress.celebrated`).
- Android: `ProgressStrip` under Today's title → `ProgressScreen`; `RecordDialog` once a day (prefs `zentask`
  `progress.celebrated`).
- The flame is an icon (SF Symbol / Material), in warm `#E08A3C` with ink `#B8641E`, never an emoji.

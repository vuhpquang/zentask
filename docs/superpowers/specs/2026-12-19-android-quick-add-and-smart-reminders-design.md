# Android quick add, tabs, and smart reminders — design

Date: 2026-12-19 · Status: approved by the owner in conversation (all five decisions below) · Platforms: Android
(UI), shared core (logic, so the Mac honours it), server MCP (parity).

## Why

The owner is moving their daily task capture to the phone and wants ZenTask to be as quick as TickTick there:
add a task from the home screen without opening the app, and get reminders that fit real life — "remind me
when I get home, but only in the evening", "a monthly bill starts nagging me from the 20th". They also want to
hide bottom-bar tabs they don't use. Success = the owner stops opening TickTick for these.

## Goals

1. **Launcher shortcuts** (long-press the ZenTask icon): *Add task*, *Today*, and the lists the owner put on
   the home screen (Android shows about four; Add task and Today first).
2. **"+ List" home-screen icons**: list "…" → *Add to home screen* pins a shortcut named `+ <list name>`.
   Tapping it opens the floating quick-add card with that list chosen.
3. **Floating quick-add card**: a card at the top of the screen over the home screen (the app does not come to
   the front): field "What would you like to do?", chips Date, Priority, Tags, List, "…" (more), a mic button,
   and an expand arrow that opens the full app with the draft. The widgets' "+" opens this card too.
4. **Tabs on/off**: Settings → Tabs, switches for Calendar, Habits, Countdown, Focus. Tasks is always on.
   Stored on this phone only.
5. **AND / OR between time and location reminders**, chosen per task and per habit, **synced**:
   - **OR** (default, also for every existing item): whichever comes first reminds; the other stays quiet for
     the rest of **that day**, on every device.
   - **AND**: remind only when the place condition happens inside a time window *From–To* (HH:mm); for
     *Arrive*, being already there when the window opens also reminds.
6. **Start reminding for weekly / monthly repeating tasks**: the same picker as habits ("From Thursday",
   "From day 20", "From the first Monday"); from that day the task reminds daily at its reminder time until
   it is done.

## Non-goals

- Mac UI for editing condition, window or start-reminding (later round). The Mac **honours** them because the
  planning is in shared code; it just can't edit them yet.
- Mac "already there when the window opens" check (Mac location is Wi‑Fi only; the phone covers it).
- Wear OS, Windows (owner's scope rule).
- Changing how location-only tasks (no time reminder) behave: they still remind on every matching
  arrival/leave while open.

## Anti-goals

- A reminder that fires twice for one occurrence because two devices disagree (the reason OR state is synced).
- A quick-add card that brings the full app forward or leaves a ZenTask entry in Recents.
- Losing typed text when the card is dismissed by accident (owner's "persist everything" rule).
- Anything that copies TickTick's name, icons or copy text; the card uses ZenTask's look (`DESIGN.md`).

## Decisions (the owner's)

| # | Question | Decision |
|---|---|---|
| 1 | Is OR's "already reminded" state synced across devices? | Yes (counted per day — builder check, see Calls) |
| 2 | AND window | Own From–To per item; default From = the item's reminder time (else 00:00), To = 23:59; Arrive + already inside at From reminds |
| 3 | Start reminding for tasks | Same picker as habits; the latest matching day on or before the due day |
| 4 | Shortcuts / card | Long-press: Add task, Today, pinned lists; "+ List" icons open the floating card; widget "+" too |
| 5 | Tabs | Settings → Tabs; Tasks always on; local only |

## Approaches considered

- **OR state** — (a) local per device: simple, but the Mac still reminds at 20:00 after the phone reminded on
  arrival; (b) **a synced marker written when the location reminder fires** (picked): time reminders that
  already passed are derivable from the data, so only the location side needs a write. (c) writing a marker
  for every fired time reminder: impossible on the Mac, where scheduled notifications fire without app code.
- **Start reminding** — (a) **habit-style picker** (picked: same words and values the owner already uses);
  (b) "N days before due": simpler maths but a second concept.
- **Quick-add surface** — (a) **translucent Activity with a Compose card** (picked: real keyboard, Compose,
  no permission); (b) a system overlay window (needs "draw over other apps"); (c) the existing bottom sheet in
  MainActivity (brings the app forward).

## Data model (shared `model/Entities.kt`; add, never rename)

`Task` and `Habit` both gain:

| Field | Type | Meaning |
|---|---|---|
| `placeMode` | `String?` | `"or"` / `"and"`; null = `"or"` |
| `placeFrom` | `String?` | AND window start, `"HH:mm"`; null = default (below) |
| `placeTo` | `String?` | AND window end, `"HH:mm"`; null = `"23:59"` |
| `placeRemindedOn` | `Int?` | yyyyMMdd of the day its location reminder last fired (both modes) |

`Task` also gains:

| Field | Type | Meaning |
|---|---|---|
| `remindFrom` | `Int?` | Start reminding, habit encoding: 1–7 ISO weekday (weekly), 1–31 day of month or 101–107 first Monday…Sunday (monthly). Ignored unless `repeatRule` is `FREQ=WEEKLY` or `FREQ=MONTHLY`. |

Constants: `Place.MODE_OR = "or"`, `Place.MODE_AND = "and"`. All fields sync per field (LWW) like the rest;
older app versions ignore them (`ZenJson.ignoreUnknownKeys`). Clearing a task's place clears mode/window/
marker too; `PlaceActions.delete` clears them as it clears `placeId`.

Default From when null: task → time of day of its earliest reminder on the anchor day (all-day → the prefs'
all-day time); habit → its earliest reminder time; neither → `00:00`.

## Behaviour (shared, pure where possible)

### Time reminders (`ReminderPlanner.upcoming`, `NotificationPlanner.habits`)

- Task with a place and mode **AND**: no time-only reminders (the window replaces them).
- Task with a place, mode **OR**, and `placeRemindedOn == today`: no time reminders for the rest of today
  (later days unaffected).
- Habit with a place, mode **AND**: no time-only reminders. Mode **OR** and `placeRemindedOn == today`: none
  for today (later days unaffected).
- **Start reminding** (task, weekly/monthly rule, has a due date and at least one reminder, open):
  start day S = latest date ≤ due day D matching `remindFrom`, no more than one cycle back:
  - weekly `w`: `D − ((D.isoWeekday − w + 7) % 7)` days;
  - monthly day `d`: day `min(d, monthLength)` of D's month if ≤ D, else of the previous month;
  - monthly first weekday `100+w`: first `w` of D's month if ≤ D, else of the previous month.
  For each day from S up to the day before D, **and each day after D while it is still open** (until done,
  within the planner's 14-day horizon), one reminder at T = time of day of the earliest regular reminder
  fire (all-day → prefs' all-day time), id `zt.<taskId>.from<yyyyMMdd>`. The regular reminders on D are
  unchanged. Completing the task advances it (existing recurrence), so the next cycle plans itself.
  With mode AND these daily reminders are not scheduled (the window rules).

### Location reminders (`LocationPlanner`, `core.locationReminder`)

`LocationPlanner.due(...)` and `dueHabits(...)` take `now` + `zone` and filter:

- **OR task** with time reminders: skip if `placeRemindedOn == today`, or if one of its time reminders
  (regular or start-reminding) fired **earlier today** (it was reminded by time today). Reminders from earlier
  days don't count, so an overdue task still reminds at the place. Tasks with no time reminder: unchanged
  (remind on every arrival).
- **AND task**: remind only if `placeRemindedOn != today`, now's time of day is within [From, To] and, for a
  dated task, today is a reminding day (the anchor day or later while open; from S with start reminding;
  undated = any day). Once per day.
- **OR habit**: skip if `placeRemindedOn == today` or one of today's reminder times has passed.
- **AND habit**: due today (existing rules incl. `remindsOn`), not done, `placeRemindedOn != today`, and now
  within [From, To]. Once per day.
- Windows don't cross midnight (From must be < To; the editors enforce it).

`core.locationReminder(placeId, trigger)` keeps its signature and, when it returns a hit, writes
`placeRemindedOn = today` through `store.update` on every reminded habit and every reminded task that has a
time reminder or mode AND, so it syncs and every device's next re-plan drops today's time reminders (OR) or
stays quiet for the day (AND). Location-only OR tasks get no marker (they keep reminding on every arrival).

New `core.windowOpenings(insidePlaceIds, from, until)`: AND+Arrive items whose window opens in
`[from, until)` with their place, skipping items with `placeRemindedOn == that day` — Android arms one exact alarm per opening (`zw.` ids, like snoozes they
survive `sync`), and when it fires checks the inside-set and reminds with the same text as an arrival.

## Android

- **Shortcuts** (`Shortcuts.kt`, new): `ShortcutManagerCompat` dynamic shortcuts *Add task* (→ quick-add
  card) and *Today* (→ MainActivity on Today), plus one per pinned list (rank after those two). Pinning:
  list "…" → *Add to home screen* → `requestPinShortcut` with id `list.<projectId>`, label `+ <name>`,
  icon = the ZenTask icon with a dot in the list's colour (generated bitmap, adaptive). The pinned list ids
  come from `getShortcuts(FLAG_MATCH_PINNED)`; renames/deletes update or disable them
  (`updateShortcuts` / `disableShortcuts` on index changes).
- **Floating card** (`QuickAddActivity`, new): translucent, `excludeFromRecents`, own `taskAffinity`,
  `windowSoftInputMode=adjustResize|stateVisible`. Compose card at the top (ZenTask tokens, light/dark):
  text field (parsed by `QuickAddParser` like the sheet), chips Date (none by default; Today when opened from
  the Today widget's "+", as the sheet does now), Priority, Tags, List (Inbox by default; the "+ List" shortcut
  picks its list), "…" (templates), mic (`RecognizerIntent.ACTION_RECOGNIZE_SPEECH`, result appended), expand arrow
  (→ MainActivity quick-add sheet with the draft). Enter/Add creates the task and closes; tapping outside
  closes and keeps the draft (prefs `zentask.quickadd`), restored next time; added → draft cleared.
- **Widgets**: the "+" in `TodayWidget` / `UpcomingWidget` opens `QuickAddActivity`.
- **Tabs**: Settings → Tabs (`ui/TabsSettings.kt`), prefs `zentask.tabs` = hidden set. Hiding the current area
  switches to Tasks. Only Tasks left → no bottom bar.
- **Task detail**: the Location dialog gains *Condition* (Either / Both, segmented) and, for Both, From/To time
  pickers. The repeat section gains *Start reminding* (shared `RemindFromPicker`, moved out of
  `HabitEditors.kt`) when the rule is weekly or monthly.
- **Habit editor**: `HabitPlacePicker` gains the same Condition + window.
- `Reminders.kt` / `LocationReminders.kt`: arm `zw.` window-opening alarms; nothing else changes in how
  alarms are kept in step.

## Server / MCP

`set_location_reminder` gains optional `mode` (`or`/`and`), `from`, `to`; `update_task` gains optional
`remind_from`. Deploy with `scripts/deploy.sh` once tests pass.

## Testing

- Shared unit tests: planner drops time reminders for AND / reminded-OR; start-reminding days for weekly,
  monthly day (incl. 31 → short month, previous month), first-weekday; location due-filtering for OR/AND
  tasks and habits incl. window bounds; markers written by `locationReminder`; `windowOpenings`.
- Sync: a marker written on one store suppresses the other store's time reminder after sync
  (`SyncEndToEndTest` case).
- Android: build, emulator run of shortcuts, pin, card (light + dark screenshots), tabs; `design-check`.

## Calls made after the builder check (Claude's, the owner can override)

- OR and AND are counted **per day**, with one synced marker `placeRemindedOn` on tasks and habits (instead of a
  per-occurrence anchor): otherwise one arrival would silence a whole start-reminding cycle, and old overdue
  tasks with a place would never remind at the place again.
- Start reminding keeps reminding daily after the due day while the task is open ("until it is done").
- AND reminds at most once per day per item across devices (same marker); two devices can still both remind if
  they fire within the same sync delay (seconds), as location-only tasks already can.

## Left to the builder

Exact chip order and icons on the card (follow `DESIGN.md`), the shortcut dot size, wording of the
Condition control (suggested: "Remind when" — "Time or place" / "At the place, between"), and how many
pinned lists show on long-press (Android caps it).

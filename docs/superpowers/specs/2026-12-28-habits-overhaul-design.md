# Habits overhaul: design

Date: 2026-12-28 · Status: approved by the owner on the canvas (round 4) · Platform now: macOS. Android is
designed on the same canvas and built later; the shared core is written for both.

Canvas (private): https://claude.ai/artifact/PUM73HW5HKG7qLRLxRyRLZ. Boards this build follows: `Habits4` (Day),
`_List4` and `_Gal4` (the same board's List and Gallery), `Habits4Dark`, `Stack4`, `Icons` (style 1), `NewHabit4`,
`Remind3`, `Script2`, `ScriptNotices`, `PhoneWait` (wait timer), `Rewards4`, `NewReward`, `Badges`, `ReviewWeek4`,
`ReviewMonth4`, `ReviewDark4`.

## Why

Habits was a list of yes/no rows with one time each. The owner wants to keep good habits, drop bad ones (doom
scrolling, news), run chores by script, get reminders that depend on time *and* place, and a reason to come back.

## Goals

1. Six kinds of habit, each with its own meaning of "done".
2. Three views of the same habits: List, Day, Gallery.
3. Reminders as cards: lines in a card = and, cards = or. Same editor for habits and tasks.
4. A habit can run a script on the Mac: on click, ask first, automatic.
5. Rewards: coins, quests, a store of the owner's own rewards, badges, streak shields, levels.
6. A review of the week and of the month.
7. No emoji: 100 drawn icons, two tones on a pale tile (style 1).

Not goals: Android UI, running a script from the phone, "I open an app" conditions, Windows or Linux UI, a next-week plan.

## Screen rules

Icon + title, nothing under it except data (hub `design.md`, "No explanations on screen"). At most an (i) with one
sentence. Tokens only. Light and dark.

## Data (add only; every new field has a default, so old clients keep working)

`Habit` gains:

| Field | Meaning |
|---|---|
| `kind: String = "build"` | `build`, `quit`, `limit`, `chore`, `goal`, `track` |
| `iconId: String?`, `tone: String?` | drawn icon and one of 7 tones (`amber gold green teal blue violet pink`). `icon` and `color` keep the nearest emoji and hex for older clients |
| `limitPeriod: String?` | `week`, else per day |
| `repeatFrom: String?` | chores: `last` = N days after it was last done, else fixed days |
| `endDate: Int?` | goals: reach it by this day |
| `after: String?`, `linkedOn: Int?` | the habit id or `moment:<id>` this one follows; day it was first linked |
| `dayPart: String?` | `morning`, `afternoon`, `evening`; null = worked out |
| `tiny: String = ""` | the tiny version; empty = off |
| `insteadId: String?`, `waitMinutes: Int?` | quit and limit: what to do instead, how long to wait (2, 5, 10, 15; null = 5) |
| `treat: Boolean = false` | the last one of a stack is a treat: a gift, no coins |
| `remindWhen: String?` | reminder rule (JSON below); null = the old `reminders` + place fields |
| `script: String?` | script settings (JSON below) |

`HabitCheckin` gains `tiny: Boolean = false`; `status` gains 3 skipped, 4 slipped (0 to 2 unchanged).
`Task` gains `remindWhen: String?`.

New entities, both client-writable, so **the server is deployed before any client writes them**:

- `reward`: name, icon, tone, price, `again` (can be bought again), sortOrder.
- `coinEntry`: `kind` (`buy`, `quest`, `urge`, `stack`, `guard`), signed `amount`, `refId`, `name`, `stamp`. Ids are made from
  what they stand for (`quest_<monday>_<id>`, `stack_<root>_<day>`) so two devices write one entry, not two.

Coins for check-ins are **not** stored: they are worked out from the check-ins, so undoing one takes its coins back.

## What "done" means

| Kind | A good day | Streak | Shown |
|---|---|---|---|
| Build | checked in, or the amount is reached | due days in a row (weeks, months for N-times rules) | ring, 7 round dots |
| Chore | checked in when due | same; `repeatFrom = last`: times done on time | ring, due bar + day |
| Quit | no slip that day (nothing logged = clean) | days since the last slip | number of clean days, 7 square dots |
| Limit | the amount stays at or under the limit | days (weeks) within the limit | amount used, square dots |
| Goal | n/a: amounts add up to the total by `endDate` | none | bar + percent |
| Track | a value was logged | none | last value, dots |

- Quit and limit habits are never "due": Today, the calendar and the menu bar do not count them as open work.
- A skipped or shielded day neither counts nor breaks a streak.
- A shield is spent by itself: when a run of 7 or more days would break because of yesterday and a shield is left. It is
  a `guard` entry, not a change to the check-in, so a check-in still on its way from the phone wins and gives it back.
- **Strength**: how settled a habit is. Over the due days (or periods) of the last 120 days, `s += (good − s) × 0.1`
  from 0 (0.2 for weeks and months).
- **Level**: how many of 1, 3, 7, 14, 30, 66, 100, 150, 250, 365, 500, 750, 1000 the total number of good days reached.

## Day view

Columns Morning (until 12:00), Afternoon (12:00 to 18:00), Evening. A habit's column: `dayPart`; else its stack's
head; else its first reminder time; else Morning. Moments (`coffee`, `teeth`: morning; `lunch`: afternoon; `home`,
`bed`: evening) head a stack and are not checked in. Quit and limit sit in the strip on top. "This week" holds what
has no day yet: N-times-a-week habits before their first reminding day, chores due later this week, goals.

Stacks: the link button between two cards links or unlinks. Drag reorders: dropping between two linked cards joins
that stack, elsewhere leaves it; dropping in another column moves it there. Finishing a habit notifies the next one in
the stack ("Daily Check-in" / "After Read 20 pages", Done). A whole stack (2 or more habits) done in a day gives +10.

## Reminder rule

```json
{"any":[[{"k":"place","v":["arrive","<placeId>"]},{"k":"span","v":["18:00",""]}],[{"k":"time","v":["21:30"]},{"k":"undone","v":[]}]],"then":"once"}
```

- Kinds: `time` HH:mm · `every` hours · `span` from, to (either may be empty) · `days` ISO weekdays · `before` minutes
  (timed tasks) · `place` arrive or leave + place id · `at` place id · `mac` `first` or `any` · `power` `charging` or `low`
  (phone) · `undone` · `after` habit id. `then`: `once`, `nag` (every 30 min until done, at most 6), `loud`.
- A card fires on its event (`place`, `mac`, `power`, `after`) when its other lines hold; `time` beside an event means
  "from that time on". Without an event it fires at `time`, every N hours inside the span, or at the start of the span.
- A finished habit or task never reminds. An unknown kind makes its card never fire and is kept when saved.
- Saving also writes the nearest old fields, so an older phone still reminds.

## Scripts

```json
{"cmd":"npm --prefix ~/… run claim","mode":"ask","checkIn":true,"tellFail":true,"stopAfter":10}
```

Run by the owner's login shell (`$SHELL -ilc`) with output to a log in Application Support. Exit 0 = worked → check in.
"Stop after" ends exactly that process and its children. `ask` and `auto` run when the habit's reminder rule fires;
`auto` also catches up when the Mac was asleep at that time.

**A command only runs on a Mac that approved it.** Habits sync, so a command could arrive from another device. Saving
it in this Mac's editor approves it (hash kept in this Mac's UserDefaults); a different one asks once before it runs.

## Coins

| For | Coins |
|---|---|
| A good day of a build, chore or track habit, an amount added to a goal | 10 (once a day each) |
| The day after a missed one ("never miss twice") | 20 |
| The tiny version | 5 |
| A clean day of a quit or limit habit, once the day is over | 5 |
| Waiting out an urge | 5, at most 3 a day per habit |
| A whole stack | 10 |
| Quests | 40, 50, 60 |

They count from the first day of the month Rewards was first opened (`rewards.since` preference). A shield costs 50;
2 come with the start. Balance never goes below 0 on screen; an item that costs more shows how far along it is.

**Quests**, three a week, the same all week: one build habit 6 days (50), one daily chore or second habit 5 days (40),
7 clean days when there is a quit or limit habit, else 3 perfect days (60).

**Badges**, 20: in a row 7, 30, 66, 100, 365 · times done 10, 100, 365, 500, 1000 (all habits together) · clean days 3,
7, 30, 90, 365 · Perfect week, Came back (done the day after a miss), First stack, Early bird (before 07:00), Whole month.

## Review

Week (Monday to Sunday) and Month. Share of due habits done, change against the period before, day row (week) or bars and
heat calendar (month), 4 tiles (perfect days, best run, coins, clean days), one row per habit, badges earned in it.
Days to come are left out of the share.

## Where it lives

Shared: `habits/HabitKinds.kt`, `HabitIcons.kt` (+ generated `HabitIconData.kt`), `HabitStacks.kt`, `HabitDayBoard.kt`,
`HabitRewards.kt`, `HabitReview.kt`, `HabitScript.kt`; `notify/ReminderRule.kt`. Mac: `Habits/` (one file per view),
`Rewards/`, `Reminders/RuleEditor.swift`, `Services/ScriptRunner.swift`, `Services/ReminderRunner.swift`.

UserDefaults: `habits.view` (`list`, `day`, `gallery`), `habits.review` (`week`, `month`), `script.approved`, `script.runs`.
Rail: Rewards after Habits, ⌘8 so the other shortcuts stay. Pulse ids: `rewards`, `habit_review`, `habit_script_run`,
`reminder_rule`, `habit_wait`.

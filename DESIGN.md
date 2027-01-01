---
name: ZenTask
platform: macos+android
appearance: light+dark      # a light look (Graphite default, Slate, Warm paper, Sage, Plum, Classic) + a dark look (Dim default, Ocean, Mocha, Classic); Mac also Catppuccin, Dracula, Nord, Solarized, Rosé Pine
tokens: apps/macos/ZenTask/DesignSystem/Theme.swift; apps/macos/ZenTask/DesignSystem/Appearance.swift; apps/android/src/main/kotlin/com/vuhpquang/zentask/android/ui/Theme.kt
design_doc: docs/superpowers/specs/2026-11-08-zentask-design.md
dials:
  variance: 3              # Today first: a labelled rail (Mac) / five tabs (Android), captioned cards
  motion: 4                # snappy row moves, check "pop", fades between areas; all through Motion
  density: 5               # comfortable rows (min 40 pt), roomy cards in Habits and Countdown
fonts: system
accent: "#5357D6 / #8F92EE"
---

# ZenTask design

## 1. The look

ZenTask is the owner's TickTick replacement with its **own name and look**: a calm, comfortable macOS app
and a matching Android app, **Today first** (UI revamp direction A, 2026-12-19, spec
`docs/superpowers/specs/2026-12-19-ui-revamp-design.md`, mock: Claude artifact REpizi2wAZP8J5NBfRiwDB). The four
things the owner uses every day — calendar, adding/editing a task, reminders, habits — are up front:

- **Mac**: no title bar; a **78 pt rail** with Today, Calendar, Habits, Subs, Lists as icon + label (⌘1–3, ⌘9, ⌘4), the tools
  Rewards, Countdown, Focus, Matrix as icons at the bottom (⌘8, ⌘5–7, hideable in Settings → Look), a divider and Settings. Today =
  habits strip, Schedule, Renewals (on days that have one), Any time + Overdue | task or subscription detail. Calendar = mini month, the day's habits and Not scheduled
  on the left | Day/Week/Month grid. Habits = List (cards per kind, seven day dots | detail), Day (three toned columns to
  drag in) or Gallery (level rings, heatmaps), the selected habit's details on the right in all three (owner), and Review (week or month). Rewards = quests, Habit Store, badges. Subs = Needs you, Next 7 days, Later,
  Cancelled | the selected one's details. Lists = the old
  three-pane task manager (sidebar | list | detail).
- **Android**: five bottom tabs Today, Calendar, Habits, Subs, Lists; Rewards, Countdown, Focus, Matrix are tiles at the top of
  Lists; one icon-only "+" FAB. Habits has the Mac's three views as stacked cards; a habit, its editor, Arrange, Remind me,
  Wait, Review and Badges are full pages, the icon picker and New reward are sheets.
- **Android, a window 600 dp wide or more** (tablets, split screen, DeX; canvas XBWk2WuujkLzvBKWHhGkGZ, approved 2026-12-30 with
  choices 1–8 as proposed): the Mac's rail instead of the tabs, "+" at its top, and the Mac's layouts in Material 3. Details
  slide in from the right, and from 840 dp stay beside the list. A phone is untouched.

Accent **#5357D6** light / **#8F92EE** dark; captions over white cards with a 1 pt edge; icons instead of text
where an icon is clear. Colours come from the shared `ThemePalettes` (2026-12-19 palettes: less white, darker text and lines,
deeper accent, so long sessions don't glare); the light and dark looks are picked separately. The Mac's open themes
(Catppuccin, Dracula, Nord, Solarized, Rosé Pine) re-skin accent, background and surface through the same `Themed()` modifier.

Load-bearing ideas:

1. **Moderate contrast** (owner, revamp rounds 2–4): neither bright outlines nor pastel on pastel. Colour carries
   meaning (list, priority, habit, calendar); neutrals carry structure. Calendar blocks are a **pale tinted fill + a
   3 pt left bar** in a stronger shade + deep ink text (`Tone(block: true)` / `blockTone`). Secondary text is
   `#4F5163`, darker than the system's, so it reads for long.
2. **Every value is a token** in `Theme` (spacing 2/4/8/12/16/24/32, radii, opacity, sizes, motion);
   the views have almost no literals.
3. **One theming path**: `Themed()` sets scheme, `.tint`, background, `themeColors` and the card
   style; nothing reads the AccentColor asset.
4. **One motion switch**: `Motion` (nil with Reduce Motion) wraps every `Theme.Anim` curve.

## 2. Identity and references

- **TickTick**: the interaction model the owner wants parity with (rail, smart lists, quick-add
  syntax, calendar, habits, countdowns, Eisenhower matrix, Pomodoro). **Never** its name, logo,
  colours, icons, illustrations or copy (`kotlin-kmp.md`, `design.md`).
- Own identity: the blue→violet ensō icon (`scripts/make-icon.swift` → `docs/brand/zentask-logo.png`,
  Icon Composer bundle with light and dark fills), indigo accent, ZenTask copy.
- Family surfaces (About, Updates, What's New, Settings shell styled through `SettingsShellStyle`)
  come from app-shell.

## 3. Tokens

`apps/macos/ZenTask/DesignSystem/Theme.swift` (one `enum` per area) and `Appearance.swift` (themes);
Android `ui/Theme.kt` (`ZenColors`, Material 3 light/dark schemes).

| Role | Value | Where |
|---|---|---|
| Accent | per look: Graphite `#4044BE`, Slate `#2D62C8`, Warm paper `#4747B0`, Sage `#1E7A6C`, Plum `#8A3D78`, Dim `#8D91F2`, Ocean `#5FB0F0`, Mocha `#E3967C`; Classic `#5357D6` / `#8F92EE` | `ThemePalettes`, Mac `AppTheme.all` |
| Palette | per look in shared `appearance/ThemePalettes.kt` (window, card, sidebar, chip, line, text, secondary, rail, faint, accent, accentInk, selected, selectedRow, onAccent, high, medium, low, done, overdue). Graphite: window `#E9E9EE`, card `#FBFBFC`, text `#121219`, secondary `#3D3F50`, accent `#4044BE`; Dim: window `#1B1C22`, card `#24262E`, accent `#8D91F2` on-accent `#17171D`. `ThemePalettesTest` checks text ≥ 7:1, secondary/overdue/on-accent ≥ 4.5:1 | Mac `Palette.role` / `ActivePalette`; Android `Zen` + `LocalPalette` |
| Brand gradient | `#5C5EE8 → #8C5CF5`, leading → trailing (icon, Focus dial) | `Theme.Focus.gradient` |
| Drawn tones | amber, gold, green, teal, blue, violet, pink: tile, main, ink and light, per appearance | `art/habits/art.json` → Mac `DrawnArt.tone`, shared `HabitIcons.TONE_HEX` for older apps |
| Good / slipped | done green fill, `goodInk`, `goodSoft`; a slip is orange `slip` / `slipInk`, never red | `Palette` |
| Block tone | light fill S×0.15≤0.14 B0.97, bar S×0.75≤0.5 B0.85, ink S≤0.7 B0.43; dark fill S×0.6≤0.45 B0.32, bar B0.75, ink S×0.25 B0.95 | `Theme.Tone.blockLight/blockDark`; Android `blockTone()` |
| Tone (cards) | light: fill S×0.5≤0.45 B0.91, strong S×0.65≤0.58 B0.86, ink S≤0.75 B0.32; dark: fill S×0.5≤0.42 B0.34, strong S×0.6≤0.5 B0.42, ink S×0.35≤0.3 B0.96 | `Theme.Tone` + `DesignSystem/Tone.swift`; Android `tone()` |
| Calendar fixed colours | `#E39A52 #9DBA4C #6CBF7A #4FB3A6 #5F8FE0 #9479E0 #DD78A8 #D98D8F`; focus `#8D90DE` | `Theme.Calendar` |
| List colours offered | `#5357D6 #5F8FE0 #9479E0 #DD78A8 #D9534F #E39A52 #4FB3A6 #9DBA4C #6B7280` | `Palette.colors` |
| Cards | radius 12 (Android 16), 1 pt border, rows ≥ 34 pt (Android 48 dp), captions `.caption` semibold uppercase (Android `labelLarge` sentence case) | `Theme.Card`, `DesignSystem/Cards.swift`; Android `ui/Components.kt` |
| Add button | 32 pt accent square, radius 8, white plus (Android FAB 56 dp, radius 16) | `Theme.AddButton`, `AddButton`; `AddFab` |
| Spacing | xxs 2 · xs 4 · s 8 · m 12 · l 16 · xl 24 · xxl 32 | `Theme.Space` |
| Radii | card 16, tile 10, sidebar row 8, detail card 12, row pill 6, rail 12, event 6 | `Theme.Radius`, area enums |
| Opacity | chip 0.15, pill 0.18, card 0.5, scrim 0.25, icon fill 0.22, archived 0.7, … | `Theme.Opacity` |
| Sizes | rail 78 (main item 60 wide, icon 19 + `.caption2` label; tools icon 17 in a 34 pt hit), min row 40, checkbox 19, detail max 640, settings 540 × 560 | `Theme.Rail/Row/Size/Detail` |
| Motion | rows `.snappy(0.25)`, fade `.easeInOut(0.18)`, pop `.spring(0.3, 0.65)`, fold `.snappy(0.28)`, complete delay 350 ms; Android pages open 340 ms, close 280 ms | `Theme.Anim`, `Theme.List`; Android `PageMotion` |

## 4. Typography

System text styles. Area titles bold (`.title2`-ish), list rows `.body`, metadata `.caption` secondary,
big numbers on countdown cards and stat tiles (rounded bold). Dates and counts right-aligned in rows.
A handful of fixed sizes remain (see gaps). Android: Material 3 type scale.

## 5. Components

- `AppRail` + `MainWindow` — the rail and area switch (⌘1–7, ⌘K / ⌘P search over any area, ⌘S sync; both also as icons above the tools); last area in `main.area`.
- `CardCaption`, `CardBox`, `AddButton`, `IconButton`, `AreaHeader` (`DesignSystem/Cards.swift`) — the revamp's
  building blocks; Android `Caption`, `CardBox`, `CardRow`, `HabitRing`, `AddFab`, `Swatch`, `DetailRow` (`ui/Components.kt`).
- Today: `Today/TodayView.swift` (Mac) and `ui/TodayScreen.kt` (Android) over the shared `TodayBoard`. Mac wide windows
  add `TodayTimeline` (360 pt, 64 pt an hour, drop tasks to give them a time) when Today's content still gets 640 pt.
- Suggested times: **dashed accent edge** = not saved yet (Mac ghost block, Android line on a half-strength accent fill), ✕ quiet,
  ✓ filled accent, footer "3 suggested times · Not now · Add all 3". A faint dashed outline marks where a block was while it moves.
- Changing a block's time: Mac small accent pills on the top and bottom edge (on hover) with a live label "10:00 – 11:00 · 1 h";
  Android accent outline, two round handles (16 dp, 44 dp to touch; top right = start, bottom left = end) and the times as accent tags in the gutter.
- Task detail: icon toolbar (focus, move, trash, "…"), title with the priority ring, **icon + value rows**
  (`DetailRowLabel` / `DetailRow`: date, reminder, repeat, list swatch, priority, tags, place), "Steps · n/m" with a
  "+" icon, Notes, attachments.
- Progress (daily motivation): Mac `Today/ProgressPanel.swift` (`ProgressPanel` in Today's right column when no task is
  selected, `StreakHero`, `Flame`, `WeekDots`, `DailyGoal`, `GoalRing`, `DayBars`, `ProgressSheet`, `RecordCard`); Android
  `ui/ProgressScreen.kt` (`ProgressStrip` on Today, `ProgressScreen`, `RecordDialog`). Warm flame `#E08A3C`, ink `#B8641E`,
  wash `#FBE9D6`; goal and bars in the done green.
- Task rows: circle checkbox in the priority colour (`CheckButton`, `TaskRing`, Android `CheckCircleButton`).
- New-task card, same on both: title with recognised words washed (accent; priority in its colour), "…", then tiles When / Length /
  List / Priority (icon, small label, value). Mac `TaskComposer` 560 wide, tiles in one row, list drops under the field; Android
  `AddTaskCard` radius 24, 8 dp margins, 2×2 tiles 48 high, lists float above the card. Quick-add words everywhere (`tomorrow 9am #tag !high ~list`).
- Calendar: left column (`CalendarSideBar`: mini month, `DayHabits`, `NotScheduled` cards to drag), header with
  Day/Week/Month segments, filters popover, "…" (Year, Agenda, several days, view options), blocks in block tone with a
  ring for tasks. Android: habit chips row, "Not scheduled" bar → sheet → tap a time.
- **Drawn icons** (`art/habits/*.json`, made by `scripts/gen-habit-icons.py`; Mac `DesignSystem/Drawn.swift`): 100 habit icons in
  7 tones, 19 reward icons, 20 badges, coin and flame, on a 48-unit grid in two tones. `IconTile` (radius 28 % of the side,
  glyph 74 %), `RewardTile`, `BadgeArt`, `Coin`, `CoinPill`. New art goes into the script, never into a view. No emoji for
  habits, quests or rewards (owner, 2026-12-28); an old emoji shows as its drawing, an unknown one stays.
- Habits (canvas PUM73HW5HKG7qLRLxRyRLZ, spec `2026-12-28-habits-overhaul-design.md`), Mac `Habits/`:
  `HabitCheck` (check ring: accent to do, green done, orange missed before, progress ring with "+" for amounts), `DayMark`
  (round for doing, rounded square for staying away), `LevelRing`, `SegmentBar`, `HabitButtonStyle` (primary/soft/quiet).
  Day: columns in pale amber, blue, violet with a 2 pt accent outline on the current one, no bar on top; linked cards share
  a short bar. Quit and limit habits show a number, not a check.
- Editing a habit: kind tiles, six examples (icon, title, one data line), icon button + name, then rows of icon + title + value
  token (`TokenMenu`, `TokenPopover`, `TokenButton` in `DesignSystem/ValueToken.swift`). Nothing is explained in text; `InfoButton`
  is the one (i).
- Android habits (boards on the same canvas): `HabitIcon`, `RewardIcon`, `BadgeArt` (`ui/HabitArt.kt`, `ui/HabitArtData.kt`);
  `Segments`, `ProgressRing`, `HabitCheck`, `LevelRing`, `RowPill` (`ui/HabitParts.kt`), `HabitCard` (`ui/HabitsScreen.kt`); checks 30 dp in a 48 dp
  target. `Zen.track` is the fill of switches, rings, bars and heat maps: on a dark card `Zen.chip` can't be told from the card.
  Widgets use day and night colour pairs and tinted shapes, never a finished picture of one mode (`HabitWidgets.kt`).
- Android large widgets (`DayWidgets.kt`, colours `WidgetInks`; canvas PYMasEnQxBYt2E65WAsc8W, A and C, 2026-12-30): card in the look's
  card colour with the system's widget radius, the hours on the window colour. Rows 44 dp, title 15, side text 13, captions 13 bold; ring 22 dp
  in the priority colour, a calendar glyph in the calendar's colour for events. Blocks use `blockTone` with a 3 dp bar, an hour is 56 dp, the now
  line is `high`. The Now card is filled with the event's or list's tone, neutral when free, green when nothing is left. Bar of the day:
  08–22, wider when something lies outside, a label every 2 hours or more. Habits: 42 dp tile with an 18 dp badge, or tile + 28 dp ring + name.
  - Two columns from 600 × 300 dp, otherwise one list; the Now card stands beside the list from 600 dp wide.
  - Smaller than 48 dp to touch: rows and rings 44, rings in the hours 34 wide (28 in narrow blocks), "Move all to today" 48 × 32.
- Mac desktop widgets (`Shared/Widget*Views.swift`, `WidgetSize`, `WidgetInks`; same canvas, row "macOS", 2026-12-30): fixed sizes in points
  (S 164², M 344 × 164, L 344², XL 704 × 344), no Dynamic Type. Card in the look's card colour, the hours on the window colour. Header 20 bold
  (17 medium, 15 small) with the date and a 28 pt "+" tile. Rows 28 (30 large), title 13, side text 11, captions 12 semibold; ring 18 pt in the
  priority colour in a 28 pt wide target, a calendar glyph for events. Hours 44 pt, blocks radius 6 with a 3 pt bar, now line 2 pt `high`.
  Now card, day bar and habit marks as on Android. What doesn't fit is one line with a count. Nothing left = green check and tomorrow.
  - One colour (dimmed, Clear, Tinted): fills are white at 16 to 24 %, rings and bars solid, a check is cut out of its circle, lines stop at blocks.
- Remind me (`RemindRuleEditor`, habits and tasks): a card = conditions joined by "and", cards joined by "or", and the rule as
  one sentence with the values highlighted (time violet, place green, state amber, device blue).
- Rewards: every drawn icon can be a reward's (treats first, search); quest cards with a progress ring, store cards whose price bar fills as the coins come in, badges. Review: big ring,
  days (a flame for a perfect one), four numbers, a row per habit, new badges.
- Subscriptions (Mac `Subs/`, tokens `Theme.Subs`; canvas https://claude.ai/artifact/A9RShk3NejwPFfCKFLSbkx, page "Hướng C, vòng 2", 2027-01-01): rows 48 high in cards, tile 32
  with a drawn icon or the first letter on a tone, name, then one line of data. The sign in front says what a press does: ring = by hand, not paid; repeat = pays itself; check = paid;
  red ring, red cross = late, failed. Under "Needs you" the answers stand at the end as buttons instead. The day comes first, the amount after it in the secondary colour; the month and the
  year are one small line at the foot, and nothing with an amount is ever big, bold or coloured. Selected = `Palette.selectedRow`, what is wrong = `Palette.lateWash` with overdue ink.
  - Details (360 wide, white): tile 52 and name, one button or card for what is open, rows of icon + data, price as steps, payments with their sign. Dialogs: what is asked, tiles that hold
    a value each, two buttons. The one-line card washes the words it understood in the colour of their tile.
  - A long card is built row by row (`cardSlice`), so 200 rows scroll; don't clip a whole `CardBox` around rows with a wash, its corners come out round.
  - Calendar: teal chips with the sign, no amount; late ones in the overdue colour. Widget: no amounts, rings that pay.
- Countdown: toned gradient card. Matrix, Focus dial, `SearchOverlay` (⌘K), `PlanDayView`, widgets.
- Menu bar panel (Mac, `MenuBar/`, tokens `Theme.MenuBar`; canvas https://claude.ai/artifact/DdyQ7dRNXHXNsNh1E8258n, page ZenTask, 2026-12-31): 340 wide on the window colour,
  as high as what is in it. Header 20 bold with the date, done / total and a 28 pt ring. Add bar 40 with a 30 pt accent "+". Footer: Open ZenTask, Focus, Settings, "…".
  - List: one card, captions Overdue / Today / Any time, rows 36, ring 19; the next task's time is a pill ("in 25 min" within the hour). Scrolls from 356 pt with a fade; with
    more than eight tasks the overdue ones fold to three, so today stays in sight. Below it today's habits, one click checks in: up to three are tiles with their names that fill the row, from four on they are 40 pt rings.
  - Timeline: tasks without an hour as chips (overdue ones in their colour), then the day as a line: blocks 34 in a wash of the priority colour, the now line in `high`,
    "3 h free" from an hour up. What is over and done is at 60 %, at most two of them. A long day opens at now.
- Menu bar icon (`MenuBarIcon`): 18 pt on whole points. Colour (default) = the logo's gradient with a white check and a light 1 pt edge, so it stands out on light, dark and
  tinted bars; Black and white = the same mark in the bar's colour with the check cut out; Outline = the thin circle from before.
- Signing in (Mac, Windows, Linux, tablet; canvas https://claude.ai/artifact/KNzRkBtBFZHsg1E44F8xu8, direction A): one card, the phone's half on the left (252 wide, one
  224 square under one title), a line, the password on the right. The square holds the code (black on white in both appearances, whole pixels), then the number
  (88 bold on the accent's container), then how it ended: expired = the code at 25 % under "New code", refused = red wash, signed in = green wash. Under it the code
  to type and the time left. Off = the password alone; a phone always shows the password alone. Watch: the code fills a white screen (61 % of its width, no clock).
- Letting a device in (phone): what it is, where and when; "Another network" in the warning colour; three numbers 64 high; Sign in stays grey until one is picked.
  Afterwards one page with a round mark, one line and "Done", "Sign it out" under it.
- Devices: icon, name, "This phone" as a green tag, last seen and "let in by …". Signing out one that let others in asks "Only …" or "Sign out all N".
- Settings (Mac): General, Reminders, Calendar, Habits, Subscriptions, Lists & smart lists, Look, Keyboard shortcuts, Account & sync,
  Import from TickTick, then Updates, About; each pane opens with a one-line summary (`PaneSummary`). Android: one list
  of rows with their current values → pages.
- Android, wide window:
  - `Rail` (`ui/Rail.kt`, 80 dp): "+" 52 dp, areas icon + label, tools as icons, divider, Settings. Below 660 dp of height everything is
    a little tighter ("+" and areas 48 dp, tools 40 dp high) so a 1024 × 640 dp tablet shows all of it; lower still, the rest scrolls and Settings stays.
    "+" adds what the page shows (task, habit, reward, countdown).
  - `TaskSpot` (`ui/Desk.kt`): the row of a task with a mouse or a pen. Hover = selected wash + quick buttons (Tomorrow, date, priority,
    "…"; only "…" where they would hide the title); right click, a tap with the pen's button or a long press = `TaskActionsMenu`. A
    pen or mouse drag picks it up at once, a finger after a long press. The held task is a card tilted a little with an accent outline.
  - Drops: dashed accent outline + time tag on a grid, accent wash on a day, list or "No date". In Lists a bar of days
    (`DayBar`) comes up at the bottom while a task is held. Every drop says what it did, with Undo.
  - Calendar blocks under a pointer: 2 dp accent outline, a pill on each edge to pull, the time below in an accent tag.
  - "Add a task" row (`AddTaskCard(look = Row)`) in Today and Lists: a quiet bar that opens into the add card in place. The pen glyph
    at its end shows only where writing works.
  - Page to write on (`NoteActivity`, `AddLook.Page`): 40 sp on ruled lines 56 dp apart, tiles at the bottom. Over the lock
    screen it shows no list, tag or task.
- About and What's New (Windows, Linux; `ui/About.kt`): the Mac's page (app-shell's `AboutView`), part by part and in its order, as a dialog: from Settings
  and from the foot of the sign-in page, since the app has no menus. 420 wide, icon 112, 28 high buttons with a radius of 7, text set like the Mac's
  (no extra letter spacing, lines at 1.3). One accent button at most: "Install Update", "Done".
- App icon (Windows, Linux): the Mac's drawing without its margin, from `make-icon.swift`; the same picture in the window, the program, the menu and About.
- Android launcher shortcuts (long-press menu, "+ list" home icons): white glyph on the brand blue → violet tile, never
  the app icon again (the launcher adds its own ZenTask badge, bottom right); a list adds a dot in its colour, top left.

## 6. Layout and density

Mac: rail 78 | area. Today content max 820 + detail 360; Calendar left column 280; Lists: sidebar (min 200) | list
(min 340) | detail (min 320, content max 640). Rows ≥ 40 pt
with 7 pt vertical padding; cards on grids (`Theme.Habits.cardMin` 250, countdown 230 × 190).
Calendar hour 52 pt (28–160, pinch/zoom). Comfortable, not dense — the owner asked for it.

**Android goes by the window's size, never by the device** (`Room`, `ui/Wide.kt`), in dp:

| Width | Layout |
|---|---|
| < 600, or lower than 480 | the phone: bottom tabs, full pages |
| 600–839 | rail, one column; a task or habit slides in from the right (at most 440, scrim 25 %) |
| 840–999 | + a detail column. Today: tasks, then the timeline, whose place an open task takes. Lists: title menu for the lists |
| 1000–1279 | + the list of lists (232) in Lists, + the left column (264) in Calendar |
| ≥ 1280 | Today has three columns: tasks, timeline, task or progress |

Detail column: Today and Subs 340–400, Lists 340–460, Habits 320–380. Pages of text (Settings, Search, Statistics, Review…) stop at 720;
sheets at 640, dialogs at 560 (Material's own). A page, its scroll and typed text survive rotating, splitting and resizing.

Android text above 1.3: a row's buttons go under its words (Subs), tiles take one column, an amount never parts from its sign, a letter
on a tile keeps its size. The names of the tabs stop growing at 1.15 (bar) and 1.3 (rail): "Calendar" has no more room.

## 7. Depth, materials, glass

Mostly flat: themed background and surface colours, cards filled with `.background` (mixed from the
theme background). Countdown cards have no shadow: a toned fill and an ink hairline (0.08). Search overlay dims the window
(scrim 0.25). No glass on main surfaces.

## 8. Motion

Every animation goes through `Motion` (`DesignSystem/Motion.swift`): `Motion.rows`, `.fade`, `.pop`,
`.standard`, `.slide(edge)` → nil / opacity with Reduce Motion. A ticked task shows its check for
350 ms before leaving; rows animate within one list (≤ 300 rows), another list fades in.

**macOS: a cross-fade in place** (`CrossFade`, `Motion.fade`, 180 ms) wherever content is swapped: areas, the calendar's views,
Habits List / Day / Gallery / Review and its weeks and months, another habit's or task's details, list / kanban / timeline, Summary,
Statistics. Nothing slides, and what stays (header, side panel) stays still.

**Android: pages slide a short way and fade** (`PageMotion` in `ui/PageHost.kt`, one place for every number):

| What | How |
|---|---|
| Open a page | comes in from the right over 96 dp in 340 ms, visible after 110 ms; the page behind moves 28 dp left |
| Back | the same way out in 280 ms, faded after 160 ms; the page behind comes back |
| Back gesture | the page shrinks to 90 %, moves to the edge with 28 dp corners, the page behind shows, shaded 20 %; let go early = back in place in 200 ms |
| Bottom tabs, rail | cross-fade in 180 ms, no direction |
| Sheet from the right (wide window) | slides in over a 25 % scrim with the same times; the back gesture pulls it a little to the right |
| Detail column (≥ 840 dp) | another task or habit is simply there |
| Easing | Material "standard" (0.2, 0, 0, 1) |
| "Remove animations" | everything at once, the gesture shows no preview |

Right-to-left layouts mirror it. `animateItem()` for rows.

Windows and Linux: new areas get the Mac's cross-fade.

## 9. States

- Empty list: centred check-circle glyph, "Nothing due today", hint "Type a task above and press
  Return"; detail "No task selected / Select a task to see its details".
- Not signed in: rail footer "Not signed… / Sign in…".
- Archived habits/countdowns at 0.7 opacity; parked sync changes kept in the outbox.
- Overdue group with "Move to today"; Plan my day sheet.
- Long titles: calendar blocks truncate the title and keep the time (`TitleAndTime`).

## 10. Do's and don'ts

- Do read tokens from `Theme`; a new value is a new token in the area's enum.
- Do use `.tint`, `themeColors.accent` or `Color.themeAccent` — never `Color.accentColor` (the asset).
- Do give coloured menu icons both `Symbols.tinted(…)` and `.tint(sameColour)`.
- Do give rounded rectangles outlines of whole points (`Theme.Card.border` 1, `Theme.Card.selected` 2): 1.5 pt gets steps at the
  corners on a 1x screen. Circles and dashes may use `Theme.Habits.ring`.
- Do use `.remeasuresRows` on any new task `List`; don't add window toolbar items (they float over
  content); keep the rail ≥ 78 pt (traffic lights).
- Do prefer an icon button with a tooltip over a text link when the icon is clear (add, add a step, move overdue to
  today, edit, archive) — owner, 2026-12-19. Text stays for actions whose icon would be a guess.
- Do use `Palette` colours, not `.red` / `.secondary`, for overdue, priority and secondary text.
- Don't put a bare `.id(…)` on the rail area or calendar view switch (re-runs reloads, hung snapshots); swap through `CrossFade`.
- Do put wide-only code behind `LocalRoom.current.rail` / `LocalDesk.current != null` and compare phone renders before and after.
- Don't rely on hover, a pen or a keyboard for anything a finger can't reach another way, and don't offer the pen where it can't write.
- Mac and Android stay at parity for features; look follows each platform (SwiftUI / Material 3).

**Allowed exceptions** (hub banned tells used on purpose):

- *Blue→violet gradient* on the "Done today" button, the icon and brand surfaces: it is ZenTask's
  identity (the ensō logo), chosen by the owner.
- *Emoji as icons* for countdowns and lists: user-picked content, like TickTick, via `EmojiPicker` — not decoration
  chosen by the app. Habits and rewards have drawn icons instead.
- *Gradient cards* in Countdown (toned, not saturated) and several colours on screen: the owner asked for
  a comfortable, colourful app; colours encode lists, priorities, habits and countdown kinds.

## 11. Render recipe

From `projects/zentask`:

```bash
scripts/build-mac.sh Debug       # xcodegen + xcodebuild (several minutes the first time)
ZENTASK_SNAPSHOT=<dir> build/DerivedData/Build/Products/Debug/ZenTask.app/Contents/MacOS/ZenTask
ZENTASK_SNAPSHOT_ONLY=today,calendar-week,habits,lists,settings-pane ZENTASK_SNAPSHOT=<dir> …   # only these shots
```

`ZENTASK_SNAPSHOT_LAYERS=1` draws through Core Animation, like a real window on a 1x screen (the owner's main display): use it to
check outlines and edges.

Renders every screen, light and dark, offscreen (in-memory DB, no Keychain), through `Themed()`, then exits.
The snapshot set seeds its own sample calendar, habits, lists and tasks (`todayShots`): `today`, `today-detail`,
`lists`, `habits*`, `review-*`, `rewards`, `sheet-*` (one habit of every kind, `habitSamples`), `settings-pane-<id>` for every pane,
`menubar-<layout>-<empty|few|many|evening>` (the panel at its own height, at 10:05 or 16:05; `few` in other looks too) and `menubar-icon`, `subs*` (Subscriptions: made-up ones on 14 Jan 2027, `SubSamples`; `subs-today*`, `subs-calendar-*`, `subs-day-*`
and `subs-search` on the real day; `subs-many` = 200 rows), `widget-*` (the desktop widgets
laid out like their boards, made-up day of `WidgetSample`; `-mono` = one colour, `widget-state-*` = other days in every size). Shots that need `~/Downloads/TickTick-backup-2026-11-08.csv` still skip
without it.

Android: `./gradlew :android:assembleDebug`, install the `.dev` build on the emulator
(`emulator -avd Medium_API37_1 -no-window`), seed sample data with
`adb shell am broadcast -n com.vuhpquang.zentask.dev/com.vuhpquang.zentask.android.DebugSeedReceiver` (debug only),
then `adb shell cmd uimode night no|yes` and `adb exec-out screencap -p > <file>.png` (restore the mode after).

Widgets: `… DebugSeedReceiver --es day board` (also `empty`, `edge`, `many`, `none`; replaces the .dev app's data), the clock with
`adb shell cmd alarm set-time <ms>`, then `… DebugWidgetActivity --es show day:788x424` (large), `520x336` (medium), `now:…` for the other one.
Judge them on the real home screen too (`--es pin day`): the launcher decides the size.

Tablet: `emulator -avd Tab_S10FE -read-only -no-window -port 5554` (2304 × 1440). `wm density` 360 / 320 / 288 / 240 = 1024 / 1152 /
1280 / 1536 dp wide; `settings put system user_rotation 1` = portrait; `wm size 1140x1440` = half, `1000x1440` = a third;
`am start --windowingMode 5` + `am task resize <id> l t r b` = a free window (`enable_freeform_support 1`). A pen or a mouse: `uinput`.

Windows and Linux: `./gradlew :desktop:createDistributable`, then `ZENTASK_DESKTOP_PREVIEW=1 ZENTASK_DESKTOP_SNAPSHOT=<dir>
apps/desktop/build/compose/binaries/main/app/ZenTask.app/Contents/MacOS/ZenTask` (Today, About, What's New, signing in; light and dark). Real windows on both
systems: the pictures of the "Desktop build" workflow (`pictures-*`).

## 12. Known gaps

- Mac Settings sidebar: in offscreen snapshots the shell's sidebar renders narrower than `settingsSidebar` (210), so
  long pane names truncate there; check the real window.
- Mac Lists keeps the AppKit `List` rows (not captioned cards like Today); groups use captions.
- Android on a phone: "Not scheduled" uses pick-then-tap; dragging needs a wide window.
- Android, wide: kanban, Matrix, Countdown, Focus and Statistics are the phone's screens with more room, not the Mac's layouts.
- Android, wide: Places still has written explanations.
- Fixed `.font(.system(size:))`, `.opacity(0.x)` literals and `Color.white/gray` uses remain outside `DesignSystem/` in
  views the revamp didn't touch — move to tokens when touching those views.
- Theme colours are shared (`ThemePalettes`); list colours offered (`Palette.colors`) and Android `ZenColors` fixed colours
  (habit day map, flame) are still defined per platform; keep them in step by hand.
- Old place conditions open as a rule on the Mac.
- Windows and Linux: outside About the text has Material's own letter spacing, wider than the Mac's; Settings is one column of cards, not panes.

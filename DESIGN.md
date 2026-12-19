---
name: ZenTask
platform: macos+android
appearance: light+dark      # plus themes: Default, Catppuccin, Dracula, Nord, Solarized, Rosé Pine
tokens: apps/macos/ZenTask/DesignSystem/Theme.swift; apps/macos/ZenTask/DesignSystem/Appearance.swift; apps/android/src/main/kotlin/com/vuhpquang/zentask/android/ui/Theme.kt
design_doc: docs/superpowers/specs/2026-11-08-zentask-design.md
dials:
  variance: 3              # a familiar three-pane task manager with an icon rail
  motion: 4                # snappy row moves, check "pop", fades between areas; all through Motion
  density: 5               # comfortable rows (min 40 pt), roomy cards in Habits and Countdown
fonts: system
accent: "#5B5FE9 / #8B8CFF"
---

# ZenTask design

## 1. The look

ZenTask is the owner's TickTick replacement with its **own name and look**: a comfortable, colourful
macOS app (and a matching Android app). The Mac window has no title bar; an always-visible **78 pt icon
rail** on the left (Tasks, Calendar, Habits, Countdown, Matrix, Focus, Search, sync, Settings) sits
under the traffic lights, then each area: Tasks is sidebar | list | detail, Calendar is a week grid
with a task panel, Habits is cards with 7-day check rings | a detail with a gradient "Done today"
button, stat tiles and a month map, Countdown is a grid of **soft gradient cards** with big
numbers. The brand is the blue→violet ensō: accent **#5B5FE9** light / **#8B8CFF** dark, and a
blue→violet gradient on the few "celebrate" surfaces. Themes (Catppuccin, Dracula, Nord, Solarized,
Rosé Pine) re-skin accent, background and surface through one `Themed()` modifier.

Load-bearing ideas:

1. **Comfortable and colourful** (owner's direction): list colours, priority colours, habit colours,
   countdown gradients — colour carries meaning and warmth; neutrals carry structure. Big areas of
   colour (calendar blocks, countdown cards, "Done today", done days) are **toned** (`Tone`): a pastel
   fill with text in a deep shade of the same hue, never a saturated fill with white text (owner,
   2026-11-30: "quá chói").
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
| Accent | `#5B5FE9` light / `#8B8CFF` dark (Default theme); per-theme accents | `AppTheme.all`, `ZenColors.accentLight/Dark` |
| Brand gradient | `#5C5EE8 → #8C5CF5`, leading → trailing | `Theme.Habits.gradient` |
| Priority | high `#E5484D`, medium `#F59E0B`, low `#3B82F6` (Android), Mac via `Theme.PriorityColor` | `Theme.PriorityColor`, `ZenColors` |
| Done | `#10B981` | `ZenColors.done` |
| Tone (calm colour) | light: fill S×0.5≤0.45 B0.91, strong S×0.65≤0.58 B0.86, ink S≤0.75 B0.32; dark: fill S×0.5≤0.42 B0.34, strong S×0.6≤0.5 B0.42, ink S×0.35≤0.3 B0.96; greys (S < 0.12) sit lower in light: fill B0.84, strong B0.78, so a no-priority task reads grey, not white; wash 0.1, edge 0.08 | `Theme.Tone` + `DesignSystem/Tone.swift`; Android `tone()` in `ui/Theme.kt` |
| Calendar fixed colours | `#F2A65A #B8D45A #7FCF7A #5EC4B6 #6A9CF0 #A88BF2 #EE82B8 #EB6B6B`; focus `#8B7CF6` | `Theme.Calendar` |
| Spacing | xxs 2 · xs 4 · s 8 · m 12 · l 16 · xl 24 · xxl 32 | `Theme.Space` |
| Radii | card 16, tile 10, sidebar row 8, detail card 12, row pill 6, rail 12, event 6 | `Theme.Radius`, area enums |
| Opacity | chip 0.15, pill 0.18, card 0.5, scrim 0.25, icon fill 0.22, archived 0.7, … | `Theme.Opacity` |
| Sizes | rail 78 (icon 22, hit 44), min row 40, checkbox 19, detail max 640, settings 540 × 560 | `Theme.Rail/Row/Size/Detail` |
| Motion | rows `.snappy(0.25)`, fade `.easeInOut(0.18)`, pop `.spring(0.3, 0.65)`, fold `.snappy(0.28)`, complete delay 350 ms | `Theme.Anim`, `Theme.List` |

## 4. Typography

System text styles. Area titles bold (`.title2`-ish), list rows `.body`, metadata `.caption` secondary,
big numbers on countdown cards and stat tiles (rounded bold). Dates and counts right-aligned in rows.
A handful of fixed sizes remain (see gaps). Android: Material 3 type scale.

## 5. Components

- `AppRail` + `MainWindow` — the rail and area switch (⌘1–6).
- `SidebarSelect` — themed sidebar rows with their own highlight (no AppKit List selection).
- Task rows: checkbox coloured by priority, title, date/time on the right, `RowBackground` selection,
  `GroupHeaderRow`, `GroupBar` (list colour), `ListHeader` + `SortMenu`.
- `TaskComposer` (new-task card with `~ ! #` pickers), quick-add field ("Add a task (#tag !high ^list
  tomorrow 9am)").
- Detail: cards (`Theme.Detail`), date popover with `MonthPicker`, chips, `MarkdownNotes`,
  `AttachmentsSection`, `LocationChip`.
- Calendar: week/day grid, month, year heatmap, `CalendarPanel`, `AgendaTimeline`, `TaskPanel`.
- Habits: habit card (emoji tile, streak line, 7 check rings), detail (gradient "Done today", stat
  tiles, month map), `HabitEditor`, `EmojiPicker`.
- Countdown: toned gradient card (`fill` → `fillStrong`, ink text, hairline edge; icon tile, title, big
  number, date, repeat glyph, badge "turns 67").
- Calendar blocks: Classic = solid `Tone.fill` + ink text; Modern = 0.2 tint + coloured edge + primary text.
- `MenuBarPanel`, desktop widgets (`ZenTaskWidget`), `SearchOverlay` (⌘K), `PlanDayView`, `MatrixView`,
  Focus dial.
- Android: bottom bar (Tasks/Calendar/Habits/Countdown/Focus), drawer, swipe rows, Glance widgets.
- Android launcher shortcuts (long-press menu, "+ list" home icons): white glyph on the brand blue → violet tile, never
  the app icon again (the launcher adds its own ZenTask badge, bottom right); a list adds a dot in its colour, top left.

## 6. Layout and density

Mac: rail 78 | sidebar (min 200) | list (min 340) | detail (min 320, content max 640). Rows ≥ 40 pt
with 7 pt vertical padding; cards on grids (`Theme.Habits.cardMin` 250, countdown 230 × 190).
Calendar hour 52 pt (28–160, pinch/zoom). Comfortable, not dense — the owner asked for it.

## 7. Depth, materials, glass

Mostly flat: themed background and surface colours, cards filled with `.background` (mixed from the
theme background). Countdown cards have no shadow: a toned fill and an ink hairline (0.08). Search overlay dims the window
(scrim 0.25). No glass on main surfaces.

## 8. Motion

Every animation goes through `Motion` (`DesignSystem/Motion.swift`): `Motion.rows`, `.fade`, `.pop`,
`.standard`, `.slide(edge)` → nil / opacity with Reduce Motion. A ticked task shows its check for
350 ms before leaving; rows animate within one list (≤ 300 rows), another list fades in. Android:
`animateItem()`, `Crossfade` between areas.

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
- Do use `.remeasuresRows` on any new task `List`; don't add window toolbar items (they float over
  content); keep the rail ≥ 78 pt (traffic lights).
- Don't put `.id(…)` on the rail area or calendar view switch (re-runs reloads, hung snapshots).
- Mac and Android stay at parity for features; look follows each platform (SwiftUI / Material 3).

**Allowed exceptions** (hub banned tells used on purpose):

- *Blue→violet gradient* on the "Done today" button, the icon and brand surfaces: it is ZenTask's
  identity (the ensō logo), chosen by the owner.
- *Emoji as icons* for habits (and countdown icons): user-picked content, like TickTick, via
  `EmojiPicker` — not decoration chosen by the app.
- *Gradient cards* in Countdown (toned, not saturated) and several colours on screen: the owner asked for
  a comfortable, colourful app; colours encode lists, priorities, habits and countdown kinds.

## 11. Render recipe

From `projects/zentask`:

```bash
scripts/build-mac.sh Debug       # xcodegen + xcodebuild (several minutes the first time)
ZENTASK_SNAPSHOT=<dir> build/DerivedData/Build/Products/Debug/ZenTask.app/Contents/MacOS/ZenTask
```

Renders every screen, light and dark, offscreen (in-memory DB, no Keychain), then exits (~1 min).
The task screens with data (`tasks-inbox/all/completed/list/detail`, `matrix`, `menubar`, `kanban`,
`timeline`, themes, …) only render when `~/Downloads/TickTick-backup-2026-11-08.csv` exists (sample
import); without it you get ~40 shots (calendar, habits, countdowns, settings, sheets, `tasks-empty`).

Android: `./gradlew :android:assembleDebug`, install the `.dev` build on the emulator
(`emulator -avd Medium_API37_1 -no-window`), then `adb shell cmd uimode night no|yes` and
`adb exec-out screencap -p > <file>.png` (restore the mode after).

## 12. Known gaps

- **Render not verified: Android** (no emulator run in this pass) and the Mac task screens with data
  (sample CSV missing on this Mac). The snapshot set should seed its own fixture data instead of
  depending on a file in Downloads.
- 11 fixed `.font(.system(size:))`, 8 `.opacity(0.x)` literals and 7 `Color.white/gray` uses outside
  `DesignSystem/` — move to tokens when touching those views.
- Mac priority/list colours vs Android `ZenColors` are defined twice; keep them in step by hand.
- Mac has no editor yet for the place condition (time or place / place in hours) or a task's "Start reminding"; it
  honours them (shared planners). Android has both (2026-12-19, rendered light + dark on the emulator).

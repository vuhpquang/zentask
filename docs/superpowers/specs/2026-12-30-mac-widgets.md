# Mac desktop widgets: what WidgetKit allows, and the design

Status: approved 2026-12-30 (extra large landscape first, the portrait size later) and built. Pressed on a real desktop 2026-12-31, see "Pressed for real".
Boards: row "macOS" on https://claude.ai/artifact/PYMasEnQxBYt2E65WAsc8W (below the approved Android boards).

Checked on macOS 27.3, Xcode 27.1, one 1x display, with a throwaway app and widget extension of their own
(ad-hoc signed, no team id, sandboxed extension), in Apple's WidgetKit Simulator. "Docs" = Apple's documentation, not seen running here.

## What is possible

| Question | Answer | Source |
|---|---|---|
| Widget from an app without a team id | Loads, draws, gives timelines | tested |
| Extension writes a file outside its container | Works with a home-relative read-write sandbox exception | tested |
| Sizes in points | small 164×164, medium 344×164, large 344×344, extra large 704×344, extra large portrait 344×704; corner radius about 28 | tested at 1x; 2x should have the same points (not checked) |
| Extra large portrait | macOS 27 and later only; extra large landscape from macOS 14 | SDK |
| Tick with `Button` / `Toggle` + `AppIntent` | Works, in the extension, with the app open or closed. macOS ignores the next press until the widget is drawn again | pressed |
| Intent in the app's process | `allowedExecutionTargets = .main` (macOS 27), or `openAppWhenRun`, or `AudioPlaybackIntent` | docs, not tested; app closed not tested |
| Click an empty hour | One `Link` per hour. The app reads the Apple event itself (`LinkRouter`) | "+" and a task's title pressed; an hour's link only sent to the app |
| Now line | One timeline is refused when its drawing is too big: 70 entries of the extra large size (12 MB) failed, 16 (3 MB) load. Budget 40 to 70 reloads a day | seen on the desktop / docs |
| After sleep | The entry for the current time is already made, so no reload should be needed | inferred, not tested |
| Dimmed, Clear, Tinted | All on the Mac: System Settings has "Dim widgets on desktop" and "Icon & widget style" with Clear and Tinted | read from System Settings' own text; our widgets not seen in them |
| Setting per widget | The Edit panel works with plain names (`DynamicOptionsProvider`). With an `AppEntity` the panel shows the choice and the widget gets nil | pressed |
| Scroll, drag, type, hover | No API in a widget | docs |

## Pressed for real

2026-12-31, debug build with made-up data, pointer on the desktop, dimmed look, Mac under heavy load.

- Today XL: tick (gone after about 4 s, 3 s of them on purpose), untick after 1.6 s, habit check-in, "Move all to today", a task's title with ZenTask
  closed (starts it and shows the task), "+" with ZenTask open (only the card), a tick with ZenTask closed (kept, applied 2 s after it opened).
- Today L: Edit → List → Home. Now and next XL: loads.
- Found and fixed there: the timeline that was too big, the check that stayed in its place when the task left, the Edit choice that did nothing.
- Known: a second press within about half a second of the first is lost. With ZenTask closed, a new-task link also opens the main window.
- Not tried: `.main`, after sleep, Clear and Tinted, the other kinds and sizes on the desktop, signed in with sync, a widget placed with 0.28.0.

## How a tick reaches the database

The app stays the only writer of the database.

1. The intent runs in the extension and writes one small file per press to `ZenTask/widget-inbox/`: request id, item id, the state
   wanted (done or not done, never "flip"), time.
2. The widget draws the snapshot with the waiting requests on top, so the tick stays visible.
3. The app applies the files through the shared core (at once when it runs, otherwise at its next start), deletes each after the
   write, and writes a new snapshot. Applying the same request twice changes nothing.

The extension needs a read-write exception for `widget-inbox/` only; `widget.json` stays read-only.
While the app is closed a tick shows on the widget but reaches the phone only after ZenTask opens. On macOS 27 `.main` may
remove that wait; not tried yet.

## Widgets

| Widget | Sizes | On the widget |
|---|---|---|
| Today | S, M, L; XL with hours | tick, move overdue to today, add, empty hour → add at that hour |
| Now and next | S, M, L, XL | tick what comes next, habits in XL |
| Habits | M, L | check in; habits with an amount open the app |
| Habit ring | S | opens Habits |
| Quit habit | S | opens the habit; the pill opens the wait timer |
| Next 7 days | L | tick |
| Countdown | S, M | opens Countdown |

Left out because they would be crowded or say nothing more: Habits S, Next 7 days S and M, larger ring and quit.

Edit Widget: Today chooses its list (Next 7 days is that same widget with another list), Quit habit its habit, Countdown its event.

- Solid `card` colour of the palette instead of today's `.fill.tertiary`, and one header (title, date, 28 pt add button) for all.
- "Add a task" is a button, not a bar: a widget cannot be typed in.
- Small Today shows two whole titles instead of three cut ones.
- Nothing scrolls, so what does not fit is one line with a count that opens the app.
- One-colour looks: fills become see-through white, bars and rings stay solid, checks are cut out, hour lines and the now line stop at a
  block. Priority and list colours are gone there; "Overdue" and the date still say it in words.

## Build steps

1. One tick, one link and one Edit setting in a debug build, pressed on a real desktop with the app open and closed, then after sleep.
2. Snapshot with events, habits and tomorrow; the inbox and its tests; links for add and habits.
3. Shared widget parts and Today in all sizes.
4. Now and next.
5. Habits, ring, quit habit, Next 7 days, Countdown, Edit settings.
6. Light, dark, dimmed, Clear and Tinted on the real desktop; docs; preview install.

# Mac desktop widgets: what WidgetKit allows, and the design

Status: boards drawn, waiting for the owner's approval. No product code yet.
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
| Tick with `Button` / `Toggle` + `AppIntent` | Allowed in every size. The intent runs in the extension by default. `Toggle` changes at once, and the timeline reloads after the intent without costing budget | docs. **A real press is not tested** |
| Intent in the app's process | `allowedExecutionTargets = .main` (macOS 27), or `openAppWhenRun`, or `AudioPlaybackIntent` | docs, not tested; app closed not tested |
| Click an empty hour | One `Link` per hour, opens the app with `onOpenURL` | docs, not tested |
| Now line | 96 entries 5 minutes apart accepted in one timeline. Budget 40 to 70 reloads a day | tested / docs |
| After sleep | The entry for the current time is already made, so no reload should be needed | inferred, not tested |
| Dimmed, Clear, Tinted | All on the Mac: System Settings has "Dim widgets on desktop" and "Icon & widget style" with Clear and Tinted | read from System Settings' own text; our widgets not seen in them |
| Setting per widget | `AppIntentConfiguration` widget is listed and draws its default habit | tested; the Edit panel itself is not |
| Scroll, drag, type, hover | No API in a widget | docs |

Why the press is not tested: it needs the pointer, or a widget on the desktop, and both were off limits. A click sent to the
simulator without the pointer does not even reach the simulator's own tabs, so nothing can be concluded from it. Apple's AppIntentsTesting
framework was refused by macOS because Automation Mode is off; it was left off.

## How a tick reaches the database

The app stays the only writer of the database.

1. The intent runs in the extension and writes one small file per press to `ZenTask/widget-inbox/`: request id, item id, the state
   wanted (done or not done, never "flip"), time.
2. The widget draws the snapshot with the waiting requests on top, so the tick stays visible.
3. The app applies the files through the shared core (at once when it runs, otherwise at its next start), deletes each after the
   write, and writes a new snapshot. Applying the same request twice changes nothing.

The extension needs a read-write exception for `widget-inbox/` only; `widget.json` stays read-only.
While the app is closed a tick shows on the widget but reaches the phone only after ZenTask opens. On macOS 27 `.main` may
remove that wait; decide after testing it with the app closed.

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

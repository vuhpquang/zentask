# Backlog

Work the owner asked for but not yet to be started. Take an item off when it ships.

## Tablet: what comes after 0.26.0 (asked 2026-12-29)

- **Keep what the pen draws in a task's notes.** 0.26.0 turns handwriting into text. The drawing itself would be a picture attachment
  made with `androidx.ink`, so the Mac shows it too (choice 3 on canvas XBWk2WuujkLzvBKWHhGkGZ).
- **A large home-screen widget** for a tablet's home screen (step 6 of the tablet plan).
  Three directions drawn 2026-12-30, not picked yet: canvas PYMasEnQxBYt2E65WAsc8W. Recommended: A, today in two columns
  (tasks without an hour, the add bar and habits on the left, the day's hours on the right).
  What a widget allows (Glance 1.1.1 in the app, 1.2.0 is stable):
  - Works: vertical lists side by side, ticking a task or a habit in place, a tap that opens quick add, a layout per size
    (`SizeMode.Exact`), day/night colours. Rings, arcs and checks are tinted bitmaps, as in `HabitWidgets.kt`.
  - Doesn't: dragging, horizontal swipes, long press, typing or writing inside the widget, free animation, borders, shadows,
    a radius per corner, weights other than normal/medium/bold. A Row, Column or Box keeps 10 children at most.
  - Glance can't set the scroll position, so the hours column starts at the hour before now. The now line moves only when the
    widget redraws; `updatePeriodMillis` is 30 min at best, so it needs its own alarm.
  - `QuickAddActivity` takes a project and "today", no time yet: tapping an empty hour needs a new extra.
  - Pen on the add bar: `RemoteViews.setOnStylusHandwritingPendingIntent` (API 35) through `AndroidRemoteViews`. Not tried on
    One UI's home screen or Samsung's keyboard; draw no pen glyph until it works on the tablet.
  - One UI tablets: 8 x 6 or 10 x 6 cells in landscape, 6 x 8 or 6 x 10 in portrait, and a widget must fit both, so 6 cells wide
    at most by default. The canvas assumes about 134 x 88 dp a cell (large 6 x 5, medium 4 x 4): measure on the tablet first.

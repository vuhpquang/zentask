# Backlog

Work the owner asked for but not yet to be started. Take an item off when it ships.

## Mac: redesign the menu bar panel (asked 2026-12-31)

The owner: it looks too ugly now. Code: `apps/macos/ZenTask/MenuBar/MenuBarPanel.swift`, sizes in `Theme.MenuBar`.

- What it is today: "Today", the date and a bare count; a stock rounded text field with its heavy focus ring; two-line task rows; "Open ZenTask" and
  "Quit" as plain text. The list always takes its full height, so two tasks leave half the panel empty.
- Nothing in it comes from the Today page of the 2026-12-19 revamp (cards, captions, list colours), so it doesn't look like the same app.
- A redesign: three directions on a canvas first (`design-directions`), light and dark, with 0, 2 and 30 tasks.

## Tablet: what comes after 0.26.0 (asked 2026-12-29)

- **Keep what the pen draws in a task's notes.** 0.26.0 turns handwriting into text. The drawing itself would be a picture attachment
  made with `androidx.ink`, so the Mac shows it too (choice 3 on canvas XBWk2WuujkLzvBKWHhGkGZ).
- **Writing with the pen on the large widget's add bar**: `RemoteViews.setOnStylusHandwritingPendingIntent` (API 35) through
  `AndroidRemoteViews`. Not tried on One UI's home screen or Samsung's keyboard; draw no pen glyph until it works on the tablet.

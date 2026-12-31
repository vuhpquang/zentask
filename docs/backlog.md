# Backlog

Work the owner asked for but not yet to be started. Take an item off when it ships.

## Mac: redesign the menu bar panel (asked 2026-12-31)

The owner: it looks too ugly now. Code: `apps/macos/ZenTask/MenuBar/MenuBarPanel.swift`, sizes in `Theme.MenuBar`.

- What it is today: "Today", the date and a bare count; a stock rounded text field with its heavy focus ring; two-line task rows; "Open ZenTask" and
  "Quit" as plain text. The list always takes its full height, so two tasks leave half the panel empty.
- Nothing in it comes from the Today page of the 2026-12-19 revamp (cards, captions, list colours), so it doesn't look like the same app.
- Three directions, light and dark, with 0, 6 and 30 tasks, are on the canvas https://claude.ai/artifact/DdyQ7dRNXHXNsNh1E8258n, page ZenTask (proposed: A, the
  list). Build the one the owner picks.

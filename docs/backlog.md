# Backlog

Work the owner asked for but not yet to be started. Take an item off when it ships.

## Tablet: what comes after 0.26.0 (asked 2026-12-29)

- **Keep what the pen draws in a task's notes.** 0.26.0 turns handwriting into text. The drawing itself would be a picture attachment
  made with `androidx.ink`, so the Mac shows it too (choice 3 on canvas XBWk2WuujkLzvBKWHhGkGZ).
- **A large home-screen widget** for a tablet's home screen (step 6 of the tablet plan).

## Page transitions on the Mac, what is left (asked 2026-12-28)

Android shipped in 0.25.0, and on the Mac Habits List / Day / Gallery / Review. These still switch at once, although
0.25.0 has a `.animation(Motion.fade, value: …)` on them:

- Habits: from one habit's details to the next (`HabitsView.swift`).
- Lists: into kanban and timeline (`TaskListView.swift`), into Summary and Statistics (`TasksView.swift`).

Measured on 2026-12-29 in an off-screen window by reading `layer.presentation()?.opacity` every 13 ms: the four Habits views
cross-fade in about 160 ms, the ones above show no value between 0 and 1. The habit details do fade in a small test view of
their own, so something in `HabitsView` stops it. Not the cause: the order of `.id` and `.transition`, moving the details into
their own view. Not measured: the task details in Lists, folding habit groups, Review's month arrows, the countdown filter.

# Backlog

Work the owner asked for but not yet to be started. Take an item off when it ships.

## Page transitions (asked 2026-12-28)

Moving between pages should be animated, on Android first and then on the desktop apps where it is missing.

**Android** (today: the bottom tabs cross-fade in 180 ms, every other page appears at once)

- Pages over the tabs: a task, search, settings, places, statistics, progress, countdown, focus (`MainActivity.kt`, `when { page == … }`).
- Habit pages and Back between them: details, Wait, editor, Remind me, Arrange, Review, badges (`HabitPages.kt`).
- Lists: from all lists into one list and back (`TasksScreen.kt`, `LISTS_HOME`).
- Going in and coming back move in opposite directions, and the back gesture previews the page behind it (predictive back).
- Each page keeps its scroll position. "Remove animations" in the system settings turns all of it off.

**macOS** (today: areas fade, side panels slide, both through `Motion`)

- Habits: List, Day, Gallery and Review switch without an animation (`HabitsView.swift`).
- Check the other areas for the same gap. Everything goes through `Motion`, so Reduce Motion turns it off.

**Windows and Linux** (`apps/desktop`): only Today is built, the other areas are a placeholder, so there is
little to animate yet. New areas get the Mac's fade.

How it moves is decided on the canvas before it is built (hub rule: artifact first).

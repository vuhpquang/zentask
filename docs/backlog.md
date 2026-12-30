# Backlog

Work the owner asked for but not yet to be started. Take an item off when it ships.

## Tablet: what comes after 0.26.0 (asked 2026-12-29)

- **Keep what the pen draws in a task's notes.** 0.26.0 turns handwriting into text. The drawing itself would be a picture attachment
  made with `androidx.ink`, so the Mac shows it too (choice 3 on canvas XBWk2WuujkLzvBKWHhGkGZ).
- **Writing with the pen on the large widget's add bar**: `RemoteViews.setOnStylusHandwritingPendingIntent` (API 35) through
  `AndroidRemoteViews`. Not tried on One UI's home screen or Samsung's keyboard; draw no pen glyph until it works on the tablet.

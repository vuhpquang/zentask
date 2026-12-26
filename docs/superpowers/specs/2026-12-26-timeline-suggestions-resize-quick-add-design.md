# Timeline suggestions, resizing blocks, one add card (2026-12-26)

Approved by the owner on the canvas https://claude.ai/artifact/6G1DrBMJVaxdQccSd2b1CZ after three rounds. Mac and Android.

## Why

- A task's length could only be changed in the date picker; other calendars let you drag its ends.
- Today showed few suggestions and missed most tasks without a date.
- Today's tasks without a time needed a plan: suggest → agree → they get a start and an end.
- Android had two different, plain ways to add a task.

## What was picked

| Part | Pick |
|---|---|
| Calendar | Mac: pills on the top/bottom edge on hover. Android: long-press → two round handles, times in the gutter. 15-min steps, min 15, Undo |
| Suggested times | 2A: dashed ghosts in the timeline (Mac) / lines in Schedule (Android), 30 min; draggable; nothing saved until ✓ / Add all |
| Dragging a task onto the timeline (Mac), clock icon → "choose a time" sheet (Android) | saved at once / on "Add at", 15 min by default |
| Suggestions section | titled only "Suggestions"; every undated open task, list chips, show others, sun = today |
| Settings → Timeline | the two lengths, days + hours per list ("Same as All lists"), keep lunch free. Synced |
| Add task | 3B compact: field, "…", send, four tiles; the same card in the app, over the home screen and (as a row of tiles) on the Mac |
| "…" | Tags, Templates, Open full task |
| Mic | removed: the keyboards have their own |

## Approaches

1. **Shared rules, native views (picked):** slot finding, drag steps, suggestions for `~ ! #`, and how typed words and tiles combine
   live in `shared/`; each platform only draws. Same behaviour on both, tested once.
2. Rules per platform: quicker to start, but the two apps would drift.
3. Suggestions made on the server: works offline no more, and needs a deploy for every tweak.

Suggestions stay in memory: writing tentative times to the task would sync them to every device and set reminders.

## Rules worth knowing

- `TimelineSuggest.plan`: priority first, from now (next quarter), inside the list's days and hours, never over events, timed tasks
  or lunch; no room = no suggestion. A task that has a length keeps it.
- Only open tasks that start and end on one day can be resized. Events are read-only.
- Typed words win over the tiles and complete them: "9am" keeps the tile's day, "tomorrow" keeps its time.

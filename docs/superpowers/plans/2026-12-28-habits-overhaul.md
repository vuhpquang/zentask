# Habits overhaul Implementation Plan

> **For agentic workers:** execute task by task (superpowers:executing-plans); the owner approved the design and asked
> for one uninterrupted run up to a preview install.

**Goal:** the Habits overhaul on macOS, on a shared core that Android can use later.

**Architecture:** pure Kotlin logic in `shared/` (kinds, stacks, rewards, review, reminder rules) with thin `@Observable`
Swift models and SwiftUI views on top. New data = new fields with defaults on `Habit`, `HabitCheckin`, `Task`, plus the
entities `reward` and `coinEntry`.

**Tech Stack:** Kotlin 2.4.20 + SKIE, SQLDelight store, SwiftUI (macOS 26), Ktor server.

**Spec:** `docs/superpowers/specs/2026-12-28-habits-overhaul-design.md`

## Global Constraints

- Property and entity names are a wire format: add, never rename. New enum-like values are String/Int constants.
- The server is deployed before a client writes `reward` or `coinEntry` (it rejects unknown entities).
- No literals in views: `Theme`, `Palette`, `Tone`. No emoji. Icon + title only.
- A synced script command never runs on a Mac that didn't approve it.
- Nothing is released; the end is `DRY_RUN=1 INSTALL=1 scripts/release.sh 0.24.0`.

## Review Focus

- Quit habit created today, or with no check-ins at all: 0 days clean, no crash, no "missed" anywhere.
- An old client toggles a check-in on a limit or quit habit: value and limit decide, not its status 2.
- `after` pointing to a deleted, archived or looping habit: the habit still shows, once.
- Reminder JSON that is empty, broken or has an unknown kind: no crash, no reminder storm, text kept.
- A script that never ends, prints without end, or whose command was changed on another device.

## Tasks

- [ ] **1. Entities and kinds** — `model/Entities.kt`, `model/EntityType.kt`, `habits/Habits.kt`, `habits/HabitKinds.kt`,
  `habits/HabitBoard.kt`. Produces `HabitKind`, `CheckinStatus`, `HabitStats.of(h, done, today, zone, excused)`,
  `HabitRow` + `strength`, `level`, `slips`, `used`, `choreDue`, `goalTotal`, `missedYesterday`;
  `HabitActions.slip/skip/useTiny/log`. Test `HabitKindsTest`.
- [ ] **2. Icons** — generated `HabitIconData.kt` from the 100 drawings, `HabitIcons.of(habit)`, emoji and TickTick name
  mapping. Test: 100 unique ids, every path parses, the owner's emoji map.
- [ ] **3. Stacks and Day board** — `HabitStacks.kt` (`chain`, `move`, `link`, `next`), `HabitDayBoard.kt`. Test `HabitStacksTest`.
- [ ] **4. Reminder rule** — `notify/ReminderRule.kt`, `NotificationPlanner`, `ReminderPlanner`, `LocationPlanner`,
  `HabitActions.setRule`, `TaskActions.setRule`. Test `ReminderRuleTest`.
- [ ] **5. Rewards, review, scripts** — `HabitRewards.kt`, `HabitReview.kt`, `HabitScript.kt`, core helpers. Tests.
- [ ] **6. Server and MCP** — quit and limit in `list_habits`, `slip_habit` through `check_in_habit`; `:server:test`; deploy.
- [ ] **7. Mac: icons, art, List, Day, Gallery, detail** — judged against `Habits4`, `_List4`, `_Gal4`.
- [ ] **8. Mac: New habit, icon picker, Remind me (habits and tasks), wait timer** — `NewHabit4`, `Remind3`, `PhoneWait`.
- [ ] **9. Mac: scripts and runner** — `ScriptRunner`, `ReminderRunner`, notifications; tests with real short commands.
- [ ] **10. Mac: Rewards, New reward, Badges, Review** — `Rewards4`, `NewReward`, `Badges`, `ReviewWeek4`, `ReviewMonth4`.
- [ ] **11. Icons elsewhere** — Today, Calendar, menu bar, widgets, search, settings.
- [ ] **12. Verify, document, install** — all tests, snapshots light + dark, `DESIGN.md`, `CLAUDE.md`, README, commit,
  push, hub pointer, preview install.

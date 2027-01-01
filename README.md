<p align="center"><img src="docs/brand/zentask-logo.png" width="128" alt="ZenTask logo"></p>

# ZenTask

A personal, offline-first task manager with sync: tasks, tags, priorities, lists, a calendar that
shows tasks next to Google Calendar events, habits and countdowns.

- **Habits**: build, quit, limit, chores, goals and tracking; stacks, reminders with and/or conditions, scripts that check
  themselves in (macOS), coins, a store with your own rewards, badges, weekly and monthly review.
- **Subscriptions** (macOS, Android): what renews and when, free trials, late and failed payments, who shares it and who owes, which card pays, and a reminder
  before each one. One currency, an amount is optional; names of cards only, never a number.
- **macOS** (SwiftUI) and **Android** (Compose) from the same Kotlin Multiplatform core. On a tablet, in split screen and in DeX the
  Android app uses columns like the Mac, with keyboard, mouse and S Pen.
- **Desktop widgets** (macOS): Today with the day's hours, Now and next, Next 7 days, Habits, clean days, countdowns and renewals; tick, check in and
  add from the desktop.
- **Wear OS** (Galaxy Watch): Today, voice Add task, tile, complication and reminders; its own releases (`wear-vX.Y.Z`,
  [install guide](docs/wear-install-guide.md)).
- **Windows** and **Linux** (Compose Desktop, `.msi` and `.deb`): Today with its habits, progress, sign-in and updates so far; its own releases
  (`desktop-vX.Y.Z`).
- **Own server** (Ktor + SQLite) for sync across devices. Sign in with the password, or scan a code with a phone that already is; every device
  is listed and can be signed out.
- **TickTick import**: one-way sync of tasks, lists, tags, habits and countdowns.

## Build

Requires Xcode 26+, xcodegen and an arm64 JDK 17.

```bash
./gradlew :shared:allTests :server:test
scripts/build-mac.sh Release        # → build/ZenTask.app
```

Design: [`docs/superpowers/specs/2026-11-08-zentask-design.md`](docs/superpowers/specs/2026-11-08-zentask-design.md) ·
Setup: [`docs/setup-guide.md`](docs/setup-guide.md)

## Privacy

The Mac and Android apps send anonymous usage data (app launches, updates and the features you open, with a random
install id) to [pulse.vuhpquang.com](https://pulse.vuhpquang.com); no names, tasks or content, and no IP address is
stored. Turn it off in Settings → Share anonymous usage data: on the Mac under Updates → Privacy, on Android under
About & updates.

## License

MIT. See [LICENSE](LICENSE).

© 2026–2027 [Ha Phung Quang Vu](https://vuhpquang.com)
